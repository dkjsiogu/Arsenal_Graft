package com.arsenalgraft.skill;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SkillRegistry - 技能注册表
 *
 * 管理所有可激活技能的注册和执行
 */
public class SkillRegistry {

    /** 已注册的技能 */
    private static final Map<ResourceLocation, ISkill> SKILLS = new ConcurrentHashMap<>();

    /**
     * 注册技能
     */
    public static void register(@Nonnull ISkill skill) {
        ResourceLocation id = skill.getId();
        if (SKILLS.containsKey(id)) {
            ArsenalGraft.LOGGER.warn("技能 {} 已存在，覆盖注册", id);
        }
        SKILLS.put(id, skill);
        ArsenalGraft.LOGGER.debug("注册技能: {}", id);
    }

    /**
     * 获取技能
     */
    @Nullable
    public static ISkill getSkill(@Nonnull ResourceLocation id) {
        return SKILLS.get(id);
    }

    /**
     * 检查技能是否存在
     */
    public static boolean hasSkill(@Nonnull ResourceLocation id) {
        return SKILLS.containsKey(id);
    }

    /**
     * 获取所有技能ID
     */
    @Nonnull
    public static Collection<ResourceLocation> getAllSkillIds() {
        return Collections.unmodifiableSet(SKILLS.keySet());
    }

    /**
     * 执行技能
     *
     * @param player 玩家
     * @param skillId 技能ID
     * @return 是否成功执行
     */
    public static boolean executeSkill(@Nonnull ServerPlayer player, @Nonnull ResourceLocation skillId) {
        ISkill skill = SKILLS.get(skillId);
        if (skill == null) {
            ArsenalGraft.LOGGER.debug("技能 {} 不存在", skillId);
            return false;
        }

        try {
            if (!skill.canActivate(player)) {
                ArsenalGraft.LOGGER.debug("技能 {} 条件不满足", skillId);
                return false;
            }

            boolean success = skill.execute(player);
            if (success) {
                ArsenalGraft.LOGGER.debug("玩家 {} 成功执行技能 {}", player.getName().getString(), skillId);
            }
            return success;
        } catch (Exception e) {
            ArsenalGraft.LOGGER.warn("Skill {} execution failed", skillId, e);
            return false;
        }
    }

    /**
     * 初始化内置技能
     */
    public static void init() {
        // 注册内置技能
        register(new BuiltinSkills.DashSkill());
        register(new BuiltinSkills.HealSkill());
        register(new BuiltinSkills.ShieldSkill());

        ArsenalGraft.LOGGER.info("技能注册表初始化完成，已注册 {} 个技能", SKILLS.size());
    }
}
