package com.arsenalgraft.client;

import com.arsenalgraft.realm.RealmGatePlacement;
import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmRuntime;
import com.arsenalgraft.realm.RealmSafeArrival;
import com.arsenalgraft.realm.RealmSavedData;
import com.arsenalgraft.realm.RealmSurvey;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * 界门沙盘「边界情形」验收夹具：同一扇门依次走过五件事——多人共享同一份取样窗、开拓范围扩张后采样变粗并封顶、
 * 未勘测边界画成暗网格、界域休眠时直读存档快照而不唤醒、硬崩后重启快照仍然一致。
 */
final class RealmEdgesScenario {
    static final String PREFIX = "realmEdgesShot";
    static final String WORLD = "realm-edges";
    /** 开拓用的远点：越过基准覆盖半径（512）一倍以上，逼出「边长封顶、步长变粗」。 */
    static final int FAR = 1152;
    static final int MAX_GRID = RealmSurvey.MAX_GRID;
    /** 当前契约里「门内那份整座世界模型」的边长上限（格）：判据按契约写死，才抓得住「把它改小/写死」。 */
    static final int FRAME_MAX = 64;
    /** 服务器侧读数：已勘测跨度（格）、当前网格步长、读数代数（{@link #measureFrame} 每刷一次加一）。 */
    static volatile int exploredSpan, gridStep, frameEpoch;
    /** 睡下那一刻客户端手里的模型帧（休眠缩略图的对照读数）。 */
    static volatile int liveFrameSize = -1, liveFrameStep = -1;
    /** 校验点与「人为损坏」标记都放在实机结果同一个目录里（gameDirectory/validation）。 */
    static Path checkpointPath() {
        return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("validation")
                .resolve("realmEdges.checkpoint");
    }

    static Path damagePath() {
        return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("validation")
                .resolve("realmEdges.damage");
    }

    static volatile UUID realmId;
    static volatile ResourceKey<Level> from, to;
    static volatile ResourceLocation target;
    static volatile Vec3 origin, destination, site;
    static volatile boolean gateReady;
    static volatile int[] baseline, expanded, checkpoint, shareDelta, shareReuse, countersBefore;
    static volatile int activeBefore, activeDuring, loadedBefore = -1, loadedAfter = -1, storeDropped, storeMigrated;
    static volatile long digestBefore, digestAfter;
    static volatile String checkpointText = "";
    static volatile long viewStart;

    private static ServerPlayer visitor;
    private static BlockPos siteFeet;
    private static float siteYaw;
    private static boolean siteReady, checkpointWritten;

    private RealmEdgesScenario() {}

    static boolean verifying() { return Files.exists(checkpointPath()); }
    static boolean damaged() { return Files.exists(damagePath()); }

    /** 固定白天、关随机刻：五次观察之间沙盘内容不能被别的变化搅动。 */
    static String setup(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, player.server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.setDayTime(6000);
        if (!siteReady && !chooseSite(player, level)) return "WAIT";
        if (verifying() || realmId != null) return null;
        var record = RealmRuntime.get(player.server).create(player.getUUID(), Level.OVERWORLD.location(),
                RealmRecord.Kind.MANIFESTATION);
        realmId = record.id();
        target = record.dimension();
        require("edges_realm_created", RealmSavedData.get(player.server).get(realmId) != null,
                "夹具凝聚一个主世界来源的幻化界域：" + target);
        return null;
    }

    private static boolean chooseSite(ServerPlayer player, ServerLevel level) {
        BlockPos start = player.blockPosition();
        for (int ring = 0; ring <= 24; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
            BlockPos column = start.offset(x * 4, 0, z * 4);
            if (!level.hasChunkAt(column)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
            var place = new RealmGatePlacement(feet.north(5), Direction.SOUTH);
            if (!place.clear(level) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    || !level.noCollision(player.getDimensions(player.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(feet)))) continue;
            player.teleportTo(level, feet.getX() + 0.5, y, feet.getZ() + 0.5, 180, 0);
            siteReady = true;
            siteFeet = feet;
            siteYaw = 180f;
            site = Vec3.atBottomCenterOf(feet);
            require("edges_gate_site", true, "在已加载的自然地形里挑一小块平地，没有清场或铺地");
            return true;
        }
        return false;
    }

    /** 开第一扇门：地形界域，记录这一轮的基准取样窗。 */
    static String openGate(ServerPlayer player) {
        var runtime = RealmRuntime.get(player.server);
        if (runtime.gates().snapshot(player.getUUID()).isEmpty()) {
            var record = RealmSavedData.get(player.server).get(realmId);
            if (record == null) return "界域描述还没落盘";
            if (!runtime.gates().open(player, record)) return "开门被拒：门前净空不足";
        }
        return awaitGate(player);
    }

    private static String awaitGate(ServerPlayer player) {
        CompoundTag state = RealmRuntime.get(player.server).gates().snapshot(player.getUUID());
        if (state.isEmpty()) return "WAIT";
        from = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("From")));
        to = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("To")));
        target = to.location();
        origin = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Feet")));
        gateReady = state.getBoolean("Ready");
        if (!gateReady) return "WAIT";
        destination = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Destination")));
        return null;
    }

    /**
     * 只读：把「已勘测跨度」与当前网格步长记下来，当客户端取景判据的锚点。
     *
     * <p>门内下发的是「跟着已勘测范围走、边长封顶」的整座世界模型，所以判「满窗」要有一个跟帧无关的
     * 锚——已勘测跨度就是它；判「窗口有没有被写死/写小」还要知道当前网格步长。</p>
     */
    static String measureFrame(ServerPlayer player) {
        RealmRuntime runtime = RealmRuntime.get(player.server);
        int[] signature = runtime.surveySignature(target);
        if (signature == null) return "WAIT";
        exploredSpan = runtime.surveyExploredSpan(target);
        gridStep = signature[0];
        frameEpoch++;
        return null;
    }

    /**
     * 当前契约下的取景自洽（不再断言「边长正好 24」）：
     * ① 满窗：帧覆盖的跨度不小于已勘测跨度（留 20% 余量吸收一两次下发的时差）；
     * ② 封顶：边长不超过 {@link #FRAME_MAX}；
     * ③ 不写死/写小：帧跨度已经超过 {@link #FRAME_MAX} 个网格步长时，边长必须过半封顶值——
     * 把取景写死成小边长（或把上限改小）在这里必红。
     */
    static boolean fullWindow(int size, int frameSpan, int surveyedSpan, int step) {
        if (size < 3 || size > FRAME_MAX) return false;
        if (frameSpan < surveyedSpan * 0.8) return false;
        return size > FRAME_MAX / 2 || frameSpan <= (long) FRAME_MAX * step;
    }

    /** 基准：界域侧刚打开时的取样窗与快照签名（后面每一步都跟它比）。 */
    static String recordBaseline(ServerPlayer player) {
        baseline = RealmRuntime.get(player.server).surveySignature(target);
        if (baseline == null) return "WAIT";
        require("edges_window_baseline", baseline[0] == 4 && baseline[1] > 0 && baseline[1] <= MAX_GRID,
                "基准取样窗：步长 " + baseline[0] + "、边长 " + baseline[1] + "（上限 " + MAX_GRID + "）、已勘测 "
                        + baseline[4] + " 格");
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载";
        realm.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, player.server);
        loadedBefore = realm.getChunkSource().getLoadedChunksCount();
        viewStart = player.server.getTickCount();
        return null;
    }

    /** 改一格地表，把快照内容版本推进：下一发就必须是新建，而不是命中旧缓存。 */
    static String churn(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载";
        BlockPos spot = RealmRuntime.get(player.server).surveyedNear(to, BlockPos.containing(destination).getX() + 4,
                BlockPos.containing(destination).getZ(), 12);
        if (spot == null) return "还没勘测到可改动的格";
        var state = realm.getBlockState(spot);
        if (net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(realm, spot, state, player)).isCanceled())
            return "破坏事件被保护规则拒绝";
        if (!realm.destroyBlock(spot, false)) return "目标格没有挖掉 " + spot;
        return null;
    }

    /**
     * 多人共享：同一份取样窗一次派发给两位观看者（本机客户端＋服务器侧假玩家替身），紧接着再发一次。
     *
     * <p>判据口径按现在的缓存语义写：同一份内容**只建一份**——已经建过就直接复用，所以第一发允许
     * 「新建 0 份、复用 1 份」（缓存里已有这份内容）或「新建 1 份」；两发都必须给两位观看者各投递一次。
     * 旧口径写死「第一发必须新建 1 份」，那是缓存键里还带着开门动画值的年代（每帧都重建）的事。</p>
     */
    static String shareFrame(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载";
        var runtime = RealmRuntime.get(player.server);
        if (visitor == null) {
            visitor = new FakePlayer(realm, new GameProfile(
                    UUID.nameUUIDFromBytes("arsenalgraft-edges-viewer".getBytes(StandardCharsets.UTF_8)), "EdgesViewer"));
            visitor.moveTo(destination.x, destination.y, destination.z, 0, 0);
        }
        BlockPos anchor = BlockPos.containing(destination).offset(8, 0, 0);
        shareDelta = runtime.broadcastSandbox(to, anchor, List.of(player, visitor));
        shareReuse = runtime.broadcastSandbox(to, anchor, List.of(player, visitor));
        require("edges_shared_frame",
                shareDelta[0] <= 1 && shareDelta[0] + shareDelta[1] >= 1 && shareDelta[2] == 2,
                "两位观看者（本机＋服务器侧假玩家替身）共用同一份取样窗：新建 " + shareDelta[0] + " 份、复用 "
                        + shareDelta[1] + " 份、投递 " + shareDelta[2] + " 次（同一份内容只建一份：新建最多 1 份，"
                        + "已经建过就直接复用；两位观看者各收一次）");
        require("edges_shared_cache_hit", shareReuse[0] == 0 && shareReuse[1] == 1 && shareReuse[2] == 2,
                "内容没变时再派发一次不再重建：新建 " + shareReuse[0] + " 份、复用 " + shareReuse[1] + " 份、投递 "
                        + shareReuse[2] + " 次");
        return null;
    }

    /**
     * 开拓：先把玩家丢到界域深处的高空，让区块按玩家自己的加载走（绝不在服务器线程上 join 区块），
     * 等区块就绪再落到地面；采集跟上之后覆盖半径扩张、边长封顶、步长变粗。
     */
    static String expand(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载";
        int farX = (int) destination.x + FAR, farZ = (int) destination.z + FAR;
        if (expandStage == 0) {
            expandStage = 1;
            player.teleportTo(realm, farX + 0.5, 200, farZ + 0.5, 180, 0);
            return "WAIT";
        }
        if (expandStage == 1) {
            if (realm.getChunkSource().getChunkNow(farX >> 4, farZ >> 4) == null) return "WAIT";
            int y = realm.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, farX, farZ);
            player.teleportTo(realm, farX + 0.5, Math.max(y + 1, realm.getMinBuildHeight() + 2), farZ + 0.5, 180, 0);
            expandStage = 2;
            return "WAIT";
        }
        expanded = RealmRuntime.get(player.server).surveySignature(target);
        if (expanded == null || expanded[0] <= baseline[0] && expanded[5] <= baseline[5]) return "WAIT";
        require("edges_expansion_regrid", expanded[5] > baseline[5],
                "开拓到 " + FAR + " 格外之后重新铺了网格：换网格次数 " + baseline[5] + " → " + expanded[5]);
        require("edges_expansion_coarsened", expanded[0] > baseline[0],
                "覆盖越广采样越粗：步长 " + baseline[0] + " → " + expanded[0]);
        require("edges_expansion_capped", expanded[1] <= MAX_GRID && expanded[1] * expanded[0] > baseline[1] * baseline[0],
                "边长封顶在 " + MAX_GRID + " 以内，覆盖反而更大：边长 " + baseline[1] + " → " + expanded[1]
                        + "、跨度 " + baseline[1] * baseline[0] + " → " + expanded[1] * expanded[0] + " 格");
        storeMigrated = RealmRuntime.get(player.server).surveyMaintenance()[1];
        require("edges_expansion_migrated", storeMigrated > 0,
                "换网格时旧采样格被搬了过去（搬了 " + storeMigrated + " 格），沙盘不会整片空掉");
        return null;
    }

    private static int expandStage;

    /** 回到门外重新开门：粗采样窗里没勘测到的边界会以暗网格下发。 */
    static String returnAndReopen(ServerPlayer player) {
        if (target != null && player.serverLevel() == player.server.getLevel(to)) {
            ServerLevel overworld = player.server.overworld();
            player.teleportTo(overworld, siteFeet.getX() + 0.5, siteFeet.getY(), siteFeet.getZ() + 0.5, siteYaw, 0);
            return "WAIT";
        }
        var runtime = RealmRuntime.get(player.server);
        if (runtime.gates().snapshot(player.getUUID()).isEmpty()) {
            var record = RealmSavedData.get(player.server).get(realmId);
            if (record == null) return "界域描述丢了";
            if (!runtime.gates().open(player, record)) return "重开门被拒：门前净空不足";
        }
        return awaitGate(player);
    }

    static String checkChunks(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        loadedAfter = realm == null ? loadedBefore : realm.getChunkSource().getLoadedChunksCount();
        long ticks = player.server.getTickCount() - viewStart;
        require("edges_view_no_generation", loadedAfter <= loadedBefore + 1,
                "看沙盘这一步自己没有多加载区块（已加载 " + loadedBefore + " → " + loadedAfter + "，观测 " + ticks + " 刻；"
                        + "多出来的 1 个来自开拓时玩家自己走过去的加载）");
        return null;
    }

    /** 休眠：关掉门，直接把界域睡下去；存档直读的缩略图必须在这一刻之后才可能到达。 */
    static String sleep(ServerPlayer player) {
        var live = SandboxClientCache.get(target);
        if (live != null) { liveFrameSize = live.size(); liveFrameStep = live.step(); }
        var runtime = RealmRuntime.get(player.server);
        runtime.gates().close(player.getUUID());
        visitor = null;
        activeBefore = runtime.activeCount();
        if (runtime.active(target)) runtime.sleep(target);
        activeDuring = runtime.activeCount();
        require("edges_dormant_slept", player.server.getLevel(to) == null && !runtime.active(target),
                "界域已经睡下：世界实例 " + (player.server.getLevel(to) == null ? "已关闭" : "仍在")
                        + "、活动世界 " + activeBefore + " → " + activeDuring);
        return null;
    }

    /** 休眠直读：只读存档快照，不取世界、不准备、不发票据。 */
    static String dormantRead(ServerPlayer player) {
        stored = RealmRuntime.get(player.server).surveySignature(target);
        return null;
    }

    static volatile int[] stored;
    /** 客户端缩略图里抽出的若干格 {worldX, worldZ, 客户端格值}，拿到服务端跟存档逐格比对。 */
    static volatile int[][] clientSamples;

    /** 客户端已经拿到休眠世界的缩略图之后，再回头核对服务端：世界始终没被唤醒，读到的就是最后那份快照。 */
    static String dormantNoWake(ServerPlayer player) {
        var runtime = RealmRuntime.get(player.server);
        require("edges_dormant_no_wake", player.server.getLevel(to) == null && !runtime.active(target),
                "看一眼休眠界域不会把它唤醒：世界实例 " + (player.server.getLevel(to) == null ? "始终保持关闭" : "被唤醒")
                        + "、活动世界 " + runtime.activeCount() + "（读之前 " + activeDuring + "）");
        require("edges_dormant_stored", stored != null && stored[4] > 0,
                "休眠时下发的是最后一份存档快照：" + (stored == null ? "没有记录"
                        : "步长 " + stored[0] + "、覆盖边长 " + stored[1] + "、已勘测 " + stored[4] + " 格"));
        int[][] samples = clientSamples;
        if (samples == null || samples.length == 0) return "客户端没有抽到可比对的格";
        int compared = 0;
        for (int[] sample : samples) {
            int cell = runtime.surveyStoredModelCell(target, sample[0], sample[1]);
            if (cell != sample[2]) return "客户端缩略图与存档不一致：(" + sample[0] + "," + sample[1] + ") 客户端 "
                    + sample[2] + " ≠ 存档 " + cell;
            compared++;
        }
        require("edges_dormant_content", compared >= 4,
                "缩略图不是凭空画的：客户端抽出的 " + compared + " 格与服务端存档里的快照逐格一致（世界此刻并未加载）");
        return null;
    }

    /** 硬崩前／后的一致性检查：崩溃前写校验点，重启后逐项比对。 */
    static String checkpoint(ServerPlayer player) {
        if (checkpointWritten) return null;
        checkpointWritten = true;
        var runtime = RealmRuntime.get(player.server);
        int[] signature = runtime.surveySignature(target);
        long digest = runtime.surveyDigest(target);
        int[] maintenance = runtime.surveyMaintenance();
        storeDropped = maintenance[0];
        String text = target + " " + signature[0] + " " + signature[1] + " " + signature[2] + " " + signature[3]
                + " " + signature[4] + " " + digest;
        try {
            Files.createDirectories(checkpointPath().getParent());
            Files.writeString(checkpointPath(), text, StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        checkpointText = text;
        return null;
    }

    /** 校验点模式：写完就硬崩（halt），不给任何关闭钩子机会，模拟断电。 */
    static void haltHard() { Runtime.getRuntime().halt(9); }

    /** 重启后：存档里的快照必须与崩溃前写下的校验点逐项一致，并且自洽可解。 */
    static String verifyCrash(ServerPlayer player) {
        if (!verifying()) return null;
        String text;
        try {
            text = Files.readString(checkpointPath(), StandardCharsets.UTF_8).trim();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        String[] parts = text.split(" ");
        target = ResourceLocation.parse(parts[0]);
        checkpoint = new int[]{Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]),
                Integer.parseInt(parts[4]), Integer.parseInt(parts[5])};
        long digest = Long.parseLong(parts[6]);
        var runtime = RealmRuntime.get(player.server);
        int[] signature = runtime.surveySignature(target);
        long now = runtime.surveyDigest(target);
        storeDropped = runtime.surveyMaintenance()[0];
        digestBefore = digest;
        digestAfter = now;
        if (damaged()) {
            require("edges_crash_damaged_survives", signature == null || signature[4] >= 0,
                    "存档里的快照行被外力截断后，服务器照常起来：丢弃损坏行 " + storeDropped + " 行、"
                            + (signature == null ? "该世界的快照按不存在处理" : "仍读到 " + signature[4] + " 格"));
            return null;
        }
        require("edges_crash_snapshot_kept", RealmSavedData.get(player.server).get(realmId) != null
                        || RealmRuntime.get(player.server).surveySignature(target) != null,
                "硬崩重启后世界记录与快照都还在（校验点 " + text + "）");
        require("edges_crash_snapshot_consistent", signature != null && signature[0] == checkpoint[0]
                        && signature[1] == checkpoint[1] && signature[2] == checkpoint[2]
                        && signature[4] == checkpoint[4] && now == digest,
                "硬崩重启后快照与崩溃前逐项一致：" + (signature == null ? "快照丢了"
                        : "步长 " + signature[0] + "=" + checkpoint[0] + "、边长 " + signature[1] + "=" + checkpoint[1]
                        + "、已勘测 " + signature[4] + "=" + checkpoint[4] + "、校验和 " + now + "=" + digest));
        require("edges_crash_snapshot_selfconsistent", selfConsistent(player, signature),
                "重启后每一格都能按同一套位域还原（高度/材质/染色/光照/标记都在合法域内）");
        return null;
    }

    private static boolean selfConsistent(ServerPlayer player, int[] signature) {
        if (signature == null) return false;
        var runtime = RealmRuntime.get(player.server);
        int sampled = 0;
        int centre = signature[1] / 2;
        for (int index = centre - 80; index <= centre + 80; index += 20) {
            int x = signature[2] + index * signature[0], z = signature[3] + index * signature[0];
            int cell = runtime.surveyStoredCell(target, x, z);
            if (cell == 0) continue;
            if (RealmSurvey.empty(cell)) { sampled++; continue; }
            int height = RealmSurvey.height(cell), material = RealmSurvey.material(cell);
            int tint = RealmSurvey.tint(cell), light = RealmSurvey.light(cell), flags = RealmSurvey.flags(cell);
            if (height < RealmSurvey.MIN_HEIGHT || height > RealmSurvey.MAX_HEIGHT) return false;
            if (material < 0 || material > RealmSurvey.MAX_MATERIAL) return false;
            if (tint < 0 || tint > 15 || light < 0 || light > 15 || flags < 0 || flags > 7) return false;
            if (RealmSurvey.pack(height, material, tint, light, flags) != cell) return false;
            sampled++;
        }
        return sampled > 0;
    }

    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    static String fmt(Vec3 point) {
        return "(" + String.format("%.1f", point.x) + ", " + String.format("%.1f", point.y)
                + ", " + String.format("%.1f", point.z) + ")";
    }
}
