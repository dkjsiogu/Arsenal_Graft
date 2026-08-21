package com.arsenalgraft.rule;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.combat.MonsterRuleBuilds;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 收集一具身体上"已装且激活"的改造所声明的全部规则。
 *
 * <p>玩家与非玩家宿主走同一条路:两边都是"已装改造 → 模板 → 规则",
 * 所以数据写的规则在傀儡身上和在玩家身上是同一套语义,不需要各写一遍。</p>
 */
public final class InstalledRules {

    private InstalledRules() {
    }

    /**
     * 从一次身体 tick / 事件派发的上下文里取出全部激活规则:
     * 已装改造声明的规则 + 数据包里的共享规则(后者的门控写在自己的 {@code if} 里)。
     *
     * <p>结果按 {@link BodyRule#ORDER} 全局定序。已装改造的遍历序本身就不稳定
     * (存的是 UUID 键的映射),不排序的话同一套构筑在两次登录之间的规则顺序都可能不同。</p>
     */
    @Nonnull
    public static List<BodyRule> forContext(@Nonnull BodyContext context) {
        List<BodyRule> shared = SharedRuleLoader.all();
        List<BodyRule> owned = ownedRules(context);
        if (shared.isEmpty()) {
            return owned;
        }
        if (owned.isEmpty()) {
            return shared;
        }
        List<BodyRule> all = new ArrayList<>(owned.size() + shared.size());
        all.addAll(owned);
        all.addAll(shared);
        return BodyRule.sorted(all);
    }

    /** 只取已装改造自己声明的规则(不含共享规则)。 */
    @Nonnull
    private static List<BodyRule> ownedRules(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        if (player != null) {
            return forPlayer(player);
        }
        LivingEntity body = context.body();
        if (body instanceof BodyHostEntity host) {
            return collect(host.modificationInventory().getAllModifications());
        }
        if (body instanceof Monster monster) {
            // 原版怪物带 MonsterRuleBuilds 挂的简单构筑(精英/高威胁度)。
            return MonsterRuleBuilds.rulesFor(monster);
        }
        return List.of();
    }

    @Nonnull
    public static List<BodyRule> forPlayer(@Nullable ServerPlayer player) {
        if (player == null) {
            return List.of();
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return collect(data.getAllModifications());
    }

    /**
     * 只收激活改造的规则。停用一个改造 = 它的规则立刻不再参与——
     * 与契约门控"拆掉器官链路就该断"的语义一致。
     */
    @Nonnull
    public static List<BodyRule> collect(@Nonnull Collection<InstalledModification> modifications) {
        List<BodyRule> rules = null;
        for (InstalledModification mod : modifications) {
            if (!mod.isActive()) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template == null || template.getRules().isEmpty()) {
                continue;
            }
            if (rules == null) {
                rules = new ArrayList<>();
            }
            rules.addAll(template.getRules());
        }
        // 绝大多数身体一条规则都没有(多数模板未声明 rules),不为此分配列表。
        return rules == null ? List.of() : BodyRule.sorted(rules);
    }
}
