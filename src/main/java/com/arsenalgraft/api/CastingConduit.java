package com.arsenalgraft.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/**
 * CastingConduit - 施法导管接口
 *
 * 定义施法单元的能力，支持多重施法和吟唱增强
 * 可用于：手部改造、嘴部改造、眼部改造等
 */
public interface CastingConduit {

    /**
     * 导管位置
     */
    enum ConduitLocation {
        /** 手部导管 - 可握持法杖/法术书 */
        HAND("hand", true, false),
        /** 口腔导管 - 吟唱增强 */
        MOUTH("mouth", false, true),
        /** 眼部导管 - 视线施法 */
        EYE("eye", false, false),
        /** 神经导管 - 意念施法 */
        NEURAL("neural", false, false);

        private final String id;
        private final boolean canHoldFocus;
        private final boolean enhancesChanting;

        ConduitLocation(String id, boolean canHoldFocus, boolean enhancesChanting) {
            this.id = id;
            this.canHoldFocus = canHoldFocus;
            this.enhancesChanting = enhancesChanting;
        }

        public String getId() { return id; }
        public boolean canHoldFocus() { return canHoldFocus; }
        public boolean enhancesChanting() { return enhancesChanting; }
    }

    /**
     * 获取导管位置
     */
    @Nonnull
    ConduitLocation getLocation();

    /**
     * 获取导管ID
     */
    @Nonnull
    String getConduitId();

    /**
     * 是否可以施放指定法术
     *
     * @param player 玩家
     * @param spellId 法术ID（可以是 Ars Nouveau 或 Iron's Spells 的ID）
     * @return 是否可以施放
     */
    boolean canCastSpell(@Nonnull Player player, @Nonnull ResourceLocation spellId);

    /**
     * 尝试通过此导管施放法术
     *
     * @param player 玩家
     * @param spellSource 法术来源物品（法杖/法术书）
     * @param spellId 法术ID
     * @return 是否成功触发施法
     */
    boolean attemptCast(@Nonnull Player player, @Nullable ItemStack spellSource, @Nonnull ResourceLocation spellId);

    /**
     * 获取施法冷却修正
     * 返回值小于1表示冷却减少，大于1表示冷却增加
     */
    default float getCooldownModifier() {
        return 1.0f;
    }

    /**
     * 获取吟唱速度修正
     * 返回值大于1表示吟唱加速
     */
    default float getChantingSpeedModifier() {
        return 1.0f;
    }

    /**
     * 获取魔力消耗修正
     * 返回值小于1表示消耗减少
     */
    default float getManaModifier() {
        return 1.0f;
    }

    /**
     * 获取 Iron's Spells 法术等级增幅。
     * 正值会在真实法术书等级基础上进行超限施法。
     */
    default int getSpellLevelBonus() {
        return 0;
    }

    /**
     * 是否支持多重施法（同时施放多个法术）
     */
    default boolean supportsMultiCast() {
        return false;
    }

    /**
     * 获取最大同时施法数量
     */
    default int getMaxConcurrentCasts() {
        return 1;
    }

    /**
     * 获取当前可用的法术聚焦物品
     * 对于手部导管，返回握持的法杖/法术书
     */
    @Nonnull
    List<ItemStack> getAvailableFocusItems(@Nonnull Player player);

    /**
     * 获取支持的法术系统
     */
    @Nonnull
    default List<String> getSupportedSpellSystems() {
        return List.of("ars_nouveau", "irons_spellbooks");
    }
}
