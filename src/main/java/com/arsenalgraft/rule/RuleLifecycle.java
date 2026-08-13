package com.arsenalgraft.rule;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * 安装 / 卸载挂载点。
 *
 * <p>语义边界(有意的):只在**玩家真的装上/拆下**时触发,不在重生重应用或启用/停用切换时触发。
 * 项目里 {@code InstalledModification.onInstall} 被三种场景共用(新装、切换启用、重生重应用),
 * 所以不能挂在那里——挂上去会让"安装时"规则每次重生都放一遍。
 * 这里选的挂载点是 {@code ModificationRegistry} 的两个真实玩家动作入口。</p>
 *
 * <p>提醒:安装时施加的属性效果若不带 {@code durationTicks},会在下一 tick 的
 * {@link RuleAttributeState#sweep} 里被扫掉——常驻属性请用 {@code attribute} 组件或
 * {@code tick} 挂载点的逐 tick 续期,不要指望 install 一次挂永久。</p>
 */
public final class RuleLifecycle {

    private static final RuleTrigger INSTALL = RuleTrigger.lifecycle(RuleTrigger.Lifecycle.INSTALL);
    private static final RuleTrigger UNINSTALL = RuleTrigger.lifecycle(RuleTrigger.Lifecycle.UNINSTALL);

    private RuleLifecycle() {
    }

    public static void onInstall(@Nullable Player player, @Nonnull InstalledModification modification) {
        fire(player, modification, INSTALL);
    }

    public static void onUninstall(@Nullable Player player, @Nonnull InstalledModification modification) {
        fire(player, modification, UNINSTALL);
    }

    private static void fire(@Nullable Player player, @Nonnull InstalledModification modification,
                             @Nonnull RuleTrigger trigger) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        ModificationTemplate template = modification.getTemplate();
        if (template == null || template.getRules().isEmpty()) {
            return;
        }
        BodyContext body = BodyTickPipeline.contextFor(serverPlayer);
        RuleEngine.run(new BodyRuleContext(body, null), template.getRules(), trigger);
    }
}
