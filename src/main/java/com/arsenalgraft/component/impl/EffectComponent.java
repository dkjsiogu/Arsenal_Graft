package com.arsenalgraft.component.impl;

import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 效果组件 - 为玩家提供持续的药水效果
 *
 * 安装改造后自动应用效果，卸载后移除
 */
public class EffectComponent extends BaseComponent {

    public static final String TYPE = "effect";
    private static final int MANAGED_DURATION_TICKS = 400;

    // 效果配置列表
    private final List<EffectEntry> effects = new ArrayList<>();

    // 效果条目
    public record EffectEntry(ResourceLocation effectId, int amplifier, boolean ambient, boolean visible) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("effect", effectId.toString());
            tag.putInt("amplifier", amplifier);
            tag.putBoolean("ambient", ambient);
            tag.putBoolean("visible", visible);
            return tag;
        }

        public static EffectEntry load(CompoundTag tag) {
            return new EffectEntry(
                    ResourceLocation.parse(tag.getString("effect")),
                    tag.getInt("amplifier"),
                    tag.getBoolean("ambient"),
                    tag.getBoolean("visible")
            );
        }
    }

    public EffectComponent() {
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    /**
     * 添加效果配置
     */
    public EffectComponent addEffect(ResourceLocation effectId, int amplifier, boolean ambient, boolean visible) {
        effects.add(new EffectEntry(effectId, amplifier, ambient, visible));
        return this;
    }

    /**
     * 添加效果（简化版）
     */
    public EffectComponent addEffect(ResourceLocation effectId, int amplifier) {
        return addEffect(effectId, amplifier, true, false);
    }

    @Override
    public void onInstall(@Nonnull Player player) {
        applyEffects(player);
    }

    @Override
    public void onUninstall(@Nonnull Player player) {
        removeEffects(player);
    }

    @Override
    public void tick(@Nonnull Player player) {
        // 每秒检查一次效果是否需要刷新（每20 tick）
        if (player.tickCount % 20 == 0) {
            refreshEffects(player);
        }
    }

    /**
     * 应用所有效果到玩家
     */
    private void applyEffects(Player player) {
        for (EffectEntry entry : effects) {
            applyEffect(player, entry);
        }
    }

    /**
     * 应用单个效果
     */
    private void applyEffect(Player player, EffectEntry entry) {
        BuiltInRegistries.MOB_EFFECT.getOptional(entry.effectId()).ifPresent(effect -> {
            Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
            // 使用较长的持续时间，tick 方法会刷新
            MobEffectInstance instance = new MobEffectInstance(
                    holder,
                    MANAGED_DURATION_TICKS, // 20秒，会被 tick 刷新
                    entry.amplifier(),
                    entry.ambient(),
                    entry.visible()
            );
            player.addEffect(instance);
        });
    }

    /**
     * 移除所有效果
     */
    private void removeEffects(Player player) {
        for (EffectEntry entry : effects) {
            BuiltInRegistries.MOB_EFFECT.getOptional(entry.effectId()).ifPresent(effect -> {
                Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
                MobEffectInstance current = player.getEffect(holder);
                if (shouldRemoveManagedEffect(current, entry)) {
                    player.removeEffect(holder);
                }
            });
        }
    }

    static boolean shouldRemoveManagedEffect(@Nullable MobEffectInstance current, EffectEntry entry) {
        return current != null && shouldRemoveManagedEffect(
                current.getDuration(),
                current.getAmplifier(),
                current.isAmbient(),
                current.isVisible(),
                entry
        );
    }

    static boolean shouldRemoveManagedEffect(int duration, int amplifier, boolean ambient, boolean visible,
                                             EffectEntry entry) {
        return amplifier == entry.amplifier()
                && ambient == entry.ambient()
                && visible == entry.visible()
                && duration <= MANAGED_DURATION_TICKS;
    }

    /**
     * 刷新效果（确保持续存在）
     */
    private void refreshEffects(Player player) {
        for (EffectEntry entry : effects) {
            BuiltInRegistries.MOB_EFFECT.getOptional(entry.effectId()).ifPresent(effect -> {
                Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
                MobEffectInstance current = player.getEffect(holder);

                // 如果效果不存在或即将过期，重新应用
                if (current == null || current.getDuration() < 100) {
                    applyEffect(player, entry);
                }
            });
        }
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        ListTag effectsList = new ListTag();
        for (EffectEntry entry : effects) {
            effectsList.add(entry.save());
        }
        tag.put("effects", effectsList);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        effects.clear();
        if (tag.contains("effects", Tag.TAG_LIST)) {
            ListTag effectsList = tag.getList("effects", Tag.TAG_COMPOUND);
            for (int i = 0; i < effectsList.size(); i++) {
                effects.add(EffectEntry.load(effectsList.getCompound(i)));
            }
        }
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        EffectComponent copy = new EffectComponent();
        copy.active = this.active;
        for (EffectEntry entry : effects) {
            copy.effects.add(entry);
        }
        return copy;
    }

    public List<EffectEntry> getEffects() {
        return effects;
    }
}
