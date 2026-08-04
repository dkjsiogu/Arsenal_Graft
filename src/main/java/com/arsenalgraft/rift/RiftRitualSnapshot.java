package com.arsenalgraft.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 镇守仪式条目里"能跨会话存活"的标量部分。
 *
 * <p>把它从运行时条目里单独拎出来有两个理由:存档格式变成一份显式契约而不是私有实现细节,
 * 以及这部分不碰方块注册表,因而可以在纯 JUnit 里做往返断言——地形节点那部分做不到。
 *
 * <p>刻意不在这里的字段:{@code lastBacklashAttackers} 是当下的战斗压力,
 * {@code structure} 与 {@code deployedHostCount} 会在回读后第一次 tick 重扫得到。
 * 存下它们等于把过期的据点快照当成事实。
 */
public record RiftRitualSnapshot(
        RiftRitualRoute route,
        RiftRitualPhase phase,
        @Nullable ResourceLocation dimensionKey,
        @Nullable BlockPos altarPos,
        int ticks,
        int hitCooldown,
        int recentHitTicks,
        int maintenanceTicks,
        int vesselExposureTicks,
        int governorStabilizedTicks,
        float altarDamage,
        float vesselClaimedFill
) {
    private static final String KEY_ROUTE = "Route";
    private static final String KEY_PHASE = "Phase";
    private static final String KEY_DIMENSION = "Dimension";
    private static final String KEY_ALTAR_X = "AltarX";
    private static final String KEY_ALTAR_Y = "AltarY";
    private static final String KEY_ALTAR_Z = "AltarZ";
    private static final String KEY_TICKS = "Ticks";
    private static final String KEY_HIT_COOLDOWN = "HitCooldown";
    private static final String KEY_RECENT_HIT = "RecentHitTicks";
    private static final String KEY_MAINTENANCE = "MaintenanceTicks";
    private static final String KEY_VESSEL_EXPOSURE = "VesselExposureTicks";
    private static final String KEY_GOVERNOR = "GovernorTicks";
    private static final String KEY_ALTAR_DAMAGE = "AltarDamage";
    private static final String KEY_VESSEL_CLAIMED = "VesselClaimed";

    public RiftRitualSnapshot {
        route = route == null ? RiftRitualRoute.MECHANICAL : route;
        phase = phase == null ? RiftRitualPhase.INACTIVE : phase;
        altarPos = altarPos == null ? null : altarPos.immutable();
        ticks = Math.max(0, ticks);
        hitCooldown = Math.max(0, hitCooldown);
        recentHitTicks = Math.max(0, recentHitTicks);
        maintenanceTicks = Math.max(0, maintenanceTicks);
        vesselExposureTicks = Math.max(0, vesselExposureTicks);
        governorStabilizedTicks = Math.max(0, governorStabilizedTicks);
        altarDamage = clamp01(altarDamage);
        vesselClaimedFill = clamp01(vesselClaimedFill);
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_ROUTE, route.name());
        tag.putString(KEY_PHASE, phase.name());
        if (dimensionKey != null) {
            tag.putString(KEY_DIMENSION, dimensionKey.toString());
        }
        if (altarPos != null) {
            tag.putInt(KEY_ALTAR_X, altarPos.getX());
            tag.putInt(KEY_ALTAR_Y, altarPos.getY());
            tag.putInt(KEY_ALTAR_Z, altarPos.getZ());
        }
        tag.putInt(KEY_TICKS, ticks);
        tag.putInt(KEY_HIT_COOLDOWN, hitCooldown);
        tag.putInt(KEY_RECENT_HIT, recentHitTicks);
        tag.putInt(KEY_MAINTENANCE, maintenanceTicks);
        tag.putInt(KEY_VESSEL_EXPOSURE, vesselExposureTicks);
        tag.putInt(KEY_GOVERNOR, governorStabilizedTicks);
        tag.putFloat(KEY_ALTAR_DAMAGE, altarDamage);
        tag.putFloat(KEY_VESSEL_CLAIMED, vesselClaimedFill);
        return tag;
    }

    /** 回读。缺字段、坏枚举、坏维度 id 都退回安全默认值,不让一份旧存档炸掉登录流程。 */
    public static RiftRitualSnapshot fromTag(CompoundTag tag) {
        BlockPos altar = tag.contains(KEY_ALTAR_X)
                ? new BlockPos(tag.getInt(KEY_ALTAR_X), tag.getInt(KEY_ALTAR_Y), tag.getInt(KEY_ALTAR_Z))
                : null;
        ResourceLocation dimension = tag.contains(KEY_DIMENSION)
                ? ResourceLocation.tryParse(tag.getString(KEY_DIMENSION))
                : null;
        return new RiftRitualSnapshot(
                parseEnum(RiftRitualRoute.class, tag.getString(KEY_ROUTE), RiftRitualRoute.MECHANICAL),
                parseEnum(RiftRitualPhase.class, tag.getString(KEY_PHASE), RiftRitualPhase.INACTIVE),
                dimension,
                altar,
                tag.getInt(KEY_TICKS),
                tag.getInt(KEY_HIT_COOLDOWN),
                tag.getInt(KEY_RECENT_HIT),
                tag.getInt(KEY_MAINTENANCE),
                tag.getInt(KEY_VESSEL_EXPOSURE),
                tag.getInt(KEY_GOVERNOR),
                tag.getFloat(KEY_ALTAR_DAMAGE),
                tag.getFloat(KEY_VESSEL_CLAIMED));
    }

    private static <T extends Enum<T>> T parseEnum(Class<T> type, String name, T fallback) {
        if (name == null || name.isEmpty()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
