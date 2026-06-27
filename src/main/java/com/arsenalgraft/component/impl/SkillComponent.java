package com.arsenalgraft.component.impl;

import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 技能组件 - 为改造提供可激活的技能
 *
 * 技能通过技能ID注册，实际逻辑由 SkillRegistry 处理
 */
public class SkillComponent extends BaseComponent {

    public static final String TYPE = "skill";

    // 授予的技能ID列表
    private final Set<ResourceLocation> grantedSkills = new HashSet<>();

    // 技能冷却时间（tick）
    private final Map<ResourceLocation, Integer> cooldowns = new HashMap<>();

    // 技能冷却配置
    private final Map<ResourceLocation, Integer> cooldownConfig = new HashMap<>();

    public SkillComponent() {
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    /**
     * 添加技能
     *
     * @param skillId 技能ID
     * @param cooldownTicks 冷却时间（tick）
     */
    public SkillComponent addSkill(ResourceLocation skillId, int cooldownTicks) {
        grantedSkills.add(skillId);
        cooldownConfig.put(skillId, cooldownTicks);
        return this;
    }

    /**
     * 添加技能（无冷却）
     */
    public SkillComponent addSkill(ResourceLocation skillId) {
        return addSkill(skillId, 0);
    }

    @Override
    public void onInstall(@Nonnull Player player) {
        // 技能在安装时即可用
        // 实际激活由玩家手动触发
    }

    @Override
    public void onUninstall(@Nonnull Player player) {
        // 清除冷却
        cooldowns.clear();
    }

    @Override
    public void tick(@Nonnull Player player) {
        // 减少冷却时间
        cooldowns.entrySet().removeIf(entry -> {
            int newCooldown = entry.getValue() - 1;
            if (newCooldown <= 0) {
                return true; // 移除已完成的冷却
            }
            entry.setValue(newCooldown);
            return false;
        });
    }

    /**
     * 尝试激活技能
     *
     * @param player 玩家
     * @param skillId 技能ID
     * @param action 技能执行逻辑
     * @return 是否成功激活
     */
    public boolean tryActivateSkill(Player player, ResourceLocation skillId, Consumer<Player> action) {
        return tryActivateSkill(player, skillId, p -> {
            action.accept(p);
            return true;
        });
    }

    /**
     * 尝试激活技能，仅在技能执行成功后进入冷却
     *
     * @param player 玩家
     * @param skillId 技能ID
     * @param action 技能执行逻辑
     * @return 是否成功激活
     */
    public boolean tryActivateSkill(Player player, ResourceLocation skillId, Function<Player, Boolean> action) {
        if (!grantedSkills.contains(skillId)) {
            return false; // 没有这个技能
        }

        if (isOnCooldown(skillId)) {
            return false; // 冷却中
        }

        // 执行技能
        boolean success = Boolean.TRUE.equals(action.apply(player));
        if (!success) {
            return false;
        }

        // 设置冷却
        int cooldown = cooldownConfig.getOrDefault(skillId, 0);
        if (cooldown > 0) {
            cooldowns.put(skillId, cooldown);
        }

        return true;
    }

    /**
     * 检查技能是否在冷却中
     */
    public boolean isOnCooldown(ResourceLocation skillId) {
        return cooldowns.containsKey(skillId) && cooldowns.get(skillId) > 0;
    }

    /**
     * 获取剩余冷却时间
     */
    public int getRemainingCooldown(ResourceLocation skillId) {
        return cooldowns.getOrDefault(skillId, 0);
    }

    /**
     * 获取冷却进度（0-1，1表示可用）
     */
    public float getCooldownProgress(ResourceLocation skillId) {
        int remaining = getRemainingCooldown(skillId);
        int total = cooldownConfig.getOrDefault(skillId, 0);
        if (total <= 0) return 1.0f;
        return 1.0f - ((float) remaining / total);
    }

    /**
     * 检查是否拥有技能
     */
    public boolean hasSkill(ResourceLocation skillId) {
        return grantedSkills.contains(skillId);
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        // 保存技能列表
        ListTag skillsList = new ListTag();
        for (ResourceLocation skill : grantedSkills) {
            skillsList.add(StringTag.valueOf(skill.toString()));
        }
        tag.put("skills", skillsList);

        // 保存冷却配置
        CompoundTag cooldownConfigTag = new CompoundTag();
        for (var entry : cooldownConfig.entrySet()) {
            cooldownConfigTag.putInt(entry.getKey().toString(), entry.getValue());
        }
        tag.put("cooldownConfig", cooldownConfigTag);

        // 保存当前冷却
        CompoundTag cooldownsTag = new CompoundTag();
        for (var entry : cooldowns.entrySet()) {
            cooldownsTag.putInt(entry.getKey().toString(), entry.getValue());
        }
        tag.put("cooldowns", cooldownsTag);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        grantedSkills.clear();
        cooldownConfig.clear();
        cooldowns.clear();

        // 加载技能列表
        if (tag.contains("skills", Tag.TAG_LIST)) {
            ListTag skillsList = tag.getList("skills", Tag.TAG_STRING);
            for (int i = 0; i < skillsList.size(); i++) {
                grantedSkills.add(ResourceLocation.parse(skillsList.getString(i)));
            }
        }

        // 加载冷却配置
        if (tag.contains("cooldownConfig", Tag.TAG_COMPOUND)) {
            CompoundTag cooldownConfigTag = tag.getCompound("cooldownConfig");
            for (String key : cooldownConfigTag.getAllKeys()) {
                cooldownConfig.put(ResourceLocation.parse(key), cooldownConfigTag.getInt(key));
            }
        }

        // 加载当前冷却
        if (tag.contains("cooldowns", Tag.TAG_COMPOUND)) {
            CompoundTag cooldownsTag = tag.getCompound("cooldowns");
            for (String key : cooldownsTag.getAllKeys()) {
                cooldowns.put(ResourceLocation.parse(key), cooldownsTag.getInt(key));
            }
        }
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        SkillComponent copy = new SkillComponent();
        copy.active = this.active;
        copy.grantedSkills.addAll(grantedSkills);
        copy.cooldownConfig.putAll(cooldownConfig);
        // 不复制当前冷却状态
        return copy;
    }

    public Set<ResourceLocation> getGrantedSkills() {
        return grantedSkills;
    }
}
