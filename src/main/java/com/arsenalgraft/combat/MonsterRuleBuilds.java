package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.rule.BodyRule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.Monster;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 怪物侧的"简单构筑":把 1-4 个真实改造模板的**数据规则**挂到原版 {@link Monster} 上。
 *
 * <p>不是给怪物开改造槽,而是在它的伤害挂载点上复用一个临时的 {@link BodyContext}:
 * 命中时它真的拥有这些模板的规则(电弧追加、雷霆百分比、屠坦倍率、处刑/收割……),
 * 与玩家的伤害规则管线走同一条路径,同样吃 {@link com.arsenalgraft.rule.RuleDamageChain}
 * 的发射者去重与预算。</p>
 *
 * <p>构筑按压力/精英阶数确定性选取,只有三套,刻意保持"简单":</p>
 * <ul>
 *   <li>电弧武士:连锁电弧线圈 + 流血刃(每次命中追加奥术与血肉伤害)</li>
 *   <li>雷霆屠坦:雷霆之心 + 屠坦咒 + 静电甲壳(百分比雷霆、对高护甲倍率、受击反伤)</li>
 *   <li>收割霸主:百分比收割者 + 处刑契约 + 开膛手 + 链爆透镜(斩杀链,二次伤害逐层放大)</li>
 * </ul>
 *
 * <p>黑板信号每次伤害事件新建、不跨事件保留——这些构筑都不依赖蓄能信号,
 * 所以"无状态按事件构造"是刻意取舍,避免给每个原版怪物养一份常驻信号网络。</p>
 */
public final class MonsterRuleBuilds {

    /** 挂在怪物 PersistentData 上的构筑 id;也是"这只怪物已有构筑"的判据。 */
    public static final String BUILD_TAG = ArsenalGraft.MODID + ":monster_build";

    private MonsterRuleBuilds() {
    }

    @Nonnull
    public static List<BodyRule> rulesFor(@Nonnull Monster monster) {
        Build build = Build.byId(buildIdOf(monster));
        if (build == null) {
            return List.of();
        }
        List<BodyRule> rules = null;
        for (String templateId : build.templateIds) {
            ModificationTemplate template = ModificationRegistry.getTemplate(id(templateId));
            if (template == null || template.getRules().isEmpty()) {
                continue;
            }
            if (rules == null) {
                rules = new ArrayList<>();
            }
            rules.addAll(template.getRules());
        }
        return rules == null ? List.of() : BodyRule.sorted(rules);
    }

    /** 为怪物构造一次伤害事件专用的身体上下文;没有构筑返回 null。 */
    @Nullable
    public static BodyContext contextFor(@Nonnull Monster monster) {
        Build build = Build.byId(buildIdOf(monster));
        if (build == null) {
            return null;
        }
        List<ModificationBodyProfile> profiles = new ArrayList<>();
        for (String templateId : build.templateIds) {
            ModificationTemplate template = ModificationRegistry.getTemplate(id(templateId));
            if (template != null) {
                profiles.add(template.getBodyProfile());
            }
        }
        if (profiles.isEmpty()) {
            return null;
        }
        return new BodyContext(new BodySignalNetwork(), profiles, BodyHostProfile.PLAYER,
                null, monster, monster.level().getGameTime());
    }

    /** 把一套构筑写进怪物;null 表示不挂构筑。 */
    public static void attach(@Nonnull Monster monster, @Nullable Build build) {
        if (build == null) {
            monster.getPersistentData().remove(BUILD_TAG);
            return;
        }
        monster.getPersistentData().putString(BUILD_TAG, build.id);
    }

    @Nullable
    private static String buildIdOf(@Nonnull Monster monster) {
        return monster.getPersistentData().getString(BUILD_TAG);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }

    /** 精英阶数 → 构筑:阶数越高,规则链越长。 */
    @Nullable
    public static Build buildForEliteTier(int tier) {
        return switch (tier) {
            case 1 -> Build.ARC_WARRIOR;
            case 2 -> Build.THUNDER_TANK;
            case 3 -> Build.REAPER_OVERLORD;
            default -> null;
        };
    }

    /** 非精英怪物的压力构筑:高威胁度区域,普通怪也至少是电弧武士。 */
    @Nullable
    public static Build buildForPressure(double pressure) {
        return pressure >= 0.6D ? Build.ARC_WARRIOR : null;
    }

    public enum Build {
        ARC_WARRIOR("arc_warrior", List.of("chain_arc_coil", "bleeding_edge")),
        THUNDER_TANK("thunder_tank", List.of("thunderstrike_heart", "shatter_pulse", "static_carapace")),
        REAPER_OVERLORD("reaper_overlord", List.of(
                "wound_opener", "bleeding_edge", "death_bloom_spore", "executioner_contract"));

        private final String id;
        private final List<String> templateIds;

        Build(String id, List<String> templateIds) {
            this.id = id;
            this.templateIds = List.copyOf(templateIds);
        }

        public List<String> templateIds() {
            return templateIds;
        }

        @Nullable
        static Build byId(@Nullable String id) {
            if (id == null) {
                return null;
            }
            for (Build build : values()) {
                if (build.id.equals(id)) {
                    return build;
                }
            }
            return null;
        }
    }
}
