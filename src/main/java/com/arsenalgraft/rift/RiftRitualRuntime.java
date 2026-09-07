package com.arsenalgraft.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.SyncRiftRitualStatePacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-side truth source for the first rift ritual implementation. */
public final class RiftRitualRuntime {
    private static final String BACKLASH_ATTACKER_TAG = ArsenalGraft.MODID + "_rift_autoshot_backlash";
    private static final int ALTAR_SCAN_RADIUS = 16;
    private static final int AUTOSHOT_ALTAR_X_OFFSET = 0;
    private static final int AUTOSHOT_ALTAR_Z_OFFSET = 16;
    private static final int BACKLASH_HIT_COOLDOWN_TICKS = 24;
    private static final int RECENT_HIT_TICKS = 34;
    /** 维度反击波次的生成间隔(约 10 秒),避免一波没清就刷下一波刷爆据点。 */
    private static final int BACKLASH_SPAWN_INTERVAL_TICKS = 200;
    /** 反击波次的生成半径(祭坛边缘,walk 进 3.35 格判定圈后被计入压力)。 */
    private static final double BACKLASH_SPAWN_RADIUS = 7.0D;
    private static final double BACKLASH_ATTACK_RADIUS = 3.35D;
    private static final float BACKLASH_INTERRUPT_DAMAGE = 0.62F;
    private static final float MAINTAIN_REPAIR = 0.54F;
    private static final int MAINTENANCE_RECONNECT_TICKS = 44;
    private static final int VESSEL_EXPOSURE_TICKS = 90;
    private static final float VESSEL_CLAIM_FILL = 0.24F;
    private static final float VESSEL_OPEN_DAMAGE = 0.08F;
    private static final int GOVERNOR_STABILIZE_TICKS = 100;
    private static final double GOVERNOR_STABILIZE_PRESSURE = 4.0D;
    private static final float GOVERNOR_STABILIZE_REPAIR = 0.22F;
    /** 锚点扫不到祭坛后的重扫冷却:范围扫描约 1.2 万次方块查询,不能每 tick 空转。 */
    static final int ALTAR_RESCAN_COOLDOWN_TICKS = 40;
    /** RETURNING 至少可见这么久再判定归还完成,避免空仪式瞬间收尾。 */
    static final int RETURN_COMPLETE_MIN_TICKS = 40;
    /** 仪式条目周期落盘间隔(约 10 秒),崩服时的最大进度回退。 */
    private static final int PERSIST_INTERVAL_TICKS = 200;
    private static final Map<UUID, RuntimeEntry> ENTRIES = new ConcurrentHashMap<>();

    private RiftRitualRuntime() {
    }

    public static RiftRitualState current(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        return entry == null ? RiftRitualState.inactive(player.level().dimension().location()) : entry.state;
    }

    /**
     * 启动镇守仪式。祭坛核心是唯一硬要求(无锚点=拒绝);外设走软数值,缺件时抽取慢、
     * 反击猛,但不阻止启动。方法名保留 demo 字样以兼容既有调用方与验收流程。
     */
    public static RiftRitualState startDemo(ServerPlayer player, RiftRitualRoute route) {
        RuntimeEntry previous = ENTRIES.get(player.getUUID());
        if (previous != null && !previous.inAltarDimension(player)) {
            return wrongDimension(player, previous);
        }
        BlockPos altar = findAltar(player.serverLevel(), player.blockPosition());
        if (altar == null) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_altar")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState state = current(player);
            sync(player, state);
            return state;
        }
        if (previous != null && (previous.phase == RiftRitualPhase.RETURNING
                || !sameAltar(previous.dimensionKey, previous.altarPos(),
                        player.level().dimension().location(), altar))) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_return_before_restart")
                    .withStyle(ChatFormatting.YELLOW), true);
            sync(player, previous.state);
            return previous.state;
        }
        if (previous != null && previous.altarDamage >= BACKLASH_INTERRUPT_DAMAGE) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_repair_before_restart")
                    .withStyle(ChatFormatting.YELLOW), true);
            sync(player, previous.recompute());
            return previous.state;
        }
        RuntimeEntry entry = new RuntimeEntry(route, RiftRitualPhase.PRIMING,
                player.level().dimension().location(), altar);
        if (previous != null) {
            entry.extractionNodes.putAll(previous.extractionNodes);
            // 同一祭坛重开不清账:已收取量和祭坛损伤都继承。否则「开→等→领→重开」
            // 可以绕开反击威胁和维护台无限刷取,重启本身成了最优解。
            // 清账的唯一途径是 RETURNING 把地形还回去(见 completeReturn)。
            entry.vesselClaimedFill = previous.vesselClaimedFill;
            entry.altarDamage = previous.altarDamage;
        }
        ENTRIES.put(player.getUUID(), entry);
        entry.refreshDeployedHosts(player.serverLevel());
        sync(player, entry.recompute());
        persist(player);
        return entry.state;
    }

    public static RiftRitualState setPhase(ServerPlayer player, RiftRitualPhase phase) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        // 与 maintain/claimVessel 一致:没有活动仪式时不新建条目(此前 computeIfAbsent
        // 会在玩家什么都没启动时凭空造出一个仪式),也不在异维度改相位——跨维度挂起契约
        // 规定玩家离开祭坛维度后仪式整体冻结,相位改动一并拒绝。
        if (entry == null || !entry.state.visible()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_active")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState inactive = RiftRitualState.inactive(player.level().dimension().location());
            sync(player, inactive);
            return inactive;
        }
        if (!entry.inAltarDimension(player)) {
            return wrongDimension(player, entry);
        }
        entry.refreshAltar(player.serverLevel(), player.blockPosition());
        entry.phase = phase;
        entry.ticks = 0;
        if (phase == RiftRitualPhase.INTERRUPTED) {
            entry.altarDamage = Math.max(entry.altarDamage, BACKLASH_INTERRUPT_DAMAGE);
            entry.recentHitTicks = RECENT_HIT_TICKS;
        }
        entry.refreshDeployedHosts(player.serverLevel());
        sync(player, entry.recompute());
        return entry.state;
    }

    public static RiftRitualState syncPreparedStructure(ServerPlayer player, BlockPos altarPos) {
        RiftRitualStructure structure = RiftRitualStructureScanner.scan(player.level(), altarPos);
        RiftRitualState state = RiftRitualState.inactive(player.level().dimension().location(), structure);
        sync(player, state);
        ArsenalGraft.LOGGER.info(
                "[riftStructure] prepared footprint={} nodes={} vessel={} pipe={} boundary={} host={} maintenance={} stabilizer={} complete={}",
                structure.footprintBlocks(),
                structure.connectedNodes(),
                structure.vesselNodes(),
                structure.pipelineNodes(),
                structure.boundaryNodes(),
                structure.hostDeploymentNodes(),
                structure.maintenanceNodes(),
                structure.stabilizerNodes(),
                structure.completeStronghold());
        return state;
    }

    public static RiftRitualState maintain(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null || !entry.state.visible()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_active")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState inactive = RiftRitualState.inactive(player.level().dimension().location());
            sync(player, inactive);
            return inactive;
        }
        if (!entry.inAltarDimension(player)) {
            return wrongDimension(player, entry);
        }
        entry.refreshAltar(player.serverLevel(), player.blockPosition());
        // 先刷新结构再算修复量:维护台在位才有全额抢修效率(软数值)。
        entry.refreshDeployedHosts(player.serverLevel());
        entry.altarDamage = maintainedDamage(entry.altarDamage, entry.structure.maintenanceMultiplier());
        entry.maintenanceTicks = MAINTENANCE_RECONNECT_TICKS;
        entry.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS;
        entry.recentHitTicks = 0;
        entry.lastBacklashAttackers = 0;
        if (entry.phase == RiftRitualPhase.INTERRUPTED) {
            entry.phase = RiftRitualPhase.RUNNING;
            entry.ticks = 0;
        }
        RiftRitualState state = entry.recompute();
        sync(player, state);
        ArsenalGraft.LOGGER.info("[riftMaintain] player={} phase={} extraction={} integrity={} damage={}",
                player.getGameProfile().getName(),
                state.phase(),
                String.format("%.2f", state.extractionRate()),
                String.format("%.2f", state.altarIntegrity()),
                String.format("%.2f", entry.altarDamage));
        return state;
    }

    public static RiftRitualState stabilize(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null || !entry.state.visible()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_active")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState inactive = RiftRitualState.inactive(player.level().dimension().location());
            sync(player, inactive);
            return inactive;
        }
        if (!entry.inAltarDimension(player)) {
            return wrongDimension(player, entry);
        }
        entry.refreshAltar(player.serverLevel(), player.blockPosition());
        entry.refreshDeployedHosts(player.serverLevel());
        RiftRitualState before = entry.recompute();
        if (entry.route != RiftRitualRoute.HYBRID
                || entry.phase != RiftRitualPhase.CRITICAL && entry.phase != RiftRitualPhase.STRAINED) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_stabilizer_wrong_phase")
                    .withStyle(ChatFormatting.GRAY), true);
            sync(player, before);
            return before;
        }

        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        int previousPulses = network.pulses(BodySignal.STABILIZING).size();
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, GOVERNOR_STABILIZE_PRESSURE,
                "rift_hybrid", "hybrid_phase");
        int regulated = PlayerBodySignalRuntime.applyRuntimeGovernors(network,
                PlayerBodySignalRuntime.activeProfiles(player));
        int pulses = Math.max(0, network.pulses(BodySignal.STABILIZING).size() - previousPulses);
        double arcanePressure = network.read(BodySignal.ARCANE_PRESSURE)
                .map(value -> value.strength())
                .orElse(0.0D);
        if (regulated <= 0 || pulses <= 0) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_stabilizer_missing")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState state = entry.recompute();
            sync(player, state);
            ArsenalGraft.LOGGER.info("[riftStabilize] blocked player={} route={} phase={} regulated={} pulses={} arcane={}",
                    player.getGameProfile().getName(),
                    entry.route,
                    entry.phase,
                    regulated,
                    pulses,
                    String.format("%.2f", arcanePressure));
            return state;
        }

        entry.phase = RiftRitualPhase.STRAINED;
        entry.ticks = 0;
        // 稳相器节点在位 = 全额稳定窗口;缺失时 Governor 只能撑一半时间(软数值)。
        entry.governorStabilizedTicks = entry.structure.hasStabilizer()
                ? GOVERNOR_STABILIZE_TICKS
                : GOVERNOR_STABILIZE_TICKS / 2;
        entry.altarDamage = stabilizedDamage(entry.altarDamage);
        entry.recentHitTicks = 0;
        entry.lastBacklashAttackers = 0;
        entry.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS * 2;

        RiftRitualState state = entry.recompute();
        sync(player, state);
        player.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.75F, 1.25F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_stabilizer_engaged")
                .withStyle(ChatFormatting.AQUA), true);
        ArsenalGraft.LOGGER.info("[riftStabilize] player={} route={} phase={} regulated={} pulses={} arcane={} stability={} threat={} integrity={}",
                player.getGameProfile().getName(),
                state.route(),
                state.phase(),
                regulated,
                pulses,
                String.format("%.2f", arcanePressure),
                String.format("%.2f", state.governorStability()),
                state.backlashThreat(),
                String.format("%.2f", state.altarIntegrity()));
        return state;
    }

    public static void requestReturn(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null || !entry.state.visible()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_active")
                    .withStyle(ChatFormatting.GRAY), true);
            sync(player, RiftRitualState.inactive(player.level().dimension().location()));
            return;
        }
        if (!entry.inAltarDimension(player)) {
            wrongDimension(player, entry);
            return;
        }
        entry.phase = RiftRitualPhase.RETURNING;
        entry.ticks = 0;
        entry.maintenanceTicks = 0;
        entry.refreshDeployedHosts(player.serverLevel());
        sync(player, entry.recompute());
    }

    public static RiftRitualState forceBacklashPulse(ServerPlayer player, int attackers) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null || !acceptsBacklashDamage(entry.phase)) {
            RiftRitualState state = current(player);
            sync(player, state);
            return state;
        }
        if (!entry.inAltarDimension(player)) {
            return wrongDimension(player, entry);
        }
        int pressure = Math.max(1, attackers);
        entry.lastBacklashAttackers = pressure;
        entry.recentHitTicks = RECENT_HIT_TICKS;
        entry.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS + BACKLASH_HIT_COOLDOWN_TICKS / 2;
        entry.altarDamage = applyBacklashDamage(entry.altarDamage, entry.phase, pressure);
        RiftRitualState state = entry.recompute();
        sync(player, state);
        ArsenalGraft.LOGGER.info("[riftBacklash] forced validation pulse player={} pos={} attackers={} phase={} damage={} integrity={}",
                player.getGameProfile().getName(),
                entry.altarPos(),
                pressure,
                entry.phase,
                String.format("%.2f", entry.altarDamage),
                String.format("%.2f", state.altarIntegrity()));
        return state;
    }

    public static RiftRitualState claimVessel(ServerPlayer player, BlockPos vesselPos) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null || !entry.state.visible()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_active")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState inactive = RiftRitualState.inactive(player.level().dimension().location());
            sync(player, inactive);
            return inactive;
        }
        if (!entry.inAltarDimension(player)) {
            return wrongDimension(player, entry);
        }
        entry.refreshAltar(player.serverLevel(), player.blockPosition());
        entry.refreshDeployedHosts(player.serverLevel());
        if (!linkedVessel(entry.altarPos(), vesselPos)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_vessel_unlinked")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState state = entry.recompute();
            sync(player, state);
            return state;
        }

        RiftRitualState before = entry.recompute();
        // 容器数决定单次收取上限;维度产率随维度加成(镇守=可再生 echo_shard 产线)。
        float claimCap = VESSEL_CLAIM_FILL * entry.structure.claimMultiplier();
        float claimed = Math.min(claimCap, before.vesselFill());
        if (claimed <= 0.04F) {
            entry.vesselExposureTicks = Math.max(entry.vesselExposureTicks, VESSEL_EXPOSURE_TICKS / 2);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_vessel_empty")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState state = entry.recompute();
            sync(player, state);
            return state;
        }

        entry.vesselClaimedFill = clamp01(entry.vesselClaimedFill + claimed);
        entry.vesselExposureTicks = VESSEL_EXPOSURE_TICKS;
        entry.recentHitTicks = Math.max(entry.recentHitTicks, RECENT_HIT_TICKS);
        entry.altarDamage = clamp01(entry.altarDamage + VESSEL_OPEN_DAMAGE);

        int count = Math.max(1, Math.round(claimed * 8.0F * dimensionYieldMultiplier(entry.dimensionKey)));
        ItemStack reward = new ItemStack(Items.ECHO_SHARD, count);
        if (!player.addItem(reward)) {
            player.drop(reward, false);
        }
        player.playNotifySound(SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.85F, 0.72F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_vessel_claimed", count)
                .withStyle(ChatFormatting.GOLD), true);

        RiftRitualState state = entry.recompute();
        sync(player, state);
        ArsenalGraft.LOGGER.info(
                "[riftVesselClaim] player={} pos={} phase={} route={} claimed={} before={} after={} exposure={} threat={} reward=minecraft:echo_shardx{}",
                player.getGameProfile().getName(),
                vesselPos,
                state.phase(),
                state.route(),
                String.format("%.2f", claimed),
                String.format("%.2f", before.vesselFill()),
                String.format("%.2f", state.vesselFill()),
                String.format("%.2f", state.vesselExposure()),
                state.backlashThreat(),
                count);
        return state;
    }

    public static void stop(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry != null && !entry.inAltarDimension(player)) {
            wrongDimension(player, entry);
            return;
        }
        if (entry != null && !RiftRitualBlockExtraction.restoreAll(
                player.serverLevel(), player, entry.extractionNodes)) {
            requestReturn(player);
            persist(player);
            return;
        }
        ENTRIES.remove(player.getUUID());
        forget(player);
        sync(player, RiftRitualState.inactive(player.level().dimension().location()));
    }

    /**
     * 登出:先落盘再从内存卸载。仪式进度可以等玩家回来,但 extractionNodes 里的
     * 原始方块状态一旦丢失,被抽空的地形就永远填不回去了。
     */
    public static void persistAndUnload(ServerPlayer player) {
        persist(player);
        ENTRIES.remove(player.getUUID());
    }

    /** 把玩家当前的仪式条目写进存档;没有条目就清掉存档里的旧记录。 */
    public static void persist(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        RiftRitualSavedData data = RiftRitualSavedData.get(server);
        if (entry == null) {
            data.remove(player.getUUID());
        } else {
            data.put(player.getUUID(), entry.toTag());
        }
    }

    /** 关服前把所有在线玩家的仪式条目刷盘,避免落在周期落盘的窗口里回退进度。 */
    public static void persistAll(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            persist(player);
        }
    }

    private static void forget(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server != null) {
            RiftRitualSavedData.get(server).remove(player.getUUID());
        }
    }

    /**
     * 登录回读。内存里已有条目时不覆盖——那说明玩家还在线(重生/换维度走的是同一条同步路径)。
     */
    public static void restore(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || ENTRIES.containsKey(player.getUUID())) {
            return;
        }
        CompoundTag tag = RiftRitualSavedData.get(server).entry(player.getUUID());
        if (tag == null || tag.isEmpty()) {
            return;
        }
        RuntimeEntry entry = RuntimeEntry.fromTag(tag,
                player.serverLevel().holderLookup(Registries.BLOCK));
        ENTRIES.put(player.getUUID(), entry);
        entry.recompute();
        ArsenalGraft.LOGGER.info("[riftRestore] player={} route={} phase={} altar={} nodes={} claimed={}",
                player.getGameProfile().getName(), entry.route, entry.phase, entry.altarPos(),
                entry.extractionNodes.size(), String.format("%.2f", entry.vesselClaimedFill));
    }

    public static void syncPlayer(ServerPlayer player) {
        sync(player, current(player));
    }

    /**
     * 回读地形节点。逐节点异常隔离:一个节点损坏只丢这一个坑,不能因为
     * 单份 NBT 缺字段/坏 BlockState 就让整个登录回读炸掉——玩家还在线,
     * 其他地形节点和标量进度都不该跟着陪葬。返回成功装入的节点数。
     */
    static int loadNodes(CompoundTag tag, HolderGetter<Block> blocks,
                         Map<BlockPos, RiftRitualBlockExtraction.Node> out) {
        int loaded = 0;
        ListTag nodes = tag.getList("Nodes", Tag.TAG_COMPOUND);
        for (int i = 0; i < nodes.size(); i++) {
            try {
                CompoundTag element = nodes.getCompound(i);
                BlockState original = NbtUtils.readBlockState(blocks, element.getCompound("State"));
                // 方块被移除或改名(卸模组、版本迁移)时读出来是空气。把空气写回地形等于
                // 二次破坏,不如放弃这个节点——地形留个坑,总好过被填成空气。
                if (original.isAir()) {
                    continue;
                }
                BlockPos pos = new BlockPos(element.getInt("X"), element.getInt("Y"), element.getInt("Z"));
                out.put(pos, RiftRitualBlockExtraction.Node.restored(
                        original, element.getInt("Age"), element.getBoolean("Depleted")));
                loaded++;
            } catch (Exception e) {
                ArsenalGraft.LOGGER.warn("[riftRestore] skipped corrupt extraction node at index {}: {}",
                        i, e.toString());
            }
        }
        return loaded;
    }

    public static RiftRitualState refreshDeployedHosts(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null) {
            RiftRitualState inactive = RiftRitualState.inactive(player.level().dimension().location());
            sync(player, inactive);
            return inactive;
        }
        if (!entry.inAltarDimension(player)) {
            return wrongDimension(player, entry);
        }
        entry.refreshAltar(player.serverLevel(), player.blockPosition());
        entry.refreshDeployedHosts(player.serverLevel());
        RiftRitualState state = entry.recompute();
        sync(player, state);
        ArsenalGraft.LOGGER.info("[riftHosts] refreshed player={} route={} phase={} hosts={} threat={}",
                player.getGameProfile().getName(), state.route(), state.phase(),
                state.deployedHosts(), state.backlashThreat());
        return state;
    }

    /** 玩家不在祭坛维度时的统一拒绝路径:保持仪式原样,不迁移锚点也不推进。 */
    private static RiftRitualState wrongDimension(ServerPlayer player, RuntimeEntry entry) {
        player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_wrong_dimension")
                .withStyle(ChatFormatting.GRAY), true);
        sync(player, entry.state);
        return entry.state;
    }

    /**
     * 归还完成:抽走的方块已全部复原,本轮镇守结束,条目清空。
     * 这是唯一能把「已收取量 / 祭坛损伤」清账的途径——归还地形就是重置产线的代价。
     */
    private static void completeReturn(ServerPlayer player) {
        ENTRIES.remove(player.getUUID());
        forget(player);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_return_complete")
                .withStyle(ChatFormatting.AQUA), true);
        sync(player, RiftRitualState.inactive(player.level().dimension().location()));
        ArsenalGraft.LOGGER.info("[riftReturn] cycle complete player={}", player.getGameProfile().getName());
    }

    /** 归还是否已经跑完:地形节点清空,且 RETURNING 至少可见过一小段时间。 */
    static boolean returnCycleComplete(RiftRitualPhase phase, boolean nodesRemaining, int phaseTicks) {
        return phase == RiftRitualPhase.RETURNING && !nodesRemaining
                && phaseTicks >= RETURN_COMPLETE_MIN_TICKS;
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            RuntimeEntry entry = ENTRIES.get(player.getUUID());
            if (entry == null) {
                continue;
            }
            // 仪式锚定在祭坛所在的维度。玩家去别的维度时整体挂起:不推进相位、不重扫锚点,
            // 更不会把锚点迁移到另一维度的祭坛上(否则主世界攒满、末地领取就能白拿维度加成)。
            if (!entry.inAltarDimension(player)) {
                if (player.tickCount % 20 == 0) {
                    sync(player, entry.state);
                }
                continue;
            }
            // 锚点刷新放在最前:反击判定、方块抽取和结构扫描都依赖它,一 tick 只做一次。
            ServerLevel altarLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION, entry.dimensionKey));
            if (altarLevel == null || entry.altarPos() != null && !altarLevel.hasChunkAt(entry.altarPos())) {
                continue;
            }
            entry.refreshAltar(altarLevel, player.blockPosition());
            if (entry.phase != RiftRitualPhase.RETURNING
                    && (entry.altarPos() == null || !isAltar(altarLevel, entry.altarPos()))) {
                entry.phase = RiftRitualPhase.INTERRUPTED;
                entry.ticks = 0;
            }
            entry.ticks++;
            if (entry.vesselExposureTicks > 0) {
                entry.vesselExposureTicks--;
            }
            if (entry.governorStabilizedTicks > 0) {
                entry.governorStabilizedTicks--;
            }
            if (entry.maintenanceTicks > 0) {
                entry.maintenanceTicks--;
            }
            if (entry.phase == RiftRitualPhase.PRIMING && entry.ticks > 60) {
                entry.phase = RiftRitualPhase.RUNNING;
                entry.ticks = 0;
            }
            boolean attacked = processBacklashPressure(player, entry);
            RiftRitualBlockExtraction.tick(altarLevel, player, entry.altarPos(), entry.phase, entry.ticks,
                    entry.extractionNodes);
            entry.refreshDeployedHosts(player.serverLevel());
            if (returnCycleComplete(entry.phase, !entry.extractionNodes.isEmpty(), entry.ticks)) {
                completeReturn(player);
                continue;
            }
            RiftRitualState state = entry.recompute();
            if (attacked || player.tickCount % 10 == 0) {
                sync(player, state);
            }
            // 周期落盘:崩服时最多回退这么久的进度。SavedData 只是标脏,
            // 真正写磁盘跟随世界保存,所以这一步本身很便宜。
            if (player.tickCount % PERSIST_INTERVAL_TICKS == 0) {
                persist(player);
            }
        }
    }

    private static void sync(ServerPlayer player, RiftRitualState state) {
        PacketDistributor.sendToPlayer(player, new SyncRiftRitualStatePacket(state));
    }

    private static boolean processBacklashPressure(ServerPlayer player, RuntimeEntry entry) {
        if (!acceptsBacklashDamage(entry.phase)) {
            if (entry.recentHitTicks > 0) {
                entry.recentHitTicks--;
            }
            if (!preservesInterruptedCollapsePressure(entry.phase, entry.recentHitTicks)) {
                entry.lastBacklashAttackers = 0;
            }
            return false;
        }
        ServerLevel level = player.serverLevel();
        // 锚点已由 tick() 在本 tick 开头刷新过,这里不再重复扫描。
        if (entry.altarPos() == null) {
            entry.lastBacklashAttackers = 0;
            return false;
        }
        if (entry.recentHitTicks > 0) {
            entry.recentHitTicks--;
        }
        if (entry.hitCooldown > 0) {
            entry.hitCooldown--;
            return false;
        }

        List<Mob> attackers = findBacklashAttackers(level, entry.altarPos());
        // 维度反击:据点周围没有攻击者时,周期性生成维度原生生物攻据点(不是只数已有怪物)。
        // autoshot 验收环境保持确定性(它自己刷场景怪),真实玩法里这里才是反击来源。
        if (attackers.isEmpty()
                && !Boolean.getBoolean("arsenalgraft.riftAutoShot")
                && entry.ticks - entry.lastBacklashSpawnTick >= BACKLASH_SPAWN_INTERVAL_TICKS) {
            spawnBacklashWave(level, entry.altarPos(), entry.phase);
            entry.lastBacklashSpawnTick = entry.ticks;
            attackers = findBacklashAttackers(level, entry.altarPos());
        }
        entry.lastBacklashAttackers = attackers.size();
        if (attackers.isEmpty()) {
            return false;
        }

        entry.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS;
        entry.recentHitTicks = RECENT_HIT_TICKS;
        entry.altarDamage = applyBacklashDamage(entry.altarDamage, entry.phase, attackers.size());
        for (Mob attacker : attackers) {
            attacker.swing(InteractionHand.MAIN_HAND, true);
        }

        ArsenalGraft.LOGGER.info("[riftBacklash] altar hit player={} pos={} attackers={} phase={} damage={} integrity={}",
                player.getGameProfile().getName(),
                entry.altarPos(),
                attackers.size(),
                entry.phase,
                String.format("%.2f", entry.altarDamage),
                String.format("%.2f", Math.max(0.0F, 1.0F - entry.altarDamage)));

        if (shouldInterruptFromBacklash(entry.phase, entry.altarDamage)) {
            entry.phase = RiftRitualPhase.INTERRUPTED;
            entry.ticks = 0;
            ArsenalGraft.LOGGER.info("[riftBacklash] altar interrupted by mob pressure player={} pos={} attackers={} damage={}",
                    player.getGameProfile().getName(),
                    entry.altarPos(),
                    attackers.size(),
                    String.format("%.2f", entry.altarDamage));
        }
        return true;
    }

    private static List<Mob> findBacklashAttackers(ServerLevel level, BlockPos altarPos) {
        Vec3 center = Vec3.atCenterOf(altarPos);
        AABB area = AABB.ofSize(center, BACKLASH_ATTACK_RADIUS * 2.0D, 4.0D,
                BACKLASH_ATTACK_RADIUS * 2.0D);
        double radiusSqr = BACKLASH_ATTACK_RADIUS * BACKLASH_ATTACK_RADIUS;
        return level.getEntitiesOfClass(Mob.class, area, mob -> mob.isAlive()
                && (mob instanceof Monster || mob.getTags().contains(BACKLASH_ATTACKER_TAG))
                && mob.position().distanceToSqr(center) <= radiusSqr);
    }

    /**
     * 生成一波维度原生反击生物。按祭坛所在维度选原生怪,打上反击标记,
     * 让 {@link #findBacklashAttackers} 计入压力。怪物是原生 Monster,会自然攻击附近的
     * 玩家/宿主,走近祭坛后进入判定圈。
     */
    private static void spawnBacklashWave(ServerLevel level, BlockPos altarPos, RiftRitualPhase phase) {
        int count = switch (phase) {
            case PRIMING -> 1;
            case RUNNING -> 2;
            case STRAINED -> 3;
            case CRITICAL -> 4;
            default -> 0;
        };
        if (count <= 0) {
            return;
        }
        EntityType<?>[] pool = nativeBacklashPool(level);
        if (pool.length == 0) {
            return;
        }
        int spawned = 0;
        for (int i = 0; i < count && spawned < count; i++) {
            EntityType<?> type = pool[level.random.nextInt(pool.length)];
            Mob mob = (Mob) type.create(level);
            if (mob == null) {
                continue;
            }
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double radius = BACKLASH_SPAWN_RADIUS * (0.7D + level.random.nextDouble() * 0.6D);
            double x = altarPos.getX() + 0.5D + Math.cos(angle) * radius;
            double z = altarPos.getZ() + 0.5D + Math.sin(angle) * radius;
            // 从祭坛层向下找第一个实心层作为地面:祭坛放在平地上时地面在 altarPos-1,
            // 固定检查 altarPos 层(祭坛方块层)会把平地布局全部判成"悬空"而静默不刷。
            int floorY = -1;
            for (int dy = 0; dy <= 4; dy++) {
                BlockPos probe = new BlockPos((int) Math.floor(x), altarPos.getY() - dy, (int) Math.floor(z));
                if (!level.isLoaded(probe)) {
                    break;
                }
                if (level.getBlockState(probe).isSuffocating(level, probe)
                        && level.getBlockState(probe.above()).isAir()
                        && level.getBlockState(probe.above(2)).isAir()) {
                    floorY = probe.getY();
                    break;
                }
            }
            if (floorY < 0) {
                continue;
            }
            double spawnY = floorY + 1.0D;
            mob.moveTo(x, spawnY, z, (float) Math.toDegrees(-angle), 0.0F);
            mob.setPersistenceRequired();
            mob.addTag(BACKLASH_ATTACKER_TAG);
            level.addFreshEntity(mob);
            spawned++;
        }
        if (spawned > 0) {
            ArsenalGraft.LOGGER.info("[riftBacklash] spawned native backlash wave={} at {} phase={}",
                    spawned, altarPos, phase);
        }
    }

    /** 按祭坛维度选原生怪池:主世界僵尸/骷髅,下界猪灵/凋灵骷髅,末地末影人/末影螨,其他回落到僵尸。 */
    private static EntityType<?>[] nativeBacklashPool(ServerLevel level) {
        if (level.dimension() == Level.NETHER) {
            return new EntityType[]{EntityType.ZOMBIFIED_PIGLIN, EntityType.WITHER_SKELETON, EntityType.BLAZE};
        }
        if (level.dimension() == Level.END) {
            return new EntityType[]{EntityType.ENDERMAN, EntityType.ENDERMITE};
        }
        return new EntityType[]{EntityType.ZOMBIE, EntityType.SKELETON};
    }

    private static BlockPos findAltar(ServerLevel level, BlockPos origin) {
        Block altar = ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get();
        if (Boolean.getBoolean("arsenalgraft.riftAutoShot")
                || Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot")) {
            BlockPos expected = origin.offset(AUTOSHOT_ALTAR_X_OFFSET, 0, AUTOSHOT_ALTAR_Z_OFFSET);
            if (level.getBlockState(expected).is(altar)) {
                return expected.immutable();
            }
        }
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-ALTAR_SCAN_RADIUS, -4, -ALTAR_SCAN_RADIUS),
                origin.offset(ALTAR_SCAN_RADIUS, 6, ALTAR_SCAN_RADIUS))) {
            if (!level.getBlockState(pos).is(altar)) {
                continue;
            }
            double distance = pos.distSqr(origin);
            if (distance < bestDistance) {
                best = pos.immutable();
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean isAltar(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get());
    }

    static boolean sameAltar(ResourceLocation leftDimension, BlockPos left,
                             ResourceLocation rightDimension, BlockPos right) {
        return leftDimension != null && leftDimension.equals(rightDimension)
                && left != null && left.equals(right);
    }

    private static boolean linkedVessel(BlockPos altarPos, BlockPos vesselPos) {
        return altarPos != null && vesselPos != null && vesselPos.distSqr(altarPos) <= 16.0D;
    }

    static boolean acceptsBacklashDamage(RiftRitualPhase phase) {
        return phase == RiftRitualPhase.PRIMING
                || phase == RiftRitualPhase.RUNNING
                || phase == RiftRitualPhase.STRAINED
                || phase == RiftRitualPhase.CRITICAL;
    }

    static float applyBacklashDamage(float currentDamage, RiftRitualPhase phase, int attackerCount) {
        if (!acceptsBacklashDamage(phase) || attackerCount <= 0) {
            return clamp01(currentDamage);
        }
        int pressure = Math.min(4, attackerCount);
        float phaseDamage = switch (phase) {
            case PRIMING -> 0.09F;
            case RUNNING -> 0.12F;
            case STRAINED -> 0.16F;
            case CRITICAL -> 0.14F;
            default -> 0.0F;
        };
        return clamp01(currentDamage + phaseDamage + Math.max(0, pressure - 1) * 0.025F);
    }

    static boolean shouldInterruptFromBacklash(RiftRitualPhase phase, float altarDamage) {
        return acceptsBacklashDamage(phase) && altarDamage >= BACKLASH_INTERRUPT_DAMAGE;
    }

    static float maintainedDamage(float currentDamage) {
        return maintainedDamage(currentDamage, 1.0F);
    }

    /** 维护修复:修复量随维护台在位倍率缩放(软数值,满配 = 现状 {@link #MAINTAIN_REPAIR})。 */
    static float maintainedDamage(float currentDamage, float maintenanceMultiplier) {
        return Math.max(0.0F, clamp01(currentDamage) - MAINTAIN_REPAIR * maintenanceMultiplier);
    }

    /**
     * 维度产率倍率:镇守产出 = 维度所失,越危险的维度让渡越多。
     * 主世界 1.0×,下界 1.25×,末地 1.5×,其他(含模组维度)按主世界基准。
     */
    static float dimensionYieldMultiplier(ResourceLocation dimensionKey) {
        if (dimensionKey == null) {
            return 1.0F;
        }
        if (Level.NETHER.location().equals(dimensionKey)) {
            return 1.25F;
        }
        if (Level.END.location().equals(dimensionKey)) {
            return 1.5F;
        }
        return 1.0F;
    }

    static float stabilizedDamage(float currentDamage) {
        return Math.max(0.0F, clamp01(currentDamage) - GOVERNOR_STABILIZE_REPAIR);
    }

    private static float integrityAfterDamage(float baseIntegrity, float altarDamage, RiftRitualPhase phase) {
        if (phase == RiftRitualPhase.INTERRUPTED) {
            return Math.min(0.18F, Math.max(0.08F, 0.22F - clamp01(altarDamage) * 0.18F));
        }
        return Math.max(0.08F, baseIntegrity - clamp01(altarDamage));
    }

    static boolean preservesInterruptedCollapsePressure(RiftRitualPhase phase, int recentHitTicks) {
        return phase == RiftRitualPhase.INTERRUPTED && recentHitTicks > 0;
    }

    static int boostedThreat(int baseThreat, int attackers, int recentHitTicks) {
        int hitBoost = recentHitTicks > 0 ? 2 : 0;
        return Math.min(99, baseThreat + Math.min(16, attackers * 3) + hitBoost);
    }

    /**
     * 计入据点的宿主数。受部署点容量限制:没有部署点时,附近的宿主不接入镇守链路。
     * 见 {@link RiftRitualStructure#hostCapacity()}。
     */
    static int effectiveDeployedHosts(RiftRitualPhase phase, int scannedHosts, int hostCapacity) {
        if (phase == RiftRitualPhase.INACTIVE) {
            return 0;
        }
        return Math.max(0, Math.min(Math.min(32, hostCapacity), scannedHosts));
    }

    private static int countDeployedHosts(ServerLevel level, BlockPos altarPos) {
        if (altarPos == null) {
            return 0;
        }
        AABB area = AABB.ofSize(Vec3.atCenterOf(altarPos), 48.0D, 18.0D, 48.0D);
        return level.getEntitiesOfClass(BodyHostEntity.class, area,
                host -> host.isAlive() && !host.isRemoved()).size();
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private static final class RuntimeEntry {
        private RiftRitualRoute route;
        private RiftRitualPhase phase;
        private ResourceLocation dimensionKey;
        private final RiftAltarAnchor anchor;
        private int ticks;
        private int hitCooldown;
        private int recentHitTicks;
        private int maintenanceTicks;
        private int lastBacklashAttackers;
        private int vesselExposureTicks;
        private int governorStabilizedTicks;
        private int lastBacklashSpawnTick;
        private int deployedHostCount;
        private float altarDamage;
        private float vesselClaimedFill;
        private RiftRitualStructure structure = RiftRitualStructure.NONE;
        private RiftRitualState state;
        private final Map<BlockPos, RiftRitualBlockExtraction.Node> extractionNodes = new LinkedHashMap<>();

        private RuntimeEntry(RiftRitualRoute route, RiftRitualPhase phase, ResourceLocation dimensionKey,
                             BlockPos altarPos) {
            this.route = route;
            this.phase = phase;
            this.dimensionKey = dimensionKey;
            this.anchor = new RiftAltarAnchor(altarPos);
            this.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS * 2;
            this.state = RiftRitualState.inactive(dimensionKey);
        }

        private BlockPos altarPos() {
            return anchor.pos();
        }

        /** 标量状态的显式契约,见 {@link RiftRitualSnapshot}。 */
        private RiftRitualSnapshot snapshot() {
            return new RiftRitualSnapshot(route, phase, dimensionKey, altarPos(), ticks,
                    hitCooldown, recentHitTicks, maintenanceTicks, vesselExposureTicks,
                    governorStabilizedTicks, altarDamage, vesselClaimedFill);
        }

        private CompoundTag toTag() {
            CompoundTag tag = snapshot().toTag();
            ListTag nodes = new ListTag();
            extractionNodes.forEach((pos, node) -> {
                try {
                    CompoundTag element = new CompoundTag();
                    element.putInt("X", pos.getX());
                    element.putInt("Y", pos.getY());
                    element.putInt("Z", pos.getZ());
                    element.put("State", NbtUtils.writeBlockState(node.originalState()));
                    element.putInt("Age", node.age());
                    element.putBoolean("Depleted", node.depleted());
                    nodes.add(element);
                } catch (Exception e) {
                    ArsenalGraft.LOGGER.warn("[riftPersist] skipped un-serializable extraction node at {}: {}",
                            pos, e.toString());
                }
            });
            tag.put("Nodes", nodes);
            return tag;
        }

        private static RuntimeEntry fromTag(CompoundTag tag, HolderGetter<Block> blocks) {
            RiftRitualSnapshot snapshot = RiftRitualSnapshot.fromTag(tag);
            RuntimeEntry entry = new RuntimeEntry(snapshot.route(), snapshot.phase(),
                    snapshot.dimensionKey(), snapshot.altarPos());
            entry.ticks = snapshot.ticks();
            entry.hitCooldown = snapshot.hitCooldown();
            entry.recentHitTicks = snapshot.recentHitTicks();
            entry.maintenanceTicks = snapshot.maintenanceTicks();
            entry.vesselExposureTicks = snapshot.vesselExposureTicks();
            entry.governorStabilizedTicks = snapshot.governorStabilizedTicks();
            entry.altarDamage = snapshot.altarDamage();
            entry.vesselClaimedFill = snapshot.vesselClaimedFill();

            RiftRitualRuntime.loadNodes(tag, blocks, entry.extractionNodes);
            return entry;
        }

        private void refreshDeployedHosts(ServerLevel level) {
            deployedHostCount = countDeployedHosts(level, altarPos());
            structure = RiftRitualStructureScanner.scan(level, altarPos());
        }

        /**
         * 仪式是否与玩家处在同一维度。锚点维度在 {@link #startDemo} 时定死,之后不再跟随玩家,
         * 因此 {@link #dimensionYieldMultiplier} 结算的始终是祭坛所在维度的产率。
         */
        private boolean inAltarDimension(ServerPlayer player) {
            return dimensionKey != null
                    && dimensionKey.equals(player.level().dimension().location());
        }

        /**
         * 祭坛锚点刷新。锚点仍然成立时是 O(1) 复用;只有锚点失效才回落到范围扫描,
         * 且扫不到会进入冷却。规则本身在 {@link RiftAltarAnchor} 里,可离线断言。
         */
        private BlockPos refreshAltar(ServerLevel level, BlockPos playerPos) {
            BlockPos current = anchor.pos();
            if (current != null && (phase != RiftRitualPhase.INACTIVE || !extractionNodes.isEmpty())) {
                return current;
            }
            boolean chunkLoaded = current == null || level.hasChunkAt(current);
            boolean anchorIsAltar = current != null && chunkLoaded && isAltar(level, current);
            return switch (anchor.decide(chunkLoaded, anchorIsAltar)) {
                case KEEP, THROTTLED -> anchor.pos();
                case SCAN -> anchor.acceptScan(findAltar(level, playerPos), ALTAR_RESCAN_COOLDOWN_TICKS);
            };
        }

        private RiftRitualState recompute() {
            if (shouldInterruptFromBacklash(phase, altarDamage)) {
                phase = RiftRitualPhase.INTERRUPTED;
                ticks = 0;
                recentHitTicks = RECENT_HIT_TICKS;
            }
            float wave = (float) ((Math.sin(ticks / 12.0) + 1.0) * 0.5);
            float extraction;
            float depletion;
            float fill;
            float integrity;
            int threat;
            switch (phase) {
                case INACTIVE -> {
                    extraction = 0.0F;
                    depletion = 0.0F;
                    fill = 0.0F;
                    integrity = 1.0F;
                    threat = 0;
                }
                case PRIMING -> {
                    extraction = Math.min(0.24F, 0.05F + ticks / 260.0F);
                    depletion = Math.min(0.12F, ticks / 900.0F);
                    fill = Math.min(0.18F, ticks / 360.0F);
                    integrity = 0.95F;
                    threat = 1;
                }
                case RUNNING -> {
                    extraction = 0.42F + wave * 0.06F;
                    depletion = Math.min(0.55F, 0.20F + ticks / 1800.0F);
                    fill = Math.min(0.68F, 0.24F + ticks / 900.0F);
                    integrity = 0.88F + wave * 0.04F;
                    threat = 3 + (ticks / 100) % 3;
                }
                case STRAINED -> {
                    extraction = 0.72F + wave * 0.08F;
                    depletion = 0.64F + wave * 0.08F;
                    fill = 0.76F + wave * 0.08F;
                    integrity = 0.62F + wave * 0.06F;
                    threat = 7;
                }
                case CRITICAL -> {
                    extraction = 0.91F + wave * 0.07F;
                    depletion = 0.88F + wave * 0.07F;
                    fill = 0.94F;
                    integrity = 0.38F + wave * 0.08F;
                    threat = 12;
                }
                case INTERRUPTED -> {
                    extraction = 0.0F;
                    depletion = 0.48F;
                    fill = 0.35F;
                    integrity = 0.14F;
                    threat = 5;
                }
                case RETURNING -> {
                    extraction = 0.18F;
                    depletion = Math.max(0.0F, 0.62F - ticks / 700.0F);
                    fill = Math.max(0.0F, 0.76F - ticks / 500.0F);
                    integrity = 0.74F + wave * 0.05F;
                    threat = Math.max(0, 4 - ticks / 80);
                }
                default -> throw new IllegalStateException("Unhandled rift phase: " + phase);
            }
            integrity = integrityAfterDamage(integrity, altarDamage, phase);
            // 软数值:管线驱动抽取与容器充能,界桩压制反击基准;满配(autoshot 场景)= 1.0× 现状。
            if (phase != RiftRitualPhase.INACTIVE) {
                float extractionScale = structure.extractionMultiplier();
                extraction = clamp01(extraction * extractionScale);
                fill = clamp01(fill * extractionScale);
                threat = Math.round(threat * structure.threatMultiplier());
            }
            fill = Math.max(0.0F, fill - vesselClaimedFill);
            float vesselExposure = vesselExposureTicks <= 0 ? 0.0F
                    : vesselExposureTicks / (float) VESSEL_EXPOSURE_TICKS;
            float governorStability = governorStabilizedTicks <= 0 ? 0.0F
                    : governorStabilizedTicks / (float) GOVERNOR_STABILIZE_TICKS;
            if (governorStability > 0.0F) {
                integrity = clamp01(integrity + governorStability * 0.18F);
                threat = Math.max(0, threat - Math.round(governorStability * 6.0F));
            }
            threat = boostedThreat(threat, lastBacklashAttackers, recentHitTicks);
            threat = Math.min(99, threat + Math.round(vesselExposure * 8.0F));
            int hosts = effectiveDeployedHosts(phase, deployedHostCount, structure.hostCapacity());
            state = new RiftRitualState(dimensionKey, route, phase, ticks, extraction, depletion,
                    fill, vesselExposure, governorStability, integrity,
                    recentHitTicks, maintenanceTicks, threat, hosts, structure);
            return state;
        }
    }
}
