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

    /** 已装激活器官及其真实强化等级。 */
    public record InstalledProfile(@Nonnull ModificationBodyProfile profile, int level) {
        public InstalledProfile {
            level = Math.max(1, level);
        }
    }

    private final Map<BodySignal, Integer> listening = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, Integer> outputting = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, Integer> wired = new EnumMap<>(BodySignal.class);
    private final Map<String, Integer> tagCounts = new HashMap<>();
    private final int distinctSignals;
    private final int organCount;
    private final List<InstalledProfile> installedProfiles;

    public BuildIndex(@Nonnull Collection<ModificationBodyProfile> profiles,
                      @Nonnull Collection<String> tags) {
        this(profiles.stream().map(profile -> new InstalledProfile(profile, 1)).toList(), tags, true);
    }

    @Nonnull
    public static BuildIndex fromInstalled(@Nonnull Collection<InstalledProfile> installed,
                                           @Nonnull Collection<String> tags) {
        return new BuildIndex(installed, tags, true);
    }

    private BuildIndex(@Nonnull Collection<InstalledProfile> installed,
                       @Nonnull Collection<String> tags,
                       boolean ignored) {
        Set<BodySignal> seen = new HashSet<>();
        for (InstalledProfile entry : installed) {
            ModificationBodyProfile profile = entry.profile();
            Set<BodySignal> listens = Set.copyOf(profile.listens());
            Set<BodySignal> outputs = Set.copyOf(profile.outputs());
            for (BodySignal signal : listens) {
                listening.merge(signal, 1, Integer::sum);
            }
            for (BodySignal signal : outputs) {
                outputting.merge(signal, 1, Integer::sum);
            }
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
        this.organCount = installed.size();
        this.installedProfiles = List.copyOf(installed);
    }

    public boolean hasContract(@Nonnull Collection<BodySignal> listens,
                               @Nonnull Collection<BodySignal> outputs) {
        for (InstalledProfile entry : installedProfiles) {
            ModificationBodyProfile profile = entry.profile();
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

    @Nonnull
    public List<AmplifierEntry> amplifierEntries() {
        List<AmplifierEntry> entries = new ArrayList<>();
        for (InstalledProfile installed : installedProfiles) {
            ModificationBodyProfile profile = installed.profile();
            if (profile.amplifies().isEmpty()) {
                continue;
            }
            String selfClass = profile.selfClass();
            int level = installed.level();
            for (Map.Entry<String, Double> amplification : profile.amplifies().entrySet()) {
                entries.add(new AmplifierEntry(amplification.getKey(), amplification.getValue(),
                        selfClass, level));
            }
        }
        return entries;
    }

    /** 有多少已装且激活的器官。 */
    public int organCount() {
        return organCount;
    }
}
