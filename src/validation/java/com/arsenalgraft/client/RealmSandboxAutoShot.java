package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.realm.RealmMarker;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * 界门沙盘独立验收：门内首帧即满窗（含空世界的空列）、两个机位视差成立、
 * 查看期间目标世界零新增区块、门内挖放 ≤2 秒同步。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmSandboxAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmSandboxShot");
    private static final String WORLD = "realm-sandbox";
    private static final String PREFIX = RealmSandboxScenario.PREFIX;
    /** 视差下限：门洞区域至少这么大比例的像素因换机位而改变。 */
    private static final double PARALLAX_MIN = 0.05;
    /** 光点判据：沙盘上反算回世界坐标后，水平与高度误差都不超过 2 格。 */
    private static final double MARKER_TOLERANCE = 2.0;

    private static boolean requested, done;
    private static int ticks, phase, began, next, following, churnStart;
    private static CompletableFuture<String> pending, churnFuture;
    private static NativeImage viewA, viewB, viewA2;
    private static final Map<ResourceLocation, int[]> firstFrames = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Integer> readyTicks = new LinkedHashMap<>();
    private static int minSize = Integer.MAX_VALUE, minSurveyed = Integer.MAX_VALUE, frames;
    private static Object lastSnapshot;

    private RealmSandboxAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000 || ticks - began > 3600) throw new IllegalStateException("沙盘验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.configureGuiScale(mc); AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("沙盘验收意外死亡");
            observe();
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions();
                    server(mc, RealmSandboxScenario::setup, 1);
                }
                case 1 -> server(mc, RealmSandboxScenario::openTerrain, 2);
                case 2 -> {
                    ResourceKey<Level> target = RealmSandboxScenario.to;
                    if (!RealmSandboxProbe.ready(target) && ticks - began < 120) return;
                    if (RealmSandboxProbe.coverage(target) < 0.999 && ticks - began < 200) return;
                    require("sandbox_first_frame_full", firstFrames.containsKey(target.location())
                                    && fullWindow(firstFrames.get(target.location())),
                            "地形界域的第一份沙盘快照就是满窗：" + describe(target.location()));
                    require("sandbox_view_drawn", RealmSandboxProbe.cells(target) > 0, RealmSandboxProbe.detail(target));
                    reliefTilt();
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    shot(mc, "realm_sandbox_open");
                    go(3);
                }
                case 3 -> server(mc, RealmSandboxScenario::armChunks, 4);
                case 4 -> server(mc, player -> RealmSandboxScenario.stand(player, 0), 5);
                case 5 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    viewA = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_sandbox_view_a");
                    go(50);
                }
                case 50 -> {
                    // 噪声基准要同姿态连拍：隔了十几秒再回来，界域那边的地形本身可能已经变了。
                    if (ticks - began < 2) return;
                    viewA2 = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_sandbox_view_a2");
                    go(6);
                }
                case 6 -> server(mc, player -> RealmSandboxScenario.stand(player, 1), 7);
                case 7 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    viewB = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_sandbox_view_b");
                    go(8);
                }
                case 8 -> server(mc, player -> RealmSandboxScenario.stand(player, 0), 9);
                case 9 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    shot(mc, "realm_sandbox_view_a3");
                    go(10);
                }
                case 10 -> {
                    double parallax = RealmSandboxProbe.difference(viewA, viewB);
                    double noise = RealmSandboxProbe.difference(viewA, viewA2);
                    RealmSandboxProbe.release(viewA); RealmSandboxProbe.release(viewB); RealmSandboxProbe.release(viewA2);
                    require("sandbox_parallax", parallax >= PARALLAX_MIN && parallax >= noise * 3 + 0.01,
                            "同一扇门、两个机位看到的门内画面确实不同：门洞区域像素差 " + pct(parallax)
                                    + "（同一姿态连拍两帧的噪声 " + pct(noise) + "）");
                    server(mc, player -> {
                        String gap = RealmSandboxScenario.viewpointsReady(player);
                        return gap == null ? RealmSandboxScenario.checkChunks(player) : gap;
                    }, 11);
                }
                case 11 -> {
                    if (churnStart == 0) {
                        churnStart = ticks;
                        churnFuture = AutoShotSupport.runOnServer(mc, RealmSandboxScenario::churn);
                        return;
                    }
                    if (churnFuture != null) {
                        if (!churnFuture.isDone()) return;
                        String failure = churnFuture.join(); churnFuture = null;
                        if (failure != null) throw new IllegalStateException(failure);
                        return;
                    }
                    if (RealmSandboxScenario.churnCellOnClient() != RealmSandboxScenario.churnBeforeValue()) {
                        require("sandbox_fresh_2s", ticks - churnStart <= 40,
                                "门内挖掉一块地表后，客户端沙盘在 " + (ticks - churnStart) + " 刻内更新（上限 40 刻）");
                        go(12);
                        return;
                    }
                    if (ticks - churnStart > 40) throw new IllegalStateException("沙盘新鲜度超时：挖掉方块后 40 刻内客户端沙盘没有变化");
                }
                case 12 -> { shot(mc, "realm_sandbox_after_churn"); go(24); }
                case 24 -> server(mc, RealmSandboxScenario::standFront, 25);
                case 25 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    shot(mc, "realm_sandbox_front");
                    go(20);
                }
                case 13 -> server(mc, RealmSandboxScenario::openHome, 14);
                case 20 -> server(mc, RealmSandboxScenario::placeMarkers, 21);
                case 21 -> server(mc, RealmSandboxScenario::standFar, 22);
                case 22 -> {
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    ResourceLocation realm = RealmSandboxScenario.to.location();
                    boolean arrived = RealmSandboxProbe.markers(realm, RealmMarker.Kind.PLAYER) >= 1
                            && RealmSandboxProbe.markers(realm, RealmMarker.Kind.STRUCTURE) >= 1;
                    if (!arrived && ticks - began < 200) return;
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    shot(mc, "realm_sandbox_far");
                    RealmSandboxProbe.forget();
                    go(23);
                }
                case 23 -> {
                    if (ticks - began < 6) return;
                    ResourceLocation realm = RealmSandboxScenario.to.location();
                    require("sandbox_markers_drawn", RealmSandboxProbe.drawnMarkers() >= 3,
                            "三类光点真的画在门框沙盘上（清空几何后重画 " + RealmSandboxProbe.drawnMarkers() + " 枚）："
                                    + RealmSandboxProbe.markerDetail(realm));
                    markerCheck("sandbox_marker_self", "自己", realm, RealmMarker.Kind.SELF,
                            RealmSandboxScenario.selfX, RealmSandboxScenario.selfY, RealmSandboxScenario.selfZ);
                    markerCheck("sandbox_marker_player", "其他玩家", realm, RealmMarker.Kind.PLAYER,
                            RealmSandboxScenario.otherX, RealmSandboxScenario.otherY, RealmSandboxScenario.otherZ);
                    markerCheck("sandbox_marker_structure", "重要结构", realm, RealmMarker.Kind.STRUCTURE,
                            RealmSandboxScenario.structureX, RealmSandboxScenario.structureY, RealmSandboxScenario.structureZ);
                    shot(mc, "realm_sandbox_markers");
                    go(13);
                }
                case 14 -> {
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    ResourceKey<Level> home = RealmSandboxScenario.to;
                    if (!RealmSandboxProbe.ready(home) && ticks - began < 120) return;
                    int empty = RealmSandboxProbe.empty(home.location());
                    require("sandbox_empty_counts_as_surveyed",
                            fullWindow(firstFrames.get(home.location())) && empty > 0,
                            "空世界家园的第一份快照同样是满窗：" + describe(home.location()) + "，其中 " + empty
                                    + " 格是「已勘测但为空」——以前这些格子被当成没采到，窗口只能缩到 10×10");
                    require("sandbox_empty_window_drawn", RealmSandboxProbe.cells(home) > 0, RealmSandboxProbe.detail(home));
                    shot(mc, "realm_sandbox_home");
                    go(15);
                }
                case 15 -> {
                    require("sandbox_no_partial_frame", minSize == RealmSandboxScenario.WINDOW
                                    && minSurveyed == RealmSandboxScenario.WINDOW * RealmSandboxScenario.WINDOW,
                            "整轮没有任何一帧是残缺窗（最小 " + minSize + "×" + minSize + "、" + minSurveyed + " 格；共 "
                                    + frames + " 帧）");
                    require("sandbox_two_realms", firstFrames.size() >= 2,
                            "两个界域（真实地形＋空世界家园）都收到了满窗快照：" + describeAll());
                    AutoShotSupport.complete(mc, PREFIX, "独立沙盘验收：门内首帧即满窗（空列也算已勘测）、"
                            + "同一扇门两个机位视差成立、查看期间目标世界零新增区块、门内挖放 ≤2 秒同步、"
                            + "自己／其他玩家／重要结构三类光点在沙盘上的坐标误差 ≤2 格。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知沙盘阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    /**
     * 沙盘的俯视角必须在「俯瞰」区间内：整幅地图只往后铺多少、只抬高多少，决定它是俯视的微缩地形
     * 还是一面立起来的贴图墙（旧实现 24 行只退 0.74 格却抬 2.8 格 ≈ 75°，正面看就是一块拼布）。
     */
    private static void reliefTilt() {
        double unitZ = com.arsenalgraft.client.render.RealmSandboxMesh.cellUnitZ(RealmSandboxScenario.WINDOW);
        double unitY = com.arsenalgraft.client.render.RealmSandboxMesh.cellUnitY(RealmSandboxScenario.WINDOW);
        double tilt = Math.toDegrees(Math.atan2(unitY, unitZ));
        boolean contained = unitZ * RealmSandboxScenario.WINDOW <= 1.60;
        require("sandbox_relief_tilt", tilt >= 20.0 && tilt <= 50.0 && contained,
                "整幅沙盘是俯视的微缩地形而不是立起来的板：俯角 " + String.format("%.1f", tilt)
                        + "°（允许 20–50°）、进深 " + String.format("%.2f", unitZ * RealmSandboxScenario.WINDOW)
                        + " 格（上限 1.60，保证不伸进门后的世界方块里）");
    }

    /** 逐刻记录客户端收到的沙盘快照：每个界域的第一帧、整轮最小窗口、帧数。 */
    private static void observe() {        ResourceKey<Level> target = RealmSandboxScenario.to;
        if (target == null) return;
        if (RealmSandboxScenario.gateReady) readyTicks.putIfAbsent(target.location(), ticks);
        var snapshot = SandboxClientCache.get(target.location());
        if (snapshot == null) return;
        int size = snapshot.size(), surveyed = (int) snapshot.grid().surveyed();
        if (!firstFrames.containsKey(target.location())) firstFrames.put(target.location(), new int[]{size, surveyed, ticks});
        if (size < minSize || size == minSize && surveyed < minSurveyed) { minSize = size; minSurveyed = surveyed; }
        if (snapshot != lastSnapshot) { lastSnapshot = snapshot; frames++; }
    }

    private static boolean fullWindow(int[] frame) {
        return frame != null && frame[0] == RealmSandboxScenario.WINDOW && frame[1] == frame[0] * frame[0];
    }

    private static String describe(ResourceLocation dimension) {
        int[] frame = firstFrames.get(dimension);
        if (frame == null) return dimension + " 还没有快照";
        int after = frame[2] - readyTicks.getOrDefault(dimension, frame[2]);
        return dimension + "：" + frame[0] + "×" + frame[0] + "、" + frame[1] + " 格已勘测（开门后 " + after + " 刻收到）";
    }

    private static String describeAll() {
        StringBuilder text = new StringBuilder();
        firstFrames.forEach((dimension, frame) -> {
            if (text.length() > 0) text.append("；");
            text.append(dimension).append(' ').append(frame[0]).append('×').append(frame[0]).append('/').append(frame[1]);
        });
        return text.toString();
    }

    private static String pct(double value) {
        return value < 0 ? "n/a" : String.format("%.1f%%", value * 100);
    }

    /** 三类光点共用的判据：沙盘上反算回世界坐标后，水平与高度误差都不超过 2 格。 */
    private static void markerCheck(String name, String label, ResourceLocation dimension,
                                    RealmMarker.Kind kind, double x, double y, double z) {
        double horizontal = RealmSandboxProbe.markerError(dimension, kind, x, z);
        double vertical = RealmSandboxProbe.markerHeightError(dimension, kind, y);
        int surface = RealmSandboxProbe.markerHeight(dimension, kind);
        require(name, horizontal >= 0 && horizontal <= MARKER_TOLERANCE && vertical >= 0 && vertical <= MARKER_TOLERANCE,
                label + "的光点在沙盘上的坐标误差：水平 " + num(horizontal) + " 格、高度 " + num(vertical)
                        + " 格（上限 " + (int) MARKER_TOLERANCE + " 格），真实坐标 " + vector(x, y, z)
                        + "、沙盘记录的地表高度 " + surface);
    }

    private static String num(double value) { return value < 0 ? "n/a" : String.format("%.2f", value); }

    private static String vector(double x, double y, double z) {
        return "(" + String.format("%.2f", x) + ", " + String.format("%.2f", y) + ", " + String.format("%.2f", z) + ")";
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    private static void shot(Minecraft mc, String name) { AutoShotSupport.grab(mc, PREFIX, name); }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int nextPhase) {
        following = nextPhase; pending = AutoShotSupport.runOnServer(mc, action);
    }

    private static void go(int value) {
        phase = value; began = ticks; next = ticks + 20;
        ArsenalGraft.LOGGER.info("[{}] phase={}", PREFIX, value);
    }

    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "realm_sandbox_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
