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

    /** 黑板上这条威胁评估由夜枭眼写入时的源标记。 */
    static final String SOURCE = "owl_eye";
    private static final ResourceLocation NIGHT_DAMAGE_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "owl_eye_night_damage");

    /** 夜晚时间窗起点(含):19:00。 */
    static final long NIGHT_START = 13000L;
    /** 夜晚时间窗终点(不含):05:00,23000 起进入黎明。 */
    static final long NIGHT_END = 23000L;
    /** 夜晚攻击加成:基础攻击力 1..7+,+1.5 是小幅。 */
    static final double NIGHT_DAMAGE_BONUS = 1.5D;
    /** 夜晚威胁评估基线:0.25 = "低威胁",让身体在夜里保持最低警觉。 */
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
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.listens().size() == 1
                        && profile.listens().contains(BodySignal.VIBRATION_MAP)
                        && profile.outputs().size() == 1
                        && profile.outputs().contains(BodySignal.THREAT_SCORE));
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        boolean night = isNight(player.serverLevel().getDayTime());
        applyNightDamage(player, night);
        applyThreatFloor(context.network(), night);
    }

    /**
     * 纯函数:世界日时间(任意长)对 24000 取模后落在 [13000, 23000) 即为夜晚。
     *
     * <p>用 {@link Math#floorMod} 而不是 {@code %} 取模,负数(极端调试值)也能正确回绕。</p>
     */
    static boolean isNight(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= NIGHT_START && t < NIGHT_END;
    }

    private static void applyNightDamage(ServerPlayer player, boolean night) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance == null) {
            return;
        }
        instance.removeModifier(NIGHT_DAMAGE_MODIFIER_ID);
        if (night) {
            instance.addTransientModifier(new AttributeModifier(
                    NIGHT_DAMAGE_MODIFIER_ID, NIGHT_DAMAGE_BONUS, AttributeModifier.Operation.ADD_VALUE));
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
