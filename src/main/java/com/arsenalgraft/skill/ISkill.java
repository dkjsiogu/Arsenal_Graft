package com.arsenalgraft.skill;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;

/**
 * ISkill - 技能接口
 *
 * 所有可激活技能的基础接口
 */
public interface ISkill {

    /**
     * 获取技能ID
     */
    @Nonnull
    ResourceLocation getId();

    /**
     * 执行技能
     *
     * @param player 执行技能的玩家
     * @return 是否成功执行
     */
    boolean execute(@Nonnull ServerPlayer player);

    /**
     * 获取默认冷却时间（tick）
     */
    default int getDefaultCooldown() {
        return 20; // 1秒
    }

    /**
     * 获取技能描述翻译键
     */
    default String getDescriptionKey() {
        return "skill." + getId().getNamespace() + "." + getId().getPath();
    }

    /**
     * 检查是否可以激活（除冷却外的条件）
     */
    default boolean canActivate(@Nonnull ServerPlayer player) {
        return true;
    }
}
