package com.arsenalgraft.rule;

import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyTickPhase;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Objects;

/**
 * 一条规则的挂载点——它什么时候被看一眼。
 *
 * <p>四类:</p>
 * <ul>
 *   <li>{@link Kind#BUS} —— 六条身体事件总线 × 四个角色(SOURCE/AMPLIFIER/MODIFIER/REACTOR)。
 *       角色即派发顺序,省略时默认 REACTOR("这件事发生之后,我做点什么")。</li>
 *   <li>{@link Kind#TICK} —— 每 tick 流水线的某个相位。</li>
 *   <li>{@link Kind#LIFECYCLE} —— 安装 / 卸载。</li>
 *   <li>{@link Kind#DAMAGE} —— 造成伤害 / 承受伤害。入口 {@link RuleDamageHandler}
 *       (LivingIncomingDamageEvent,排在招架之后),带真实 {@code DamageSource}。</li>
 * </ul>
 *
 * <p>JSON 写法:</p>
 * <pre>
 * "when": "attack"                              // 总线简写,角色默认 reactor
 * "when": { "bus": "attack", "role": "amplifier" }
 * "when": { "tick": "sense" }
 * "when": { "lifecycle": "install" }
 * "when": { "damage": "taken" }
 * </pre>
 */
public record RuleTrigger(
        @Nonnull Kind kind,
        @Nullable BodyEventType bus,
        @Nullable BodyEventRole role,
        @Nullable BodyTickPhase phase,
        @Nullable Lifecycle lifecycle,
        @Nullable DamageDirection damage
) {

    public enum Kind {
        BUS, TICK, LIFECYCLE, DAMAGE
    }

    public enum Lifecycle {
        INSTALL("install"),
        UNINSTALL("uninstall");

        private final String id;

        Lifecycle(String id) {
            this.id = id;
        }

        @Nonnull
        public String id() {
            return id;
        }

        @Nullable
        public static Lifecycle byId(@Nonnull String id) {
            String normalized = id.trim().toLowerCase(Locale.ROOT);
            for (Lifecycle value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return null;
        }
    }

    public enum DamageDirection {
        /** 本体作为攻击方造成的伤害。 */
        DEALT("dealt"),
        /** 本体承受的伤害。 */
        TAKEN("taken");

        private final String id;

        DamageDirection(String id) {
            this.id = id;
        }

        @Nonnull
        public String id() {
            return id;
        }

        @Nullable
        public static DamageDirection byId(@Nonnull String id) {
            String normalized = id.trim().toLowerCase(Locale.ROOT);
            for (DamageDirection value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return null;
        }
    }

    public RuleTrigger {
        Objects.requireNonNull(kind, "kind");
    }

    @Nonnull
    public static RuleTrigger bus(@Nonnull BodyEventType bus, @Nonnull BodyEventRole role) {
        return new RuleTrigger(Kind.BUS, bus, role, null, null, null);
    }

    @Nonnull
    public static RuleTrigger tick(@Nonnull BodyTickPhase phase) {
        return new RuleTrigger(Kind.TICK, null, null, phase, null, null);
    }

    @Nonnull
    public static RuleTrigger lifecycle(@Nonnull Lifecycle lifecycle) {
        return new RuleTrigger(Kind.LIFECYCLE, null, null, null, lifecycle, null);
    }

    @Nonnull
    public static RuleTrigger damage(@Nonnull DamageDirection direction) {
        return new RuleTrigger(Kind.DAMAGE, null, null, null, null, direction);
    }

    /** 人类可读形式,用于日志与错误信息。 */
    @Nonnull
    public String describe() {
        return switch (kind) {
            case BUS -> "bus:" + lower(bus) + "/" + lower(role);
            case TICK -> "tick:" + lower(phase);
            case LIFECYCLE -> "lifecycle:" + (lifecycle == null ? "?" : lifecycle.id());
            case DAMAGE -> "damage:" + (damage == null ? "?" : damage.id());
        };
    }

    private static String lower(@Nullable Enum<?> value) {
        return value == null ? "?" : value.name().toLowerCase(Locale.ROOT);
    }
}
