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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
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
        BlockPos altar = findAltar(player.serverLevel(), player.blockPosition());
        if (altar == null) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.rift_no_altar")
                    .withStyle(ChatFormatting.GRAY), true);
            RiftRitualState state = current(player);
            sync(player, state);
            return state;
        }
        RuntimeEntry previous = ENTRIES.get(player.getUUID());
        RuntimeEntry entry = new RuntimeEntry(route, RiftRitualPhase.PRIMING,
                player.level().dimension().location(), altar);
        if (previous != null && sameAltar(previous.altarPos, entry.altarPos)) {
            entry.extractionNodes.putAll(previous.extractionNodes);
        }
        ENTRIES.put(player.getUUID(), entry);
        entry.refreshDeployedHosts(player.serverLevel());
        sync(player, entry.recompute());
        return entry.state;
    }

    public static RiftRitualState setPhase(ServerPlayer player, RiftRitualPhase phase) {
        RuntimeEntry entry = ENTRIES.computeIfAbsent(player.getUUID(),
                ignored -> new RuntimeEntry(RiftRitualRoute.MECHANICAL, phase,
                        player.level().dimension().location(),
                        findAltar(player.serverLevel(), player.blockPosition())));
        entry.phase = phase;
        entry.dimensionKey = player.level().dimension().location();
        entry.ticks = 0;
        entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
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
        entry.dimensionKey = player.level().dimension().location();
        entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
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
        entry.dimensionKey = player.level().dimension().location();
        entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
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
        int pressure = Math.max(1, attackers);
        entry.lastBacklashAttackers = pressure;
        entry.recentHitTicks = RECENT_HIT_TICKS;
        entry.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS + BACKLASH_HIT_COOLDOWN_TICKS / 2;
        entry.altarDamage = applyBacklashDamage(entry.altarDamage, entry.phase, pressure);
        RiftRitualState state = entry.recompute();
        sync(player, state);
        ArsenalGraft.LOGGER.info("[riftBacklash] forced validation pulse player={} pos={} attackers={} phase={} damage={} integrity={}",
                player.getGameProfile().getName(),
                entry.altarPos,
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
        entry.dimensionKey = player.level().dimension().location();
        entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
        entry.refreshDeployedHosts(player.serverLevel());
        if (!linkedVessel(entry.altarPos, vesselPos)) {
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
        ENTRIES.remove(player.getUUID());
        sync(player, RiftRitualState.inactive(player.level().dimension().location()));
    }

    public static void cleanupPlayer(UUID playerId) {
        ENTRIES.remove(playerId);
    }

    public static void syncPlayer(ServerPlayer player) {
        sync(player, current(player));
    }

    public static RiftRitualState refreshDeployedHosts(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        if (entry == null) {
            RiftRitualState inactive = RiftRitualState.inactive(player.level().dimension().location());
            sync(player, inactive);
            return inactive;
        }
        entry.dimensionKey = player.level().dimension().location();
        entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
        entry.refreshDeployedHosts(player.serverLevel());
        RiftRitualState state = entry.recompute();
        sync(player, state);
        ArsenalGraft.LOGGER.info("[riftHosts] refreshed player={} route={} phase={} hosts={} threat={}",
                player.getGameProfile().getName(), state.route(), state.phase(),
                state.deployedHosts(), state.backlashThreat());
        return state;
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            RuntimeEntry entry = ENTRIES.get(player.getUUID());
            if (entry == null) {
                continue;
            }
            entry.dimensionKey = player.level().dimension().location();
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
            entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
            RiftRitualBlockExtraction.tick(player, entry.altarPos, entry.phase, entry.ticks,
                    entry.extractionNodes);
            entry.refreshDeployedHosts(player.serverLevel());
            RiftRitualState state = entry.recompute();
            if (attacked || player.tickCount % 10 == 0) {
                sync(player, state);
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
        entry.altarPos = refreshAltar(level, player.blockPosition(), entry.altarPos);
        if (entry.altarPos == null) {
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

        List<Mob> attackers = findBacklashAttackers(level, entry.altarPos);
        entry.lastBacklashAttackers = attackers.size();
        if (attackers.isEmpty()) {
            return false;
        }

        entry.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS;
        entry.recentHitTicks = RECENT_HIT_TICKS;
        float previousDamage = entry.altarDamage;
        entry.altarDamage = applyBacklashDamage(entry.altarDamage, entry.phase, attackers.size());
        for (Mob attacker : attackers) {
            attacker.swing(InteractionHand.MAIN_HAND, true);
        }

        ArsenalGraft.LOGGER.info("[riftBacklash] altar hit player={} pos={} attackers={} phase={} damage={} integrity={}",
                player.getGameProfile().getName(),
                entry.altarPos,
                attackers.size(),
                entry.phase,
                String.format("%.2f", entry.altarDamage),
                String.format("%.2f", Math.max(0.0F, 1.0F - entry.altarDamage)));

        if (previousDamage < BACKLASH_INTERRUPT_DAMAGE
                && shouldInterruptFromBacklash(entry.phase, entry.altarDamage)) {
            entry.phase = RiftRitualPhase.INTERRUPTED;
            entry.ticks = 0;
            ArsenalGraft.LOGGER.info("[riftBacklash] altar interrupted by mob pressure player={} pos={} attackers={} damage={}",
                    player.getGameProfile().getName(),
                    entry.altarPos,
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

    private static BlockPos refreshAltar(ServerLevel level, BlockPos playerPos, BlockPos current) {
        if (current != null && isAltar(level, current)) {
            return current.immutable();
        }
        return findAltar(level, playerPos);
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

    private static boolean sameAltar(BlockPos left, BlockPos right) {
        return left != null && right != null && left.equals(right);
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

    static int effectiveDeployedHosts(RiftRitualPhase phase, int scannedHosts) {
        if (phase == RiftRitualPhase.INACTIVE) {
            return 0;
        }
        return Math.max(0, Math.min(32, scannedHosts));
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
        private BlockPos altarPos;
        private int ticks;
        private int hitCooldown;
        private int recentHitTicks;
        private int maintenanceTicks;
        private int lastBacklashAttackers;
        private int vesselExposureTicks;
        private int governorStabilizedTicks;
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
            this.altarPos = altarPos == null ? null : altarPos.immutable();
            this.hitCooldown = BACKLASH_HIT_COOLDOWN_TICKS * 2;
            this.state = RiftRitualState.inactive(dimensionKey);
        }

        private void refreshDeployedHosts(ServerLevel level) {
            deployedHostCount = countDeployedHosts(level, altarPos);
            structure = RiftRitualStructureScanner.scan(level, altarPos);
        }

        private RiftRitualState recompute() {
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
            int hosts = effectiveDeployedHosts(phase, deployedHostCount);
            state = new RiftRitualState(dimensionKey, route, phase, ticks, extraction, depletion,
                    fill, vesselExposure, governorStability, integrity,
                    recentHitTicks, maintenanceTicks, threat, hosts, structure);
            return state;
        }
    }
}
