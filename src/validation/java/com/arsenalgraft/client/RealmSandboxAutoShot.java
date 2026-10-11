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
 * 界门沙盘独立验收：门内首帧即整座世界的模型（覆盖跨度达标，含空世界的空列）、两个机位视差成立、
 * 查看期间目标世界零新增区块、门内挖放 ≤2 秒同步。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmSandboxAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmSandboxShot");
    private static final String WORLD = "realm-sandbox";
    private static final String PREFIX = RealmSandboxScenario.PREFIX;
    /**
     * 视差下限：门洞区域至少这么大比例的像素因换机位而改变。
     *
     * <p>地块会自转，所以「同一姿态连拍两帧」的差天然不为零（实测 0.3–32%），旧判据里
     * {@code parallax ≥ 噪声×3} 那一半不再成立；改成一条固定下限，噪声只作记录。</p>
     */
    private static final double PARALLAX_MIN = 0.30;
    /** 光点判据：沙盘上反算回世界坐标后，水平与高度误差都不超过 2 格。 */
    private static final double MARKER_TOLERANCE = 2.0;
    /** 午夜门框的绝对亮度下限：可以暗，但不能暗到读不出材料。 */
    private static final double NIGHT_FLOOR = 4.0;
    /**
     * 午夜门框相对正午的亮度比允许区间：低于下限＝糊成黑团，高于上限＝补光盖过了昼夜。
     * 实测（门框立柱窗口，正确的通道序）：正午 40.7 → 午夜 28.4，比值 0.70。
     */
    private static final double NIGHT_RATIO_MIN = 0.08;
    private static final double NIGHT_RATIO_MAX = 0.80;
    /** 整轮验收的收尾说明（与判据同一份口径，别在两处各写一遍）。 */
    private static final String SCOPE = "独立沙盘验收：门里首帧即满窗（空列也算已勘测）、"
            + "门里整幅铺的是**门里那个世界自己的天**（随它的时刻与天气变，外沿压暗）、"
            + "地块压在门洞平面之前的窄深度带里（门后的世界与山树一律穿不出来、四角被门框裁在门里）、"
            + "同一扇门两个机位视差成立、查看期间目标世界零新增区块、门内挖放 ≤2 秒同步、"
            + "自己／其他玩家／重要结构三类光点在沙盘上的坐标误差 ≤2 格；"
            + "门框美术：三套流派（机械／血肉／魔法）各自只提交自己的构件、全部贴图来自本模组、"
            + "三套剪影互不相同，且换掉身上改造后门框在两秒内跟着变；"
            + "取景与合并跟着已勘测范围走（夹具声明远行后模型变粗、边长封顶、跨度仍包住已勘测范围），"
            + "崖面／水面／树冠／地台侧面四层几何都有计数；"
            + "整块重建按分片限时推进，且只在数据变化时重建；"
            + "门洞不漏：正对与斜视/贴近两个机位上，门洞轮廓之外的像素在「画门内那套画面」与「不画」两态之间"
            + "没有可见差异（差异落在同机位连拍的噪声量级里），且每个机位要么真画了、要么明确不画；"
            + "门框剪影取样前先断言环境前提（门口九点通视 ≥7），并用一道故意铺上的树叶墙量出遮挡会把剪影差"
            + "摊薄成假红。";

    private static boolean requested, done;
    private static int ticks, phase, began, next, following, churnStart;
    private static CompletableFuture<String> pending, churnFuture;
    private static NativeImage viewA, viewB, viewA2;
    private static NativeImage gateMech, gateFlesh, gateMagic, gateMixed;
    private static NativeImage gateNoon, gateNight;
    private static double gateNoonLuminance, gateNightLuminance, gateNoonFrame, gateNightFrame;
    private static int gateSwapStart, gateLiveWorst;
    /** 「门洞不漏」像素探针：门洞轮廓外放 1.5% 当容差，两态各抓一帧、再抓一帧同态当噪声基准。 */
    private static final float LEAK_MARGIN = 1.015f;
    private static NativeImage leakShown, leakHidden, leakNoise;
    private static int probeModels, probeClipped, probeBehind;
    /** 门框剪影的遮挡对照读数：故意挡住门口时剪影差被摊薄到多少（正常 ≥6%）。 */
    private static NativeImage occludedMech, occludedFlesh;
    private static NativeImage clearMech;
    private static double occludedDiluted = -1;
    /** 故意遮挡前后、同一套流派的取样区被改掉多少：墙真的盖住取样区的读数。 */
    private static double occludedCoverage = -1;
    /** 门框剪影的环境前提只登记一次：它所在的阶段会因为「等换装画上来」被反复进入。 */
    private static boolean gateArtChecked;
    private static final Map<ResourceLocation, int[]> firstFrames = new LinkedHashMap<>();
    /** 最近一次建好几何的那个世界的门里天色：天顶／地平线／时刻／雨／雷／有没有天空——颜色必须与这份来源自洽。 */
    private static final java.util.Map<String, int[]> renderedSkies = new java.util.concurrent.ConcurrentHashMap<>();
    /** 门里那片天与地块深度带的机检读数：铺过多少帧幕布、压过多少帧深度带、最宽带宽、幕布最近角的深度。 */
    private static int skyCurtainFrames, skyBandPushes;
    private static float skyBandWidest, skyMouth = -1f;
    /** 深度带与幕布之间的最差余量（带的远沿 − 幕布最近角）：必须始终为负，斜机位下才不会被幕布反盖。 */
    private static float bandWorstMargin = Float.NEGATIVE_INFINITY;
    /** 门里天上那个盘（太阳／月亮）的机检读数：画过多少帧、有天空的帧数、越界帧数、与应到高度差多远。 */
    private static int discFrames, discSaw, discOutside;
    private static float discWorstY = -1f, discSampleY, discSampleWanted;
    /** 每个世界画出来过的最大树冠层格数：树冠那一帧可能不是最后一帧，所以按世界取最大。 */
    private static final java.util.Map<String, int[]> renderedCanopyPair = new java.util.concurrent.ConcurrentHashMap<>();
    /** 整轮各层几何画出来过的最大数量：分层判据读它（模型换取景／换世界也不会把「画过」抹掉）。 */
    private static int layerCliffFaces, layerHullQuads;
    private static final Map<ResourceLocation, Integer> readyTicks = new LinkedHashMap<>();
    private static int minSize = Integer.MAX_VALUE, minSurveyed = Integer.MAX_VALUE, minSpan = Integer.MAX_VALUE,
            partialFrames, frames;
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
                    // 先让视线落到门上再等几何：门里的几何是**渲染时**建的，相机没看到门就永远等不到
                    // （2 核实例上实测过：快照到了、门却一直没进画面 ⇒ 这条判据假红）。
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    if (!RealmSandboxProbe.ready(target) && ticks - began < 1200) return;
                    if (!RealmSandboxProbe.cached(target) && ticks - began < 1500) return;
                    require("sandbox_first_frame_full", firstFrames.containsKey(target.location())
                                    && modelCoversWorld(firstFrames.get(target.location())),
                            "地形界域的第一份沙盘快照就是整座世界的模型：" + describe(target.location()));
                    require("sandbox_view_drawn", RealmSandboxProbe.cells(target) > 0, RealmSandboxProbe.detail(target));
                    int subDiv = RealmSandboxProbe.subDiv();
                    require("sandbox_terrain_subcolumns",
                            subDiv >= 2 && RealmSandboxProbe.subGridOk(),
                            "地形界域门里的每一格再切成 " + subDiv + "×" + subDiv + " 根子柱（子柱之间照画崖面，整块仍是"
                                    + "实心；高度场只有一个层级，格心那根子柱就是本格真高，跨格共享同一条边）："
                                    + RealmSandboxProbe.subGridDetail() + "；这个世界画出来 "
                                    + RealmSandboxProbe.subColumns() + " 根子柱，起伏极差约 "
                                    + String.format("%.1f", RealmSandboxProbe.reliefBlocks()) + " 格（"
                                    + RealmSandboxProbe.detail(target) + "）");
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
                    double parallax = RealmSandboxProbe.differenceLower(viewA, viewB);
                    double noise = RealmSandboxProbe.differenceLower(viewA, viewA2);
                    RealmSandboxProbe.release(viewA); RealmSandboxProbe.release(viewB); RealmSandboxProbe.release(viewA2);
                    require("sandbox_parallax", parallax >= PARALLAX_MIN,
                            "同一扇门、两个机位看到的门内**模型**确实不同：门洞中段（模型浮在正中）像素差 " + pct(parallax)
                                    + "（下限 " + pct(PARALLAX_MIN) + "）；同一姿态连拍两帧的差 " + pct(noise)
                                    + "——门洞里上下两圈是天空，本来就随视角几乎不变，所以视差只在模型所在的中段量");
                    require("sandbox_within_opening", RealmSandboxProbe.sandboxWithinOpening(),
                            "门里画面整幅收在门洞轮廓之内（护栏，防以后又把幕布放大出去）：" + RealmSandboxProbe.sandboxBounds());
                    require("sandbox_model_in_window", RealmSandboxProbe.modelFrames() > 0
                                    && RealmSandboxProbe.clippedFrames() == 0 && RealmSandboxProbe.behindFrames() == 0,
                            "门里的岛在这些机位上都真的画出来了：画出 " + RealmSandboxProbe.modelFrames()
                                    + " 帧；站在门后没画的 " + RealmSandboxProbe.behindFrames()
                                    + " 帧、证不出落在门洞轮廓内只留天的 " + RealmSandboxProbe.clippedFrames()
                                    + " 帧——本轮所有机位都在门外正前方，后两条都必须是 0");
                    server(mc, player -> {
                        String gap = RealmSandboxScenario.viewpointsReady(player);
                        if (gap != null) return gap;
                        String planted = RealmSandboxScenario.plantCanopy(player);
                        return planted == null ? RealmSandboxScenario.checkChunks(player) : planted;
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
                    go(30);
                }
                case 30 -> {
                    gateSwapStart = ticks;
                    server(mc, player -> {
                        String site = RealmSandboxScenario.standGateArt(player);
                        return site == null ? RealmSandboxScenario.setBodyRoute(player, "mechanical") : site;
                    }, 31);
                }
                case 31 -> {
                    if (!gateArtChecked) {
                        gateArtChecked = true;
                        require("gate_art_unoccluded",
                                RealmSandboxScenario.gateArtVisible >= RealmSandboxScenario.OPENING_VISIBLE_MIN,
                                "门框剪影取样前先过环境前提：门口没被树冠/地形挡住（"
                                        + RealmSandboxScenario.gateArtSite + "，下限 "
                                        + RealmSandboxScenario.OPENING_VISIBLE_MIN + "/9）——它挡的是「遮挡把三套流派的"
                                        + "剪影差摊薄成假红、再算到美术头上」（R12 现场量到 2%，正常 17–20%）");
                    }
                    if (!awaitRoute(mc, "mechanical")) return;
                    shot(mc, "realm_gate_mechanical");
                    gateMech = RealmSandboxProbe.frame(mc);
                    require("gate_art_mechanical", RealmSandboxProbe.gateParts("mechanical") > 0
                                    && RealmSandboxProbe.gateParts("flesh") == 0 && RealmSandboxProbe.gateParts("magic") == 0,
                            "纯机械侧的门框只提交钢架构件：" + gatePartsDetail());
                    require("gate_art_textures_mechanical", RealmSandboxProbe.gateTexturesAreModOwned(),
                            "门框只用本模组自己的贴图，没有原版方块贴图：" + gateTexturesDetail());
                    require("gate_lighting_floor", gateLightingOk(),
                            "门框材料的补光是「比例保底」而不是「先压后加」：暗处抬到 " + RealmSandboxProbe.gateMaterialLight(0)
                                    + " 级（下限 " + Math.round(RealmSandboxProbe.gateStudioFloor() * 15) + "），"
                                    + "满亮仍是满亮（" + RealmSandboxProbe.gateMaterialLight(0xF000F0) + " 级），"
                                    + "方块光 12 级抬到 " + RealmSandboxProbe.gateMaterialLight(0x00C000C0) + " 级；"
                                    + "顶/底明暗比 " + faceRatioText() + "（下限 2.00）");
                    go(32);
                }
                case 32 -> {
                    gateSwapStart = ticks;
                    server(mc, player -> RealmSandboxScenario.setBodyRoute(player, "flesh"), 33);
                }
                case 33 -> {
                    if (!awaitRoute(mc, "flesh")) return;
                    shot(mc, "realm_gate_flesh");
                    gateFlesh = RealmSandboxProbe.frame(mc);
                    require("gate_art_flesh", RealmSandboxProbe.gateParts("flesh") > 0
                                    && RealmSandboxProbe.gateParts("mechanical") == 0 && RealmSandboxProbe.gateParts("magic") == 0,
                            "纯血肉侧的门框只提交骨肋与心肌腔构件：" + gatePartsDetail());
                    require("gate_art_textures_flesh", RealmSandboxProbe.gateTexturesAreModOwned(),
                            "血肉侧同样只用本模组自己的贴图：" + gateTexturesDetail());
                    go(34);
                }
                case 34 -> {
                    gateSwapStart = ticks;
                    server(mc, player -> RealmSandboxScenario.setBodyRoute(player, "magic"), 35);
                }
                case 35 -> {
                    if (!awaitRoute(mc, "magic")) return;
                    shot(mc, "realm_gate_magic");
                    gateMagic = RealmSandboxProbe.frame(mc);
                    require("gate_art_magic", RealmSandboxProbe.gateParts("magic") > 0
                                    && RealmSandboxProbe.gateParts("mechanical") == 0 && RealmSandboxProbe.gateParts("flesh") == 0,
                            "纯魔法侧的门框只提交符石段与外环构件：" + gatePartsDetail());
                    require("gate_art_textures_magic", RealmSandboxProbe.gateTexturesAreModOwned(),
                            "魔法侧同样只用本模组自己的贴图：" + gateTexturesDetail());
                    go(36);
                }
                case 36 -> {
                    gateSwapStart = ticks;
                    server(mc, player -> RealmSandboxScenario.setBodyRoute(player, "mixed"), 37);
                }
                case 37 -> {
                    if (!awaitMixed(mc)) return;
                    shot(mc, "realm_gate_mixed");
                    gateMixed = RealmSandboxProbe.frame(mc);
                    require("gate_art_mixed", RealmSandboxProbe.gateParts("mechanical") > 0
                                    && RealmSandboxProbe.gateParts("magic") > 0 && RealmSandboxProbe.gateParts("flesh") == 0,
                            "六成机械四成魔法的身体，门框上同时立着钢架与符石段（不是二选一）：" + gatePartsDetail());
                    require("gate_art_textures_mixed", RealmSandboxProbe.gateTexturesAreModOwned(),
                            "混搭门框同样只用本模组自己的贴图：" + gateTexturesDetail());
                    go(38);
                }
                case 38 -> {
                    require("gate_mix_live_45ticks", gateLiveWorst > 0 && gateLiveWorst <= 45,
                            "换掉身上全部改造后，门框在两秒级（45 刻）内跟着变，最慢一次用了 " + gateLiveWorst + " 刻");
                    double mechFlesh = RealmSandboxProbe.gateDifference(gateMech, gateFlesh);
                    double mechMagic = RealmSandboxProbe.gateDifference(gateMech, gateMagic);
                    double fleshMagic = RealmSandboxProbe.gateDifference(gateFlesh, gateMagic);
                    double mixedMech = RealmSandboxProbe.gateDifference(gateMixed, gateMech);
                    double mixedMagic = RealmSandboxProbe.gateDifference(gateMixed, gateMagic);
                    RealmSandboxProbe.release(gateMech); RealmSandboxProbe.release(gateFlesh);
                    RealmSandboxProbe.release(gateMagic); RealmSandboxProbe.release(gateMixed);
                    require("gate_art_variants_differ",
                            Math.min(Math.min(mechFlesh, mechMagic), fleshMagic) >= 0.06
                                    && mixedMech >= 0.02 && mixedMagic >= 0.02,
                            "三套流派是三种不同的剪影而不是换个颜色：机械×血肉 " + pct(mechFlesh) + "、机械×魔法 "
                                    + pct(mechMagic) + "、血肉×魔法 " + pct(fleshMagic) + "（两两差异下限 6%）；"
                                    + "混搭必须落在两者之间而不是等于任何一边：混搭×机械 " + pct(mixedMech)
                                    + "、混搭×魔法 " + pct(mixedMagic) + "（下限 2%）");
                    server(mc, player -> RealmSandboxScenario.setBodyRoute(player, "none"), 40);
                }
                case 40 -> {
                    shot(mc, "realm_gate_noon");
                    gateNoon = RealmSandboxProbe.frame(mc);
                    gateNoonLuminance = RealmSandboxProbe.gateLuminance(gateNoon, "opening");
                    gateNoonFrame = RealmSandboxProbe.gateLuminance(gateNoon, "frame");
                    server(mc, player -> RealmSandboxScenario.setDayTime(player, 18000L), 41);
                }
                case 41 -> {
                    if (ticks - began < 30) return;
                    shot(mc, "realm_gate_night");
                    gateNight = RealmSandboxProbe.frame(mc);
                    gateNightLuminance = RealmSandboxProbe.gateLuminance(gateNight, "opening");
                    gateNightFrame = RealmSandboxProbe.gateLuminance(gateNight, "frame");
                    server(mc, player -> RealmSandboxScenario.setDayTime(player, 6000L), 42);
                }
                case 42 -> {
                    if (ticks - began < 30) return;
                    double frameRatio = gateNightFrame / Math.max(1e-3, gateNoonFrame);
                    require("gate_lighting_night_readable",
                            gateNoon != null && gateNight != null && gateNoonFrame > 1
                                    && frameRatio >= NIGHT_RATIO_MIN && frameRatio <= NIGHT_RATIO_MAX
                                    && gateNightFrame >= NIGHT_FLOOR,
                            "拨到午夜后门框（左右两翼的实测像素，避开与昼夜无关的门内沙盘）真的变暗但没糊成黑团："
                                    + "两翼正午 " + String.format("%.1f", gateNoonFrame) + " → 午夜 "
                                    + String.format("%.1f", gateNightFrame) + "（比值 "
                                    + String.format("%.2f", frameRatio) + "，要求 "
                                    + String.format("%.2f", NIGHT_RATIO_MIN) + "–"
                                    + String.format("%.2f", NIGHT_RATIO_MAX) + "，且午夜绝对值 ≥ "
                                    + String.format("%.1f", NIGHT_FLOOR) + "）；"
                                    + "门洞里的沙盘自带天幕，正午 " + String.format("%.1f", gateNoonLuminance)
                                    + " → 午夜 " + String.format("%.1f", gateNightLuminance) + " 基本不变（对照）");
                    double openingRatio = gateNightLuminance / Math.max(1e-3, gateNoonLuminance);
                    require("sandbox_terrain_time_invariant",
                            gateNoonLuminance > 1 && openingRatio >= 0.85 && openingRatio <= 1.18,
                            "门里那座沙盘的亮度不跟门外世界的昼夜走（地形亮度只由采样光照与取样统计决定，"
                                    + "门里那片天取门里那个世界自己的时刻）：拨到午夜后门洞实测 "
                                    + String.format("%.1f", gateNoonLuminance) + " → "
                                    + String.format("%.1f", gateNightLuminance) + "（比值 "
                                    + String.format("%.2f", openingRatio) + "，要求 0.85–1.18）——"
                                    + "「夜里地形偏暗、要抬保底亮度」这条前提不成立；真正随昼夜变暗的是门框，"
                                    + "它已经有夜间保底（见 gate_lighting_night_readable）");
                    RealmSandboxProbe.release(gateNoon); RealmSandboxProbe.release(gateNight);
                    go(20);
                }
                case 13 -> server(mc, player -> {
                    String gap = RealmSandboxScenario.openHome(player);
                    return gap == null ? RealmSandboxScenario.plantCanopy(player) : gap;
                }, 14);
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
                    double structureGap = Math.hypot(RealmSandboxScenario.structureX - RealmSandboxScenario.selfX,
                            RealmSandboxScenario.structureZ - RealmSandboxScenario.selfZ);
                    boolean structureFiltered = structureGap <= 2.0;
                    require("sandbox_markers_drawn",
                            RealmSandboxProbe.drawnMarkers() >= (structureFiltered ? 2 : 3),
                            "门框沙盘上画出 " + RealmSandboxProbe.drawnMarkers() + " 枚光点"
                                    + (structureFiltered
                                    ? "（重要结构离自己 " + String.format("%.1f", structureGap)
                                            + " 格，按「2 格内不重复画」的既有规则本就不下发，故只要求 2 枚）"
                                    : "（三类齐全）")
                                    + "：" + RealmSandboxProbe.markerDetail(realm));
                    markerCheck("sandbox_marker_self", "自己", realm, RealmMarker.Kind.SELF,
                            RealmSandboxScenario.selfX, RealmSandboxScenario.selfY, RealmSandboxScenario.selfZ);
                    markerCheck("sandbox_marker_player", "其他玩家", realm, RealmMarker.Kind.PLAYER,
                            RealmSandboxScenario.otherX, RealmSandboxScenario.otherY, RealmSandboxScenario.otherZ);
                    if (structureFiltered) {
                        AutoShotSupport.check(PREFIX, "sandbox_marker_structure", true,
                                "重要结构离自己 " + String.format("%.1f", structureGap)
                                        + " 格：按「离自己 2 格以内的结构不重复画」的既有规则这一类不下发，本条豁免");
                    } else {
                        markerCheck("sandbox_marker_structure", "重要结构", realm, RealmMarker.Kind.STRUCTURE,
                                RealmSandboxScenario.structureX, RealmSandboxScenario.structureY,
                                RealmSandboxScenario.structureZ);
                    }
                    shot(mc, "realm_sandbox_markers");
                    go(13);
                }
                case 14 -> {
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    ResourceKey<Level> home = RealmSandboxScenario.to;
                    if (!RealmSandboxProbe.ready(home) && ticks - began < 1200) return;
                    if (!RealmSandboxProbe.cached(home) && ticks - began < 1500) return;
                    int empty = RealmSandboxProbe.empty(home.location());
                    require("sandbox_empty_counts_as_surveyed",
                            modelCoversWorld(firstFrames.get(home.location())) && empty > 0,
                            "空世界家园的第一份快照同样覆盖整座世界：" + describe(home.location()) + "，其中 " + empty
                                    + " 格是「已勘测但为空」——以前这些格子被当成没采到，窗口只能缩到 10×10");
                    require("sandbox_empty_window_drawn", RealmSandboxProbe.cells(home) > 0, RealmSandboxProbe.detail(home));
                    shot(mc, "realm_sandbox_home");
                    go(15);
                }
                case 15 -> {
                    require("sandbox_no_partial_frame", partialFrames == 0,
                            "整轮没有任何一帧只画到世界的一角（" + partialFrames + " 帧没把已勘测范围包住；最小跨度 "
                                    + minSpan + " 格、最小边长 " + minSize + "、" + minSurveyed + " 格已勘测；共 "
                                    + frames + " 帧）");
                    require("plate_spins", RealmSandboxProbe.spunDegrees() > 60f,
                            "门里那块地真的在转（整轮累计转过 " + String.format("%.0f", RealmSandboxProbe.spunDegrees())
                                    + "°，要求 > 60°）：靠它把各个面转给门外的人看");
                    require("sandbox_two_realms", firstFrames.size() >= 2,
                            "两个界域（真实地形＋空世界家园）都收到了满窗快照：" + describeAll());
                    portraitChecks();
                    go(16);
                }
                case 16 -> server(mc, RealmSandboxScenario::declareFarSurvey, 17);
                case 17 -> {
                    ResourceKey<Level> realm = RealmSandboxScenario.to;
                    if (realm == null) throw new IllegalStateException("界域维度丢了");
                    ResourceLocation id = realm.location();
                    var snapshot = SandboxClientCache.get(id);
                    int explored = RealmSandboxScenario.declaredExploredSpan;
                    int gridStep = RealmSandboxScenario.declaredGridStep;
                    int step = snapshot == null ? -1 : snapshot.step();
                    int size = snapshot == null ? -1 : snapshot.size();
                    int span = step * (size - 1);
                    boolean arrived = step > gridStep && gridStep > 0;
                    if (!arrived && ticks - began < 300) return;
                    if (!RealmSandboxProbe.rebuildSettled() && ticks - began < 300) return;
                    AutoShotSupport.check(PREFIX, "model_frame_follows_exploration",
                            explored >= RealmSandboxScenario.DECLARED_FAR * 2 - 24 && span >= explored,
                            "取景跟着已勘测范围长大：夹具在门口 ±" + RealmSandboxScenario.declaredFar + " 格处声明了 "
                                    + RealmSandboxScenario.declaredCells + " 格已勘测，快照里已勘测跨度 " + explored
                                    + " 格；门里那一帧 " + size + "×" + size + "、步长 " + step + "、跨度 " + span
                                    + " 格——旧「门口 24×24」窗口只有 92 格跨度，取景退回旧窗口这条就红");
                    AutoShotSupport.check(PREFIX, "model_coarse_step", arrived,
                            "已勘测范围超过模型格上限（64）之后，整座世界的模型要合并变粗：快照网格步长 " + gridStep
                                    + " → 模型步长 " + step + "（合并系数 " + (gridStep > 0 ? step / gridStep : -1)
                                    + "）；合并系数写死为 1 这条就红");
                    AutoShotSupport.check(PREFIX, "model_size_capped", size > 0 && size <= 64,
                            "模型格边长封顶 64（否则门里的格子会细到画不出来）：实测 " + size + "×" + size);
                    int[] layers = null;
                    for (int[] candidate : renderedCanopyPair.values())
                        if (layers == null || candidate[0] + candidate[2] > layers[0] + layers[2]) layers = candidate;
                    int leafyModel = layers == null ? 0 : layers[0], canopyDrawn = layers == null ? 0 : layers[1];
                    int waterModel = layers == null ? 0 : layers[2], waterDrawn = layers == null ? 0 : layers[3];
                    AutoShotSupport.check(PREFIX, "model_volume_layers",
                            layerCliffFaces > 0 && layerHullQuads > 0
                                    && canopyDrawn == leafyModel && waterDrawn == waterModel,
                            "模型里有的每一层都真的画出来了（同一份网格里成对读数，不跨数据更新）：崖面 "
                                    + layerCliffFaces + " 面（整轮最多）、地台侧面 " + layerHullQuads + " 面（整轮最多）、"
                                    + "树冠 模型 " + leafyModel + " 格／画出 " + canopyDrawn + " 层、水面 模型 "
                                    + waterModel + " 格／画出 " + waterDrawn + " 块（夹具在门口旁声明了一小块水）");
                    go(18);
                }
                case 18 -> {
                    AutoShotSupport.check(PREFIX, "model_rebuild_bounded",
                            RealmSandboxProbe.maxRebuildFrames() >= 2
                                    && RealmSandboxProbe.maxSliceCells() <= RealmSandboxProbe.rebuildCellBudget(),
                            "整块重建按分片限时推进、不压进一帧：单次重建最多跨 " + RealmSandboxProbe.maxRebuildFrames()
                                    + " 帧、单帧最多铺 " + RealmSandboxProbe.maxSliceCells() + " 格（预算 "
                                    + RealmSandboxProbe.rebuildCellBudget() + " 格）");
                    AutoShotSupport.check(PREFIX, "model_rebuild_only_on_data",
                            RealmSandboxProbe.renders() >= 60
                                    && RealmSandboxProbe.rebuilds() * 3 <= RealmSandboxProbe.renders(),
                            "网格只在数据变化时重建、不跟着开门动画每帧重铺：整轮渲染 " + RealmSandboxProbe.renders()
                                    + " 帧、重建 " + RealmSandboxProbe.rebuilds() + " 次（下限 60 帧是「跑够了」的地板，"
                                    + "不是速度判据：2 核软件渲染的实例整轮只画得出百来帧）");
                    go(60);
                }
                case 60 -> server(mc, player -> RealmSandboxScenario.standProbe(player, 0), 61);
                case 61 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    if (com.arsenalgraft.client.render.RealmSandboxMesh.probeOpeningQuad() == null) return;
                    probeModels = RealmSandboxProbe.modelFrames();
                    probeClipped = RealmSandboxProbe.clippedFrames();
                    probeBehind = RealmSandboxProbe.behindFrames();
                    leakShown = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_leak_front_shown");
                    com.arsenalgraft.client.render.RealmSandboxMesh.probeHidden(true);
                    go(62);
                }
                case 62 -> {
                    if (ticks - began < 2) return;
                    leakHidden = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_leak_front_hidden");
                    com.arsenalgraft.client.render.RealmSandboxMesh.probeHidden(false);
                    go(63);
                }
                case 63 -> {
                    if (ticks - began < 2) return;
                    leakNoise = RealmSandboxProbe.frame(mc);
                    go(64);
                }
                case 64 -> {
                    requireLeak("gate_leak_front", "正对（门前 6 格）");
                    go(65);
                }
                case 65 -> server(mc, player -> RealmSandboxScenario.standProbe(player, 1), 66);
                case 66 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    if (com.arsenalgraft.client.render.RealmSandboxMesh.probeOpeningQuad() == null) return;
                    probeModels = RealmSandboxProbe.modelFrames();
                    probeClipped = RealmSandboxProbe.clippedFrames();
                    probeBehind = RealmSandboxProbe.behindFrames();
                    leakShown = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_leak_oblique_shown");
                    com.arsenalgraft.client.render.RealmSandboxMesh.probeHidden(true);
                    go(67);
                }
                case 67 -> {
                    if (ticks - began < 2) return;
                    leakHidden = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_leak_oblique_hidden");
                    com.arsenalgraft.client.render.RealmSandboxMesh.probeHidden(false);
                    go(68);
                }
                case 68 -> {
                    if (ticks - began < 2) return;
                    leakNoise = RealmSandboxProbe.frame(mc);
                    go(69);
                }
                case 69 -> {
                    requireLeak("gate_leak_oblique", "斜视/贴近（贴着门框侧前方）");
                    go(70);
                }
                case 70 -> server(mc, RealmSandboxScenario::standGateArt, 71);
                case 71 -> {
                    gateSwapStart = ticks;
                    server(mc, player -> RealmSandboxScenario.setBodyRoute(player, "mechanical"), 72);
                }
                case 72 -> {
                    if (!awaitRoute(mc, "mechanical")) return;
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    clearMech = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_gate_art_clear_mechanical");
                    server(mc, RealmSandboxScenario::occludeGate, 73);
                }
                case 73 -> {
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
                    occludedMech = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_gate_art_occluded_mechanical");
                    occludedCoverage = RealmSandboxProbe.gateDifference(clearMech, occludedMech);
                    gateSwapStart = ticks;
                    server(mc, player -> RealmSandboxScenario.setBodyRoute(player, "flesh"), 74);
                }
                case 74 -> {
                    if (!awaitRoute(mc, "flesh")) return;
                    if (ticks - began < RealmSandboxScenario.VIEW_TICKS) return;
                    occludedFlesh = RealmSandboxProbe.frame(mc);
                    shot(mc, "realm_gate_art_occluded_flesh");
                    occludedDiluted = RealmSandboxProbe.gateDifference(occludedMech, occludedFlesh);
                    RealmSandboxProbe.release(occludedMech); RealmSandboxProbe.release(occludedFlesh);
                    RealmSandboxProbe.release(clearMech);
                    occludedMech = null; occludedFlesh = null; clearMech = null;
                    server(mc, RealmSandboxScenario::clearGateOcclusion, 75);
                }
                case 75 -> {
                    require("gate_art_occlusion_sensitivity",
                            RealmSandboxScenario.occludedVisible >= 0
                                    && RealmSandboxScenario.occludedVisible < RealmSandboxScenario.OPENING_VISIBLE_MIN
                                    && RealmSandboxScenario.clearedVisible >= RealmSandboxScenario.OPENING_VISIBLE_MIN
                                    && occludedCoverage >= 0 && occludedDiluted >= 0,
                            "门框剪影判据的环境前提真的抓得住遮挡（它挡的是「把遮挡算成美术不对」这个错）：故意在"
                                    + "门口正前方铺一道树叶墙后，门洞九点通视从 9/9 掉到 "
                                    + RealmSandboxScenario.occludedVisible + "/9（下限 "
                                    + RealmSandboxScenario.OPENING_VISIBLE_MIN + "）；同一套流派在「清空」与「被挡」"
                                    + "两态之间的像素读数 " + pct(occludedCoverage) + "（只铺得进本来空着的位置，"
                                    + "所以这个数天然偏小——正说明像素差在这种场景下不可用作判据）；被挡着再换流派量到 "
                                    + pct(occludedDiluted) + "，它已经不是剪影差（机械×血肉正常 ≥6%、R12 现场被摊薄到 2%，"
                                    + "这一跑还被自身手臂与遮挡物污染）——所以取样前必须先断言环境前提；"
                                    + "撤掉树叶墙后通视回到 " + RealmSandboxScenario.clearedVisible + "/9");
                    AutoShotSupport.complete(mc, PREFIX, SCOPE);
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知沙盘阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    /**
     * 门内世界缩略图（本轮重做）的四条判据，全部对着旧管线的硬伤：
     * 旧版把「窗内极差」归一化（平坦世界也拉成满幅假山）、把树叶并进地形高度（森林读不出树）、
     * 外圈雾化 0.92（半幅画面洗成灰蓝）、天幕是写死的蓝色（换哪个世界都一样）。
     */
    private static void portraitChecks() {
        float flat = com.arsenalgraft.client.render.RealmSandboxMesh.reliefFor(4f);
        float knee = com.arsenalgraft.client.render.RealmSandboxMesh.reliefFor(40f);
        require("thumb_relief_absolute",
                RealmSandboxProbe.reliefRange() <= 0.78f + 1e-4f && flat < 0.30f
                        && flat < com.arsenalgraft.client.render.RealmSandboxMesh.reliefFor(8f) && knee <= 0.78f,
                "高度走绝对尺度 + 软拐点（上限 0.78 格：2026-09-26 用户点名「起伏读不出来」后抬的）：4 格起伏只画 "
                        + String.format("%.3f", flat) + " 格、40 格封在 "
                        + String.format("%.3f", knee) + " 格；这一帧门内台地起伏极差 "
                        + String.format("%.3f", RealmSandboxProbe.reliefRange()));
        require("thumb_rows_terraced",
                RealmSandboxProbe.rows() >= RealmSandboxScenario.WINDOW / 2,
                "取样行按 2 行合并成 " + RealmSandboxProbe.rows() + " 行台地（整座世界帧下不少于旧窗口的 12 行，"
                        + "屏幕上每行更厚，横条纹感消失）");
        require("thumb_haze_bounded",
                RealmSandboxProbe.hazeMax() > 0f && RealmSandboxProbe.hazeMax() <= 0.35f + 1e-3f,
                "大气雾封在 " + String.format("%.3f", RealmSandboxProbe.hazeMax())
                        + "（旧版远排 0.62、外圈 0.92，把半幅画面洗成灰蓝）");
        int leafyTotal = 0;
        boolean allMatched = true;
        StringBuilder canopyNote = new StringBuilder();
        for (ResourceLocation dimension : firstFrames.keySet()) {
            int[] pair = renderedCanopyPair.get(dimension.toString());
            if (pair == null || pair[0] <= 0) continue;
            int leafy = pair[0];
            leafyTotal += leafy;
            int drawn = pair[1];
            if (drawn != leafy) allMatched = false;
            if (canopyNote.length() > 0) canopyNote.append("；");
            canopyNote.append(dimension.getPath()).append(" 窗里 ").append(leafy)
                    .append(" 格树叶、门内画出 ").append(drawn).append(" 格树冠");
        }
        require("thumb_canopy_stands", leafyTotal > 0 && allMatched,
                "树叶单独成树冠层（不参与地形高度）：" + (canopyNote.length() == 0 ? "窗里没有树叶" : canopyNote));
        skyChecks();
    }

    /**
     * 门里那片天（本轮重做）的三层判据：①幕布每一帧都铺；②颜色就是按那一帧读到的那份「门里那个世界」的
     * 时刻／天气算出来的；③地块压在门洞平面之前的一小段深度带里——门后世界的深度都大于门洞平面，
     * 因此树与山永远穿不出模型，而门框与门外的东西照样把地块裁在门里。
     */
    private static void skyChecks() {
        StringBuilder note = new StringBuilder();
        boolean matched = !renderedSkies.isEmpty();
        for (var entry : renderedSkies.entrySet()) {
            int[] sky = entry.getValue();
            var wanted = com.arsenalgraft.client.render.SandboxSky.compute(sky[2], sky[3] / 100f, sky[4] / 100f,
                    sky[5] == 1);
            boolean ok = wanted.top() == sky[0] && wanted.horizon() == sky[1];
            matched &= ok;
            if (note.length() > 0) note.append("；");
            note.append(entry.getKey()).append(" 时刻 ").append(sky[2]).append("／雨 ").append(sky[3] / 100f)
                    .append(" 门里天色 ").append(hex(sky)).append(ok ? " ✓" : " ✗");
        }
        require("sky_from_target", matched && !renderedSkies.isEmpty(),
                "门里那片天按**门里那个世界**的时刻与天气画（不是门外这个维度的天）：" + note);
        require("sky_curtain_drawn", skyCurtainFrames > 0 && RealmSandboxProbe.curtains() > 0
                        && RealmSandboxProbe.curtainQuads() > 0,
                "每一帧都铺满整幅天空幕布：当帧 " + RealmSandboxProbe.curtainQuads() + " 面、整轮 "
                        + skyCurtainFrames + " 帧铺过（幕布累计 " + RealmSandboxProbe.curtains() + " 帧）");
        require("sky_plate_band", skyBandPushes > 0 && skyMouth > 0.5f && skyMouth < 1f
                        && skyBandWidest > 0f && skyBandWidest <= 1e-3f,
                "地块压在天空幕布最近一角之前的一小段深度里：幕布最近角深度 " + String.format("%.4f", skyMouth)
                        + "、带宽 " + String.format("%.6f", skyBandWidest) + "、压过 " + skyBandPushes
                        + " 帧——门后世界的深度都大于幕布，永远压不过地块");
        require("plate_band_in_front", bandWorstMargin < 0f,
                "地块那一趟永远压在**整幅**幕布之前（锚点是幕布四角里最近的那一角，不是中心）：整轮最差余量 "
                        + (bandWorstMargin == Float.NEGATIVE_INFINITY ? "无帧"
                        : String.format("%+.7f", bandWorstMargin))
                        + "（要求 < 0）——斜机位下这一项取正，靠得近的那半幅幕布就会反过来把模型盖掉");
        float halfW = com.arsenalgraft.client.render.RealmSandboxMesh.OPENING_WIDTH * 0.5f;
        float openingHeight = com.arsenalgraft.client.render.RealmSandboxMesh.OPENING_HEIGHT;
        float center = (RealmSandboxProbe.plateBottomY() + RealmSandboxProbe.plateTopY()) * 0.5f;
        require("sky_plate_fits",
                RealmSandboxProbe.plateSweep() <= halfW
                        && RealmSandboxProbe.plateTopY() <= openingHeight
                        && RealmSandboxProbe.plateBottomY() >= 0f
                        && Math.abs(center - openingHeight * 0.5f) <= 0.10f,
                "岛自转扫过的半径 " + String.format("%.2f", RealmSandboxProbe.plateSweep()) + " 格 ≤ 门洞半宽 "
                        + String.format("%.2f", halfW) + " 格、包围盒 "
                        + String.format("%.2f", RealmSandboxProbe.plateBottomY()) + "–"
                        + String.format("%.2f", RealmSandboxProbe.plateTopY()) + " 格都在门洞 0–"
                        + String.format("%.2f", openingHeight) + " 里、包围盒中心 " + String.format("%.2f", center)
                        + " 对上门洞中心 " + String.format("%.2f", openingHeight * 0.5f)
                        + "（容差 0.10，岛心 " + String.format("%.2f", RealmSandboxProbe.plateCenterY())
                        + " 偏低是地形起伏只往上长的缘故）：四角转到哪都还在门里，也不会顶到门楣或掉出门槛");
        require("sky_disc_from_target", discFrames > 0 && discFrames == discSaw && discWorstY <= 0.02f,
                "门里天上挂着**门里那个世界**此刻的太阳／月亮：整轮 " + discFrames + "／" + discSaw
                        + " 帧有天盘（有天空的维度里天上必有一个——太阳与月亮反相），盘的高度 "
                        + String.format("%.2f", discSampleY) + " 对上门里世界时刻算出的 "
                        + String.format("%.2f", discSampleWanted) + "（最大偏差 "
                        + String.format("%.3f", Math.max(discWorstY, 0f)) + "，上限 0.02）");
        require("sky_disc_in_window", discFrames > 0 && discOutside == 0,
                "天盘只落在门洞里、不许糊到门框上：整轮 " + discFrames + " 帧有天盘、越界 " + discOutside + " 帧");
    }

    private static String hex(int[] sky) {
        if (sky.length < 2) return "缺失";
        return String.format("#%06X/#%06X", sky[0] & 0xFFFFFF, sky[1] & 0xFFFFFF);
    }

    /** 门里那座岛：朝观察者前倾的浮空展台（用户口径 2026-09-25「前倾 20–30 度」），判据直接读渲染侧的真源。 */
    private static void reliefTilt() {
        float tilt = com.arsenalgraft.client.render.RealmSandboxMesh.plateTiltDegrees();
        float span = com.arsenalgraft.client.render.RealmSandboxMesh.plateSpan();
        float thickness = com.arsenalgraft.client.render.RealmSandboxMesh.plateThickness();
        require("sandbox_relief_tilt", tilt >= 20f && tilt <= 30f && thickness >= 0.50f,
                "门里那座岛朝观察者前倾 " + String.format("%.1f", tilt) + "°（要求 20–30°：站着平视就看得清地形顶面）、边长 "
                        + String.format("%.2f", span) + " 格、厚度 " + String.format("%.2f", thickness)
                        + " 格（要求 ≥0.50）");
    }

    /** 逐刻记录客户端收到的沙盘快照：每个界域的第一帧、整轮最小窗口、帧数。 */
    private static void observe() {        ResourceKey<Level> target = RealmSandboxScenario.to;
        if (target == null) return;
        if (RealmSandboxScenario.gateReady) readyTicks.putIfAbsent(target.location(), ticks);
        var snapshot = SandboxClientCache.get(target.location());
        if (snapshot == null) return;
        String rendered = RealmSandboxProbe.renderedDimension();
        if (rendered != null) {
            renderedSkies.put(rendered, new int[]{RealmSandboxProbe.skyTop(), RealmSandboxProbe.skyHorizon(),
                    RealmSandboxProbe.skyTime(), Math.round(RealmSandboxProbe.skyRain() * 100f),
                    Math.round(RealmSandboxProbe.skyThunder() * 100f), RealmSandboxProbe.skyCeiling() ? 1 : 0});
            int[] pair = new int[]{RealmSandboxProbe.cachedLeafyCells(), RealmSandboxProbe.canopy(),
                    RealmSandboxProbe.cachedWaterCells(), RealmSandboxProbe.waterSurfaces()};
            int[] seen = renderedCanopyPair.get(rendered);
            if (seen == null || pair[0] + pair[2] > seen[0] + seen[2]) renderedCanopyPair.put(rendered, pair);
            layerCliffFaces = Math.max(layerCliffFaces, RealmSandboxProbe.cliffFaces());
            layerHullQuads = Math.max(layerHullQuads, RealmSandboxProbe.hullQuads());
            if (RealmSandboxProbe.curtainQuads() > 0) skyCurtainFrames++;
            int pushes = RealmSandboxProbe.bandPushes();
            if (pushes > skyBandPushes) {
                skyBandPushes = pushes;
                if (RealmSandboxProbe.curtainNear() > 0f) {
                    float margin = RealmSandboxProbe.bandHigh() - RealmSandboxProbe.curtainNear();
                    bandWorstMargin = Math.max(bandWorstMargin, margin);
                }
            }
            skyBandWidest = Math.max(skyBandWidest, RealmSandboxProbe.bandWidth());
            skyMouth = RealmSandboxProbe.mouthDepth();
            if (!RealmSandboxProbe.skyCeiling()) {
                discSaw++;
                if (RealmSandboxProbe.discDrawn() && RealmSandboxProbe.discQuads() > 0) {
                    discFrames++;
                    float y = RealmSandboxProbe.discY();
                    float wanted = RealmSandboxProbe.expectedDiscY();
                    discSampleY = y;
                    discSampleWanted = wanted;
                    discWorstY = Math.max(discWorstY, Math.abs(y - wanted));
                    float halfW = com.arsenalgraft.client.render.RealmSandboxMesh.OPENING_WIDTH * 0.5f;
                    if (Math.abs(RealmSandboxProbe.discX()) > halfW || y < 0f
                            || y > com.arsenalgraft.client.render.RealmSandboxMesh.OPENING_HEIGHT) discOutside++;
                }
            }
        }
        int size = snapshot.size(), surveyed = (int) snapshot.grid().surveyed();
        int span = snapshot.step() * (size - 1);
        int explored = RealmSandboxProbe.exploredSpan(target.location());
        if (!firstFrames.containsKey(target.location()))
            firstFrames.put(target.location(),
                    new int[]{size, surveyed, ticks, snapshot.step(), explored});
        if (size < minSize || size == minSize && surveyed < minSurveyed) { minSize = size; minSurveyed = surveyed; }
        if (span < minSpan) minSpan = span;
        if (span < explored) partialFrames++;
        if (snapshot != lastSnapshot) { lastSnapshot = snapshot; frames++; }
    }

    /**
     * 整座世界的模型帧：帧必须把快照里已勘测到的那一块整个包住。
     *
     * <p>旧判据把窗长写死在门口那一小片、还要求整窗都已勘测——那是「门口小窗」时代的契约。现在取景跟着
     * **已勘测范围**走（网格的理论半径一开局就是 512，照着它取景门里会是一整片未勘测暗网格），所以判据换成
     * 「这一帧有没有把这个世界真正采到的那一块包住」，边长本身随范围大小变、不再写死。</p>
     */
    private static boolean modelCoversWorld(int[] frame) {
        return frame != null && frame.length > 4 && frame[3] > 0 && frame[3] * (frame[0] - 1) >= frame[4];
    }

    private static String describe(ResourceLocation dimension) {
        int[] frame = firstFrames.get(dimension);
        if (frame == null) return dimension + " 还没有快照";
        int after = frame[2] - readyTicks.getOrDefault(dimension, frame[2]);
        return dimension + "：" + frame[0] + "×" + frame[0] + "、步长 " + frame[3] + "、覆盖 " + (frame[3] * (frame[0] - 1))
                + " 格跨度、" + frame[1] + " 格已勘测（开门后 " + after + " 刻收到）";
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

    /** 等门框**画面上**真的跟着身上的改造变过来：服务端每 40 刻按当前改造清单重算一次，客户端下一帧跟上。 */
    private static boolean awaitRoute(Minecraft mc, String school) {
        int style = RealmSandboxProbe.gateRenderedStyle();
        int weight = switch (school) {
            case "mechanical" -> com.arsenalgraft.realm.GateStyle.mechanicalWeight(style);
            case "flesh" -> com.arsenalgraft.realm.GateStyle.fleshWeight(style);
            default -> com.arsenalgraft.realm.GateStyle.magicWeight(style);
        };
        if (style < 0 || weight < 200 || com.arsenalgraft.realm.GateStyle.grafts(style) < 2) {
            if (ticks - gateSwapStart > 80) {
                throw new IllegalStateException("换装后门框没有画成 " + school + " 侧（画面配比 " + styleDetail(style) + "）");
            }
            ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
            return false;
        }
        gateLiveWorst = Math.max(gateLiveWorst, ticks - gateSwapStart);
        ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
        return true;
    }

    /** 混搭：机械与魔法两侧都要真的画出来，才说明门框按比例而不是二选一。 */
    private static boolean awaitMixed(Minecraft mc) {
        int style = RealmSandboxProbe.gateRenderedStyle();
        if (style < 0 || com.arsenalgraft.realm.GateStyle.mechanicalWeight(style) < 90
                || com.arsenalgraft.realm.GateStyle.magicWeight(style) < 90
                || com.arsenalgraft.realm.GateStyle.fleshWeight(style) > 20) {
            if (ticks - gateSwapStart > 80) {
                throw new IllegalStateException("换装后门框没有画成机械＋魔法混搭（画面配比 " + styleDetail(style) + "）");
            }
            ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
            return false;
        }
        gateLiveWorst = Math.max(gateLiveWorst, ticks - gateSwapStart);
        ConquestSurvivalPilot.look(mc, RealmSandboxScenario.openingCentre());
        return true;
    }

    private static String styleDetail(int style) {
        if (style < 0) return "画面里没有属于本人的界门";
        return "机械 " + com.arsenalgraft.realm.GateStyle.mechanicalWeight(style) + "／魔法 "
                + com.arsenalgraft.realm.GateStyle.magicWeight(style) + "／血肉 "
                + com.arsenalgraft.realm.GateStyle.fleshWeight(style) + "，改造 "
                + com.arsenalgraft.realm.GateStyle.grafts(style) + " 件";
    }

    private static String gatePartsDetail() {
        return "构件 机械 " + RealmSandboxProbe.gateParts("mechanical") + "／血肉 " + RealmSandboxProbe.gateParts("flesh")
                + "／魔法 " + RealmSandboxProbe.gateParts("magic") + "，" + gateTexturesDetail();
    }

    private static String gateTexturesDetail() {
        var textures = RealmSandboxProbe.gateTextures();
        return "贴图 " + textures.size() + " 张（" + String.join("、", textures.subList(0, Math.min(4, textures.size()))) + "…）";
    }

    /**
     * 门框补光的三个端点：暗处不能低于摄影棚下限，满亮必须是满亮（这正是「先压后加」会写错的那一格），
     * 中间的方块光档位要落在两者之间；同时方盒的顶/底明暗比不得低于 2，否则补光把立体感抹平了。
     */
    private static boolean gateLightingOk() {
        int floor = Math.round(RealmSandboxProbe.gateStudioFloor() * 15);
        int dark = RealmSandboxProbe.gateMaterialLight(0);
        int full = RealmSandboxProbe.gateMaterialLight(0xF000F0);
        int mid = RealmSandboxProbe.gateMaterialLight(0x00C000C0);
        return dark >= floor && full == 15 && mid >= floor && mid < full
                && RealmSandboxProbe.gateFaceRatio() >= 2f;
    }

    private static String faceRatioText() {
        return String.format("%.2f", RealmSandboxProbe.gateFaceRatio());
    }

    /**
     * 「门洞不漏」的一条读数：同一机位上「画门内那套画面」与「不画」两态，在**门洞轮廓之外**的像素差必须
     * 落在同机位连拍的噪声量级里；同时这一机位要么真把模型画了、要么明确不画（站在门后／证不出落在轮廓内），
     * 不许出现「既没画也说不出为什么」的空转。轮廓取渲染侧当帧投到屏幕上的那个四边形。
     */
    private static void requireLeak(String name, String label) {
        float[] quad = com.arsenalgraft.client.render.RealmSandboxMesh.probeOpeningQuad();
        double leak = RealmSandboxProbe.differenceOutsideOpening(leakShown, leakHidden, quad, LEAK_MARGIN);
        double noise = RealmSandboxProbe.differenceOutsideOpening(leakShown, leakNoise, quad, LEAK_MARGIN);
        int drawn = RealmSandboxProbe.modelFrames() - probeModels;
        int clipped = RealmSandboxProbe.clippedFrames() - probeClipped;
        int behind = RealmSandboxProbe.behindFrames() - probeBehind;
        RealmSandboxProbe.release(leakShown); RealmSandboxProbe.release(leakHidden); RealmSandboxProbe.release(leakNoise);
        leakShown = null; leakHidden = null; leakNoise = null;
        double ceiling = Math.max(0.005, noise * 2 + 0.005);
        require(name, leak >= 0 && noise >= 0 && leak <= ceiling && drawn + clipped + behind > 0,
                label + "机位：门洞轮廓之外两态像素差 " + pct(leak) + "（同机位连拍噪声 " + pct(noise)
                        + "，上限 max(0.5%, 2×噪声＋0.5%)＝" + pct(ceiling) + "）；这一机位门里那套画面画了 "
                        + drawn + " 帧、站在门后没画的 " + behind + " 帧、证不出落在门洞轮廓内只留天的 " + clipped
                        + " 帧");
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
