package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.client.renderer.MechanicalArmLayer;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.entity.GuidedMissileEntity;
import com.arsenalgraft.network.ModificationActionPacket;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 真实双客户端交叉观察远程武装，并驱动火控、队友遮挡、断线及重新输入。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RangedWeaponMultiplayerAutoShot {
    static final String PREFIX = "rangedWeaponMultiplayerShot", WORLD = "ranged-multiplayer";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.rangedWeaponMultiplayerShot");
    private static final boolean GUEST = "guest".equals(System.getProperty("arsenalgraft.conquestMultiplayerRole", "host"));
    private static int ticks, phase, next, began, following, reconnectAt, guestCommand = -1, acked = -1;
    private static int beamAt = -1, missileAt = -1, actionFrameAt = -1;
    private static boolean requested, done, sawBeam, sawMissile, fireCaptured;
    private static CompletableFuture<String> pending;

    private RangedWeaponMultiplayerAutoShot() {}

    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (ENABLED && !event.getLevel().isClientSide && event.getEntity() instanceof GuidedMissileEntity missile
                && missile.getOwner() != null)
            RangedWeaponMultiplayerScenario.SHOTS.merge(missile.getOwner().getUUID(), 1, Integer::sum);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 18000 || !GUEST && ticks - began > 3000) throw new IllegalStateException("联机兵器超时，阶段 " + phase);
            if (GUEST) { guest(mc); return; }
            if (mc.level == null || mc.player == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) { requested = true; AutoShotSupport.createFreshWorld(mc, WORLD); }
                return;
            }
            if (mc.getOverlay() != null || mc.screen != null) return;
            configure(mc);
            if (phase == 4) aim(mc, primary(mc));
            if (phase == 7 || phase == 16) { aim(mc, remote(mc)); observe(mc, "host"); }
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 3; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 3);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> server(mc, RangedWeaponMultiplayerScenario::setup, 1);
                case 1 -> { command(1, "join", true); go(2, 10); }
                case 2 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(1)) return;
                    server(mc, RangedWeaponMultiplayerScenario::prepareGuest, 3);
                }
                case 3 -> { command(3, "observe", true); fire(mc, true); go(4, 5); }
                case 4 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(3)) return;
                    fire(mc, false); server(mc, RangedWeaponMultiplayerScenario::hostVolley, 5);
                }
                case 5 -> { resetObservation(); command(6, "fire", true); go(7, 5); }
                case 7 -> {
                    if (!sawBeam || !sawMissile) return;
                    command(7, "idle", true); server(mc, RangedWeaponMultiplayerScenario::guestVolley, 8);
                }
                case 8 -> { command(9, "friendly", true); go(10, 60); }
                case 10 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(9)) return;
                    AutoShotSupport.grab(mc, PREFIX, "multiplayer_friend_blocking");
                    server(mc, RangedWeaponMultiplayerScenario::friendlyBlocked, 11);
                }
                case 11 -> { command(11, "drop", false); go(12, 120); }
                case 12 -> server(mc, RangedWeaponMultiplayerScenario::disconnected, 13);
                case 13 -> { command(13, "join", true); go(14, 10); }
                case 14 -> server(mc, RangedWeaponMultiplayerScenario::rejoined, 15);
                case 15 -> { resetObservation(); command(15, "fire", true); go(16, 5); }
                case 16 -> {
                    if (!sawBeam || !sawMissile) return;
                    command(16, "idle", true); server(mc, RangedWeaponMultiplayerScenario::resumed, 17);
                }
                case 17 -> {
                    command(17, "cross", true); server(mc, RangedWeaponMultiplayerScenario::crossDimension, 18);
                }
                case 18 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(17)) return;
                    server(mc, RangedWeaponMultiplayerScenario::crossed, 19);
                }
                case 19 -> { command(19, "returned", true); go(20, 10); }
                case 20 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(19)) return;
                    command(20, "finish", true);
                    AutoShotSupport.complete(mc, PREFIX, "独立双客户端、双方真实攻击输入、两端武装／光束／导弹画面，"
                            + "服务端扣弹、火控 AOE 分配、真实队友遮挡、按住攻击时断线、实例与弹药重连、重新输入、跨维度导弹失效与回返。材料和靶场为显式夹具。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知联机兵器阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void guest(Minecraft mc) throws Exception {
        var control = ConquestMultiplayerAutoShot.SHARED.resolve("control.json");
        if (!Files.exists(control) || mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
        var order = JsonParser.parseString(Files.readString(control, StandardCharsets.UTF_8)).getAsJsonObject();
        int step = order.get("step").getAsInt();
        String action = order.get("action").getAsString();
        if (action.equals("abort")) throw new IllegalStateException("主机兵器验收失败");
        if (action.equals("finish")) {
            fire(mc, false);
            AutoShotSupport.complete(mc, PREFIX, "真实第二客户端已观察主机束流和三联导弹，操作自身火控、队友遮挡及断线重连。仅连接回环接口。");
            done = true; mc.stop(); return;
        }
        if (!order.get("connect").getAsBoolean()) {
            if (mc.level != null) {
                RangedWeaponMultiplayerScenario.check("drop_while_held", mc.options.keyAttack.isDown(), "真实第二客户端保持攻击输入时主动断开连接");
                mc.level.disconnect(); mc.disconnect(new TitleScreen());
            }
            ConquestMultiplayerAutoShot.ack(step); return;
        }
        String name = RangedWeaponMultiplayerScenario.GUEST;
        if (!mc.getUser().getName().equals(name)) {
            var field = Minecraft.class.getDeclaredField("user"); field.setAccessible(true);
            field.set(mc, new User(name, ConquestMultiplayerAutoShot.offline(name), "validation", Optional.empty(), Optional.empty(), User.Type.LEGACY));
            reconnectAt = ticks + 10;
        }
        if (mc.level == null || mc.player == null) {
            if (ticks >= reconnectAt && !(mc.screen instanceof ConnectScreen)) {
                reconnectAt = ticks + 100;
                String address = "127.0.0.1:" + ConquestMultiplayerAutoShot.PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("隔离机械联机", address, ServerData.Type.OTHER), false, null);
            }
            return;
        }
        if (mc.screen != null) return;
        configure(mc);
        if (guestCommand != step) {
            guestCommand = step; resetObservation(); fireCaptured = false; actionFrameAt = -1;
            if (action.equals("friendly")) {
                var chip = ModificationRegistry.getPlayerModifications(mc.player).stream()
                        .filter(mod -> mod.getTemplateId().equals(RangedWeaponScenario.id("combat_intelligence"))).findFirst().orElseThrow();
                PacketDistributor.sendToServer(ModificationActionPacket.toggle(chip.getSlotId().toString()));
            }
        }
        if (action.equals("fire") || action.equals("friendly")) {
            fire(mc, true);
            var frame = RangedWeaponClient.frame(mc.player, RangedWeaponComponent.Kind.LASER);
            if (frame == null || frame.packet().state() != RangedWeaponComponent.State.FIRING) return;
            if (actionFrameAt < 0) actionFrameAt = ticks;
            if (ticks - actionFrameAt < 3) return;
            if (!fireCaptured) { AutoShotSupport.grab(mc, PREFIX, "guest_" + action + "_" + step); fireCaptured = true; }
        } else {
            fire(mc, false); aim(mc, remote(mc));
            if (action.equals("observe")) { observe(mc, "guest"); if (!sawBeam || !sawMissile) return; }
            if (action.equals("cross") || action.equals("returned")) {
                var dimension = action.equals("cross") ? Level.NETHER : Level.OVERWORLD;
                var frame = RangedWeaponClient.frame(mc.player, RangedWeaponComponent.Kind.LASER);
                if (mc.level.dimension() != dimension || mc.screen != null || frame == null
                        || frame.packet().state() != RangedWeaponComponent.State.IDLE) return;
                if (actionFrameAt < 0) actionFrameAt = ticks;
                if (ticks - actionFrameAt < 3) return;
                if (!fireCaptured) {
                    RangedWeaponMultiplayerScenario.check("client_" + action, true,
                            "客户端在正确维度收到当前武装的停火状态，未沿用另一维度的束流");
                    AutoShotSupport.grab(mc, PREFIX, "guest_dimension_" + action); fireCaptured = true;
                }
            }
        }
        if (acked != step) { ConquestMultiplayerAutoShot.ack(step); acked = step; }
    }

    private static void observe(Minecraft mc, String who) {
        Player remote = remote(mc);
        if (remote == null) return;
        var frame = RangedWeaponClient.frame(remote, RangedWeaponComponent.Kind.LASER);
        if (!sawBeam && frame != null && frame.packet().state() == RangedWeaponComponent.State.FIRING) {
            if (beamAt < 0) beamAt = ticks;
            if (ticks - beamAt >= 3) {
                RangedWeaponMultiplayerScenario.check(who + "_remote_beam_" + phase,
                        frame.packet().origin().distanceTo(frame.packet().end()) > 5 && !MechanicalArmLayer.cachedWeaponList(remote).isEmpty(),
                        "实际远端玩家的持械列表和服务端束流端点到达后等待连续画面");
                AutoShotSupport.grab(mc, PREFIX, who + "_remote_beam_" + phase); sawBeam = true;
            }
        }
        long missiles = mc.level.getEntitiesOfClass(GuidedMissileEntity.class, remote.getBoundingBox().inflate(60)).stream()
                .filter(entity -> entity.getOwner() == remote).count();
        if (!sawMissile && missiles >= 3) {
            if (missileAt < 0) missileAt = ticks;
            if (ticks - missileAt >= 3) {
                RangedWeaponMultiplayerScenario.check(who + "_remote_missiles_" + phase, true, "观察客户端连续收到三枚具有正确玩家归属的真实导弹实体");
                AutoShotSupport.grab(mc, PREFIX, who + "_remote_missiles_" + phase); sawMissile = true;
            }
        }
    }

    private static void resetObservation() { sawBeam = false; sawMissile = false; beamAt = -1; missileAt = -1; }

    private static void configure(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        if (ticks % 40 != 0) return;
        mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
        mc.player.getInventory().selected = 3;
    }

    private static Player remote(Minecraft mc) { return mc.level.players().stream().filter(player -> player != mc.player).findFirst().orElse(null); }
    private static Entity primary(Minecraft mc) {
        for (Entity entity : mc.level.entitiesForRendering())
            if (entity.getCustomName() != null && entity.getCustomName().getString().equals(RangedWeaponMultiplayerScenario.PRIMARY)) return entity;
        return null;
    }
    private static void aim(Minecraft mc, Entity target) { if (target != null) ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter()); }
    private static void fire(Minecraft mc, boolean held) {
        if (mc.player == null) return;
        if (held) { mc.mouseHandler.grabMouse(); aim(mc, primary(mc)); }
        mc.options.keyAttack.setDown(held);
    }
    private static void command(int step, String action, boolean connect) throws Exception {
        ConquestMultiplayerAutoShot.command(step, RangedWeaponMultiplayerScenario.GUEST, action, connect, null);
    }
    private static void server(Minecraft mc, Function<net.minecraft.server.level.ServerPlayer, String> action, int to) {
        following = to; pending = AutoShotSupport.runOnServer(mc, action);
    }
    private static void go(int value, int delay) { phase = value; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String message) {
        done = true; fire(mc, false);
        if (!GUEST) try { command(-1, "abort", false); } catch (Exception ignored) {}
        AutoShotSupport.grab(mc, PREFIX, "multiplayer_armament_failure"); AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
