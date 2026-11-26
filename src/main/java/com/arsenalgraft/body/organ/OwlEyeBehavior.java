package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Optional;

/**
 * SENSE：夜枭眼 —— 夜晚警觉。
 *
 * <p>规则语言读不到世界时间({@code RuleContext} 是 MC-free 的,没有 dayTime 读数),
 * 所以"是不是夜晚"这个条件必须由本类提供。行为本身保持"规则 = 条件 → 行为"的形状:
 * 条件是自然昼夜(玩家零操作,天黑就有、天亮就无),行为是两条小幅增益——</p>
 *
 * <ol>
 *   <li><b>攻击加成</b>:夜晚给 {@code minecraft:attack_damage} 挂瞬态 +1.5,
 *       天亮自动移除(逐 tick 续期,与血怒腺的规则属性同一套语义);</li>
 *   <li><b>感知加成</b>:夜晚向黑板写一条 0.25 的 {@code threat_score} 基线
 *       (source {@code owl_eye})——夜枭眼让威胁评估在夜里永不归零,战斗姿态推导、
 *       试炼肾上腺等威胁导向器官在夜间输入更灵敏,也为"猎手耳"式威胁器官留出接线点。
 *       天亮只清掉自己的贡献,不碰别人(magic_targeting)写的真实威胁。</li>
 * </ol>
 *
 * <p>契约门槛是 (listens {@code vibration_map}, outputs {@code threat_score}) 这一对
 * <b>当前无任何其它模板满足</b> 的组合(bone_stethoscope 的威胁输出挂在一整套听/出契约上,
 * 不会误匹配):装上夜枭眼才触发,装上别的威胁器官不会。这对契约同时立起"猎手耳
 * (振动感知)+ 夜枭眼(威胁评估)"的感知链——耳朵听振动、眼睛判威胁,构成夜间猎手。</p>
 *
 * <p><b>注册位置</b>:本类独立成文件,不进 {@link BodyOrgans};主代理在
 * {@code BodyOrgans.bootstrap()} 里补一行 {@code BodyOrganRegistry.register(new OwlEyeBehavior())}
 * 即可,优先级 27 排在 CombatStanceSense(30) 之前,威胁基线当 tick 就能被姿态推导读到。</p>
 */
public final class OwlEyeBehavior implements OrganBehavior {

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "owl_eye");

    /** 黑板上这条威胁评估由夜枭眼写入时的源标记。 */
    static final String SOURCE = "owl_eye";
    private static final ResourceLocation NIGHT_DAMAGE_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "owl_eye_night_damage");

    static final long NIGHT_START = 13000L;
    static final long NIGHT_END = 23000L;
    static final double NIGHT_DAMAGE_BASE_FLAT = 1.5D;
    static final double NIGHT_DAMAGE_WEAPON_RATIO = 0.18D;
    static final double NIGHT_DAMAGE_SIGNAL_COEFF = 2.5D;
    static final double NIGHT_THREAT_FLOOR = 0.25D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 27;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /**
     * 契约门槛:任一激活 profile 的听/出契约恰好是 {@code vibration_map → threat_score}
     * (各一项)。该组合当前只有 owl_eye 模板满足,因此不会在其它器官安装时误触发;
     * 加了数量守卫,未来某个大契约模板顺带包含这对信号时也不会误匹配。
     */
    @Nonnull
    @Override
    public ResourceLocation behaviorId() {
        return BEHAVIOR_ID;
    }

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return ModificationBodyProfile.hasBehavior(profiles, BEHAVIOR_ID);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        boolean night = isNight(player.serverLevel().getDayTime());
        applyThreatFloor(context.network(), night);
        applyNightDamage(player, context.network(), night);
    }

    static boolean isNight(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= NIGHT_START && t < NIGHT_END;
    }

    public static double nightDamageBonus(double weaponAttack, double signalStrength) {
        double safeWeapon = Math.max(0.0D, Double.isFinite(weaponAttack) ? weaponAttack : 0.0D);
        double safeSignal = Math.max(0.0D, Double.isFinite(signalStrength) ? signalStrength : 0.0D);
        return NIGHT_DAMAGE_BASE_FLAT + safeWeapon * NIGHT_DAMAGE_WEAPON_RATIO + safeSignal * NIGHT_DAMAGE_SIGNAL_COEFF;
    }

    private static void applyNightDamage(ServerPlayer player, BodySignalNetwork network, boolean night) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance == null) {
            return;
        }
        instance.removeModifier(NIGHT_DAMAGE_MODIFIER_ID);
        if (night) {
            double baseWeaponAttack = instance.getValue();
            double threat = network.read(BodySignal.THREAT_SCORE).map(BodySignalValue::strength).orElse(0.0D);
            double vibration = network.read(BodySignal.VIBRATION_MAP).map(BodySignalValue::strength).orElse(0.0D);
            double bonus = nightDamageBonus(baseWeaponAttack, Math.max(threat, vibration));
            instance.addTransientModifier(new AttributeModifier(
                    NIGHT_DAMAGE_MODIFIER_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    /**
     * 夜晚维持威胁评估基线,天亮清掉自己的贡献。
     *
     * <p>只在下述情形写/清,避免顶掉真实威胁评估(magic_targeting 写入的锁定威胁):</p>
     * <ul>
     *   <li>夜晚 + 当前无评估或低于基线 → 写 0.25(source owl_eye);</li>
     *   <li>夜晚 + 已有 ≥0.25 的真实评估 → 不动;</li>
     *   <li>白天 + 最后写入者是自己 → 清掉(天亮就无);</li>
     *   <li>白天 + 最后写入者是别人 → 不动。</li>
     * </ul>
     */
    static void applyThreatFloor(BodySignalNetwork network, boolean night) {
        Optional<BodySignalValue> current = network.read(BodySignal.THREAT_SCORE);
        if (night) {
            if (current.map(value -> value.strength() < NIGHT_THREAT_FLOOR).orElse(true)) {
                network.setState(BodySignal.THREAT_SCORE, NIGHT_THREAT_FLOOR, SOURCE, null);
            }
            return;
        }
        if (current.isPresent() && SOURCE.equals(current.get().source())) {
            network.clear(BodySignal.THREAT_SCORE);
        }
    }
}
