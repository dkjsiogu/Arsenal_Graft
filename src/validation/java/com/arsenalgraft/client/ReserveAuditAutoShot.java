package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.gui.RealmCondenseScreen;
import com.arsenalgraft.client.gui.RealmReserveScreen;
import com.arsenalgraft.client.gui.RealmScreen;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.realm.RealmCondensation;
import com.arsenalgraft.realm.RealmGates;
import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmRuntime;
import com.arsenalgraft.realm.RealmSavedData;
import com.arsenalgraft.realm.RealmWorkLedger;
import com.arsenalgraft.rift.conquest.ConquestHostRecovery;
import com.arsenalgraft.rift.conquest.ManifestationLedger;
import com.arsenalgraft.rift.conquest.WorldPart;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.ConquestDimensions;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.rift.conquest.CoreClearance;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import com.arsenalgraft.rift.conquest.WorldReserve;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 4.3 有限原料池与经济守恒实机审计。
 *
 * <p>在真实集成服务端的账本上：登记有限储量、首胜与扫荡同源扣除、主动提取的地点唯一
 * 结算、反复提取取空后的停机，以及 初始 = 剩余 + 已交付 + 永久失效 与存档往返。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ReserveAuditAutoShot {
    static final String PREFIX = "reserveAuditShot";
    private static final String WORLD = "reserve-audit";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.reserveAuditShot");
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation IRON = ResourceLocation.withDefaultNamespace("iron_ingot");

    private static boolean requested, done;
    private static int ticks, phase, next;
    private static CompletableFuture<String> pending;
    private static final ResourceLocation REALM = ResourceLocation.parse("arsenalgraft:realm/audit");
    private static final ResourceLocation AETHER = ResourceLocation.parse("aether:the_aether");
    private static final ResourceLocation AETHER_WORLD = ResourceLocation.parse("arsenalgraft:realm/aether-audit");
    private static final java.util.List<String> PERFORMANCE = new java.util.ArrayList<>();
    private static final java.util.List<Double> FRAMES = new java.util.ArrayList<>();
    private static long frameStart;
    private static int perfRegistered;
    private static final UUID CO_OWNER = new UUID(0, 77);
    private static UUID resultId, orderId, instanceId;
    private static long originStage;
    private static int originUnits, originLosses;

    // A1 凝结仪式夹具：真实界域世界、受益实例、宿主托管实例与一扇真实门户。
    private static final ResourceLocation RITUAL_SOURCE = ResourceLocation.withDefaultNamespace("the_end");
    private static final ResourceLocation RITUAL_TEMPLATE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_warframe");
    private static UUID ritualWorld, ritualInstance, ritualResult;
    private static BodyHostEntity ritualHostA, ritualHostB;
    private static int ritualHosted;
    private static boolean ritualSlept;
    private static String ritualHostSnapshot = "";
    /** 托管实例的期望归属：凝结后逐件核对身份与数量用。 */
    private static final java.util.Map<UUID, UUID> ritualExpected = new java.util.LinkedHashMap<>();

    // R3 抽取通道夹具：A 在世界改造界面里可选可点，B 只做「切换通道先结算」的对照世界。
    private static UUID channelWorld;
    private static ResourceLocation channelA, channelB;
    private static long pullBaseline, usedBaseline;

    // 5.3 并发短阶梯：主机跑负载并采样，并发客机只连接在线（realmMultiplayerShot 的 idle 角色）。
    // 完整权限阶梯 + 四并发在 1100 秒内跑不完（four5 已实测），因此并发测量不重跑阶梯。
    private static final int GUESTS = Integer.getInteger("arsenalgraft.concurrencyGuests", 0);
    /** 单独把大型核心施工并进并发组合（无客机时也能跑），用于四人路径不可得时的独立覆盖。 */
    private static final boolean CONSTRUCTION = Boolean.getBoolean("arsenalgraft.concurrencyConstruction");
    private static final boolean CONCURRENCY = GUESTS > 0 || CONSTRUCTION;
    private static final String[] GUEST_NAMES = guestNames();
    private static final int GUEST_WAIT_TICKS = Integer.getInteger("arsenalgraft.concurrencyGuestWaitTicks", 12000);
    private static final int CONSTRUCTION_WAIT_TICKS = 3600;
    private static final int CONCURRENCY_WINDOW_TICKS = 300;
    private static final int BUILDING_WINDOW_TICKS = 200;
    /** 工地：远离出生点保护的自然地形，与 invasion_04 的 S3 场地同一取址口径。 */
    private static final BlockPos CONSTRUCTION_SITE = new BlockPos(264, 0, 8);
    private static int waitSince, guestsSeen, clearedBefore, placedBefore;
    private static UUID constructionId;

    private static String[] guestNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String name : System.getProperty("arsenalgraft.concurrencyGuestNames", "").split(",")) {
            if (!name.isBlank()) names.add(name.trim());
        }
        return names.toArray(String[]::new);
    }

    private ReserveAuditAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (ticks > (CONCURRENCY ? 40000 : 24000)) { fail(mc, "超时，阶段 " + phase); return; }
        try {
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null) return;
                if (AutoShotSupport.confirmProceedButton(mc)) return;
                // peer 工作区会加载 Immersive Portals：首次启动的四页说明必须先点掉，
                // 否则驱动永远停在说明页（four6／four6b 的“卡在加载画面”根因）。
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 10; return; }
                if (result != null) { fail(mc, result); return; }
                phase++; next = ticks + 20; waitSince = 0;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5);
                    mc.options.simulationDistance().set(5);
                    mc.options.broadcastOptions();
                    AutoShotSupport.configureGuiScale(mc);
                    if (CONCURRENCY) preflightConcurrency();
                    phase++;
                    next = ticks + 20;
                }
                case 1 -> pending = AutoShotSupport.runOnServer(mc, player -> establish(player.getUUID()));
                case 2 -> pending = AutoShotSupport.runOnServer(mc, player -> sweep(player.getUUID()));
                case 3 -> pending = AutoShotSupport.runOnServer(mc, player -> extract(player.getUUID()));
                case 4 -> pending = AutoShotSupport.runOnServer(mc, player -> drain(player.getUUID()));
                case 5 -> pending = AutoShotSupport.runOnServer(mc, player -> persistence(player.getUUID()));
                case 6 -> pending = AutoShotSupport.runOnServer(mc, player -> condense(player.getUUID()));
                case 7 -> pending = AutoShotSupport.runOnServer(mc, player -> substitute(player.getUUID()));
                case 8 -> pending = AutoShotSupport.runOnServer(mc, player -> manifestationPersistence());
                case 9 -> pending = AutoShotSupport.runOnServer(mc, player -> aether(player.getUUID()));
                case 10 -> pending = AutoShotSupport.runOnServer(mc, player -> aetherVisual(player.getUUID()));
                case 11 -> { PerformanceTiming.reset(); FRAMES.clear(); phase++; next = ticks + 140; }
                case 12 -> {
                    record(PerformanceTiming.sample("基线（无额外负载）"));
                    record(sampleFrames("基线（无额外负载）"));
                    record(sampleNetwork("基线（无额外负载）"));
                    PerformanceTiming.reset(); FRAMES.clear();
                    pending = AutoShotSupport.runOnServer(mc, player -> registerPerfWorlds(player.getUUID(), 64));
                }
                case 13 -> { phase++; next = ticks + 320; }
                case 14 -> {
                    record(PerformanceTiming.sample("已登记 64 个世界"));
                    record(sampleFrames("已登记 64 个世界"));
                    record(sampleNetwork("已登记 64 个世界"));
                    pending = AutoShotSupport.runOnServer(mc, player -> perfGrowth(64));
                }
                case 15 -> {
                    PerformanceTiming.reset(); FRAMES.clear();
                    pending = AutoShotSupport.runOnServer(mc, player -> registerPerfWorlds(player.getUUID(), 256));
                }
                case 16 -> { phase++; next = ticks + 320; }
                case 17 -> {
                    record(PerformanceTiming.sample("已登记 256 个世界"));
                    record(sampleFrames("已登记 256 个世界"));
                    record(sampleNetwork("已登记 256 个世界"));
                    pending = AutoShotSupport.runOnServer(mc, player -> perfGrowth(256));
                }
                case 18 -> {
                    PerformanceTiming.reset(); FRAMES.clear();
                    pending = AutoShotSupport.runOnServer(mc, player -> perfEntities(player));
                }
                case 19 -> { phase++; next = ticks + 200; }
                case 20 -> {
                    record(PerformanceTiming.sample("实体负载"));
                    record(sampleFrames("实体负载"));
                    record(sampleNetwork("实体负载"));
                    PerformanceTiming.reset(); FRAMES.clear();
                    pending = AutoShotSupport.runOnServer(mc, player -> perfLosses(player.getUUID()));
                }
                case 21 -> { phase++; next = ticks + 260; }
                case 22 -> {
                    record(PerformanceTiming.sample("世界损失清理"));
                    record(sampleFrames("世界损失清理"));
                    record(sampleNetwork("世界损失清理"));
                    // 前面的负载都持久保留（256 个已登记世界、256 笔缺失、120 实体、6 法身），
                    // 因此这一窗口是真正的并发组合，而不是先后加载。
                    PerformanceTiming.reset(); FRAMES.clear();
                    phase++; next = ticks + 300;
                }
                case 23 -> {
                    record(PerformanceTiming.sample("并发组合（世界＋损失＋实体＋法身同时）"));
                    record(sampleFrames("并发组合（世界＋损失＋实体＋法身同时）"));
                    record(sampleNetwork("并发组合（世界＋损失＋实体＋法身同时）"));
                    pending = AutoShotSupport.runOnServer(mc, player -> comboProof(player));
                }
                case 24 -> {
                    AutoShotSupport.grab(mc, PREFIX, "aether_dimension");
                    if (!CONCURRENCY) {
                        phase = 42; next = ticks + 20;
                    } else if (GUESTS > 0 && GUEST_NAMES.length != GUESTS) {
                        fail(mc, "并发客机名字数量 " + GUEST_NAMES.length + " 与并发人数 " + GUESTS + " 不一致");
                    } else {
                        phase = GUESTS > 0 ? 25 : 29; next = ticks + 20; waitSince = 0;
                    }
                }
                // 5.3 四人并发短阶梯：主机开监听并让 3 个 idle 客机连上，客机不参与阶梯、只保持在线。
                case 25 -> pending = AutoShotSupport.runOnServer(mc, player -> openGuestListener(player));
                case 26 -> {
                    if (waitSince == 0) waitSince = ticks;
                    String problem = guestFailure();
                    if (problem != null) fail(mc, problem);
                    else if (ticks - waitSince > GUEST_WAIT_TICKS) fail(mc, "并发客机未在等待窗口内全部上线");
                    else pending = AutoShotSupport.runOnServer(mc, player -> guestsOnline(player));
                }
                case 27 -> { PerformanceTiming.reset(); FRAMES.clear(); phase++; next = ticks + CONCURRENCY_WINDOW_TICKS; }
                case 28 -> {
                    record(PerformanceTiming.sample("四人并发（世界＋损失＋实体＋法身＋四人在线）"));
                    record(sampleFrames("四人并发（世界＋损失＋实体＋法身＋四人在线）"));
                    pending = AutoShotSupport.runOnServer(mc, player -> concurrencyWindow(player, "四人并发", false));
                }
                // 5.3 大型核心施工并入并发组合：S3 终局范围（宽 80、清场 307,200 格）与全部负载同时在场。
                case 29 -> pending = AutoShotSupport.runOnServer(mc, player -> startLargeConstruction(player));
                case 30 -> {
                    if (waitSince == 0) waitSince = ticks;
                    if (ticks - waitSince > CONSTRUCTION_WAIT_TICKS) fail(mc, "大型核心施工未在等待窗口内进入清场");
                    else pending = AutoShotSupport.runOnServer(mc, player -> constructionPhase(player, CoreRecord.Status.CLEARING));
                }
                case 31 -> { PerformanceTiming.reset(); FRAMES.clear(); phase++; next = ticks + CONCURRENCY_WINDOW_TICKS; }
                case 32 -> {
                    record(PerformanceTiming.sample("四人并发＋大型核心施工（清场中，全负载同时）"));
                    record(sampleFrames("四人并发＋大型核心施工（清场中，全负载同时）"));
                    pending = AutoShotSupport.runOnServer(mc, player -> constructionProgress(player, true));
                }
                case 33 -> {
                    if (waitSince == 0) waitSince = ticks;
                    if (ticks - waitSince > CONSTRUCTION_WAIT_TICKS) fail(mc, "大型核心施工未在等待窗口内进入建造");
                    else pending = AutoShotSupport.runOnServer(mc, player -> constructionPhase(player, CoreRecord.Status.BUILDING));
                }
                case 34 -> { PerformanceTiming.reset(); FRAMES.clear(); phase++; next = ticks + BUILDING_WINDOW_TICKS; }
                case 35 -> {
                    record(PerformanceTiming.sample("四人并发＋大型核心施工（建造中，全负载同时）"));
                    record(sampleFrames("四人并发＋大型核心施工（建造中，全负载同时）"));
                    pending = AutoShotSupport.runOnServer(mc, player -> constructionProgress(player, false));
                }
                case 36 -> pending = AutoShotSupport.runOnServer(mc, player -> parkAtConstruction(player));
                case 37 -> { AutoShotSupport.grab(mc, PREFIX, "concurrency_construction"); phase++; next = ticks + 40; }
                case 38 -> {
                    // 先按下玩家列表键并等真实帧渲染，再截图：图里应同时出现主机与三个并发客机的真实名字。
                    mc.options.keyPlayerList.setDown(true);
                    phase++; next = ticks + 20;
                }
                case 39 -> {
                    AutoShotSupport.grab(mc, PREFIX, "concurrency_four_players");
                    mc.options.keyPlayerList.setDown(false);
                    if (GUESTS <= 0) { phase = 41; next = ticks + 20; waitSince = 0; }
                    else { phase = 40; next = ticks + 20; pending = AutoShotSupport.runOnServer(mc, player -> finishGuests(player)); }
                }
                case 40 -> {
                    if (waitSince == 0) waitSince = ticks;
                    if (ticks - waitSince > 600) fail(mc, "并发客机未在收到收尾指令后退出");
                    else pending = AutoShotSupport.runOnServer(mc, player -> guestsLeft(player));
                }
                case 41 -> {
                    if (waitSince == 0) waitSince = ticks;
                    // 客机退出后仍可能刚写出失败文件；留 3 秒再判定，避免与收尾竞态。
                    if (ticks - waitSince < 60) return;
                    String problem = guestFailure();
                    if (problem != null) {
                        fail(mc, problem);
                    } else {
                        AutoShotSupport.complete(mc, PREFIX,
                                "真实集成服务端账本与性能：有限原料池、凝结与替代献祭、天堂资源目录边界；"
                                        + (GUESTS > 0
                                        ? "5.3 四人并发短阶梯（主机跑负载并采样，三个 idle 客机只连接在线、"
                                        + "以独立离线身份通过本机回环 TCP 加入，非内存连接）；"
                                        : "5.3 施工组合窗口（单客户端）；")
                                        + "大型核心施工（stage 3、清场 307,200 格）与 256 个已登记世界、256 笔永久缺失、"
                                        + "实体与法身负载同时在场；施工清场与建造窗口各自的 MSPT／帧时间／逐玩家包率。"
                                        + "边界：回环连接不等于真实网络带宽，软件渲染不做硬件 FPS 结论。"
                                        + String.join(" ｜ ", PERFORMANCE));
                        done = true; mc.stop();
                    }
                }
                // A1 凝结仪式：真实界域世界＋宿主托管实例＋真实门户；负向先行，正向走界面真点击。
                case 42 -> pending = AutoShotSupport.runOnServer(mc, player -> ritualFixture(player));
                case 43 -> pending = AutoShotSupport.runOnServer(mc, player -> ritualNegatives(player));
                case 44 -> { mc.setScreen(new RealmScreen(null)); phase++; next = ticks + 40; }
                case 45 -> {
                    AutoShotSupport.check(PREFIX, "ritual_ui_screen_open", mc.screen instanceof RealmScreen,
                            "世界改造界面已打开");
                    if (mc.screen instanceof RealmScreen screen) screen.select(ritualWorld);
                    phase++; next = ticks + 40;
                }
                case 46 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_condense_entry");
                    AutoShotSupport.check(PREFIX, "ritual_ui_entry_clicked",
                            clickTranslatable(mc, "gui.arsenalgraft.realm.condense"), "从世界改造界面真实点到凝结入口");
                    phase++; next = ticks + 40;
                }
                case 47 -> {
                    AutoShotSupport.check(PREFIX, "ritual_ui_condense_screen", mc.screen instanceof RealmCondenseScreen,
                            "凝结界面已打开");
                    clickTranslatable(mc, "gui.arsenalgraft.realm.condense.pick_instance");
                    clickTranslatable(mc, "gui.arsenalgraft.realm.condense.apply");
                    phase++; next = ticks + 60;
                }
                case 48 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_condense_checklist");
                    AutoShotSupport.check(PREFIX, "ritual_ui_blocking_reason_visible",
                            !checkOk(condenseState(), "consent") && !checkDetail(condenseState(), "consent").isEmpty(),
                            "界面把非全体同意列为红项：" + checkDetail(condenseState(), "consent"));
                    pending = AutoShotSupport.runOnServer(mc, player -> ritualApproveCoOwner(player));
                }
                case 49 -> {
                    AutoShotSupport.check(PREFIX, "ritual_ui_ready",
                            checkOk(condenseState(), "consent") && checkOk(condenseState(), "orders")
                                    && checkOk(condenseState(), "hosts"),
                            "同意取齐后界面清单全部转绿");
                    clickTranslatable(mc, "gui.arsenalgraft.realm.condense.confirm");
                    phase++; next = ticks + 40;
                }
                case 50 -> {
                    AutoShotSupport.check(PREFIX, "ritual_ui_second_confirm",
                            clickTranslatable(mc, "gui.arsenalgraft.realm.condense.confirm_again"),
                            "二次确认按钮真实可点并提交");
                    phase++; next = ticks + 100;
                }
                case 51 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_condense_done");
                    AutoShotSupport.check(PREFIX, "ritual_ui_condensed",
                            condenseState().getBoolean("Condensed") && condenseState().hasUUID("Bound")
                                    && condenseState().getUUID("Bound").equals(ritualInstance),
                            "界面显示成果已绑定到具体实例");
                    pending = AutoShotSupport.runOnServer(mc, player -> ritualWake(player));
                }
                case 52 -> { phase++; next = ticks + 40; }
                case 53 -> pending = AutoShotSupport.runOnServer(mc, player -> ritualVerify(player));
                // R3 抽取通道：账本侧上限／额度／切换先结算／离线窗口，再由界面真点击走一遍。
                case 54 -> pending = AutoShotSupport.runOnServer(mc, player -> channelFixture(player));
                case 55 -> pending = AutoShotSupport.runOnServer(mc, player -> extractCap(player));
                case 56 -> pending = AutoShotSupport.runOnServer(mc, player -> channelSwitch(player));
                case 57 -> pending = AutoShotSupport.runOnServer(mc, player -> offlineWindow(player));
                case 58 -> { mc.setScreen(new RealmScreen(null)); phase++; next = ticks + 40; }
                case 59 -> {
                    AutoShotSupport.check(PREFIX, "reserve_ui_screen_open", mc.screen instanceof RealmScreen,
                            "世界改造界面已打开");
                    if (mc.screen instanceof RealmScreen screen && channelWorld != null) screen.select(channelWorld);
                    phase++; next = ticks + 30;
                }
                case 60 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_reserve_entry");
                    AutoShotSupport.check(PREFIX, "reserve_ui_entry_clicked",
                            clickTranslatable(mc, "gui.arsenalgraft.realm.reserve"), "从世界改造界面真实点到抽取通道入口");
                    phase++; next = ticks + 30;
                }
                case 61 -> {
                    AutoShotSupport.check(PREFIX, "reserve_ui_panel_open", mc.screen instanceof RealmReserveScreen,
                            "抽取通道界面已打开");
                    AutoShotSupport.grab(mc, PREFIX, "realm_reserve_panel");
                    AutoShotSupport.check(PREFIX, "reserve_ui_readings_visible",
                            reserveState().getBoolean("Registered") && extractState().getLong("Limit") > 0L
                                    && extractState().getLong("Quota") > 0L
                                    && !extractState().getList("Resources", Tag.TAG_COMPOUND).isEmpty(),
                            "界面显示剩余／已交付／永久失效、单次上限 " + extractState().getLong("Limit")
                                    + " 份、本窗额度 " + extractState().getLong("Quota") + " 份");
                    AutoShotSupport.check(PREFIX, "reserve_ui_pool_pager_visible",
                            visibleTranslatable(mc, "gui.arsenalgraft.realm.reserve.pool_page"),
                            "原料池多于一屏时出现翻页按钮");
                    AutoShotSupport.check(PREFIX, "reserve_ui_pool_pager_clicked",
                            clickTranslatable(mc, "gui.arsenalgraft.realm.reserve.pool_page"), "原料池翻页按钮真实可点");
                    phase++; next = ticks + 20;
                }
                case 62 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_reserve_pools");
                    AutoShotSupport.check(PREFIX, "reserve_ui_bind_clicked",
                            clickTranslatable(mc, "gui.arsenalgraft.realm.reserve.bind"), "抽取通道绑定按钮真实可点");
                    phase++; next = ticks + 30;
                }
                case 63 -> {
                    AutoShotSupport.check(PREFIX, "reserve_ui_bound", extractState().getBoolean("Bound"),
                            "界面显示抽取通道已绑定到这个世界");
                    pullBaseline = extractState().getLong("Last");
                    usedBaseline = extractState().getLong("Used");
                    clickTranslatable(mc, "gui.arsenalgraft.realm.reserve.amount");
                    AutoShotSupport.check(PREFIX, "reserve_ui_pull_clicked",
                            clickTranslatable(mc, "gui.arsenalgraft.realm.reserve.pull"), "抽取按钮真实可点");
                    phase++; next = ticks + 30;
                }
                case 64 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_reserve_delivered");
                    long last = extractState().getLong("Last"), used = extractState().getLong("Used");
                    AutoShotSupport.check(PREFIX, "reserve_ui_delivered",
                            last > 0L && last != pullBaseline && (used == usedBaseline + last || used == last),
                            "界面点出真实交付 " + last + " 份（本窗已用 " + usedBaseline + " → " + used + "）");
                    PacketDistributor.sendToServer(new ConquestActionPacket(ConquestActionPacket.Action.REALM_EXTRACT, 0,
                            channelWorld, IRON.toString(), ConquestSavedData.EXTRACT_LIMIT + 1L, UUID.randomUUID()));
                    phase++; next = ticks + 40;
                }
                case 65 -> {
                    AutoShotSupport.grab(mc, PREFIX, "realm_reserve_refusal");
                    AutoShotSupport.check(PREFIX, "reserve_ui_over_limit_reason",
                            "over_limit".equals(extractState().getString("Refusal"))
                                    && !extractState().getString("Detail").isEmpty(),
                            "超上限请求在界面上给出可读理由：" + extractState().getString("Detail"));
                    pending = AutoShotSupport.runOnServer(mc, player -> extractOverLimitNoPayout(player));
                }
                case 66 -> {
                    AutoShotSupport.complete(mc, PREFIX,
                            "真实集成服务端账本：有限原料池守恒恒等式、首胜与扫荡同源扣除、"
                                    + "主动提取地点唯一结算、取空停机与存档往返；4.4 凝结为唯一成果、"
                                    + "共有人同意、订单凭据可重放、原维度不受影响；5.2 第三方维度接入："
                                    + "天堂维度已注册、明确资源目录已声明、真实来源产出与维度可达；"
                                    + "5.3 性能与规模：真实服务端 tick 与已保存世界数量增长。"
                                    + "A1 凝结仪式：世界改造界面真实入口与二次确认、界域内有人／进行中订单／"
                                    + "非全体共有人同意／托管实例无法逐件核对四条负向真红，"
                                    + "撤离与关门户由仪式执行，宿主实例逐件返还并把收益绑定到具体实例，"
                                    + "重复请求返回同一成果 ID。"
                                    + "A2 抽取通道：世界改造界面真实入口与真点击交付、剩余／已交付／永久失效随分页快照下发；"
                                    + "单次上限与每模拟分钟额度在账本判定，超上限／超额度整单拒绝并给可读理由；"
                                    + "换世界前先结清旧世界未结算分段且重复切换不重复发奖；"
                                    + "无人在线时不推进时钟、窗口记入账本、边界只结清停机前分段一次（幂等）。" + String.join(" ｜ ", PERFORMANCE));
                    done = true; mc.stop();
                }
                default -> fail(mc, "未知阶段 " + phase);
            }
        } catch (Throwable error) { fail(mc, error.toString()); }
    }

    /** 登记有限储量并确认首胜占用同一余额。 */
    private static String establish(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        DimensionConquest dimension = data.dimension(OVERWORLD);
        dimension.bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
        dimension.registerReserves();
        WorldReserve.Pool pool = dimension.reserve().pool(ConquestCatalog.Category.COMMON);
        if (pool.initial() <= 0) return "登记后 COMMON 池初始储量必须为正";
        AutoShotSupport.check(PREFIX, "reserve_registered", true, "COMMON 初始储量 " + pool.initial());
        if (!data.victory(OVERWORLD, 1, List.of(owner))) return "首胜结算失败";
        AutoShotSupport.check(PREFIX, "first_win_occupies_reserve", pool.delivered() > 0,
                "首胜奖励占用世界储量 " + pool.delivered());
        AutoShotSupport.check(PREFIX, "conserved_after_first_win", pool.conserved() == pool.initial(),
                "初始 = 剩余 + 已交付 + 永久失效");
        return null;
    }

    /** 真实服务端 tick 推进扫荡，确认持续产能与首胜共用同一余额。 */
    private static String sweep(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        WorldReserve.Pool pool = data.dimension(OVERWORLD).reserve().pool(ConquestCatalog.Category.COMMON);
        long before = pool.delivered();
        for (int i = 0; i < 400; i++) data.tick(Set.of(owner));
        data.settleAll();
        long after = pool.delivered();
        AutoShotSupport.check(PREFIX, "sweep_deducts_same_balance", after > before,
                "扫荡与首胜共用同一余额：已交付 " + before + " → " + after);
        AutoShotSupport.check(PREFIX, "conserved_after_sweep", pool.conserved() == pool.initial(),
                "扫荡后恒等式成立");
        return null;
    }

    /** 主动提取：交付入账、地点唯一、不同地点可再次结算。 */
    private static String extract(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        WorldReserve.Pool pool = data.dimension(OVERWORLD).reserve().pool(ConquestCatalog.Category.COMMON);
        long accountBefore = data.account(owner).count(IRON);
        long got = data.extract(OVERWORLD, owner, IRON, "audit-site-1", 64);
        AutoShotSupport.check(PREFIX, "extract_delivers", got > 0, "主动提取交付 " + got);
        AutoShotSupport.check(PREFIX, "extract_credits_account",
                data.account(owner).count(IRON) == accountBefore + got, "提取进入同一账户");
        AutoShotSupport.check(PREFIX, "extract_site_unique",
                data.extract(OVERWORLD, owner, IRON, "audit-site-1", 64) == 0, "同一地点不重复发奖");
        AutoShotSupport.check(PREFIX, "extract_other_site",
                data.extract(OVERWORLD, owner, IRON, "audit-site-2", 32) > 0, "不同地点可再次结算");
        AutoShotSupport.check(PREFIX, "conserved_after_extract", pool.conserved() == pool.initial(),
                "提取后恒等式成立");
        return null;
    }

    /** 反复提取取空储量，确认停机与恒等式。 */
    private static String drain(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        WorldReserve.Pool pool = data.dimension(OVERWORLD).reserve().pool(ConquestCatalog.Category.COMMON);
        for (int i = 0; i < 16 && pool.remaining() > 0; i++) {
            data.extract(OVERWORLD, owner, IRON, "drain-" + i, pool.remaining());
        }
        AutoShotSupport.check(PREFIX, "reserve_exhausts", pool.remaining() == 0, "反复提取可取空储量");
        AutoShotSupport.check(PREFIX, "conserved_when_exhausted", pool.conserved() == pool.initial(),
                "耗尽后恒等式成立");
        AutoShotSupport.check(PREFIX, "exhausted_stops_delivery",
                data.extract(OVERWORLD, owner, IRON, "after-drain", 64) == 0, "耗尽后不再发奖");
        return null;
    }

    /** 储量与地点结算随存档往返。 */
    private static String persistence(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        WorldReserve.Pool pool = data.dimension(OVERWORLD).reserve().pool(ConquestCatalog.Category.COMMON);
        ConquestSavedData reloaded = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        WorldReserve.Pool restored = reloaded.dimension(OVERWORLD)
                .reserve().pool(ConquestCatalog.Category.COMMON);
        AutoShotSupport.check(PREFIX, "reserve_persists",
                restored.initial() == pool.initial() && restored.delivered() == pool.delivered()
                        && restored.conserved() == restored.initial(), "储量与恒等式随存档往返");
        return null;
    }

    /** 4.4：凝结幻化世界为唯一成果，并确认世界禁止进入与产出。 */
    private static String condense(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        DimensionConquest realm = data.dimension(REALM);
        realm.bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
        if (!data.victory(REALM, 1, List.of(owner, CO_OWNER))) return "幻化世界资格结算失败";
        originStage = data.dimension(OVERWORLD).stage();
        originUnits = data.dimension(OVERWORLD).units().size();
        originLosses = data.dimension(OVERWORLD).losses().size();
        var result = data.condenseRealm(REALM, "end_stone", owner);
        resultId = result.id();
        AutoShotSupport.check(PREFIX, "realm_condensed", data.manifestations().condensed(REALM),
                "凝结后世界标记为不可进入");
        AutoShotSupport.check(PREFIX, "condense_single_right",
                data.condenseRealm(REALM, "end_stone", owner).id().equals(resultId)
                        && data.manifestations().results().size() == 1,
                "同一世界只产生一份成果");
        AutoShotSupport.check(PREFIX, "condensed_world_stops_extracting",
                data.extract(REALM, owner, IRON, "post-condense", 64) == 0, "凝结后世界不再产出");
        return null;
    }

    /** 4.4：一次性替代献祭，共有人同意、凭据可重放、原维度不受影响。 */
    private static String substitute(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        orderId = UUID.randomUUID();
        instanceId = UUID.randomUUID();
        var manifest = data.manifestations().result(resultId);
        AutoShotSupport.check(PREFIX, "substitute_needs_all_owners",
                data.substituteSacrifice(UUID.randomUUID(), resultId, "end_stone", owner, instanceId, Set.of(owner)) == null,
                "仅部分共有人同意时不结算");
        AutoShotSupport.check(PREFIX, "substitute_part_mismatch",
                data.substituteSacrifice(orderId, resultId, "ancient_debris", owner, instanceId,
                        Set.of(owner, CO_OWNER)) == null, "目标部分不匹配时不结算");
        var receipt = data.substituteSacrifice(orderId, resultId, "end_stone", owner, instanceId,
                Set.of(owner, CO_OWNER));
        AutoShotSupport.check(PREFIX, "substitute_settles", receipt != null && manifest.consumed(),
                "全体同意后生成凭据并消费成果");
        AutoShotSupport.check(PREFIX, "substitute_replay_same_receipt",
                receipt != null && receipt.equals(data.substituteSacrifice(orderId, resultId, "end_stone",
                        owner, instanceId, Set.of(owner, CO_OWNER)))
                        && data.manifestations().receipts().size() == 1,
                "同一订单重放返回同一凭据，不重复消费");
        AutoShotSupport.check(PREFIX, "origin_dimension_untouched",
                data.dimension(OVERWORLD).stage() == originStage
                        && data.dimension(OVERWORLD).units().size() == originUnits
                        && data.dimension(OVERWORLD).losses().size() == originLosses,
                "替代献祭不改动原维度阶段／产权／缺失");
        return null;
    }

    /** 4.4：凝结状态、成果与凭据随存档往返。 */
    private static String manifestationPersistence() {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        ConquestSavedData reloaded = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        AutoShotSupport.check(PREFIX, "manifestation_persists",
                reloaded.manifestations().condensed(REALM)
                        && reloaded.manifestations().results().size() == 1
                        && reloaded.manifestations().receipts().size() == 1
                        && reloaded.dimension(REALM).condensed(),
                "凝结状态、成果与凭据随存档往返");
        return null;
    }

    /** 5.2：第三方维度接入——维度已注册、明确资源目录非空、可绑定来源并真实产出。 */
    private static String aether(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        var server = Minecraft.getInstance().getSingleplayerServer();
        boolean registered = server.registryAccess()
                .registryOrThrow(net.minecraft.core.registries.Registries.DIMENSION).containsKey(AETHER);
        var profile = ConquestDimensions.get(AETHER);
        AutoShotSupport.check(PREFIX, "aether_catalog_declared",
                profile != null && profile.sources().size() >= 30,
                "明确资源目录已声明：" + (profile == null ? 0 : profile.sources().size())
                        + " 条来源（数据驱动，不依赖模组是否安装）");
        if (profile == null) return "天堂维度配置缺失";
        if (!registered) {
            AutoShotSupport.check(PREFIX, "aether_mod_unavailable_boundary", true,
                    "第三方模组在本环境不可用；仅声明资源目录与兼容边界，不宣称已验证兼容");
            return null;
        }
        AutoShotSupport.check(PREFIX, "aether_dimension_registered", true,
                "第三方模组的维度已在服务端维度注册表中");
        DimensionConquest dimension = data.dimension(AETHER_WORLD);
        dimension.bindSource(AETHER, profile);
        dimension.registerReserves();
        AutoShotSupport.check(PREFIX, "aether_reserve_registered",
                dimension.reserve().pool(ConquestCatalog.Category.COMMON).initial() > 0,
                "天堂世界的共享原料池已登记有限储量");
        if (!data.victory(AETHER_WORLD, 1, List.of(owner))) return "天堂征服首胜结算失败";
        ResourceLocation shard = ResourceLocation.parse("aether:ambrosium_shard");
        long before = data.account(owner).count(shard);
        for (int i = 0; i < 400; i++) data.tick(Set.of(owner));
        data.settleAll();
        long after = data.account(owner).count(shard);
        AutoShotSupport.check(PREFIX, "aether_real_production", after > before,
                "真实天堂来源产出：" + before + " → " + after);
        return null;
    }

    /** 5.2：真实站在天堂维度中取景。 */
    private static String aetherVisual(UUID owner) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        boolean registered = server.registryAccess()
                .registryOrThrow(net.minecraft.core.registries.Registries.DIMENSION).containsKey(AETHER);
        if (!registered) {
            AutoShotSupport.check(PREFIX, "aether_visual_boundary", true,
                    "第三方模组不可用，本轮不取天堂画面（已声明边界）");
            return null;
        }
        var level = server.getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, AETHER));
        if (level == null) return "天堂维度未能加载";
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null) return "玩家不在线";
        player.teleportTo(level, 0.5, 160.0, 0.5, 0f, 0f);
        AutoShotSupport.check(PREFIX, "aether_reachable",
                player.level().dimension().location().equals(AETHER),
                "玩家实际站在天堂维度中");
        return null;
    }

    /** 5.3：客户端帧时间采样（与 MSPT 分开统计，不把软件渲染帧率当硬件性能）。 */
    @net.neoforged.bus.api.SubscribeEvent
    public static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if (!ENABLED) return;
        long now = System.nanoTime();
        if (frameStart != 0) FRAMES.add((now - frameStart) / 1_000_000.0);
        frameStart = now;
    }

    private static String sampleFrames(String name) {
        if (FRAMES.isEmpty()) return name + "帧时间：无样本";
        var sorted = FRAMES.stream().sorted().toList();
        double mean = sorted.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double p95 = sorted.get((int) Math.min(sorted.size() - 1, Math.ceil(sorted.size() * .95) - 1));
        String line = name + "帧时间：样本 " + sorted.size() + "，均值 "
                + String.format(java.util.Locale.ROOT, "%.2f", mean) + "，中位数 "
                + String.format(java.util.Locale.ROOT, "%.2f", sorted.get(sorted.size() / 2)) + "，P95 "
                + String.format(java.util.Locale.ROOT, "%.2f", p95) + "，最大 "
                + String.format(java.util.Locale.ROOT, "%.2f", sorted.getLast()) + " ms（软件渲染）";
        FRAMES.clear();
        return line;
    }

    /** 5.3：网络峰值采样（客户端连接的上行／下行包率）。 */
    private static String sampleNetwork(String name) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null) return name + "网络：无连接";
        var connection = listener.getConnection();
        return name + "网络：上行 " + connection.getAverageSentPackets() + " 包/秒，下行 "
                + connection.getAverageReceivedPackets() + " 包/秒";
    }

    private static synchronized void record(String line) {
        PERFORMANCE.add(line);
        com.arsenalgraft.ArsenalGraft.LOGGER.info("[{}] {}", PREFIX, line);
    }

    /** 5.3：登记 count 个无人观察的征服世界（各有份额，会进入结算）。 */
    private static String registerPerfWorlds(UUID owner, int count) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        var profile = ConquestDimensions.get(OVERWORLD);
        for (int i = perfRegistered; i < count; i++) {
            ResourceLocation id = ResourceLocation.parse("arsenalgraft:realm/perf-" + i);
            DimensionConquest dimension = data.dimension(id);
            dimension.bindSource(OVERWORLD, profile);
            dimension.registerReserves();
            data.victory(id, 1, List.of(owner));
        }
        perfRegistered = Math.max(perfRegistered, count);
        return null;
    }

    /** 5.3：世界数量增长的边界：活动 ServerLevel、文件描述符与堆不随历史世界数量线性增长。 */
    private static String perfGrowth(int count) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        var server = Minecraft.getInstance().getSingleplayerServer();
        long activeLevels = data.dimensions().stream()
                .map(dimension -> server.getLevel(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION, dimension.dimension())))
                .filter(java.util.Objects::nonNull).count();
        int openFiles = openFiles();
        long heapMb = usedHeapMb();
        long ledgerWorlds = data.dimensions().size();
        AutoShotSupport.check(PREFIX, "world_count_reached", ledgerWorlds >= count,
                "账本已登记世界数 " + ledgerWorlds + "（目标 " + count + "）");
        AutoShotSupport.check(PREFIX, "active_levels_bounded", activeLevels <= 8,
                "已加载的 ServerLevel 受活动集约束：" + activeLevels + "（登记世界 " + count + " 个）");
        AutoShotSupport.check(PREFIX, "open_files_bounded", openFiles > 0 && openFiles < 512,
                "打开文件描述符 " + openFiles + "（登记世界 " + count + " 个）");
        AutoShotSupport.check(PREFIX, "heap_bounded", heapMb < 2048,
                "已用堆 " + heapMb + " MB（登记世界 " + count + " 个）");
        return null;
    }

    /** 5.3：实体负载：真实生成一批实体并计入服务端 tick。 */
    private static String perfEntities(net.minecraft.server.level.ServerPlayer player) {
        var level = player.serverLevel();
        int spawned = 0;
        for (int i = 0; i < 120; i++) {
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            if (zombie == null) continue;
            zombie.moveTo(player.getX() + (i % 12) - 6, player.getY() + 1, player.getZ() + (i / 12) - 5);
            if (level.addFreshEntity(zombie)) spawned++;
        }
        AutoShotSupport.check(PREFIX, "entity_load_spawned", spawned >= 100, "真实生成实体 " + spawned + " 个");
        int incarnations = 0;
        for (int i = 0; i < 6; i++) {
            var incarnation = com.arsenalgraft.entity.ArsenalEntityTypes.ARCANE_INCARNATION.get().create(level);
            if (incarnation == null) continue;
            incarnation.moveTo(player.getX() + (i % 3) * 2 - 2, player.getY() + 1, player.getZ() - 4 - i);
            if (level.addFreshEntity(incarnation)) incarnations++;
        }
        AutoShotSupport.check(PREFIX, "incarnation_load_spawned", incarnations >= 4,
                "真实生成法身实体 " + incarnations + " 个（无主法身会在首个 AI tick 溶解："
                        + "ArcaneIncarnationEntity.customServerAiStep 要求拥有者在线且持有对应原实例，"
                        + "因此这只是生成量夹具，不作为持续负载；真实法身行为由 3.4 的术式轮次覆盖）");
        return null;
    }

    /** 5.3：世界损失清理负载：为已登记的每个世界各记一笔永久缺失。 */
    private static String perfLosses(UUID owner) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        int recorded = 0;
        for (int i = 0; i < perfRegistered; i++) {
            ResourceLocation id = ResourceLocation.parse("arsenalgraft:realm/perf-" + i);
            net.minecraft.nbt.CompoundTag record = new net.minecraft.nbt.CompoundTag();
            record.putString("Order", "perf-" + i);
            record.putUUID("Beneficiary", owner);
            record.putLong("Clock", data.clock());
            if (data.recordLoss(id, "end_stone", record)) recorded++;
        }
        AutoShotSupport.check(PREFIX, "loss_cleanup_recorded", recorded >= 200,
                "真实记录世界缺失 " + recorded + " 笔（损失清理负载）");
        return null;
    }

    /** 5.3：证明并发组合窗口里各类负载确实同时存在。 */
    private static String comboProof(net.minecraft.server.level.ServerPlayer player) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        long worlds = data.dimensions().size();
        long losses = data.dimensions().stream().filter(value -> !value.losses().isEmpty()).count();
        var level = player.serverLevel();
        long entities = 0;
        for (var ignored : level.getAllEntities()) entities++;
        // 实体数会自然衰减（僵尸在白天燃烧、超出距离会卸载），所以只断言“仍有实体在场”，
        // 并如实报出当时的数量；世界与缺失是持久的，断言两者都到位。
        AutoShotSupport.check(PREFIX, "combo_loads_coexist",
                worlds >= 256 && losses >= 256 && entities > 0,
                "同一时刻同时存在：世界 " + worlds + " 个、有缺失的世界 " + losses + " 个、实体 " + entities + " 个（已自然衰减）");
        return null;
    }

    /**
     * 并发场景的前置断言：配置错了当场失败，不要先跑完两分钟阶梯再撞墙。
     *
     * <p>覆盖四类曾经真实发生的“静默降级”：属性没转发、共享目录用了相对路径、
     * 沿用上一轮残留的控制文件、回环端口被别的进程占着。</p>
     */
    private static void preflightConcurrency() {
        if (GUESTS <= 0) return;
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.concurrencyGuests");
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.concurrencyGuestNames");
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.conquestMultiplayerDir");
        ValidationPreflight.requireProperty(PREFIX, "arsenalgraft.conquestMultiplayerPort");
        ValidationPreflight.requireAbsolutePath(PREFIX, "arsenalgraft.conquestMultiplayerDir",
                System.getProperty("arsenalgraft.conquestMultiplayerDir"));
        ValidationPreflight.requireTrue(PREFIX, "preflight_guest_count",
                GUEST_NAMES.length == GUESTS,
                "并发客机名字数量 " + GUEST_NAMES.length + " 必须等于并发人数 " + GUESTS
                        + "（实际名单 " + java.util.List.of(GUEST_NAMES) + "）");
        ValidationPreflight.requireDistinct(PREFIX, "并发客机身份", java.util.List.of(GUEST_NAMES));
        ValidationPreflight.requireFreshSharedDir(PREFIX, ConquestMultiplayerAutoShot.SHARED);
        ValidationPreflight.requireFreePort(PREFIX, ConquestMultiplayerAutoShot.PORT);
    }

    /** 5.3：主机显式开监听（与 RealmMultiplayerScenario 同一入口），并让并发客机连上后只保持在线。 */
    private static String openGuestListener(ServerPlayer host) {
        // 最后一道防线：从阶段 0 到现在可能已经过了两分钟，端口要重新确认一次。
        ValidationPreflight.requireFreePort(PREFIX, ConquestMultiplayerAutoShot.PORT);
        try {
            host.server.setUsesAuthentication(false);
            host.server.getConnection().startTcpServerListener(java.net.InetAddress.getByName("127.0.0.1"),
                    ConquestMultiplayerAutoShot.PORT);
        } catch (Exception failure) {
            return "并发客机监听失败：" + failure;
        }
        try {
            ConquestMultiplayerAutoShot.command(1, GUEST_NAMES[0], "idle_connect", true, null);
        } catch (Exception failure) {
            return "无法发出并发客机连接指令：" + failure;
        }
        AutoShotSupport.check(PREFIX, "concurrency_listener_open", true,
                "主机集成服务端在 127.0.0.1:" + ConquestMultiplayerAutoShot.PORT + " 接受 " + GUESTS
                        + " 个并发客机连接：" + String.join("、", GUEST_NAMES));
        return null;
    }

    /** 三个客机必须是各自独立的离线身份，且不是内存连接（同名登录会互相顶下线）。 */
    private static String guestsOnline(ServerPlayer host) {
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String name : GUEST_NAMES) {
            ServerPlayer guest = host.server.getPlayerList().getPlayer(ConquestMultiplayerAutoShot.offline(name));
            if (guest == null || guest.connection.getConnection().isMemoryConnection()) missing.add(name);
        }
        if (!missing.isEmpty()) return "WAIT";
        guestsSeen = Math.max(guestsSeen, host.server.getPlayerList().getPlayers().size());
        AutoShotSupport.check(PREFIX, "concurrency_guests_online", true,
                "并发客机全部以独立身份在线：" + String.join("、", GUEST_NAMES) + "（同时在线 " + guestsSeen + " 人）");
        return null;
    }

    private static String finishGuests(ServerPlayer host) {
        try {
            ConquestMultiplayerAutoShot.command(2, GUEST_NAMES[0], "finish", false, null);
        } catch (Exception failure) {
            return "无法发出并发客机收尾指令：" + failure;
        }
        return null;
    }

    private static String guestsLeft(ServerPlayer host) {
        return host.server.getPlayerList().getPlayers().size() <= 1 ? null : "WAIT";
    }

    private static String guestFailure() {
        java.nio.file.Path failure = ConquestMultiplayerAutoShot.SHARED.resolve("guest-failure.txt");
        try {
            return java.nio.file.Files.exists(failure)
                    ? "并发客机报告失败：" + java.nio.file.Files.readString(failure) : null;
        } catch (java.io.IOException error) {
            return "无法读取并发客机失败文件：" + error;
        }
    }

    /** 并发窗口的同一时刻断言：四人在线、既有负载在场，施工窗口还要确认施工真的在推进。 */
    private static String concurrencyWindow(ServerPlayer host, String label, boolean construction) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        var players = host.server.getPlayerList().getPlayers();
        java.util.List<String> online = new java.util.ArrayList<>();
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (ServerPlayer player : players) online.add(player.getGameProfile().getName());
        for (String name : GUEST_NAMES) {
            ServerPlayer guest = host.server.getPlayerList().getPlayer(ConquestMultiplayerAutoShot.offline(name));
            if (guest == null || guest.connection.getConnection().isMemoryConnection()) missing.add(name);
        }
        if (GUESTS > 0) {
            AutoShotSupport.check(PREFIX, "concurrency_four_online_" + label,
                    players.size() == GUESTS + 1 && missing.isEmpty(),
                    "同一时刻在线 " + players.size() + " 人（主机 + " + GUESTS + " 客机，客机为真实 TCP）：" + online
                            + (missing.isEmpty() ? "" : "，缺失 " + missing));
        } else {
            AutoShotSupport.check(PREFIX, "concurrency_host_only_" + label, players.size() == 1,
                    "单客户端施工组合窗口：在线 " + players.size() + " 人（主机）");
        }
        for (ServerPlayer player : players) {
            var connection = player.connection.getConnection();
            record(label + " 逐玩家网络（" + player.getGameProfile().getName() + "）：上行 "
                    + connection.getAverageSentPackets() + " 包/秒，下行 " + connection.getAverageReceivedPackets()
                    + " 包/秒" + (connection.isMemoryConnection() ? "（集成服务端内存连接）" : "（本机回环 TCP）"));
        }
        long worlds = data.dimensions().size();
        long losses = data.dimensions().stream().filter(value -> !value.losses().isEmpty()).count();
        long entities = 0, incarnations = 0;
        for (var entity : host.server.overworld().getAllEntities()) {
            entities++;
            if (entity.getType() == com.arsenalgraft.entity.ArsenalEntityTypes.ARCANE_INCARNATION.get()) incarnations++;
        }
        CoreRecord core = construction(host);
        String detail = "世界 " + worlds + " 个、有缺失的世界 " + losses + " 个、实体 " + entities
                + " 个（含法身 " + incarnations + " 个）、在线 " + players.size() + " 人";
        if (construction) {
            boolean working = core != null && (core.status() == CoreRecord.Status.CLEARING
                    || core.status() == CoreRecord.Status.BUILDING || core.ready());
            // 法身实体夹具不参与断言：无主法身首个 AI tick 即溶解（见 incarnation_load_spawned），
            // 组合窗口只断言真实持续在场的负载：施工、256 世界、256 笔永久缺失、实体与四人在线。
            AutoShotSupport.check(PREFIX, "concurrency_construction_coexists_" + label,
                    working && worlds >= 256 && losses >= 256 && entities > 0,
                    "同一时刻同时存在大型核心施工（" + (core == null ? "核心缺失"
                            : core.status() + "：清场 " + core.cleared() + "／构件 " + core.placedCount()) + "）、" + detail
                            + "；法身实体夹具在场 " + incarnations + " 个（无主法身已溶解，不计入组合）");
        } else {
            AutoShotSupport.check(PREFIX, "concurrency_loads_coexist_" + label,
                    worlds >= 256 && losses >= 256 && entities > 0, "四人并发窗口负载同时存在：" + detail);
        }
        return null;
    }

    /** 并发/施工窗口的健康口径：不允许持续劣化（连续低 TPS）或病态单 tick。 */
    private static void assertWindowHealth(String label) {
        int over = PerformanceTiming.overFiftyMillis();
        int run = PerformanceTiming.longestLowTpsRun();
        double max = PerformanceTiming.maxMillis();
        AutoShotSupport.check(PREFIX, "concurrency_window_health_" + label, run <= 10 && max < 1000.0,
                label + "：超 50ms 的 tick " + over + " 个，最长连续低 TPS " + run + " tick，最慢 tick "
                        + String.format(java.util.Locale.ROOT, "%.2f", max) + " ms");
    }

    /** 5.3：把大型核心施工（S3 终局范围）并进并发组合；与 invasion_04 同一正式开工入口。 */
    private static String startLargeConstruction(ServerPlayer host) {
        if (constructionId != null) return null;
        var level = host.server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, host.server);
        BlockPos seed = constructionSite(level);
        if (seed == null) return "并发施工：没有找到可用的自然陆地工地";
        // 施工体积内的非创造玩家会被清场伤害带走，因此主机固定创造模式（与既有施工验收一致）。
        host.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        host.teleportTo(level, seed.getX() + .5, seed.getY() + 2, seed.getZ() + .5, 0, 0);
        host.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        host.getAbilities().flying = true; host.onUpdateAbilities();
        if (!level.setBlock(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState(), 2))
            return "并发施工：种核未能放置到自然地形";
        ConquestRuntime.selectSeed(host, seed);
        ConquestRuntime.preview(host, RiftRitualRoute.MECHANICAL);
        CoreRecord core = ConquestRuntime.core(host);
        if (core == null) return "并发施工：正式入口未建立核心记录";
        // 直接按 stage 3 预览（与 invasion_04 的 S3 成长同一终局布局），再走正式确认与开工。
        core.preview(new CoreLayout(CoreLayout.align(seed), RiftRitualRoute.MECHANICAL, 3, false, 0), seed);
        core.approveDestruction();
        core.begin();
        ConquestSavedData.get(host.server).setDirty();
        constructionId = core.id();
        AutoShotSupport.check(PREFIX, "concurrency_construction_started",
                core.status() == CoreRecord.Status.CHECKING && core.requested().width() == 80 && host.isCreative(),
                "大型核心施工已按正式入口开工：stage 3、终局范围宽 " + core.requested().terminal().width()
                        + "、本次清场体积 " + new CoreClearance(core.requested()).volume() + " 格，工地 "
                        + seed.toShortString());
        spawnSiteLoad(host, level);
        return null;
    }

    /** 工地取址：自然陆地（海平面以上、地面不是流体），远离出生点保护；找不到时如实返回 null。 */
    private static BlockPos constructionSite(net.minecraft.server.level.ServerLevel level) {
        for (BlockPos candidate : new BlockPos[]{CONSTRUCTION_SITE, new BlockPos(-264, 0, 8), new BlockPos(8, 0, 264),
                new BlockPos(-264, 0, -264), new BlockPos(520, 0, 520), new BlockPos(-520, 0, 520)}) {
            level.getChunk(candidate.getX() >> 4, candidate.getZ() >> 4);
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate.getX(), candidate.getZ());
            if (surface < 64) continue;
            var ground = level.getBlockState(new BlockPos(candidate.getX(), surface - 1, candidate.getZ()));
            if (!ground.isAir() && ground.getFluidState().isEmpty())
                return new BlockPos(candidate.getX(), surface - 6, candidate.getZ());
        }
        return null;
    }

    /** 工地负载必须在施工体积之外（清场会带走体积内的非玩家实体），但留在渲染距离内。 */
    private static void spawnSiteLoad(ServerPlayer host, net.minecraft.server.level.ServerLevel level) {
        int spawned = 0, incarnations = 0;
        for (int i = 0; i < 120; i++) {
            int x = (int) host.getX() + 50 + (i % 12), z = (int) host.getZ() - 5 + (i / 12);
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            if (zombie == null) continue;
            zombie.moveTo(x + .5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1, z + .5);
            if (level.addFreshEntity(zombie)) spawned++;
        }
        for (int i = 0; i < 6; i++) {
            int x = (int) host.getX() + 54 + (i % 3) * 2, z = (int) host.getZ() - 4 - i;
            var incarnation = com.arsenalgraft.entity.ArsenalEntityTypes.ARCANE_INCARNATION.get().create(level);
            if (incarnation == null) continue;
            incarnation.moveTo(x + .5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1, z + .5);
            if (level.addFreshEntity(incarnation)) incarnations++;
        }
        AutoShotSupport.check(PREFIX, "concurrency_site_load_spawned", spawned >= 100 && incarnations >= 4,
                "工地（施工体积之外、渲染距离之内）建立负载：普通实体 " + spawned + " 个、法身实体夹具 "
                        + incarnations + " 个（法身无主会立刻溶解，不作为持续负载，见 incarnation_load_spawned）");
    }

    private static CoreRecord construction(ServerPlayer host) {
        if (constructionId == null) return null;
        return ConquestSavedData.get(host.server).cores().stream()
                .filter(core -> core.id().equals(constructionId)).findFirst().orElse(null);
    }

    /** 等待施工进入目标状态；进入后记录该窗口的起点游标。 */
    private static String constructionPhase(ServerPlayer host, CoreRecord.Status wanted) {
        CoreRecord core = construction(host);
        if (core == null) return "并发施工：核心记录缺失";
        if (core.status() == CoreRecord.Status.BLOCKED) return "并发施工被阻止：" + core.problem();
        if (wanted == CoreRecord.Status.CLEARING && core.status() != CoreRecord.Status.CLEARING) return "WAIT";
        if (wanted == CoreRecord.Status.BUILDING && core.status() != CoreRecord.Status.BUILDING && !core.ready()) return "WAIT";
        clearedBefore = core.cleared();
        placedBefore = core.placedCount();
        AutoShotSupport.check(PREFIX, "concurrency_construction_" + wanted.name().toLowerCase(java.util.Locale.ROOT),
                true, "大型核心施工进入 " + core.status() + "：清场游标 " + core.cleared() + "／总量 "
                        + new CoreClearance(core.requested()).volume() + "，已放置构件 " + core.placedCount());
        return null;
    }

    /** 施工窗口的推进断言 + 共存断言：施工必须真的在跑，而不是只是挂着。 */
    private static String constructionProgress(ServerPlayer host, boolean clearing) {
        CoreRecord core = construction(host);
        if (core == null) return "并发施工：核心记录缺失";
        if (core.status() == CoreRecord.Status.BLOCKED) return "并发施工被阻止：" + core.problem();
        if (clearing) {
            AutoShotSupport.check(PREFIX, "concurrency_clearing_progress", core.cleared() > clearedBefore,
                    "施工清场在四人并发窗口内真实推进：清场游标 " + clearedBefore + " → " + core.cleared()
                            + "（窗口内 +" + (core.cleared() - clearedBefore) + " 格，状态 " + core.status() + "）");
        } else {
            AutoShotSupport.check(PREFIX, "concurrency_building_progress",
                    core.placedCount() > placedBefore || core.ready(),
                    "施工建造在四人并发窗口内真实推进：构件 " + placedBefore + " → " + core.placedCount()
                            + "，状态 " + core.status() + "，建成阶段 " + core.builtStage());
        }
        assertWindowHealth(clearing ? "施工清场" : "施工建造");
        return concurrencyWindow(host, clearing ? "施工清场" : "施工建造", true);
    }

    /** 取景机位：站在施工核心斜上方，让画面里真的出现这座大型核心。 */
    private static String parkAtConstruction(ServerPlayer host) {
        CoreRecord core = construction(host);
        if (core == null) return "并发施工：核心记录缺失";
        var bounds = core.requested().bounds();
        var center = bounds.getCenter();
        // 近一些的机位：stage 3 核心宽 80，distance=0.55*80 时构件在画面里足够可辨。
        double distance = core.requested().width() * .55;
        host.teleportTo(host.serverLevel(), center.x + distance, bounds.maxY + 12, center.z + distance, 135f, 20f);
        host.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        host.getAbilities().flying = true; host.onUpdateAbilities();
        AutoShotSupport.check(PREFIX, "concurrency_construction_viewpoint", true,
                "取景机位 " + String.format(java.util.Locale.ROOT, "%.1f/%.1f/%.1f",
                        center.x + distance, bounds.maxY + 20, center.z + distance));
        return null;
    }

    private static int openFiles() {
        String[] entries = new java.io.File("/proc/self/fd").list();
        return entries == null ? -1 : entries.length;
    }

    private static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L);
    }

    private static ConquestSavedData ledger() {
        var server = Minecraft.getInstance().getSingleplayerServer();
        return server == null ? null : ConquestSavedData.get(server);
    }

    /** A1：真实界域世界、S6 产权、受益实例、宿主托管实例与一扇真实门户。 */
    private static String ritualFixture(ServerPlayer player) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        var runtime = RealmRuntime.get(player.server);
        RealmRecord record = runtime.create(player.getUUID(), RITUAL_SOURCE, RealmRecord.Kind.MANIFESTATION);
        ritualWorld = record.id();
        DimensionConquest realm = data.dimension(record.dimension());
        realm.bindSource(RITUAL_SOURCE, ConquestDimensions.get(RITUAL_SOURCE));
        for (int stage = 1; stage <= 6; stage++)
            if (!data.victory(record.dimension(), stage, List.of(player.getUUID(), CO_OWNER)))
                return "界域阶段登记失败 stage=" + stage;
        ServerLevel level = runtime.wake(record, true);
        if (level == null) return "界域世界未加载";
        ModificationTemplate template = ModificationRegistry.getTemplate(RITUAL_TEMPLATE);
        if (template == null) return "缺少模板 " + RITUAL_TEMPLATE;
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification beneficiary = own.installModification(template);
        if (beneficiary == null) return "受益实例安装失败";
        beneficiary.setManufacturedBy(player.getUUID());
        ritualInstance = beneficiary.getSlotId();
        BlockPos ground = level.getSharedSpawnPos();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            level.setBlockAndUpdate(ground.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            for (int dy = 0; dy <= 3; dy++)
                level.setBlockAndUpdate(ground.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        ritualHostA = ritualHost(level, template, java.util.Arrays.asList(player.getUUID(), CO_OWNER), ground.offset(1, 0, 1));
        ritualHostB = ritualHost(level, template, java.util.Collections.singletonList(null), ground.offset(3, 0, 3));
        if (ritualHostA == null || ritualHostB == null) return "宿主生成失败";
        ritualExpected.clear();
        for (BodyHostEntity host : List.of(ritualHostA, ritualHostB))
            for (InstalledModification mod : host.modificationInventory().getAllModifications())
                ritualExpected.put(mod.getSlotId(), mod.manufacturedBy());
        ritualHosted = hosted(ritualHostA) + hosted(ritualHostB);
        List<BodyHostEntity> visible = hostsIn(level);
        ritualHostSnapshot = visible.size() + " 个可见宿主 @" + visible.stream()
                .map(host -> host.blockPosition().toShortString() + "/区块" + host.chunkPosition().toString()).toList();
        AutoShotSupport.check(PREFIX, "ritual_hosts_visible_in_level", visible.size() >= 2,
                "界域加载区里的宿主：" + ritualHostSnapshot);
        AutoShotSupport.check(PREFIX, "ritual_fixture_ready",
                data.dimension(record.dimension()).stage() == 6 && data.dimension(record.dimension()).units().size() == 2
                        && ritualHosted == 3 && runtime.active(record.dimension())
                        && ritualHostA.isAlive() && ritualHostB.isAlive(),
                "界域 S6、产权人 2 位、世界已唤醒、宿主存活且托管实例 " + ritualHosted + " 件");
        AutoShotSupport.check(PREFIX, "ritual_before_condense",
                !data.manifestations().condensed(record.dimension())
                        && data.manifestations().resultFor(record.dimension()) == null, "凝结前没有成果");
        ServerLevel overworld = player.server.overworld();
        BlockPos base = overworld.getSharedSpawnPos().offset(24, 4, 0);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            overworld.setBlockAndUpdate(base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            for (int dy = 0; dy <= 6; dy++)
                overworld.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        player.teleportTo(overworld, base.getX() - 4.5, base.getY(), base.getZ() + 0.5, -90f, 0f);
        boolean opened = runtime.gates().open(player, record);
        AutoShotSupport.check(PREFIX, "ritual_gate_opened", opened && runtime.gates().count() > 0,
                "真实门户会话已建立，等待仪式在提交时关闭");
        if (!RealmCondensation.propose(player, record, "end_stone", ritualInstance)) return "凝结仪式发起失败";
        RealmCondensation.arm(player, record, true);
        return null;
    }

    private static BodyHostEntity ritualHost(ServerLevel level, ModificationTemplate template, List<UUID> owners, BlockPos at) {
        level.getChunkAt(at);
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            BodyHostEntity host = ArsenalEntityTypes.type(spec).get().create(level);
            if (host == null || !host.modificationInventory().canInstall(template)) continue;
            host.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            host.setPersistenceRequired();
            host.setNoAi(true);
            level.addFreshEntity(host);
            for (UUID owner : owners) {
                InstalledModification mod = host.modificationInventory().installModification(template);
                if (mod == null) mod = installOther(host, template);
                if (mod != null && owner != null) mod.setManufacturedBy(owner);
            }
            return host;
        }
        return null;
    }

    /** 同一模板每宿主有安装上限：第二件托管实例改用宿主接受的其它模板承载（返还只认实例身份与主人）。 */
    private static InstalledModification installOther(BodyHostEntity host, ModificationTemplate template) {
        for (ModificationTemplate other : ModificationRegistry.getAllTemplates()) {
            if (other.getId().equals(template.getId()) || !host.modificationInventory().canInstall(other)) continue;
            InstalledModification mod = host.modificationInventory().installModification(other);
            if (mod != null) return mod;
        }
        return null;
    }

    private static List<BodyHostEntity> hostsIn(ServerLevel level) {
        if (level == null) return List.of();
        return level.getEntitiesOfClass(BodyHostEntity.class, new net.minecraft.world.phys.AABB(
                -3.0E7D, level.getMinBuildHeight(), -3.0E7D, 3.0E7D, level.getMaxBuildHeight(), 3.0E7D));
    }

    private static int hosted(BodyHostEntity host) {
        return host == null ? 0 : host.modificationInventory().getAllModifications().size();
    }

    /** 负向验证：界域内有人、托管实例归属不明、进行中订单、非全体同意都必须真红。 */
    private static String ritualNegatives(ServerPlayer player) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        RealmRecord record = RealmSavedData.get(player.server).get(ritualWorld);
        if (record == null) return "界域记录丢失";
        var runtime = RealmRuntime.get(player.server);
        if (WorldPart.ALL.get("end_stone") == null) return "缺少末地石世界部分";
        AutoShotSupport.check(PREFIX, "ritual_gate_open_before",
                runtime.gates().holds(record.dimension()), "提交前存在真实门户会话");
        ServerLevel realm = player.server.getLevel(record.key());
        if (realm == null) return "界域世界未加载";
        player.teleportTo(realm, 8.5, realm.getSharedSpawnPos().getY() + 1, 8.5, 0f, 0f);
        boolean inside = !realm.players().isEmpty();
        RealmCondensation.Outcome blocked = RealmCondensation.commit(player, record);
        AutoShotSupport.check(PREFIX, "ritual_refuses_players_inside",
                inside && !blocked.ok() && "players_inside".equals(blocked.key()),
                "界域内还站着人时被拒：" + blocked.key());
        ServerLevel overworld = player.server.overworld();
        BlockPos back = overworld.getSharedSpawnPos().offset(24, 4, 0);
        player.teleportTo(overworld, back.getX() - 4.5, back.getY(), back.getZ() + 0.5, -90f, 0f);
        RealmCondensation.Outcome unowned = RealmCondensation.commit(player, record);
        AutoShotSupport.check(PREFIX, "ritual_refuses_unowned_host",
                !unowned.ok() && "hosts".equals(unowned.key()), "宿主实例归属不明时被拒：" + unowned.key());
        int inboxBefore = inboxTotal(data);
        BodyHostEntity unownedHost = null;
        for (BodyHostEntity host : hostsIn(realm))
            for (InstalledModification mod : host.modificationInventory().getAllModifications())
                if (mod.manufacturedBy() == null && host.controller() == null) unownedHost = host;
        int partial = unownedHost == null ? 0 : ConquestHostRecovery.returnAll(unownedHost);
        AutoShotSupport.check(PREFIX, "ritual_return_refuses_partial",
                partial < 0 && inboxTotal(data) == inboxBefore,
                "返还必须先整体核对：返回 " + partial + "，收件箱仍是 " + inboxBefore + " 件");
        for (BodyHostEntity host : hostsIn(realm))
            for (InstalledModification mod : host.modificationInventory().getAllModifications())
                if (mod.manufacturedBy() == null) {
                    mod.setManufacturedBy(player.getUUID());
                    ritualExpected.put(mod.getSlotId(), player.getUUID());
                }
        UUID order = UUID.randomUUID();
        data.realmWorks().add(new RealmWorkLedger.Work(order, record.id(), player.getUUID(), 1L, "terrain",
                new BlockPos(0, 64, 0), Direction.NORTH, new int[]{0, 1, 2},
                java.util.Map.of(ResourceLocation.withDefaultNamespace("cobblestone"), 8L)));
        RealmCondensation.Outcome pendingOrder = RealmCondensation.commit(player, record);
        data.realmWorks().rollback(order);
        AutoShotSupport.check(PREFIX, "ritual_refuses_pending_order",
                !pendingOrder.ok() && "orders".equals(pendingOrder.key()),
                "存在进行中订单时被拒：" + pendingOrder.key());
        RealmCondensation.Outcome consent = RealmCondensation.commit(player, record);
        AutoShotSupport.check(PREFIX, "ritual_refuses_partial_consent",
                !consent.ok() && "consent".equals(consent.key()), "非全体共有人同意时被拒：" + consent.key());
        AutoShotSupport.check(PREFIX, "ritual_negative_leaves_no_result",
                !data.manifestations().condensed(record.dimension()), "负向路径没有产生成果");
        return null;
    }

    private static String ritualApproveCoOwner(ServerPlayer player) {
        RealmRecord record = RealmSavedData.get(player.server).get(ritualWorld);
        if (record == null) return "界域记录丢失";
        return RealmCondensation.approveFor(player.server, record, CO_OWNER, true) ? null : "共有人同意夹具注入失败";
    }

    /** 凝结终态核对前先把界域拉回内存：实体要等区块加载后的下一个 tick 才进入世界。 */
    private static String ritualWake(ServerPlayer player) {
        RealmRecord record = RealmSavedData.get(player.server).get(ritualWorld);
        if (record == null) return "界域记录丢失";
        var runtime = RealmRuntime.get(player.server);
        ritualSlept = !runtime.active(record.dimension());
        runtime.wake(record, true);
        RealmCondensation.hostedIn(player.server, record);
        return null;
    }

    /** 凝结终态：成果唯一、重复请求同一 ID、收益绑定具体实例、托管实例逐件返还、世界冻结。 */
    private static String ritualVerify(ServerPlayer player) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        RealmRecord record = RealmSavedData.get(player.server).get(ritualWorld);
        if (record == null) return "界域记录丢失";
        var runtime = RealmRuntime.get(player.server);
        ManifestationLedger.Result result = data.manifestations().resultFor(record.dimension());
        ManifestationLedger.Receipt receipt = data.manifestations().receipt(ritualWorld);
        long results = data.manifestations().results().stream().filter(row -> row.realm().equals(record.dimension())).count();
        long receipts = data.manifestations().receipts().stream().filter(row -> row.order().equals(ritualWorld)).count();
        AutoShotSupport.check(PREFIX, "ritual_result_unique",
                result != null && receipt != null && results == 1 && receipts == 1 && receipt.result().equals(result.id()),
                "成果与凭据各只有一份：" + (result == null ? "无" : result.id().toString().substring(0, 8)));
        if (result == null || receipt == null) return "缺少成果或凭据";
        ritualResult = result.id();
        RealmCondensation.Outcome repeat = RealmCondensation.commit(player, record);
        AutoShotSupport.check(PREFIX, "ritual_repeat_same_result",
                repeat.ok() && result.id().equals(repeat.result()) && receipt.order().equals(repeat.receipt()),
                "重复请求返回同一成果 ID 与同一张凭据");
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification bound = own.getOwnedModification(ritualInstance);
        AutoShotSupport.check(PREFIX, "ritual_benefit_bound_instance",
                bound != null && "end_stone".equals(bound.worldPart()) && receipt.instance().equals(ritualInstance)
                        && receipt.beneficiary().equals(player.getUUID()) && receipt.ruleVersion() >= 1,
                "收益绑定到实例 " + ritualInstance.toString().substring(0, 8) + "（世界部分 "
                        + (bound == null ? "无" : bound.worldPart()) + "）");
        boolean slept = ritualSlept;
        runtime.wake(record, true);
        int remaining = RealmCondensation.hostedIn(player.server, record);
        ServerLevel realm = player.server.getLevel(record.key());
        java.util.Set<UUID> present = new java.util.HashSet<>();
        StringBuilder found = new StringBuilder();
        for (BodyHostEntity host : hostsIn(realm)) {
            present.add(host.getUUID());
            found.append(host.getUUID().toString(), 0, 4).append("@").append(host.blockPosition().toShortString()).append(" ");
        }
        boolean hostsPresent = ritualHostA != null && ritualHostB != null
                && present.contains(ritualHostA.getUUID()) && present.contains(ritualHostB.getUUID());
        boolean notRetired = ritualHostA != null && ritualHostB != null
                && !data.retiredHosts().contains(ritualHostA.getUUID())
                && !data.retiredHosts().contains(ritualHostB.getUUID());
        StringBuilder where = new StringBuilder();
        int accounted = 0;
        for (var entry : ritualExpected.entrySet()) {
            UUID slot = entry.getKey(), want = entry.getValue();
            boolean ok = want != null && (inboxHas(data, want, slot) || own.getOwnedModification(slot) != null);
            if (ok) accounted++;
            where.append(slot.toString(), 0, 4).append(ok ? "→已返还 " : "→未返还 ");
        }
        String report = RealmCondensation.lastReturn(record);
        boolean ritualReturned = ritualHostA != null && ritualHostB != null
                && report.contains(ritualHostA.getUUID().toString().substring(0, 8))
                && report.contains(ritualHostB.getUUID().toString().substring(0, 8))
                && report.contains(ritualExpected.size() + " 件实例");
        AutoShotSupport.check(PREFIX, "ritual_hosts_returned",
                accounted == ritualExpected.size() && ritualExpected.size() == ritualHosted
                        && inboxOf(data, player.getUUID()) == 2 && inboxOf(data, CO_OWNER) == 1
                        && notRetired && ritualReturned,
                "逐件核对 " + accounted + "／" + ritualExpected.size() + "；发起者收件箱 " + inboxOf(data, player.getUUID())
                        + "、共有人收件箱 " + inboxOf(data, CO_OWNER) + "；仪式回执[" + report + "]、未走死亡返还=" + notRetired
                        + "；提交后重载可见宿主 " + present.size() + " 个／剩余 " + remaining + " 件：" + where);
        AutoShotSupport.check(PREFIX, "ritual_world_frozen",
                data.dimension(record.dimension()).condensed() && !RealmGates.mayEnter(player, record.dimension())
                        && slept && data.extract(record.dimension(), player.getUUID(), IRON, "ritual-post", 64) == 0L,
                "凝结后禁止进入、停止产出，提交时已休眠=" + slept);
        AutoShotSupport.check(PREFIX, "ritual_gate_closed",
                !runtime.gates().holds(record.dimension()) && !runtime.returns().holds(record.dimension()),
                "仪式提交时关闭了界域门户");
        return null;
    }

    private static boolean inboxHas(ConquestSavedData data, UUID owner, UUID slot) {
        var inbox = data.returnedInstances().get(owner);
        return inbox != null && inbox.containsKey(slot);
    }

    private static int inboxTotal(ConquestSavedData data) {
        return data.returnedInstances().values().stream().mapToInt(java.util.Map::size).sum();
    }

    private static int inboxOf(ConquestSavedData data, UUID owner) {
        var inbox = data.returnedInstances().get(owner);
        return inbox == null ? 0 : inbox.size();
    }

    /** R3 夹具：两座可抽取世界（A 进世界改造界面，B 只做切换通道的对照）。 */
    private static String channelFixture(ServerPlayer player) {
        ConquestSavedData data = ledger();
        if (data == null) return "缺少服务端账本";
        RealmRecord record = RealmRuntime.get(player.server).create(player.getUUID(), OVERWORLD, RealmRecord.Kind.MANIFESTATION);
        channelWorld = record.id();
        channelA = record.dimension();
        channelB = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "realm/reserve-channel-b");
        for (ResourceLocation id : List.of(channelA, channelB)) {
            DimensionConquest dimension = data.dimension(id);
            dimension.bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
            dimension.registerReserves();
            for (int stage = 1; stage <= 3; stage++)
                if (!data.victory(id, stage, List.of(player.getUUID()))) return "抽取通道世界登记失败 " + id + " S" + stage;
        }
        WorldReserve.Pool pool = data.dimension(channelA).reserve().pool(ConquestCatalog.Category.COMMON);
        AutoShotSupport.check(PREFIX, "channel_fixture_ready",
                pool.initial() > 0 && data.dimension(channelA).heldUnits(player.getUUID()) == 1
                        && data.dimension(channelB).heldUnits(player.getUUID()) == 1,
                "抽取通道夹具：COMMON 初始 " + pool.initial() + "，两座世界各一份产权份额");
        return null;
    }

    /** 显式上限与窗口额度：上限内交付、超上限与超额度两条负向各自零发奖。 */
    private static String extractCap(ServerPlayer player) {
        UUID owner = player.getUUID();
        ConquestSavedData data = ledger();
        DimensionConquest dimension = data.known(channelA);
        WorldReserve.Pool pool = dimension.reserve().pool(ConquestCatalog.Category.COMMON);
        long deliveredBefore = pool.delivered();
        AutoShotSupport.check(PREFIX, "extract_requires_channel",
                data.pull(channelA, owner, IRON, 64L) == 0L && pool.delivered() == deliveredBefore
                        && "unbound".equals(data.channelState(owner).refusal()),
                "未绑定抽取通道时拒绝抽取：" + data.channelState(owner).detail());
        AutoShotSupport.check(PREFIX, "channel_bind_first",
                data.bindChannel(owner, channelA) && channelA.equals(data.channel(owner)),
                "抽取通道先绑定到夹具世界");
        long accountBefore = data.account(owner).count(IRON);
        long granted = data.pull(channelA, owner, IRON, ConquestSavedData.EXTRACT_LIMIT);
        AutoShotSupport.check(PREFIX, "extract_within_limit_delivers",
                granted == ConquestSavedData.EXTRACT_LIMIT
                        && data.account(owner).count(IRON) == accountBefore + granted,
                "上限内抽取交付 " + granted + " 份并进入账户");
        long delivered = pool.delivered(), account = data.account(owner).count(IRON);
        long over = data.pull(channelA, owner, IRON, ConquestSavedData.EXTRACT_LIMIT + 1L);
        AutoShotSupport.check(PREFIX, "extract_over_limit_rejected",
                over == 0L && pool.delivered() == delivered && data.account(owner).count(IRON) == account
                        && "over_limit".equals(data.channelState(owner).refusal())
                        && !data.channelState(owner).detail().isEmpty(),
                "超上限请求（" + (ConquestSavedData.EXTRACT_LIMIT + 1L) + " > " + ConquestSavedData.EXTRACT_LIMIT
                        + "）整单拒绝、零发奖：理由 " + data.channelState(owner).detail());
        long control = data.pull(channelA, owner, IRON, 64L);
        AutoShotSupport.check(PREFIX, "extract_within_limit_still_delivers",
                control == 64L, "同世界同材料的上限内请求仍交付 " + control + " 份（拒绝来自上限，不是空池）");
        for (int i = 0; i < 8 && data.channelState(owner).used() < ConquestSavedData.EXTRACT_WINDOW_QUOTA; i++) {
            long need = ConquestSavedData.EXTRACT_WINDOW_QUOTA - data.channelState(owner).used();
            data.pull(channelA, owner, IRON, Math.min(need, ConquestSavedData.EXTRACT_LIMIT));
        }
        long quotaDelivered = pool.delivered(), quotaAccount = data.account(owner).count(IRON);
        long quotaRefusal = data.pull(channelA, owner, IRON, 64L);
        AutoShotSupport.check(PREFIX, "extract_quota_rejected",
                data.channelState(owner).used() == ConquestSavedData.EXTRACT_WINDOW_QUOTA
                        && quotaRefusal == 0L && pool.delivered() == quotaDelivered
                        && data.account(owner).count(IRON) == quotaAccount
                        && "quota".equals(data.channelState(owner).refusal()),
                "本窗额度用满后拒绝：" + data.channelState(owner).detail());
        for (int i = 0; i < ConquestSavedData.EXTRACT_WINDOW_TICKS + 20; i++) data.tick(Set.of(owner));
        long refreshed = data.pull(channelA, owner, IRON, 64L);
        AutoShotSupport.check(PREFIX, "extract_quota_refreshes",
                refreshed == 64L, "模拟时钟走完一窗后额度恢复，交付 " + refreshed + " 份");
        AutoShotSupport.check(PREFIX, "conserved_after_channel_extract", pool.conserved() == pool.initial(),
                "抽取通道交付与额度拒绝之后恒等式成立");
        return null;
    }

    /** 切换通道：先结清旧世界未结算的分段，重复切换与重复结算都不再发奖。 */
    private static String channelSwitch(ServerPlayer player) {
        UUID owner = player.getUUID();
        ConquestSavedData data = ledger();
        DimensionConquest a = data.known(channelA);
        WorldReserve.Pool pool = a.reserve().pool(ConquestCatalog.Category.COMMON);
        data.settleAll();
        long deliveredPre = pool.delivered(), accountPre = data.account(owner).count(IRON);
        long pulled = data.pull(channelA, owner, IRON, 64L);
        long deliveredPostPull = pool.delivered(), accountPostPull = data.account(owner).count(IRON);
        AutoShotSupport.check(PREFIX, "channel_switch_keeps_pulled_share",
                pulled == 64L && pulled == deliveredPostPull - deliveredPre && accountPostPull == accountPre + pulled,
                "已抽的 " + pulled + " 份在储量里只记一次并进入账户");
        long pending = advancePending(data, owner, a, 90);
        long deliveredBeforeSwitch = pool.delivered(), accountBeforeSwitch = data.account(owner).count(IRON);
        boolean switched = data.bindChannel(owner, channelB);
        long settled = pool.delivered() - deliveredBeforeSwitch;
        long credited = data.account(owner).count(IRON) - accountBeforeSwitch;
        AutoShotSupport.check(PREFIX, "channel_switch_settles_before_switch",
                switched && pending > 0L && settled > 0L && credited > 0L && a.lastSettlement() == data.clock()
                        && channelB.equals(data.channel(owner)),
                "换世界前先结清旧世界 " + settled + " 份（账户 +" + credited + "），lastSettlement 追平时钟");
        long deliveredAfterSwitch = pool.delivered();
        data.settle(a);
        data.bindChannel(owner, channelB);
        AutoShotSupport.check(PREFIX, "channel_switch_no_double_award",
                pool.delivered() == deliveredAfterSwitch && a.lastSettlement() == data.clock(),
                "重复切换与重复结算不再发奖，已交付停在 " + deliveredAfterSwitch);
        AutoShotSupport.check(PREFIX, "channel_switch_keeps_pulled_share_after",
                data.account(owner).count(IRON) >= accountPostPull,
                "已抽的 " + pulled + " 份在切换后仍留在账户，不被吞回");
        return null;
    }

    /** 无人在线的窗口：时钟冻结、读数零差异、边界只结清停机前分段一次且不补算墙钟。 */
    private static String offlineWindow(ServerPlayer player) {
        UUID owner = player.getUUID();
        ConquestSavedData data = ledger();
        DimensionConquest a = data.known(channelA);
        WorldReserve.Pool pool = a.reserve().pool(ConquestCatalog.Category.COMMON);
        data.settleAll();
        long pending = advancePending(data, owner, a, 70);
        long clockBefore = data.clock(), deliveredBefore = pool.delivered(), remainingBefore = pool.remaining();
        long conservedBefore = pool.conserved(), windowsBefore = data.offlineWindows(), ticksBefore = data.offlineTicks();
        for (int i = 0; i < 37; i++) data.tick(Set.of());
        AutoShotSupport.check(PREFIX, "offline_window_zero_difference",
                pending > 0L && data.clock() == clockBefore && pool.delivered() == deliveredBefore
                        && pool.remaining() == remainingBefore && pool.conserved() == conservedBefore,
                "离线窗口内模拟时钟与储量零差异：clock 停在 " + clockBefore + "，剩余 " + remainingBefore);
        AutoShotSupport.check(PREFIX, "offline_window_recorded",
                data.offlineWindows() == windowsBefore + 1 && data.offlineTicks() == ticksBefore + 37
                        && data.offlineOpen(),
                "窗口记入账本：第 " + data.offlineWindows() + " 个窗口、暂停 " + data.offlineTicks() + " 刻");
        long banked = data.closeOfflineWindow(), settledA = pool.delivered() - deliveredBefore;
        AutoShotSupport.check(PREFIX, "offline_boundary_settles_pending_once",
                settledA > 0L && banked >= settledA && a.lastSettlement() == data.clock()
                        && pool.conserved() == pool.initial(),
                "窗口边界结清停机前未结算的分段：世界 A +" + settledA + " 份，全账本 +" + banked + " 份");
        long afterClose = pool.delivered();
        AutoShotSupport.check(PREFIX, "offline_settle_idempotent",
                data.closeOfflineWindow() == 0L && pool.delivered() == afterClose,
                "同一离线窗口重复结算不再发奖（幂等）");
        data.tick(Set.of(owner));
        AutoShotSupport.check(PREFIX, "offline_resumes_without_catch_up",
                data.clock() == clockBefore + 1L && !data.offlineOpen(),
                "恢复后只走 1 刻、不补算停机期间：时钟 " + clockBefore + " → " + data.clock());
        return null;
    }

    /** 推进模拟时钟直到该世界留下未结算分段，返回该分段长度。 */
    private static long advancePending(ConquestSavedData data, UUID owner, DimensionConquest dimension, int ticks) {
        for (int i = 0; i < ticks; i++) data.tick(Set.of(owner));
        for (int i = 0; i < 260 && data.clock() - dimension.lastSettlement() <= 0L; i++) data.tick(Set.of(owner));
        return data.clock() - dimension.lastSettlement();
    }

    /** 界面真点击之后再用原始包发一次超上限请求：账本零发奖、理由已留在快照里。 */
    private static String extractOverLimitNoPayout(ServerPlayer player) {
        ConquestSavedData data = ledger();
        DimensionConquest dimension = data.known(channelA);
        WorldReserve.Pool pool = dimension.reserve().pool(ConquestCatalog.Category.COMMON);
        long delivered = pool.delivered(), account = data.account(player.getUUID()).count(IRON);
        long refused = data.pull(channelA, player.getUUID(), IRON, ConquestSavedData.EXTRACT_LIMIT + 1L);
        AutoShotSupport.check(PREFIX, "extract_over_limit_no_payout",
                refused == 0L && pool.delivered() == delivered && data.account(player.getUUID()).count(IRON) == account
                        && pool.conserved() == pool.initial(),
                "原始包超上限请求零发奖、储量与账户不变，恒等式成立");
        return null;
    }

    private static CompoundTag reserveState() {
        return ClientRealmState.get().getCompound("Selected").getCompound("Reserve");
    }

    private static CompoundTag extractState() {
        return ClientRealmState.get().getCompound("Selected").getCompound("Extract");
    }

    private static CompoundTag condenseState() { return ClientRealmState.get().getCompound("Condense"); }

    private static boolean checkOk(CompoundTag state, String key) {
        for (Tag entry : state.getList("Checks", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (row.getString("Key").equals(key)) return row.getBoolean("Ok");
        }
        return false;
    }

    private static String checkDetail(CompoundTag state, String key) {
        for (Tag entry : state.getList("Checks", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (row.getString("Key").equals(key)) return row.getString("Detail");
        }
        return "";
    }

    /** 真实点击：按可翻译键找到界面控件，把这一击交给界面的输入分发。 */
    private static boolean clickTranslatable(Minecraft mc, String key) {
        if (mc.screen == null) return false;
        for (var child : mc.screen.children()) {
            if (child instanceof Button button
                    && button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                    && text.getKey().equals(key)) {
                mc.screen.mouseClicked(button.getX() + button.getWidth() / 2.0,
                        button.getY() + button.getHeight() / 2.0, 0);
                return true;
            }
        }
        return false;
    }

    /** 只查控件是否真的可见可点（用于「只在池多于一屏时才出现」这类按钮）。 */
    private static boolean visibleTranslatable(Minecraft mc, String key) {
        if (mc.screen == null) return false;
        for (var child : mc.screen.children()) {
            if (child instanceof Button button
                    && button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                    && text.getKey().equals(key)) return button.visible && button.active;
        }
        return false;
    }

    private static void fail(Minecraft mc, String message) {
        done = true; AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
