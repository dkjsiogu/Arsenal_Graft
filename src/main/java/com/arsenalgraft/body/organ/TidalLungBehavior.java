package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nonnull;
import java.util.Collection;

/**
 * SENSE：潮汐肺感知水体与降雨,浸入即自动供氧 + 小幅游泳加速,出水即消退。
 *
 * <p>环境锚定类改造——"世界是身体的外围神经":判定完全来自环境(水下/雨天),
 * 玩家不需要按任何键、不需要维持任何状态;身体只是"站在水里所以能呼吸"。</p>
 *
 * <p>为什么是 Java 而不是规则语言:规则语言没有"读流体/方块"的判定算子
 * (值表达式只有 self/attribute/signal/count,专用条件只有伤害/事件/契约),
 * 也没有"施加药水效果"的效果原语。所以感知(纯函数)与施加都由本类完成,
 * 模板 {@code tidal_lung.json} 只声明契约(输出 tidal_flow)。</p>
 */
public final class TidalLungBehavior implements OrganBehavior {

    private static final String SOURCE = "tidal_lung";

    /** 每次施加的水下呼吸时长(tick);每 tick 刷新,出水后最多残留 2 秒自然消退。 */
    private static final int BREATHING_DURATION_TICKS = 40;

    /** 小幅游泳加速:movement_speed 的基准乘区 +20%(该属性同时喂养泳速,见原版 swim 路径)。 */
    private static final double SWIM_BOOST = 0.20D;

    /** 完全浸没的潮汐强度。 */
    private static final double SUBMERGED_FLOW = 1.0D;

    /** 仅降雨的潮汐强度:略低于浸没,给下游信号一个可读的梯度。 */
    private static final double RAIN_FLOW = 0.6D;

    private static final ResourceLocation SWIM_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "tidal_lung_swim");

    /** 常驻实例可安全共享:{@code addEffect} 会拷贝一份。ambient + 不可见 = 无粒子、无 HUD 图标。 */
    private static final MobEffectInstance BREATHING_INSTANCE =
            new MobEffectInstance(MobEffects.WATER_BREATHING, BREATHING_DURATION_TICKS, 0, true, false);

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 23;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 声明输出 tidal_flow(目前只有潮汐肺自己声明,信号即身份)。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.TIDAL_FLOW);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        TidalState state = evaluate(
                player.isUnderWater(),
                player.isInWater(),
                player.level().isRainingAt(player.blockPosition()));

        if (state.waterBreathing()) {
            player.addEffect(BREATHING_INSTANCE);
        }

        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SWIM_MODIFIER_ID);
            if (state.swimBoost()) {
                speed.addTransientModifier(new AttributeModifier(
                        SWIM_MODIFIER_ID, SWIM_BOOST, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            }
        }

        BodySignalNetwork network = context.network();
        if (state.flow() > 0.0D) {
            network.setState(BodySignal.TIDAL_FLOW, state.flow(), SOURCE, null);
        } else {
            network.clear(BodySignal.TIDAL_FLOW);
        }
    }

    /**
     * 环境感知的纯函数折叠:把三个环境布尔值折成这一 tick 的潮汐状态。
     *
     * <ul>
     *   <li>{@code underwater} 眼睛在水里 → 供氧(防溺) + 全潮汐信号;</li>
     *   <li>{@code inWater} 身体在水里(含水面游泳/浅滩涉水)→ 游泳加速;</li>
     *   <li>{@code raining} 头顶降雨 → 供氧(无意义的赠品,纯风味) + 半潮汐信号,不加速陆行。</li>
     * </ul>
     */
    static TidalState evaluate(boolean underwater, boolean inWater, boolean raining) {
        return new TidalState(
                underwater || raining,
                inWater,
                underwater ? SUBMERGED_FLOW : raining ? RAIN_FLOW : 0.0D);
    }

    /** 一 tick 的环境判定结果。 */
    record TidalState(boolean waterBreathing, boolean swimBoost, double flow) {
        boolean active() {
            return flow > 0.0D;
        }
    }
}
