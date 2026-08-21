package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.rule.BuildIndex;
import com.arsenalgraft.rule.EventField;
import com.arsenalgraft.rule.RuleContext;
import com.arsenalgraft.rule.SelfStat;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 模拟器侧的 {@link RuleContext}:让打桩模型能**真的对发布的规则求值**。
 *
 * <p>这是 {@code RuleValue}/{@code RuleCondition} 刻意不依赖 Minecraft 的兑现点。
 * 在它出现之前,模拟器只调 {@code AmplifierSolver},于是**带条件的放大器**
 * (如"蓄能 ≥12 才翻倍")在模型里等于不存在——一个装了它的构筑会被低估。</p>
 *
 * <p>诚实边界:这里的信号值是**建模假设**(见 {@link SimConstants}),不是真实运行时黑板。
 * 所以模拟器给出的是"在典型战斗状态下这条规则会不会命中",不是逐 tick 精确重放。
 * 效果层不在此列——模拟器只读条件与倍率,不施加效果。</p>
 */
public final class SimRuleContext implements RuleContext {

    private final BuildIndex build;
    private final Map<BodySignal, Double> signals = new EnumMap<>(BodySignal.class);
    private final String bus;
    private final String route;
    private final double healthRatio;

    private SimRuleContext(BuildIndex build, String bus, String route, double healthRatio) {
        this.build = build;
        this.bus = bus;
        this.route = route;
        this.healthRatio = healthRatio;
    }

    /**
     * 为一次总线结算构造上下文。
     *
     * @param build 参与结算的构筑。
     * @param bus   正在结算的总线(attack / cast / defend / move …)。
     * @param route 事件路线;主题类目的命中判定要用。
     */
    @Nonnull
    public static SimRuleContext of(@Nonnull List<ModificationTemplate> build,
                                    @Nonnull String bus,
                                    @Nonnull String route) {
        List<ModificationBodyProfile> profiles = new ArrayList<>(build.size());
        List<String> tags = new ArrayList<>();
        for (ModificationTemplate template : build) {
            profiles.add(template.getBodyProfile());
            tags.addAll(template.getTags());
        }
        SimRuleContext context = new SimRuleContext(new BuildIndex(profiles, tags), bus, route, 1.0D);
        context.seedSignals(profiles);
        return context;
    }

    /**
     * 用建模假设播种信号值。只播那些**规则真的会读**的量,而不是假装模拟整块黑板。
     *
     * <p>取值口径:</p>
     * <ul>
     *   <li>{@code stored_impact} —— 稳态蓄能({@link SimConstants#STORED_IMPACT_AVG}),
     *       构筑里每多一个输出它的器官就多一份;</li>
     *   <li>{@code heat} —— 按额外攻击流/施法通道估算的热量;</li>
     *   <li>其余按"有器官输出它就给一个名义值,否则 0"——足以让契约类条件正确门控。</li>
     * </ul>
     */
    private void seedSignals(List<ModificationBodyProfile> profiles) {
        int storedProducers = build.organsOutputting(BodySignal.STORED_IMPACT);
        if (storedProducers > 0) {
            signals.put(BodySignal.STORED_IMPACT, SimConstants.STORED_IMPACT_AVG * storedProducers);
        }
        int heatProducers = build.organsOutputting(BodySignal.HEAT);
        if (heatProducers > 0) {
            signals.put(BodySignal.HEAT, SimConstants.HEAT_PER_EXTRA_FLOW * heatProducers);
        }
        for (ModificationBodyProfile profile : profiles) {
            for (BodySignal output : profile.outputs()) {
                signals.putIfAbsent(output, 1.0D);
            }
        }
    }

    /** 覆盖某条信号的建模值(敏感度分析/单测用)。 */
    @Nonnull
    public SimRuleContext withSignal(@Nonnull BodySignal signal, double value) {
        signals.put(signal, value);
        return this;
    }

    @Override
    public double signal(@Nonnull BodySignal signal) {
        return signals.getOrDefault(signal, 0.0D);
    }

    @Override
    public double signalFromSource(@Nonnull BodySignal signal, @Nonnull String source) {
        // 打桩模型不追踪信号来源;按"来自任意源"处理,避免误把规则判成不命中。
        return signal(signal);
    }

    @Override
    public double signalExcludingSource(@Nonnull BodySignal signal, @Nonnull String excludedSource) {
        return signal(signal);
    }

    @Override
    public int signalSources(@Nonnull BodySignal signal) {
        return build.organsOutputting(signal);
    }

    @Override
    public double self(@Nonnull SelfStat stat) {
        return switch (stat) {
            case HEALTH_RATIO -> healthRatio;
            case HEALTH, MAX_HEALTH -> SimConstants.BASE_HEALTH;
            case ORGAN_COUNT -> build.organCount();
            default -> 0.0D;
        };
    }

    @Override
    public double attribute(@Nonnull String attributeId) {
        // 打桩模型不建属性表;属性驱动的规则在模拟器里读作 0(会被低估,已知取舍)。
        return 0.0D;
    }

    @Nonnull
    @Override
    public BuildIndex build() {
        return build;
    }

    @Override
    public boolean hasEvent() {
        return true;
    }

    @Override
    public double event(@Nonnull EventField field) {
        return switch (field) {
            case MAGNITUDE, TOTAL -> 1.0D;
            case MULTIPLIER -> 1.0D;
            case BONUS, DAMAGE, CHAIN_DEPTH, CHAIN_EVENTS -> 0.0D;
        };
    }

    @Nonnull
    @Override
    public String eventRoute() {
        return route;
    }

    @Nonnull
    @Override
    public String eventBus() {
        return bus;
    }

    @Override
    public boolean eventFlag(@Nonnull String flag) {
        // 打桩模型没有旗标(旗标由真实执行路径累积);引用旗标的规则不进模型,已知取舍。
        return false;
    }

    @Override
    public boolean damageTypeMatches(@Nonnull String typeOrTag) {
        // 打桩模型没有伤害源;伤害类型条件一律不命中(该类规则不进模型,已知取舍)。
        return false;
    }
}
