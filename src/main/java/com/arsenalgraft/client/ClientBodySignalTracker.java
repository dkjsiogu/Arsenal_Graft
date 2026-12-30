package com.arsenalgraft.client;

import com.arsenalgraft.network.BodySignalEventPacket.EventKind;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端轻量化身体信号/主动技动作脉冲追踪器。
 *
 * <p>仅在服务端确认技能、术式或反射弧真正释放成功并下发 {@link com.arsenalgraft.network.BodySignalEventPacket}
 * 后记录，驱动第一人称改装战臂与第三人称外显层的 14 tick 衰减发力动作。</p>
 */
public final class ClientBodySignalTracker {
    public static final float DEFAULT_DURATION_TICKS = 14.0F;

    public record Pulse(EventKind kind, long startTick, float amount, float durationTicks) {}

    public record ActiveImpulse(EventKind kind, float strength, float amount) {}

    private static final Map<Integer, Pulse> PULSES = new ConcurrentHashMap<>();

    private ClientBodySignalTracker() {}

    public static boolean isActionPulse(@Nullable EventKind kind) {
        if (kind == null) return false;
        return switch (kind) {
            case SKILL_CAST_MECH, SKILL_CAST_FLESH, SKILL_CAST_ARCANE, SKILL_CAST_PHASE, COUNTER_TRIGGER -> true;
            default -> false;
        };
    }

    public static void record(int entityId, EventKind kind, float amount) {
        if (!isActionPulse(kind)) return;
        var level = net.minecraft.client.Minecraft.getInstance().level;
        long now = level == null ? 0L : level.getGameTime();
        recordAt(entityId, kind, now, Math.max(0.5F, amount), DEFAULT_DURATION_TICKS);
    }

    public static void recordAt(int entityId, EventKind kind, long startTick, float amount, float durationTicks) {
        if (!isActionPulse(kind)) return;
        PULSES.put(entityId, new Pulse(kind, startTick, amount, Math.max(1.0F, durationTicks)));
    }

    /** 计算快起慢收的发力衰减曲线（0..1）：前 2 tick 迅猛冲顶，随后平方缓出至 0。 */
    public static float decayCurve(float ageTicks, float durationTicks) {
        if (ageTicks < 0.0F || durationTicks <= 0.0F || ageTicks >= durationTicks) return 0.0F;
        if (ageTicks <= 2.0F) {
            return Mth.clamp(ageTicks / 2.0F, 0.25F, 1.0F);
        }
        float remaining = 1.0F - (ageTicks - 2.0F) / Math.max(1.0F, durationTicks - 2.0F);
        return Mth.clamp(remaining * remaining, 0.0F, 1.0F);
    }

    @Nullable
    public static ActiveImpulse impulse(@Nullable Entity entity, float partialTick) {
        if (entity == null) return null;
        return impulseAt(entity.getId(), entity.level().getGameTime(), partialTick);
    }

    @Nullable
    public static ActiveImpulse impulseAt(int entityId, long gameTime, float partialTick) {
        Pulse pulse = PULSES.get(entityId);
        if (pulse == null) return null;
        float age = (gameTime - pulse.startTick()) + partialTick;
        if (age < -1.0F || age >= pulse.durationTicks()) {
            PULSES.remove(entityId, pulse);
            return null;
        }
        float strength = decayCurve(Math.max(0.0F, age), pulse.durationTicks());
        return strength <= 0.001F ? null : new ActiveImpulse(pulse.kind(), strength, pulse.amount());
    }

    public static void clear() {
        PULSES.clear();
    }
}
