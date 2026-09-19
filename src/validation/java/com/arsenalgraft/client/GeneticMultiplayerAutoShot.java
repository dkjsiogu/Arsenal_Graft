package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 第二客户端真实飞行，主机侧面实看人体姿态并核对友军、断线及维度状态。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class GeneticMultiplayerAutoShot {
    static final String PREFIX = "geneticMultiplayerShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.geneticMultiplayerShot");
    private static final boolean GUEST = "guest".equals(System.getProperty("arsenalgraft.conquestMultiplayerRole", "host"));
    private static int ticks, phase, began, next, following, guestStep = -1, guestAt, acked = -1, reconnectAt;
    private static int renderedFlight, readyFrames;
    private static boolean requested, done, observed;
    private static CompletableFuture<String> pending;

    private GeneticMultiplayerAutoShot() {}

    @SubscribeEvent public static void damage(LivingDamageEvent.Post event) {
        if (ENABLED && !event.getEntity().level().isClientSide && event.getNewDamage() > 0)
            GeneticMultiplayerScenario.DAMAGE.merge(event.getEntity().getUUID(), event.getNewDamage(), Float::sum);
    }

    @SubscribeEvent public static void rendered(RenderPlayerEvent.Post event) {
        if (!ENABLED || GUEST || event.getEntity() == Minecraft.getInstance().player) return;
        var frame = GeneticClient.frame(event.getEntity(), GeneticComponent.Kind.INERTIA);
        if (frame != null && frame.packet().flying() && frame.lastFlight() > 0 && frame.received() - frame.lastFlight() < 5)
            renderedFlight++;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 12000 || !GUEST && ticks - began > 2400)
                throw new IllegalStateException("基因联机超时，阶段 " + phase);
            if (GUEST) { guest(mc); return; }
            if (mc.level == null || mc.player == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, "genetic-multiplayer");
                }
                return;
            }
            if (mc.getOverlay() != null || mc.screen != null) return;
            configure(mc);
            Player remote = remote(mc);
            if (remote != null) ConquestSurvivalPilot.look(mc, remote.getBoundingBox().getCenter());
            if (phase == 6 || phase == 10 || phase == 18) observe(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 2; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 3);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> server(mc, GeneticMultiplayerScenario::setup, 1);
                case 1 -> { command(1, "join", true); go(2, 5); }
                case 2 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(1)) return;
                    server(mc, GeneticMultiplayerScenario::prepare, 3);
                }
                case 3 -> { command(3, "takeoff", true); go(4, 5); }
                case 4 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(3)) return;
                    server(mc, GeneticMultiplayerScenario::course, 5);
                }
                case 5 -> { resetObservation(); command(5, "fly", true); go(6, 3); }
                case 6 -> {
                    if (!observed) return;
                    server(mc, GeneticMultiplayerScenario::hit, 7);
                }
                case 7 -> { command(7, "hover", true); shot(mc, "host_remote_collision"); go(8, 30); }
                case 8 -> server(mc, GeneticMultiplayerScenario::friendlyCourse, 9);
                case 9 -> { resetObservation(); command(9, "fly", true); go(10, 3); }
                case 10 -> server(mc, GeneticMultiplayerScenario::friendlySafe, 11);
                case 11 -> { command(11, "hover", true); shot(mc, "host_teammate_safe"); go(12, 10); }
                case 12 -> { command(12, "fly", true); go(13, 18); }
                case 13 -> server(mc, GeneticMultiplayerScenario::beforeDrop, 14);
                case 14 -> { command(14, "drop", false); go(15, 30); }
                case 15 -> server(mc, GeneticMultiplayerScenario::dropped, 16);
                case 16 -> { command(16, "join", true); go(17, 5); }
                case 17 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(16)) return;
                    server(mc, GeneticMultiplayerScenario::rejoined, 171);
                }
                case 171 -> { command(171, "takeoff", true); go(172, 5); }
                case 172 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(171)) return;
                    resetObservation(); command(172, "fly", true); go(18, 3);
                }
                case 18 -> {
                    if (!observed) return;
                    command(18, "hover", true); go(19, 20);
                }
                case 19 -> server(mc, GeneticMultiplayerScenario::cross, 20);
                case 20 -> { command(20, "nether", true); go(21, 5); }
                case 21 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(20)) return;
                    server(mc, GeneticMultiplayerScenario::returnHome, 22);
                }
                case 22 -> { command(22, "returned", true); go(23, 5); }
                case 23 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(22)) return;
                    shot(mc, "host_returned"); command(23, "finish", true);
                    AutoShotSupport.complete(mc, PREFIX, "真实第二客户端生存飞行、主机侧面绘制与状态、真实撞击与队友保护、"
                            + "高速断线及重连原实例／属性／代谢、重新输入与跨维度状态。材料与站位为显式夹具。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知基因联机阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void guest(Minecraft mc) throws Exception {
        var control = ConquestMultiplayerAutoShot.SHARED.resolve("control.json");
        if (!Files.exists(control) || mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
        var order = JsonParser.parseString(Files.readString(control, StandardCharsets.UTF_8)).getAsJsonObject();
        int step = order.get("step").getAsInt();
        String action = order.get("action").getAsString();
        if (action.equals("abort")) throw new IllegalStateException("主机基因验收失败");
        if (action.equals("finish")) {
            release(mc); AutoShotSupport.complete(mc, PREFIX, "独立 TCP 客户端实际双击起飞、推进、同队穿越、高速断线、重连与维度往返。");
            done = true; mc.stop(); return;
        }
        if (!order.get("connect").getAsBoolean()) {
            if (mc.level != null) {
                GeneticMultiplayerScenario.check("disconnect_input", mc.player.getAbilities().flying && mc.options.keyUp.isDown(),
                        "客机在真实飞行推进输入保持时断开 TCP");
                mc.level.disconnect(); mc.disconnect(new TitleScreen()); release(mc);
            }
            ConquestMultiplayerAutoShot.ack(step); return;
        }
        String name = GeneticMultiplayerScenario.GUEST;
        if (!mc.getUser().getName().equals(name)) {
            var field = Minecraft.class.getDeclaredField("user"); field.setAccessible(true);
            field.set(mc, new User(name, ConquestMultiplayerAutoShot.offline(name), "validation", Optional.empty(), Optional.empty(), User.Type.LEGACY));
            reconnectAt = ticks + 10;
        }
        if (mc.level == null || mc.player == null) {
            readyFrames = 0;
            if (ticks >= reconnectAt && !(mc.screen instanceof ConnectScreen)) {
                reconnectAt = ticks + 100;
                String address = "127.0.0.1:" + ConquestMultiplayerAutoShot.PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("隔离基因联机", address, ServerData.Type.OTHER), false, null);
            }
            return;
        }
        if (mc.screen != null || ++readyFrames < 20) return;
        configure(mc);
        if (guestStep != step) { guestStep = step; guestAt = ticks; release(mc); }
        int elapsed = ticks - guestAt;
        switch (action) {
            case "takeoff" -> {
                if (!mc.player.mayFly()) { guestAt = ticks; return; }
                mc.options.keyShift.setDown(false);
                if (elapsed < 4) mc.options.keyJump.setDown(elapsed < 2);
                else if (elapsed < 20) mc.options.keyJump.setDown(true);
                else hover(mc);
                if (elapsed < 30 || !mc.player.getAbilities().flying) return;
            }
            case "fly" -> {
                release(mc); mc.mouseHandler.grabMouse(); mc.player.setYRot(-90); mc.player.setXRot(0);
                mc.options.keySprint.setDown(true); mc.options.keyUp.setDown(true);
                if (elapsed < 16) return;
            }
            case "hover" -> { hover(mc); if (elapsed < 15) return; }
            case "nether", "returned" -> {
                release(mc);
                var wanted = action.equals("nether") ? Level.NETHER : Level.OVERWORLD;
                var frame = GeneticClient.frame(mc.player, GeneticComponent.Kind.INERTIA);
                if (mc.level.dimension() != wanted || frame == null || !frame.packet().dimension().equals(wanted.location()) || elapsed < 20) return;
            }
            default -> { release(mc); if (elapsed < 20) return; }
        }
        if (acked != step) {
            if (action.equals("fly") || action.equals("nether") || action.equals("returned")) {
                var frame = GeneticClient.frame(mc.player, GeneticComponent.Kind.INERTIA);
                GeneticMultiplayerScenario.check("client_state_" + step, frame != null && frame.packet().active(),
                        "客机收到自身当前维度的基因活动状态");
                shot(mc, "guest_" + action + "_" + step);
            }
            ConquestMultiplayerAutoShot.ack(step); acked = step;
        }
    }

    private static void observe(Minecraft mc) {
        Player remote = remote(mc);
        if (observed || remote == null || renderedFlight < 3) return;
        var frame = GeneticClient.frame(remote, GeneticComponent.Kind.INERTIA);
        if (frame == null || !frame.packet().flying() || frame.received() - frame.lastFlight() > 5) return;
        if ((phase == 6 || phase == 18) && Math.abs(remote.getX() - mc.player.getX()) > 1.5) return;
        if (remote.distanceToSqr(mc.player) < 25 || remote.distanceToSqr(mc.player) > 900) return;
        GeneticMultiplayerScenario.check("remote_rendered_flight_" + phase, frame.packet().debt() > 0,
                "真实远端玩家带代谢与飞行状态进入 PlayerRenderer，连续绘制 " + renderedFlight + " 次");
        shot(mc, "host_remote_flight_" + phase); observed = true;
    }

    private static void configure(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        if (ticks % 40 == 0) {
            mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
            mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            AutoShotSupport.configureGuiScale(mc); mc.options.broadcastOptions();
        }
    }

    private static Player remote(Minecraft mc) { return mc.level.players().stream().filter(player -> player != mc.player).findFirst().orElse(null); }
    private static void hover(Minecraft mc) { release(mc); mc.options.keyJump.setDown(true); mc.options.keyShift.setDown(true); }
    private static void release(Minecraft mc) { ConquestPlayerPilot.release(mc); mc.options.keyUse.setDown(false); }
    private static void resetObservation() { observed = false; renderedFlight = 0; }
    private static void shot(Minecraft mc, String name) { AutoShotSupport.grab(mc, PREFIX, name); }
    private static void command(int step, String action, boolean connect) throws Exception {
        ConquestMultiplayerAutoShot.command(step, GeneticMultiplayerScenario.GUEST, action, connect, null);
    }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int to) {
        following = to; pending = AutoShotSupport.runOnServer(mc, action);
    }
    private static void go(int value, int delay) { phase = value; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String message) {
        done = true; release(mc);
        if (!GUEST) try { command(-1, "abort", false); } catch (Exception ignored) {}
        shot(mc, "genetic_multiplayer_failure"); AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
