package com.arsenalgraft.integration.spell;

import com.arsenalgraft.api.CastingConduit;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * ISpellCompat - 法术系统兼容接口
 *
 * 每个法术mod实现此接口以提供统一的施法能力
 */
public interface ISpellCompat {

    /**
     * 获取此兼容层支持的mod ID
     */
    @Nonnull
    String getModId();

    /**
     * 检查物品是否是此系统的法术聚焦物品
     */
    boolean isSpellFocus(@Nonnull ItemStack stack);

    /**
     * 检查是否可以施放指定法术
     */
    boolean canCastSpell(@Nonnull Player player,
                         @Nonnull ResourceLocation spellId,
                         @Nonnull CastingConduit conduit);

    /**
     * 施放法术
     *
     * @param player 施法者
     * @param spellSource 法术来源物品（法杖/法术书），可为null
     * @param spellId 法术ID
     * @param conduit 施法导管
     * @return 是否成功施放
     */
    boolean castSpell(@Nonnull Player player,
                      @Nullable ItemStack spellSource,
                      @Nonnull ResourceLocation spellId,
                      @Nonnull CastingConduit conduit);

    /**
     * 获取法术冷却时间（tick）
     */
    int getSpellCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId);

    /**
     * 获取法术魔力消耗
     */
    int getSpellManaCost(@Nonnull Player player, @Nonnull ResourceLocation spellId);

    /**
     * 检查玩家是否有足够魔力
     */
    boolean hasEnoughMana(@Nonnull Player player, @Nonnull ResourceLocation spellId);

    /**
     * 检查法术是否在冷却中
     */
    boolean isOnCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId);
}
