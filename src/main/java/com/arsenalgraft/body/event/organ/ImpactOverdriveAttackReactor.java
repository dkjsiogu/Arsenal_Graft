package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.mixin.LivingEntityAccessor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.OptionalInt;

/**
 * 蓄能爆发核心(攻击维终局质变):ATTACK 事件结算到 REACTOR 阶段时,乘区已经乘进
 * {@link BodyEvent#totalMagnitude()}、蓄能已经由 mechanical_attack.json 的修饰规则注入
 * {@link BodyEvent#bonus()};本器官把"乘区多出的当量 + 蓄能"兑现成一次真实重击。
 *
 * <p>这是攻击维从"几百"跨到"万"的兑现器:放大器乘区本身只改事件当量
 * (totalMagnitude),原伤害路径读 {@code event.bonus()} 与 vanilla 挥击——没有本器官时,
 * 乘区从不进真实伤害。装上它,{@code (基础挥击 + 蓄能) × 乘区} 的增量才真正砸进目标。</p>
 *
 * <p>三条护栏:
 * <ul>
 *   <li><b>只兑现增量</b>——{@code increment = totalMagnitude - base},无乘区无蓄能时
 *       零效果,不白嫖基础挥击(单独站着是死的,元规则而非属性);</li>
 *   <li><b>真实伤害路径</b>——{@code target.hurt(playerAttack)} 直接走原版伤害结算;
 *       递归由调用方窗口天然防住(两条机械攻击路径都包在 runSecondaryAttack 的
 *       isProcessingSecondary 内,本器官触发的 LivingDamageEvent.Post 直接返回);</li>
 *   <li><b>命中窗口</b>——{@link OverdriveDamageWindow} 保护目标无敌帧,让爆发与同轮
 *       机械臂挥击共享命中窗口(而非互吃 20 tick 无敌)。</li>
 * </ul></p>
 */
public final class ImpactOverdriveAttackReactor implements BodyEventOrgan {

    /** 每单位乘区当量的兑现伤害。指数律调优:完全体乘区(~10²-10⁴)兑出十万级单发。 */
    private static final double DAMAGE_PER_MAGNITUDE = 2000.0D;
    /** 每点蓄能(bonus)的追加伤害——蓄能越满,重击越猛(二次曲线的一翼)。 */
    private static final double DAMAGE_PER_STORED = 1.0D;
    /** 单发爆发伤害上界:配合类目/事件封顶 128/16384,完全体单发十万级。 */
    private static final double MAX_BURST_DAMAGE = 250_000.0D;

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.ATTACK;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.magnitude() > 0.0D && matchesContract(context.profiles());
    }

    /** 契约门槛:任一激活 profile 同时监听 stored_impact 与 attack_request。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.listens().contains(BodySignal.STORED_IMPACT)
                        && profile.listens().contains(BodySignal.ATTACK_REQUEST));
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        double base = event.magnitude();
        double stored = event.bonus();
        double increment = event.totalMagnitude() - base;
        if (increment <= 0.0D && stored <= 0.0D) {
            return;
        }
        double damage = Math.min(MAX_BURST_DAMAGE,
                increment * DAMAGE_PER_MAGNITUDE + stored * DAMAGE_PER_STORED);
        if (damage <= 0.0D) {
            return;
        }
        ServerPlayer player = context.player();
        LivingEntity target = resolveTarget(context, event);
        if (player == null || target == null || !target.isAlive() || player.isDeadOrDying()) {
            return;
        }
        try (OverdriveDamageWindow window = OverdriveDamageWindow.capture(target)) {
            window.openHit();
            target.hurt(player.damageSources().playerAttack(player), (float) damage);
            window.captureHitResult();
        }
    }

    /** 事件 subject 指向实体目标(与 stored_impact 消费路径一致);非实体事件不兑现。 */
    private static LivingEntity resolveTarget(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        if (context.player() == null) {
            return null;
        }
        OptionalInt entityId = PlayerBodySignalRuntime.parseEntitySubject(event.subject());
        if (entityId.isEmpty()) {
            return null;
        }
        var entity = context.player().serverLevel().getEntity(entityId.getAsInt());
        return entity instanceof LivingEntity living ? living : null;
    }

    /**
     * 极简命中窗口(参考 combat 包 ConcurrentDamageWindow 的同一套原语):把目标无敌帧
     * 归零后开打,结算后把窗口内出现的最大值回填——同轮多段伤害共享一次命中,互不吞伤。
     */
    static final class OverdriveDamageWindow implements AutoCloseable {

        private final LivingEntity target;
        private final LivingEntityAccessor targetAccess;
        private final int originalInvulnerableTime;
        private final int originalHurtTime;
        private final int originalHurtDuration;
        private final float originalLastHurt;
        private int maxInvulnerableTime;
        private int maxHurtTime;
        private int maxHurtDuration;
        private float maxLastHurt;

        private OverdriveDamageWindow(LivingEntity target) {
            this.target = target;
            this.targetAccess = (LivingEntityAccessor) target;
            this.originalInvulnerableTime = target.invulnerableTime;
            this.originalHurtTime = target.hurtTime;
            this.originalHurtDuration = target.hurtDuration;
            this.originalLastHurt = targetAccess.arsenalgraft$getLastHurt();
            this.maxInvulnerableTime = originalInvulnerableTime;
            this.maxHurtTime = originalHurtTime;
            this.maxHurtDuration = originalHurtDuration;
            this.maxLastHurt = originalLastHurt;
        }

        static OverdriveDamageWindow capture(LivingEntity target) {
            return new OverdriveDamageWindow(target);
        }

        void openHit() {
            target.invulnerableTime = 0;
            targetAccess.arsenalgraft$setLastHurt(0.0F);
        }

        void captureHitResult() {
            maxInvulnerableTime = Math.max(maxInvulnerableTime, target.invulnerableTime);
            maxHurtTime = Math.max(maxHurtTime, target.hurtTime);
            maxHurtDuration = Math.max(maxHurtDuration, target.hurtDuration);
            maxLastHurt = Math.max(maxLastHurt, targetAccess.arsenalgraft$getLastHurt());
        }

        @Override
        public void close() {
            target.invulnerableTime = maxInvulnerableTime;
            target.hurtTime = maxHurtTime;
            target.hurtDuration = maxHurtDuration;
            targetAccess.arsenalgraft$setLastHurt(maxLastHurt);
        }
    }
}
