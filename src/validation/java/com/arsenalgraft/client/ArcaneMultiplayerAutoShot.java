package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 双客户端真实按键施法和法身指令，两端观察归属隔离、断线及维度生命周期。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArcaneMultiplayerAutoShot {
    static final String PREFIX = "arcaneMultiplayerShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.arcaneMultiplayerShot");
    private static final boolean GUEST = "guest".equals(System.getProperty("arsenalgraft.conquestMultiplayerRole", "host"));
    private static final Set<UUID> VISIBLE = new HashSet<>();
    private static int ticks, phase, began, next, following, guestStep = -1, guestAt, acked = -1, reconnectAt, readyFrames;
    private static boolean requested, done, sent, impact, configured;
    private static String selectedKey = "";
    private static CompletableFuture<String> pending;

    private ArcaneMultiplayerAutoShot() {}

    @SubscribeEvent public static void rendered(RenderLevelStageEvent event) {
        if (!ENABLED || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 camera = event.getCamera().getPosition();
        for (var projection : projections(mc)) if (mc.getEntityRenderDispatcher().shouldRender(projection,
                event.getFrustum(), camera.x, camera.y, camera.z)) VISIBLE.add(projection.ownerId());
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            configure(mc);
            if (ticks > 18000 || !GUEST && ticks - began > 2400)
                throw new IllegalStateException("术式联机超时，阶段 " + phase);
            if (GUEST) { guest(mc); return; }
            if (mc.level == null || mc.player == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, "arcane-multiplayer");
                }
                return;
            }
            if (mc.getOverlay() != null || mc.screen != null) return;
            configure(mc);
            if (phase == 4) { aimTarget(mc); observeImpact(mc, "host"); }
            else aimProjections(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 3; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 4);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> server(mc, ArcaneMultiplayerScenario::setup, 1);
                case 1 -> { command(1, "join", true); go(2, 5); }
                case 2 -> {
                    if (!ack(1)) return;
                    server(mc, ArcaneMultiplayerScenario::prepare, 3);
                }
                case 3 -> { command(3, "cast", true); go(4, 5); }
                case 4 -> {
                    if (!ack(3) || !impact) return;
                    server(mc, ArcaneMultiplayerScenario::casted, 5);
                }
                case 5 -> { command(5, "summon", true); go(6, 5); }
                case 6 -> {
                    if (!ack(5)) return;
                    server(mc, ArcaneMultiplayerScenario::guestSummoned, 7);
                }
                case 7 -> {
                    if (!select(mc, ArcaneArtComponent.Kind.INCARNATION)) return;
                    cast(mc); go(8, 8);
                }
                case 8 -> server(mc, ArcaneMultiplayerScenario::both, 9);
                case 9 -> {
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                    command(9, "both", true); go(10, 10);
                }
                case 10 -> {
                    if (!ack(9) || !twoVisible(mc)) return;
                    shot(mc, "host_two_owners"); command(10, "guard", true); go(11, 10);
                }
                case 11 -> {
                    if (!ack(10)) return;
                    server(mc, ArcaneMultiplayerScenario::guarded, 12);
                }
                case 12 -> {
                    shot(mc, "host_guest_guard");
                    server(mc, host -> {
                        JsonArray packets = new JsonArray(); JsonObject row = new JsonObject();
                        row.addProperty("selection", ArcaneMultiplayerScenario.foreignKey(host)); packets.add(row);
                        try { ConquestMultiplayerAutoShot.command(12, ArcaneMultiplayerScenario.GUEST, "foreign", true, packets); }
                        catch (Exception failure) { throw new IllegalStateException(failure); }
                        return null;
                    }, 13);
                }
                case 13 -> {
                    if (!ack(12)) return;
                    server(mc, ArcaneMultiplayerScenario::foreignSelectionRejected, 14);
                }
                case 14 -> { command(14, "drop", false); go(15, 30); }
                case 15 -> server(mc, ArcaneMultiplayerScenario::dropped, 16);
                case 16 -> { shot(mc, "host_after_guest_logout"); command(16, "join", true); go(17, 5); }
                case 17 -> {
                    if (!ack(16)) return;
                    server(mc, ArcaneMultiplayerScenario::rejoined, 18);
                }
                case 18 -> { command(18, "summon", true); go(19, 5); }
                case 19 -> {
                    if (!ack(18)) return;
                    server(mc, ArcaneMultiplayerScenario::resummoned, 20);
                }
                case 20 -> server(mc, ArcaneMultiplayerScenario::cross, 21);
                case 21 -> { command(21, "nether", true); go(22, 5); }
                case 22 -> {
                    if (!ack(21)) return;
                    shot(mc, "host_after_guest_dimension"); server(mc, ArcaneMultiplayerScenario::crossed, 23);
                }
                case 23 -> { command(23, "returned", true); go(24, 5); }
                case 24 -> {
                    if (!ack(23)) return;
                    server(mc, ArcaneMultiplayerScenario::finished, 25);
                }
                case 25 -> {
                    shot(mc, "host_returned"); command(25, "finish", true);
                    AutoShotSupport.complete(mc, PREFIX, "真实双客户端施法、两端天坠与法身画面、实际队友保护、"
                            + "两个原实例归属隔离、守点和非法 UUID 选择拒绝、客机断线与重连、重新召唤及跨维度清理。材料和平台为显式夹具。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知术式联机阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void guest(Minecraft mc) throws Exception {
        var control = ConquestMultiplayerAutoShot.SHARED.resolve("control.json");
        if (!Files.exists(control) || mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
        var order = JsonParser.parseString(Files.readString(control, StandardCharsets.UTF_8)).getAsJsonObject();
        int step = order.get("step").getAsInt(); String action = order.get("action").getAsString();
        if (action.equals("abort")) throw new IllegalStateException("主机术式验收失败");
        if (action.equals("finish")) {
            AutoShotSupport.complete(mc, PREFIX, "真实 TCP 客机施法、法身渲染及守点指令、非法选择包、断线重连和维度往返。");
            done = true; mc.stop(); return;
        }
        if (!order.get("connect").getAsBoolean()) {
            if (mc.level != null) {
                check("disconnect_with_projection", !projections(mc).isEmpty(), "客机带活动法身断开真实连接");
                mc.level.disconnect(); mc.disconnect(new TitleScreen());
            }
            ConquestMultiplayerAutoShot.ack(step); return;
        }
        String name = ArcaneMultiplayerScenario.GUEST;
        if (!mc.getUser().getName().equals(name)) {
            var field = Minecraft.class.getDeclaredField("user"); field.setAccessible(true);
            field.set(mc, new User(name, ConquestMultiplayerAutoShot.offline(name), "validation", Optional.empty(), Optional.empty(), User.Type.LEGACY));
            reconnectAt = ticks + 10;
        }
        if (mc.level == null || mc.player == null) {
            readyFrames = 0;
            if (ticks >= reconnectAt && !(mc.screen instanceof ConnectScreen)) {
                reconnectAt = ticks + 100; String address = "127.0.0.1:" + ConquestMultiplayerAutoShot.PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("隔离术式联机", address, ServerData.Type.OTHER), false, null);
            }
            return;
        }
        if (mc.screen != null || ++readyFrames < 20) return;
        configure(mc); ConquestPlayerPilot.release(mc); mc.mouseHandler.grabMouse();
        if (guestStep != step) {
            guestStep = step; guestAt = ticks; sent = false; selectedKey = "";
            mc.options.setCameraType(action.equals("both") || action.equals("returned")
                    ? net.minecraft.client.CameraType.THIRD_PERSON_BACK : net.minecraft.client.CameraType.FIRST_PERSON);
        }
        int elapsed = ticks - guestAt;
        switch (action) {
            case "cast" -> {
                aimTarget(mc);
                if (!select(mc, ArcaneArtComponent.Kind.CATACLYSM)) return;
                if (!sent && elapsed >= 5) { cast(mc); sent = true; }
                observeImpact(mc, "guest");
                if (!impact || elapsed < 40) return;
            }
            case "summon" -> {
                mc.player.setYRot(0); mc.player.setXRot(0);
                if (!select(mc, ArcaneArtComponent.Kind.INCARNATION)) return;
                if (!sent && elapsed >= 5) { cast(mc); sent = true; }
                if (elapsed < 20 || projections(mc).stream().noneMatch(p -> p.ownerId().equals(mc.player.getUUID()))) return;
                aimProjections(mc);
            }
            case "both" -> { aimProjections(mc); if (elapsed < 10 || !twoVisible(mc)) return; }
            case "guard" -> {
                ConquestSurvivalPilot.look(mc, ArcaneMultiplayerScenario.GUARD);
                if (!sent && elapsed >= 6) {
                    PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.GUARD, "")); sent = true;
                }
                var own = projections(mc).stream().filter(p -> p.ownerId().equals(mc.player.getUUID())).findFirst().orElse(null);
                if (own == null || own.command() != ArcaneIncarnationEntity.Command.GUARD || elapsed < 60) return;
                ConquestSurvivalPilot.look(mc, own.getBoundingBox().getCenter());
            }
            case "foreign" -> {
                if (!sent) {
                    String foreign = order.getAsJsonArray("packets").get(0).getAsJsonObject().get("selection").getAsString();
                    PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, foreign)); sent = true;
                }
                if (elapsed < 15) return;
            }
            case "nether", "returned" -> {
                if (mc.level.dimension() != (action.equals("nether") ? Level.NETHER : Level.OVERWORLD)) return;
                if (action.equals("nether")) { mc.player.setYRot(0); mc.player.setXRot(35); }
                else { aimProjections(mc); if (projections(mc).isEmpty() || elapsed < 40) return; }
                if (elapsed < 25) return;
                if (acked != step) check("client_dimension_" + step,
                        projections(mc).stream().noneMatch(p -> p.ownerId().equals(mc.player.getUUID())), "当前维度没有残留的自身法身");
            }
            default -> { aimProjections(mc); if (elapsed < 20) return; }
        }
        if (acked != step) {
            if (!action.equals("foreign") && !action.equals("cast")) shot(mc, "guest_" + action + "_" + step);
            ConquestMultiplayerAutoShot.ack(step); acked = step;
        }
    }

    private static boolean select(Minecraft mc, ArcaneArtComponent.Kind kind) {
        var entry = ArcaneArts.entries(mc.player).stream().filter(value -> value.art().kind() == kind).findFirst().orElse(null);
        if (entry == null) return false;
        var selected = ArcaneArts.selected(mc.player);
        if (selected != null && selected.key().equals(entry.key())) return true;
        if (!entry.key().equals(selectedKey)) {
            selectedKey = entry.key(); PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, selectedKey));
        }
        return false;
    }

    private static void observeImpact(Minecraft mc, String side) {
        if (impact) return;
        for (Entity entity : mc.level.entitiesForRendering()) if (entity instanceof ArcaneSpellEntity spell
                && spell.spell() == ArcaneSpellEntity.Spell.CATACLYSM
                && spell.age() >= spell.spell().windup() + 2 && spell.age() < spell.spell().lifetime() - 4) {
            check("client_impact_" + side, spell.tier() == 1, "客户端收到真实天坠实体及等级并等待冲击阶段");
            shot(mc, side + "_cataclysm"); impact = true; return;
        }
    }

    private static boolean twoVisible(Minecraft mc) {
        var projections = projections(mc);
        return projections.size() == 2 && projections.stream().allMatch(p -> VISIBLE.contains(p.ownerId()));
    }

    private static List<ArcaneIncarnationEntity> projections(Minecraft mc) {
        return mc.level.getEntitiesOfClass(ArcaneIncarnationEntity.class, mc.player.getBoundingBox().inflate(64));
    }

    private static void aimTarget(Minecraft mc) {
        for (Entity entity : mc.level.entitiesForRendering()) if (entity.hasCustomName()
                && entity.getCustomName().getString().equals(ArcaneMultiplayerScenario.TARGET)) {
            ConquestSurvivalPilot.look(mc, entity.getBoundingBox().getCenter()); return;
        }
    }

    private static void aimProjections(Minecraft mc) {
        var projections = projections(mc);
        if (projections.isEmpty()) return;
        Vec3 center = Vec3.ZERO;
        for (var projection : projections) center = center.add(projection.getBoundingBox().getCenter());
        ConquestSurvivalPilot.look(mc, center.scale(1.0 / projections.size()));
    }

    private static void configure(Minecraft mc) {
        if (configured) return;
        configured = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        AutoShotSupport.configureGuiScale(mc);
    }

    private static void cast(Minecraft mc) { mc.options.keyShift.setDown(false); KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey()); }
    private static void check(String name, boolean value, String detail) { ArcaneMultiplayerScenario.check(name, value, detail); }
    private static void shot(Minecraft mc, String name) { AutoShotSupport.grab(mc, PREFIX, name); }
    private static boolean ack(int step) throws Exception { return ConquestMultiplayerAutoShot.acknowledged(step); }
    private static void command(int step, String action, boolean connect) throws Exception {
        ConquestMultiplayerAutoShot.command(step, ArcaneMultiplayerScenario.GUEST, action, connect, null);
    }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int to) { following = to; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(int value, int delay) { phase = value; began = ticks; next = ticks + delay; selectedKey = ""; }
    private static void fail(Minecraft mc, String message) {
        done = true;
        if (!GUEST) try { command(-1, "abort", false); } catch (Exception ignored) {}
        shot(mc, "arcane_multiplayer_failure"); AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
