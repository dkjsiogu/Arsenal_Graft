package com.arsenalgraft.rule;

import com.arsenalgraft.body.AmplifierEntry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 构筑的静态计数层——让**构筑本身**成为数值来源。
 *
 * <p>这是规则语言里 {@code count} 表达式的后端。它数的不是"物品栏里有几个某标签的器官"
 * (那是脆骨症/胸腔的静态属性块模型),而是**信号网络的接线**:哪条信号上挂了多少器官、
 * 这具身体一共动用了多少种信号。胸腔和 Curios 结构上数不出这些——它们没有接线。</p>
 *
 * <p>同一份计数支撑三种完全不同的机制,全部只是数据:</p>
 * <ul>
 *   <li>{@link #organsWired} → 主干共振:接在同一条信号上的器官越多,输出越猛(n 个器官 → n² 量级);</li>
 *   <li>{@link #distinctSignals} → 鱼缸式反堆叠:信号种类越少乘区越大,罚"装得杂"而不罚"装得多";</li>
 *   <li>{@link #organsWithTag} → 玫瑰肌肉式自指计数。</li>
 * </ul>
 *
 * <p>不可变、无 Minecraft 依赖:模拟器可以用同一份计数评估构筑,不必另写一套。
 * 每 tick 构造一次并由 {@link BodyRuleContext} 缓存。</p>
 */
public final class BuildIndex {

    public static final BuildIndex EMPTY = new BuildIndex(List.of(), List.of());

    private final Map<BodySignal, Integer> listening = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, Integer> outputting = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, Integer> wired = new EnumMap<>(BodySignal.class);
    private final Map<String, Integer> tagCounts = new HashMap<>();
    private final int distinctSignals;
    private final int organCount;
    /** 保留原始契约:{@link #hasContract} 要问"同一个器官是否同时满足",聚合计数答不了。 */
    private final List<ModificationBodyProfile> profiles;

    /**
     * @param profiles 已装且激活的身体契约(每个改造一份)。
     * @param tags     已装且激活的模板标签,**允许重复**——两个都带 {@code kinetic} 的改造要数成 2。
     */
    public BuildIndex(@Nonnull Collection<ModificationBodyProfile> profiles,
                      @Nonnull Collection<String> tags) {
        Set<BodySignal> seen = new HashSet<>();
        for (ModificationBodyProfile profile : profiles) {
            // listens/outputs 是 List,同一个 profile 里可能重复声明同一条信号;
            // 计数按"器官"而不是按"声明次数",所以先各自去重。
            Set<BodySignal> listens = Set.copyOf(profile.listens());
            Set<BodySignal> outputs = Set.copyOf(profile.outputs());
            for (BodySignal signal : listens) {
                listening.merge(signal, 1, Integer::sum);
            }
            for (BodySignal signal : outputs) {
                outputting.merge(signal, 1, Integer::sum);
            }
            // 接线数:同时 listens+outputs 同一条信号的器官只算一个——它是一个挂在这条线上的器官,
            // 不是两个。
            Set<BodySignal> touched = new HashSet<>(listens);
            touched.addAll(outputs);
            for (BodySignal signal : touched) {
                wired.merge(signal, 1, Integer::sum);
            }
            seen.addAll(touched);
        }
        for (String tag : tags) {
            if (tag != null && !tag.isBlank()) {
                tagCounts.merge(tag.trim().toLowerCase(Locale.ROOT), 1, Integer::sum);
            }
        }
        this.distinctSignals = seen.size();
        this.organCount = profiles.size();
        this.profiles = List.copyOf(profiles);
    }

    /**
     * 是否存在**同一个**已装器官,同时监听全部 {@code listens} 且输出全部 {@code outputs}。
     *
     * <p>与 {@link #organsListening} 这类聚合计数的区别很关键:计数会把"A 监听、B 输出"
     * 误判成契约成立,而项目里多数门控(如惯性飞轮)要求的是**一个器官**同时具备。
     * 这对应既有的 {@code hasActiveSignalContract} / {@code hasInertialFlywheel} 语义。</p>
     */
    public boolean hasContract(@Nonnull Collection<BodySignal> listens,
                               @Nonnull Collection<BodySignal> outputs) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().containsAll(listens) && profile.outputs().containsAll(outputs)) {
                return true;
            }
        }
        return false;
    }

    /** 有多少已装器官监听这条信号。 */
    public int organsListening(@Nonnull BodySignal signal) {
        return listening.getOrDefault(signal, 0);
    }

    /** 有多少已装器官输出这条信号。 */
    public int organsOutputting(@Nonnull BodySignal signal) {
        return outputting.getOrDefault(signal, 0);
    }

    /** 主干宽度:有多少已装器官接在这条信号上(监听或输出,同一器官只算一次)。 */
    public int organsWired(@Nonnull BodySignal signal) {
        return wired.getOrDefault(signal, 0);
    }

    /** 这具身体一共动用了多少种不同的信号——反堆叠乘区的分母。 */
    public int distinctSignals() {
        return distinctSignals;
    }

    /** 带某标签的已装器官数(玫瑰肌肉式自指计数)。 */
    public int organsWithTag(@Nonnull String tag) {
        return tagCounts.getOrDefault(tag.trim().toLowerCase(Locale.ROOT), 0);
    }

    /**
     * 已装器官声明的全部放大条目({@code body.amplifies} × {@code body.selfClass})。
     *
     * <p>这是"放大器可推导"的数据面:放大不再是一个 Java 器官品类,而是
     * {@code {"multiply_event": {"amp_multiplier": {}}}} 这条规则从构筑里读出来的东西。</p>
     *
     * <p>等级恒为 1;等级化落地后此处改读实例等级。</p>
     */
    @Nonnull
    public List<AmplifierEntry> amplifierEntries() {
        List<AmplifierEntry> entries = new ArrayList<>();
        for (ModificationBodyProfile profile : profiles) {
            if (profile.amplifies().isEmpty()) {
                continue;
            }
            String selfClass = profile.selfClass();
            for (Map.Entry<String, Double> amplification : profile.amplifies().entrySet()) {
                entries.add(new AmplifierEntry(amplification.getKey(), amplification.getValue(),
                        selfClass, 1));
            }
        }
        return entries;
    }

    /** 有多少已装且激活的器官。 */
    public int organCount() {
        return organCount;
    }
}
