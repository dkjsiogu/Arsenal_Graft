package com.arsenalgraft.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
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
import net.minecraft.world.level.block.Block;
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
    private static final int BACKLASH_HIT_COOLDOWN_TICKS = 24;
    private static final int RECENT_HIT_TICKS = 34;
    private static final double BACKLASH_ATTACK_RADIUS = 3.35D;
    private static final float BACKLASH_INTERRUPT_DAMAGE = 0.62F;
    private static final float MAINTAIN_REPAIR = 0.54F;
    private static final Map<UUID, RuntimeEntry> ENTRIES = new ConcurrentHashMap<>();

    private RiftRitualRuntime() {
    }

    public static RiftRitualState current(ServerPlayer player) {
        RuntimeEntry entry = ENTRIES.get(player.getUUID());
        return entry == null ? RiftRitualState.inactive(player.level().dimension().location()) : entry.state;
    }

    public static RiftRitualState startDemo(ServerPlayer player, RiftRitualRoute route) {
        RuntimeEntry previous = ENTRIES.get(player.getUUID());
        RuntimeEntry entry = new RuntimeEntry(route, RiftRitualPhase.PRIMING,
                player.level().dimension().location(),
                findAltar(player.serverLevel(), player.blockPosition()));
        if (previous != null && sameAltar(previous.altarPos, entry.altarPos)) {
            entry.extractionNodes.putAll(previous.extractionNodes);
        }
        ENTRIES.put(player.getUUID(), entry);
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
        sync(player, entry.recompute());
        return entry.state;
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
        entry.altarDamage = maintainedDamage(entry.altarDamage);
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
        sync(player, entry.recompute());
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

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            RuntimeEntry entry = ENTRIES.get(player.getUUID());
            if (entry == null) {
                continue;
            }
            entry.dimensionKey = player.level().dimension().location();
            entry.ticks++;
            if (entry.phase == RiftRitualPhase.PRIMING && entry.ticks > 60) {
                entry.phase = RiftRitualPhase.RUNNING;
                entry.ticks = 0;
            }
            boolean attacked = processBacklashPressure(player, entry);
            entry.altarPos = refreshAltar(player.serverLevel(), player.blockPosition(), entry.altarPos);
            RiftRitualBlockExtraction.tick(player, entry.altarPos, entry.phase, entry.ticks,
                    entry.extractionNodes);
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
            entry.lastBacklashAttackers = 0;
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
        return Math.max(0.0F, clamp01(currentDamage) - MAINTAIN_REPAIR);
    }

    private static float integrityAfterDamage(float baseIntegrity, float altarDamage, RiftRitualPhase phase) {
        if (phase == RiftRitualPhase.INTERRUPTED) {
            return Math.min(0.18F, Math.max(0.08F, 0.22F - clamp01(altarDamage) * 0.18F));
        }
        return Math.max(0.08F, baseIntegrity - clamp01(altarDamage));
    }

    private static int boostedThreat(int baseThreat, int attackers, int recentHitTicks) {
        int hitBoost = recentHitTicks > 0 ? 2 : 0;
        return Math.min(99, baseThreat + Math.min(16, attackers * 3) + hitBoost);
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
        private int lastBacklashAttackers;
        private float altarDamage;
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

        private RiftRitualState recompute() {
            float wave = (float) ((Math.sin(ticks / 12.0) + 1.0) * 0.5);
            float extraction;
            float depletion;
            float fill;
            float integrity;
            int threat;
            int hosts;
            switch (phase) {
                case INACTIVE -> {
                    extraction = 0.0F;
                    depletion = 0.0F;
                    fill = 0.0F;
                    integrity = 1.0F;
                    threat = 0;
                    hosts = 0;
                }
                case PRIMING -> {
                    extraction = Math.min(0.24F, 0.05F + ticks / 260.0F);
                    depletion = Math.min(0.12F, ticks / 900.0F);
                    fill = Math.min(0.18F, ticks / 360.0F);
                    integrity = 0.95F;
                    threat = 1;
                    hosts = route == RiftRitualRoute.MECHANICAL ? 1 : 0;
                }
                case RUNNING -> {
                    extraction = 0.42F + wave * 0.06F;
                    depletion = Math.min(0.55F, 0.20F + ticks / 1800.0F);
                    fill = Math.min(0.68F, 0.24F + ticks / 900.0F);
                    integrity = 0.88F + wave * 0.04F;
                    threat = 3 + (ticks / 100) % 3;
                    hosts = route == RiftRitualRoute.MAGIC ? 1 : 2;
                }
                case STRAINED -> {
                    extraction = 0.72F + wave * 0.08F;
                    depletion = 0.64F + wave * 0.08F;
                    fill = 0.76F + wave * 0.08F;
                    integrity = 0.62F + wave * 0.06F;
                    threat = 7;
                    hosts = 2;
                }
                case CRITICAL -> {
                    extraction = 0.91F + wave * 0.07F;
                    depletion = 0.88F + wave * 0.07F;
                    fill = 0.94F;
                    integrity = 0.38F + wave * 0.08F;
                    threat = 12;
                    hosts = route == RiftRitualRoute.HYBRID ? 3 : 2;
                }
                case INTERRUPTED -> {
                    extraction = 0.0F;
                    depletion = 0.48F;
                    fill = 0.35F;
                    integrity = 0.14F;
                    threat = 5;
                    hosts = 0;
                }
                case RETURNING -> {
                    extraction = 0.18F;
                    depletion = Math.max(0.0F, 0.62F - ticks / 700.0F);
                    fill = Math.max(0.0F, 0.76F - ticks / 500.0F);
                    integrity = 0.74F + wave * 0.05F;
                    threat = Math.max(0, 4 - ticks / 80);
                    hosts = route == RiftRitualRoute.HYBRID ? 2 : 1;
                }
                default -> throw new IllegalStateException("Unhandled rift phase: " + phase);
            }
            integrity = integrityAfterDamage(integrity, altarDamage, phase);
            threat = boostedThreat(threat, lastBacklashAttackers, recentHitTicks);
            state = new RiftRitualState(dimensionKey, route, phase, extraction, depletion,
                    fill, integrity, threat, hosts);
            return state;
        }
    }
}
