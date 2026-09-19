package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.realm.RealmPortalBridge;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static com.arsenalgraft.client.RealmMultiplayerScenario.*;

/** 主机操作正式权限界面，第二客户端执行真实交互、穿门、撤返和重连。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmMultiplayerAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmMultiplayerShot");
    private static final boolean IS_GUEST = "guest".equals(System.getProperty("arsenalgraft.conquestMultiplayerRole", "host"));
    private static final Set<Integer> ACK_PHASES = Set.of(2, 4, 8, 10, 14, 18, 22, 26, 28, 31, 33, 35, 37, 39, 41, 43, 46, 48, 52, 54, 60);
    private static int ticks, phase, began, next, following, guestStep = -1, acked = -1, reconnectAt, readyFrames;
    private static boolean configured, requested, reopening, done;
    private static CompletableFuture<String> pending;
    private RealmMultiplayerAutoShot() {}

    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (ENABLED && RealmPortalBridge.available()) RealmPortalVisualProbe.rendered(event);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        var mc = Minecraft.getInstance(); ticks++;
        try {
            configure(mc);
            if (ticks > 30000 || !IS_GUEST && ticks - began > 3600)
                throw new IllegalStateException("世界权限联机超时，阶段 " + phase);
            if (IS_GUEST) { guest(mc); return; }
            var failureFile = ConquestMultiplayerAutoShot.SHARED.resolve("guest-failure.txt");
            if (Files.exists(failureFile)) throw new IllegalStateException(Files.readString(failureFile, StandardCharsets.UTF_8));
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc) || RealmPortalVisualProbe.dismissIntro(mc)) return;
                if ((!requested || reopening) && mc.getSingleplayerServer() == null && mc.screen instanceof TitleScreen && ticks >= next) {
                    requested = true; reopening = false;
                    mc.createWorldOpenFlows().openWorld("realm-fabrication", () -> fail(mc, "原样家园存档未能打开"));
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("主机意外死亡");
            ConquestPlayerPilot.release(mc); RealmMultiplayerClient.tick();
            if (pending != null) {
                if (!pending.isDone()) return;
                var result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 5);
            }
            if (ticks < next) return;
            switch (phase) {
                case 1 -> issue(1, "join", true);
                case 3 -> issue(3, "stranger", true);
                case 5, 11, 15, 19, 23, 55 -> {
                    String role = phase == 11 || phase == 23 ? "builder" : phase == 19 || phase == 55 ? "revoke" : "guest";
                    String name = phase == 55 ? ConquestMultiplayerAutoShot.offline(GUEST).toString() : GUEST;
                    if (RealmMultiplayerClient.access(mc, homeId, name, role)) go(phase + 1, 10);
                }
                case 7 -> { RealmMultiplayerClient.shot(mc, "host_visitor_permission"); issue(7, "visit", true); }
                case 9 -> issue(9, "guest_actions", true);
                case 13 -> { RealmMultiplayerClient.shot(mc, "host_builder_permission"); issue(13, "build", true); }
                case 17 -> { RealmMultiplayerClient.shot(mc, "host_downgrade"); issue(17, "stale_container", true); }
                case 21 -> issue(21, "revoked_list", true);
                case 25, 36, 40, 51 -> issue(phase, "visit", true);
                case 27 -> issue(27, "recall_move", true);
                case 30 -> issue(30, "recall_wait", true);
                case 32 -> issue(32, "recall_interrupted", true);
                case 34, 38 -> issue(phase, "recall_success", true);
                case 42 -> issue(42, "void_return", true);
                case 45 -> {
                    RealmMultiplayerClient.menu(mc);
                    if (RealmMultiplayerClient.click(mc, "home")) issue(45, "open_wait", true);
                }
                case 47 -> issue(47, "close_gate", true);
                case 49 -> {
                    if (RealmMultiplayerClient.visit(mc, context(), true, "host_remaining")) go(50, 10);
                }
                case 53 -> issue(53, "disconnect", false);
                case 57 -> {
                    RealmMultiplayerClient.shot(mc, "host_offline_revoke"); reopening = true; go(58, 40);
                    mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case 59 -> issue(59, "rejoin_revoked", true);
                case 61 -> issue(61, "finish", false);
                case 62 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(61)) return;
                    RealmMultiplayerClient.shot(mc, "host_permissions_complete");
                    AutoShotSupport.complete(mc, PREFIX, "真实双客户端：私人访问索引、正式访客／建设授权、实际拆建与箱子、个人掉落、"
                            + "降权关闭已有容器及拒绝旧包、撤权回程、移动与承伤中断、堵塞回程保留建筑、家园虚空救援、"
                            + "独立双门、离线撤权与真实服务器重开重登。工具、站位、堵塞和承伤为明确夹具，不替代合作产权及有限经济。");
                    done = true; mc.stop();
                }
                default -> {
                    if (ACK_PHASES.contains(phase) && !ConquestMultiplayerAutoShot.acknowledged(phase - 1)) return;
                    int current = phase; following = phase + 1;
                    pending = AutoShotSupport.runOnServer(mc, player -> step(player, current));
                }
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void guest(Minecraft mc) throws Exception {
        var control = ConquestMultiplayerAutoShot.SHARED.resolve("control.json");
        if (!Files.exists(control)) return;
        var order = JsonParser.parseString(Files.readString(control, StandardCharsets.UTF_8)).getAsJsonObject();
        int step = order.get("step").getAsInt(); String action = order.get("action").getAsString();
        if (step == -1) { fail(mc, "主机中止权限验证"); return; }
        if (action.equals("finish")) {
            AutoShotSupport.complete(mc, PREFIX, "实际 TCP 客机验证私人门、访客保护、本人掉落、建设权、已开箱降权、"
                    + "撤返中断、堵塞与虚空回程、离线撤权和重开重登。");
            ConquestMultiplayerAutoShot.ack(step); done = true; mc.stop(); return;
        }
        if (!order.get("connect").getAsBoolean()) {
            if (mc.level != null) { mc.level.disconnect(); mc.disconnect(new TitleScreen()); }
            if (acked != step) { ConquestMultiplayerAutoShot.ack(step); acked = step; }
            return;
        }
        if (!mc.getUser().getName().equals(GUEST)) {
            var field = Minecraft.class.getDeclaredField("user"); field.setAccessible(true);
            field.set(mc, new User(GUEST, ConquestMultiplayerAutoShot.offline(GUEST), "validation", Optional.empty(), Optional.empty(), User.Type.LEGACY));
            reconnectAt = ticks + 10;
        }
        if (mc.level == null || mc.player == null) {
            readyFrames = 0;
            if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc) || RealmPortalVisualProbe.dismissIntro(mc)) return;
            if (ticks >= reconnectAt && !(mc.screen instanceof ConnectScreen)) {
                reconnectAt = ticks + 100; String address = "127.0.0.1:" + ConquestMultiplayerAutoShot.PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("隔离世界权限", address, ServerData.Type.OTHER), false, null);
            }
            return;
        }
        if (mc.getOverlay() != null || ++readyFrames < 20 || RealmPortalVisualProbe.dismissIntro(mc)) return;
        if (!mc.player.isAlive()) throw new IllegalStateException("客机意外死亡");
        if (acked == step) { ConquestPlayerPilot.release(mc); mc.options.keyUse.setDown(false); return; }
        if (guestStep != step) {
            guestStep = step; RealmMultiplayerClient.reset();
            ArsenalGraft.LOGGER.info("[realmMultiplayerShot] guest step={} action={}", step, action);
        }
        if (RealmMultiplayerClient.act(mc, action, order.getAsJsonArray("packets").get(0).getAsJsonObject(), "guest_" + step)) {
            RealmMultiplayerClient.shot(mc, "guest_" + action + "_" + step);
            ConquestMultiplayerAutoShot.ack(step); acked = step;
        }
    }

    private static void configure(Minecraft mc) {
        if (configured) return;
        configured = true; mc.options.pauseOnLostFocus = false;
        mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
        AutoShotSupport.configureGuiScale(mc);
    }

    private static void issue(int step, String action, boolean connect) throws Exception {
        JsonArray data = new JsonArray(); data.add(context());
        ConquestMultiplayerAutoShot.command(step, GUEST, action, connect, data); go(step + 1, 5);
    }
    private static void go(int value, int delay) {
        phase = value; began = ticks; next = ticks + delay; RealmMultiplayerClient.reset();
        ArsenalGraft.LOGGER.info("[realmMultiplayerShot] phase={}", value);
    }
    private static void fail(Minecraft mc, String reason) {
        if (done) return;
        done = true; ConquestPlayerPilot.release(mc);
        try {
            if (IS_GUEST) {
                Files.createDirectories(ConquestMultiplayerAutoShot.SHARED);
                Files.writeString(ConquestMultiplayerAutoShot.SHARED.resolve("guest-failure.txt"), reason, StandardCharsets.UTF_8);
            } else ConquestMultiplayerAutoShot.command(-1, GUEST, "abort", false, null);
        } catch (Exception ignored) {}
        AutoShotSupport.grab(mc, PREFIX, "realm_multiplayer_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
