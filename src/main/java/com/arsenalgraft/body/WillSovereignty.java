package com.arsenalgraft.body;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.EnumMap;

/**
 * 意志主权（Will Sovereignty）纯计算体系：将玩家已激活与已同化的改造件数
 * 派生为「意志深度 D = N + 2A」与五阶解缚阶梯，驱动物理枷锁逐步释放。
 *
 * <p>独立于 {@link com.arsenalgraft.combat.CombatSurvivalScaling.GrowthStage}，
 * 不引入新货币或刷级经验条，也不影响怪物威胁度定标。</p>
 */
public final class WillSovereignty {

    public static final int MAX_ASSIMILATED = 10;
    public static final int HOST_CAPACITY_PER_ASSIMILATED = 2;

    public enum WillTier {
        TIER_0(0, 0, "mortal",
                0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D,
                0, false, false),
        TIER_1(1, 1, "unbound",
                1.1D, 1.0D, 0.15D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D,
                1, false, false),
        TIER_2(2, 4, "extended",
                1.1D, 2.0D, 0.30D, 3.0D, 0.60D, 0.50D, 0.50D, 0.0D,
                2, false, false),
        TIER_3(3, 9, "sovereign",
                1.6D, 3.5D, 0.55D, 6.0D, 1.00D, 0.85D, 0.85D, 0.0D,
                3, true, false),
        TIER_4(4, 16, "true_player",
                1.6D, 5.0D, 0.90D, 6.0D, 1.00D, 1.00D, 1.00D, -1.0D,
                3, true, true);

        private final int rank;
        private final int minDepth;
        private final String id;
        private final double stepHeightFloor;
        private final double blockReachBonus;
        private final double breakSpeedBonus;
        private final double safeFallBonus;
        private final double submergedMiningFloor;
        private final double waterMovementFloor;
        private final double movementEfficiencyFloor;
        private final double fallDamageMultiplierTotal;
        private final int axiomSlots;
        private final boolean fieldReconstruct;
        private final boolean homeHover;

        WillTier(int rank, int minDepth, String id,
                 double stepHeightFloor, double blockReachBonus, double breakSpeedBonus,
                 double safeFallBonus, double submergedMiningFloor, double waterMovementFloor,
                 double movementEfficiencyFloor, double fallDamageMultiplierTotal,
                 int axiomSlots, boolean fieldReconstruct, boolean homeHover) {
            this.rank = rank;
            this.minDepth = minDepth;
            this.id = id;
            this.stepHeightFloor = stepHeightFloor;
            this.blockReachBonus = blockReachBonus;
            this.breakSpeedBonus = breakSpeedBonus;
            this.safeFallBonus = safeFallBonus;
            this.submergedMiningFloor = submergedMiningFloor;
            this.waterMovementFloor = waterMovementFloor;
            this.movementEfficiencyFloor = movementEfficiencyFloor;
            this.fallDamageMultiplierTotal = fallDamageMultiplierTotal;
            this.axiomSlots = axiomSlots;
            this.fieldReconstruct = fieldReconstruct;
            this.homeHover = homeHover;
        }

        public int rank() { return rank; }
        public int minDepth() { return minDepth; }
        public String id() { return id; }
        public double stepHeightFloor() { return stepHeightFloor; }
        public double blockReachBonus() { return blockReachBonus; }
        public double breakSpeedBonus() { return breakSpeedBonus; }
        public double safeFallBonus() { return safeFallBonus; }
        public double submergedMiningFloor() { return submergedMiningFloor; }
        public double waterMovementFloor() { return waterMovementFloor; }
        public double movementEfficiencyFloor() { return movementEfficiencyFloor; }
        public double fallDamageMultiplierTotal() { return fallDamageMultiplierTotal; }
        public int axiomSlots() { return axiomSlots; }
        public boolean fieldReconstruct() { return fieldReconstruct; }
        public boolean homeHover() { return homeHover; }

        public String translationKey() {
            return switch (this) {
                case TIER_0 -> "gui.arsenalgraft.will.tier.mortal";
                case TIER_1 -> "gui.arsenalgraft.will.tier.unbound";
                case TIER_2 -> "gui.arsenalgraft.will.tier.extended";
                case TIER_3 -> "gui.arsenalgraft.will.tier.sovereign";
                case TIER_4 -> "gui.arsenalgraft.will.tier.true_player";
            };
        }

        public String unlocksKey() {
            return switch (this) {
                case TIER_0 -> "gui.arsenalgraft.will.unlocks.mortal";
                case TIER_1 -> "gui.arsenalgraft.will.unlocks.unbound";
                case TIER_2 -> "gui.arsenalgraft.will.unlocks.extended";
                case TIER_3 -> "gui.arsenalgraft.will.unlocks.sovereign";
                case TIER_4 -> "gui.arsenalgraft.will.unlocks.true_player";
            };
        }

        @Nullable
        public WillTier next() {
            return switch (this) {
                case TIER_0 -> TIER_1;
                case TIER_1 -> TIER_2;
                case TIER_2 -> TIER_3;
                case TIER_3 -> TIER_4;
                case TIER_4 -> null;
            };
        }

        public static WillTier forDepth(int depth) {
            if (depth >= TIER_4.minDepth) return TIER_4;
            if (depth >= TIER_3.minDepth) return TIER_3;
            if (depth >= TIER_2.minDepth) return TIER_2;
            if (depth >= TIER_1.minDepth) return TIER_1;
            return TIER_0;
        }
    }

    public record Snapshot(
            int activeCount,
            int assimilatedCount,
            int depth,
            WillTier tier,
            @Nullable WillTier nextTier,
            int depthToNext
    ) {
        public float progressToNext() {
            if (nextTier == null) return 1.0F;
            int span = Math.max(1, nextTier.minDepth() - tier.minDepth());
            return Math.max(0.0F, Math.min(1.0F, (depth - tier.minDepth()) / (float) span));
        }
    }

    private WillSovereignty() {}

    @Nonnull
    public static Snapshot compute(@Nullable Collection<InstalledModification> modifications) {
        int active = 0;
        int assimilated = 0;
        if (modifications != null) {
            for (InstalledModification mod : modifications) {
                if (mod == null || !mod.isActive()) continue;
                ModificationTemplate template = mod.getTemplate();
                if (template == null) continue;
                active++;
                if (mod.isAssimilated()) {
                    assimilated++;
                }
            }
        }
        int depth = active + 2 * assimilated;
        WillTier tier = WillTier.forDepth(depth);
        WillTier next = tier.next();
        int remaining = next == null ? 0 : Math.max(0, next.minDepth() - depth);
        return new Snapshot(active, assimilated, depth, tier, next, remaining);
    }

    @Nonnull
    public static Snapshot of(@Nullable Player player) {
        if (player == null) {
            return compute(null);
        }
        return compute(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications());
    }

    public static boolean canFieldReconstruct(@Nullable Player player) {
        return player != null && (player.isCreative() || of(player).tier().fieldReconstruct());
    }

    public static boolean canHomeHover(@Nullable Player player) {
        return player != null && of(player).tier().homeHover();
    }

    public static int maxAxiomSlots(@Nullable Player player) {
        if (player == null) return 0;
        return player.isCreative() ? 3 : of(player).tier().axiomSlots();
    }

    /** 仅补足到目标下限，绝不向下覆盖外部模组或更高能力赋予的正收益。 */
    public static double complementDelta(double currentExternalValue, double targetFloor) {
        if (targetFloor <= 0.0D) return 0.0D;
        return Math.max(0.0D, targetFloor - currentExternalValue);
    }

    /** 同化反哺宿主承载力：每同化 1 件启用器官，为宿主 4 项容量各 +2。 */
    @Nonnull
    public static BodyHostProfile applyAssimilationCapacity(@Nonnull BodyHostProfile base,
                                                            @Nullable Collection<InstalledModification> modifications) {
        int bonus = 0;
        if (modifications != null) {
            for (InstalledModification mod : modifications) {
                if (mod != null && mod.isActive() && mod.isAssimilated()) {
                    bonus += HOST_CAPACITY_PER_ASSIMILATED;
                }
            }
        }
        if (bonus <= 0) {
            return base;
        }
        EnumMap<BodyResource, Integer> boosted = new EnumMap<>(BodyResource.class);
        for (BodyResource resource : BodyResource.values()) {
            boosted.put(resource, base.capacity(resource) + bonus);
        }
        return new BodyHostProfile(base.type(), base.controlMode(), boosted, base.slots());
    }
}
