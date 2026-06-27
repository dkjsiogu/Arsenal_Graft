package com.arsenalgraft.api;

/**
 * GripType - 握持类型
 *
 * 定义异质移植臂的不同握持模式，
 * 支持武器攻击、被动触发、施法聚焦等多种用途
 */
public enum GripType {
    /**
     * 主动武器 - 参与攻击循环
     * 当玩家攻击时，此臂的武器也会攻击
     */
    WEAPON_ACTIVE("weapon_active", true, false, false),

    /**
     * 被动握持 - 仅触发物品的被动效果
     * 如：巨人独眼、图腾等握持触发效果的物品
     * 不参与攻击，但会触发物品的 inventoryTick
     */
    PHANTOM_GRIP("phantom_grip", false, true, false),

    /**
     * 施法聚焦 - 用于施放法术
     * 支持 Ars Nouveau、Iron's Spells 等法术系统
     */
    CASTING_FOCUS("casting_focus", false, false, true),

    /**
     * 工具握持 - 用于工具类物品
     * 如：镐、斧、锹等
     */
    TOOL_GRIP("tool_grip", false, false, false),

    /**
     * 护盾握持 - 用于盾牌类物品
     * 可以触发格挡
     */
    SHIELD_GRIP("shield_grip", false, true, false),

    /**
     * 混合模式 - 同时支持攻击和被动效果
     * 用于特殊武器如附魔剑
     */
    HYBRID("hybrid", true, true, false);

    private final String id;
    private final boolean canAttack;
    private final boolean triggersPassive;
    private final boolean canCast;

    GripType(String id, boolean canAttack, boolean triggersPassive, boolean canCast) {
        this.id = id;
        this.canAttack = canAttack;
        this.triggersPassive = triggersPassive;
        this.canCast = canCast;
    }

    public String getId() {
        return id;
    }

    /**
     * 是否参与攻击循环
     */
    public boolean canAttack() {
        return canAttack;
    }

    /**
     * 是否触发物品被动效果（inventoryTick）
     */
    public boolean triggersPassive() {
        return triggersPassive;
    }

    /**
     * 是否可用于施法
     */
    public boolean canCast() {
        return canCast;
    }

    public static GripType fromId(String id) {
        for (GripType type : values()) {
            if (type.id.equalsIgnoreCase(id)) {
                return type;
            }
        }
        return WEAPON_ACTIVE;
    }

    public String getTranslationKey() {
        return "grip_type.arsenalgraft." + id;
    }
}
