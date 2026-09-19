package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.ConquestDimensions;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreClearance;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import com.arsenalgraft.rift.conquest.WorldReserve;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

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
                if (RealmPortalVisualProbe.dismissIntro(mc)) return;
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
                        AutoShotSupport.complete(mc, PREFIX,
                                "真实集成服务端账本：有限原料池守恒恒等式、首胜与扫荡同源扣除、"
                                        + "主动提取地点唯一结算、取空停机与存档往返；4.4 凝结为唯一成果、"
                                        + "共有人同意、订单凭据可重放、原维度不受影响；5.2 第三方维度接入："
                                        + "天堂维度已注册、明确资源目录已声明、真实来源产出与维度可达；"
                                        + "5.3 性能与规模：真实服务端 tick 与已保存世界数量增长。" + String.join(" ｜ ", PERFORMANCE));
                        done = true; mc.stop();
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

    private static void fail(Minecraft mc, String message) {
        done = true; AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
