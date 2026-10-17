package com.arsenalgraft.rule;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 共享规则:{@code data/<ns>/arsenal_rules/*.json}。
 *
 * <p>为什么需要它而不是把规则全塞进模板:项目里有一批器官是**契约门控的共享基础设施**,
 * 不属于任何单个模板。比如机械攻击的发热响应,门控是"任一已装器官输出 {@code secondary_attack}"
 * ——而这样的模板有 10 个。把同一条规则复制 10 份,比原来那个 Java 类更糟。</p>
 *
 * <p>共享规则对每具身体都参与判定,**门控写在自己的 {@code if} 里**,通常是一个 {@code count}
 * 条件({@code {"count":{"organs_outputting":"secondary_attack"}, ">=":1}})——
 * 与老 Java 器官的 {@code hasActiveSignalOutput} 是同一件事,只是变成了数据。</p>
 *
 * <p>文件格式与模板里的 {@code rules} 一致:</p>
 * <pre>
 * { "rules": [ { "when": …, "if": …, "then": [ … ] } ] }
 * </pre>
 *
 * <p><b>顺序</b>:数据包加载器交给我们的是一个 {@code Map},迭代序不保证。所以这里在装载前
 * 按 {@link BodyRule#ORDER} 全局排序——否则同一挂载点上多条规则的先后会随平台/哈希漂移,
 * 而单测按文件系统序加载,会出现"测试全绿而线上顺序不同"这种最难查的问题。</p>
 */
public final class SharedRuleLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static volatile List<BodyRule> loaded = List.of();

    public SharedRuleLoader() {
        super(GSON, "arsenal_rules");
    }

    /** 当前生效的共享规则(数据包重载后替换)。 */
    @Nonnull
    public static List<BodyRule> all() {
        return loaded;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        List<BodyRule> parsed = new ArrayList<>();
        int files = 0;
        int skipped = 0;
        for (Map.Entry<ResourceLocation, JsonElement> entry : data.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                if (!entry.getValue().isJsonObject()) {
                    throw new RuleParseException("", "共享规则文件必须是对象");
                }
                JsonObject json = entry.getValue().getAsJsonObject();
                parsed.addAll(RuleParser.parseRules(id, json));
                files++;
            } catch (Exception e) {
                // 一个坏文件不该让其它共享规则也失效，但必须吵（带栈 + 汇总），
                // 否则表现是「某条机制静默失效」而日志里查不出是哪个文件。
                skipped++;
                ArsenalGraft.LOGGER.error("解析共享规则 {} 失败，已跳过该文件（其余规则继续加载）", id, e);
            }
        }
        loaded = BodyRule.sorted(parsed);
        if (skipped > 0) {
            ArsenalGraft.LOGGER.error("共享规则加载完成: {} 个文件 / {} 条规则，**{} 个文件解析失败被跳过** —— "
                    + "依赖这些规则的动作/被动在本局不生效", files, parsed.size(), skipped);
        } else {
            ArsenalGraft.LOGGER.info("共享规则加载完成: {} 个文件 / {} 条规则", files, parsed.size());
        }
    }

    /** 仅供单测:直接注入一批共享规则(同样按全局定序排好,与运行时一致)。 */
    public static void setForTest(@Nonnull List<BodyRule> rules) {
        loaded = BodyRule.sorted(rules);
    }
}
