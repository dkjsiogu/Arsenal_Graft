package com.arsenalgraft.component.impl;

import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyCastEvents;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.MechanicalArmItemResolver;
import com.arsenalgraft.integration.spell.SpellBridge;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * HexCoreComponent - 咒核组件
 *
 * 施法单元核心，支持多重施法和吟唱增强
 * 可安装在不同位置（手、嘴、眼、神经）
 *
 * 名字含义：Hex（咒语）+ Core（核心），暗示这是施法能力的核心载体
 *
 * 功能：
 * - 多重施法：同时施放多个法术
 * - 吟唱加速：减少长时间施法的吟唱时间
 * - 魔力效率：降低魔力消耗
 * - 冷却减免：减少法术冷却时间
 *
 * 支持：
 * - Ars Nouveau 法术系统
 * - Iron's Spells n Spellbooks 法术系统
 */
public class HexCoreComponent extends BaseComponent implements CastingConduit {

    public static final String TYPE = "hex_core";

    /** 导管位置 */
    private ConduitLocation location;

    /** 导管唯一ID */
    private String conduitId;

    /** 最大同时施法数量 */
    private int maxConcurrentCasts;

    /** 冷却修正（0.5 = 50%冷却） */
    private float cooldownModifier;

    /** 吟唱速度修正（1.5 = 150%速度） */
    private float chantingSpeedModifier;

    /** 魔力消耗修正（0.8 = 80%消耗） */
    private float manaModifier;

    /** Iron's Spells 法术等级超限增幅 */
    private int spellLevelBonus;

    /** 当前正在施法的数量 */
    private transient int currentCastingCount = 0;

    public HexCoreComponent() {
        this(ConduitLocation.HAND, 1);
    }

    public HexCoreComponent(ConduitLocation location, int maxConcurrentCasts) {
        this.location = location;
        this.conduitId = location.getId() + "_" + UUID.randomUUID();
        this.maxConcurrentCasts = maxConcurrentCasts;
        this.cooldownModifier = 1.0f;
        this.chantingSpeedModifier = 1.0f;
        this.manaModifier = 1.0f;
        this.spellLevelBonus = 0;
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    // ==================== CastingConduit 实现 ====================

    @Override
    @Nonnull
    public ConduitLocation getLocation() {
        return location;
    }

    @Override
    @Nonnull
    public String getConduitId() {
        return conduitId;
    }

    @Override
    public boolean canCastSpell(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        if (!isActive()) return false;

        // 检查是否还有施法槽位
        if (currentCastingCount >= maxConcurrentCasts) {
            return false;
        }

        // 通过法术桥检查法术是否可用
        return SpellBridge.canCastSpell(player, spellId, this);
    }

    @Override
    public boolean attemptCast(@Nonnull Player player, @Nullable ItemStack spellSource,
                               @Nonnull ResourceLocation spellId) {
        if (!canCastSpell(player, spellId)) {
            return false;
        }

        // 增加施法计数
        currentCastingCount++;
        if (player instanceof ServerPlayer serverPlayer) {
            PlayerBodySignalRuntime.refreshInstalledLoad(serverPlayer);
            // Emit the cast request onto the CAST event bus (contract-gated); no signature reactor
            // here — Hex Core's arcane pressure comes via the Iron's overcast integration.
            BodyCastEvents.begin(BodyTickPipeline.contextFor(serverPlayer), maxConcurrentCasts, null);
        }

        try {
            // 通过法术桥执行施法
            boolean success = SpellBridge.castSpell(player, spellSource, spellId, this);

            if (!success) {
                currentCastingCount--;
            }

            return success;
        } catch (Exception | LinkageError e) {
            currentCastingCount--;
            return false;
        }
    }

    @Override
    public float getCooldownModifier() {
        return cooldownModifier;
    }

    @Override
    public float getChantingSpeedModifier() {
        return chantingSpeedModifier;
    }

    @Override
    public float getManaModifier() {
        return manaModifier;
    }

    @Override
    public int getSpellLevelBonus() {
        return spellLevelBonus;
    }

    @Override
    public boolean supportsMultiCast() {
        return maxConcurrentCasts > 1;
    }

    @Override
    public int getMaxConcurrentCasts() {
        return maxConcurrentCasts;
    }

    @Override
    @Nonnull
    public List<ItemStack> getAvailableFocusItems(@Nonnull Player player) {
        List<ItemStack> focuses = new ArrayList<>();

        // 如果是手部导管，检查主副手
        if (location == ConduitLocation.HAND) {
            ItemStack mainHand = player.getMainHandItem();
            if (SpellBridge.isSpellFocus(mainHand)) {
                focuses.add(mainHand);
            }

            ItemStack offHand = player.getOffhandItem();
            if (SpellBridge.isSpellFocus(offHand)) {
                focuses.add(offHand);
            }
        }

        // 如果玩家有异质移植组件，检查其中的施法聚焦物品
        for (var focus : MechanicalArmItemResolver.getCastingFocusItems(player)) {
            ItemStack item = focus.item();
            if (SpellBridge.isSpellFocus(item)) {
                focuses.add(item);
            }
        }

        return focuses;
    }

    // ==================== 配置方法 ====================

    public HexCoreComponent setCooldownModifier(float modifier) {
        this.cooldownModifier = Math.max(0.1f, Math.min(2.0f, modifier));
        return this;
    }

    public HexCoreComponent setChantingSpeedModifier(float modifier) {
        this.chantingSpeedModifier = Math.max(0.5f, Math.min(3.0f, modifier));
        return this;
    }

    public HexCoreComponent setManaModifier(float modifier) {
        this.manaModifier = Math.max(0.1f, Math.min(2.0f, modifier));
        return this;
    }

    public HexCoreComponent setMaxConcurrentCasts(int max) {
        this.maxConcurrentCasts = Math.max(1, Math.min(10, max));
        return this;
    }

    public HexCoreComponent setSpellLevelBonus(int bonus) {
        this.spellLevelBonus = Math.max(0, Math.min(5, bonus));
        return this;
    }

    // ==================== 生命周期 ====================

    @Override
    public void tick(@Nonnull Player player) {
        // 重置施法计数（每tick重置，实际施法状态由法术系统管理）
        // 这里的计数仅用于限制同一tick内的施法次数
        currentCastingCount = 0;
    }

    /**
     * 施法完成回调
     */
    public void onCastComplete() {
        currentCastingCount = Math.max(0, currentCastingCount - 1);
    }

    // ==================== NBT 序列化 ====================

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putString("Location", location.getId());
        tag.putString("ConduitId", conduitId);
        tag.putInt("MaxConcurrentCasts", maxConcurrentCasts);
        tag.putFloat("CooldownModifier", cooldownModifier);
        tag.putFloat("ChantingSpeedModifier", chantingSpeedModifier);
        tag.putFloat("ManaModifier", manaModifier);
        tag.putInt("SpellLevelBonus", spellLevelBonus);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        String locId = tag.getString("Location");
        for (ConduitLocation loc : ConduitLocation.values()) {
            if (loc.getId().equals(locId)) {
                location = loc;
                break;
            }
        }

        if (tag.contains("ConduitId")) {
            conduitId = tag.getString("ConduitId");
        }

        setMaxConcurrentCasts(tag.getInt("MaxConcurrentCasts"));
        setCooldownModifier(tag.contains("CooldownModifier") ? tag.getFloat("CooldownModifier") : 1.0f);
        setChantingSpeedModifier(tag.contains("ChantingSpeedModifier") ? tag.getFloat("ChantingSpeedModifier") : 1.0f);
        setManaModifier(tag.contains("ManaModifier") ? tag.getFloat("ManaModifier") : 1.0f);
        setSpellLevelBonus(tag.contains("SpellLevelBonus") ? tag.getInt("SpellLevelBonus") : 0);
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        HexCoreComponent copy = new HexCoreComponent(location, maxConcurrentCasts);
        copy.active = this.active;
        copy.cooldownModifier = this.cooldownModifier;
        copy.chantingSpeedModifier = this.chantingSpeedModifier;
        copy.manaModifier = this.manaModifier;
        copy.spellLevelBonus = this.spellLevelBonus;
        return copy;
    }

    // ==================== 预设配置 ====================

    /**
     * 回响腔 - 嘴部导管，增强吟唱
     * 吟唱速度 +50%，魔力消耗 -10%，Iron's Spells 法术等级 +1
     */
    public static HexCoreComponent createEchoChamber() {
        return new HexCoreComponent(ConduitLocation.MOUTH, 2)
                .setChantingSpeedModifier(1.5f)
                .setManaModifier(0.9f)
                .setSpellLevelBonus(1);
    }

    /**
     * 灵视棱镜 - 眼部导管，精准施法
     * 冷却 -20%，可同时施放2个法术
     */
    public static HexCoreComponent createPrismaticEye() {
        return new HexCoreComponent(ConduitLocation.EYE, 2)
                .setCooldownModifier(0.8f);
    }

    /**
     * 神经链路 - 神经导管，意念施法
     * 可同时施放3个法术，魔力消耗 +20%
     */
    public static HexCoreComponent createNeuralLink() {
        return new HexCoreComponent(ConduitLocation.NEURAL, 3)
                .setManaModifier(1.2f);
    }

    /**
     * 奥术之手 - 手部导管，平衡型
     * 冷却 -10%，吟唱 +20%
     */
    public static HexCoreComponent createArcaneHand() {
        return new HexCoreComponent(ConduitLocation.HAND, 1)
                .setCooldownModifier(0.9f)
                .setChantingSpeedModifier(1.2f);
    }
}
