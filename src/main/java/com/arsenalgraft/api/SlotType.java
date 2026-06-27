package com.arsenalgraft.api;

/**
 * SlotType - 改造槽位类型
 *
 * 定义身体各部位的改造槽位
 */
public enum SlotType {
    /** 头部 */
    HEAD("head"),
    /** 胸部 */
    CHEST("chest"),
    /** 手部 */
    HAND("hand"),
    /** 腿部 */
    LEGS("legs"),
    /** 脚部 */
    FEET("feet"),
    /** 背部 */
    BACK("back"),
    /** 内部（内脏等） */
    INTERNAL("internal"),
    /** 通用（不限位置） */
    UNIVERSAL("universal");

    private final String id;

    SlotType(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    /**
     * 根据ID获取槽位类型
     */
    public static SlotType fromId(String id) {
        if (id == null || id.isBlank()) {
            return UNIVERSAL;
        }
        if ("torso".equalsIgnoreCase(id) || "body".equalsIgnoreCase(id)) {
            return CHEST;
        }
        for (SlotType type : values()) {
            if (type.id.equalsIgnoreCase(id) || type.name().equalsIgnoreCase(id)) {
                return type;
            }
        }
        return UNIVERSAL;
    }

    /**
     * 获取翻译键
     */
    public String getTranslationKey() {
        return "slot_type.arsenalgraft." + id;
    }
}
