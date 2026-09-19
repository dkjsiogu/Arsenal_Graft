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
    /** 只连接、不操作也不 ack 的并发客机；用于四人并发时把在线人数拉满而不抢控制文件。 */
    private static final boolean IS_IDLE = "idle".equals(System.getProperty("arsenalgraft.conquestMultiplayerRole", "host"));
    private static final Set<Integer> ACK_PHASES = Set.of(2, 4, 8, 10, 14, 18, 22, 26, 28, 31, 33, 35, 37, 39, 41, 43, 46, 48, 52, 54, 60);
    private static int ticks, phase, began, next, following, guestStep = -1, acked = -1, reconnectAt, readyFrames, onlineSince = -1;
    private static boolean configured, requested, reopening, done, idleShot, preflightDone;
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
            if ((IS_GUEST || IS_IDLE) && !preflightDone) { preflightDone = true; preflightClientRole(); }
            if (ticks > 30000 || !IS_GUEST && !IS_IDLE && ticks - began > 10800)
                throw new IllegalStateException("世界权限联机超时，阶段 " + phase);
            if (IS_GUEST || IS_IDLE) { guest(mc); return; }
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
                case 61 -> {
                    following = 63;
                    pending = AutoShotSupport.runOnServer(mc, player -> step(player, 61));
                }
                case 63 -> {
                    following = 65;
                    pending = AutoShotSupport.runOnServer(mc, player -> step(player, 63));
                }
                case 65 -> {
                    following = 67;
                    pending = AutoShotSupport.runOnServer(mc, player -> step(player, 65));
                }
                case 67 -> issue(67, "finish", false);
                case 68 -> {
                    if (!ConquestMultiplayerAutoShot.acknowledged(67)) return;
                    RealmMultiplayerClient.shot(mc, "host_permissions_complete");
                    AutoShotSupport.complete(mc, PREFIX, "真实双客户端：私人访问索引、正式访客／建设授权、实际拆建与箱子、个人掉落、"
                            + "降权关闭已有容器及拒绝旧包、撤权回程、移动与承伤中断、堵塞回程保留建筑、家园虚空救援、"
                            + "独立双门、离线撤权与真实服务器重开重登；5.1 合作产权与有限争夺：同队不能开启争夺、"
                            + "争夺中敌对击杀只转移一份、失利保留库存与产权人资格。工具、站位、堵塞和承伤为明确夹具。"
                            + " ｜ " + PerformanceTiming.sample("门会话与权限全程（真实双客户端）"));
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

    /**
     * 客机侧前置断言：角色与共享目录必须显式给出。
     *
     * <p>`conquestMultiplayerRole` 缺失会静默退回 host（客机变成第二个主机），
     * 并发模式下身份缺失会静默退回默认名（三台客机同名互踢）——两者都必须在开局就报错。</p>
     */
    private static void preflightClientRole() {
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.conquestMultiplayerRole");
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.conquestMultiplayerDir");
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.conquestMultiplayerPort");
        ValidationPreflight.requireAbsolutePath(PREFIX, "arsenalgraft.conquestMultiplayerDir",
                System.getProperty("arsenalgraft.conquestMultiplayerDir"));
        String declared = System.getProperty("arsenalgraft.concurrencyGuestNames");
        if (declared == null || declared.isBlank()) return;
        // 主机声明了并发客机名单 → 本机必须是名单里的显式身份，且名单本身不能有重复。
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.conquestMultiplayerGuest");
        var names = java.util.Arrays.stream(declared.split(",")).map(String::trim).filter(name -> !name.isBlank()).toList();
        ValidationPreflight.requireDistinct(PREFIX, "并发客机身份", names);
        ValidationPreflight.requireTrue(PREFIX, "preflight_guest_in_list", names.contains(GUEST),
                "本机身份 " + GUEST + " 必须出现在主机声明的并发客机名单里：" + names);
    }

    private static void guest(Minecraft mc) throws Exception {
        // 客机可能比主机先就绪：Immersive Portals 首次启动的四页说明要先点掉，
        // 否则客机会一直停在说明页、等不到 control.json（four6 四端同时卡住的根因之一）。
        if (RealmPortalVisualProbe.dismissIntro(mc)) return;
        var control = ConquestMultiplayerAutoShot.SHARED.resolve("control.json");
        if (!Files.exists(control)) return;
        var order = JsonParser.parseString(Files.readString(control, StandardCharsets.UTF_8)).getAsJsonObject();
        int step = order.get("step").getAsInt(); String action = order.get("action").getAsString();
        if (step == -1) { fail(mc, "主机中止权限验证"); return; }
        if (action.equals("finish")) {
            if (IS_IDLE) AutoShotSupport.check(PREFIX, "idle_stayed_online",
                    onlineSince >= 0 && ticks - onlineSince >= 200,
                    "并发客机 " + GUEST + " 从连上主机起全程在线 "
                            + (onlineSince < 0 ? 0 : ticks - onlineSince) + " tick，未被同名登录顶下线");
            AutoShotSupport.complete(mc, PREFIX, "实际 TCP 客机验证私人门、访客保护、本人掉落、建设权、已开箱降权、"
                    + (IS_IDLE ? "并发在线客机 " + GUEST + "：全程保持连接，只连接不操作。" : "撤返中断、堵塞与虚空回程、离线撤权和重开重登。"));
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
        // 并发客机：连接完成后就保持在线，不执行动作、也不写 ack（否则会抢走主机的等待）。
        if (IS_IDLE) {
            if (onlineSince < 0) {
                onlineSince = ticks;
                AutoShotSupport.check(PREFIX, "idle_tcp_connection",
                        mc.getConnection() != null && !mc.getConnection().getConnection().isMemoryConnection(),
                        "并发客机 " + GUEST + " 通过本机真实 TCP 连上主机（非内存连接）");
                // 身份自证：真的是配置里那个身份，而不是静默退回的默认名。
                AutoShotSupport.check(PREFIX, "idle_identity", mc.getUser().getName().equals(GUEST),
                        "并发客机以配置身份登录：期望 " + GUEST + "，实际 " + mc.getUser().getName());
            }
            if (!idleShot && ticks - onlineSince >= 200) {
                // 等区块与地形真正加载完再截图：刚进世界时画面还停在 “Loading terrain...”。
                idleShot = true; AutoShotSupport.grab(mc, PREFIX, "idle_connected");
            }
            return;
        }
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
