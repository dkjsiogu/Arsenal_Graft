package com.arsenalgraft.body;

import java.util.Locale;

/** Canonical signals understood by the Arsenal Graft body protocol. */
public enum BodySignal {
    TARGET_LOCK("target_lock", BodySignalCategory.SENSE, BodySignalLifecycle.STATE),
    THREAT_SCORE("threat_score", BodySignalCategory.SENSE, BodySignalLifecycle.STATE),
    VIBRATION_MAP("vibration_map", BodySignalCategory.SENSE, BodySignalLifecycle.STATE),
    INCOMING_PROJECTILE("incoming_projectile", BodySignalCategory.SENSE, BodySignalLifecycle.PULSE),
    INCOMING_ATTACK("incoming_attack", BodySignalCategory.SENSE, BodySignalLifecycle.PULSE),
    ATTACK_REQUEST("attack_request", BodySignalCategory.REQUEST, BodySignalLifecycle.PULSE),
    CAST_REQUEST("cast_request", BodySignalCategory.REQUEST, BodySignalLifecycle.PULSE),
    PARRY_REQUEST("parry_request", BodySignalCategory.REQUEST, BodySignalLifecycle.PULSE),
    SECONDARY_ATTACK("secondary_attack", BodySignalCategory.REQUEST, BodySignalLifecycle.PULSE),
    FREE_LIMB("free_limb", BodySignalCategory.CAPABILITY, BodySignalLifecycle.STATE),
    GRIP_STATE("grip_state", BodySignalCategory.CAPABILITY, BodySignalLifecycle.STATE),
    SPELL_CHANNEL_READY("spell_channel_ready", BodySignalCategory.CAPABILITY, BodySignalLifecycle.STATE),
    SIGNAL_VARIABLE("signal_variable", BodySignalCategory.CAPABILITY, BodySignalLifecycle.STATE),
    IMPACT_ABSORBED("impact_absorbed", BodySignalCategory.RESERVOIR, BodySignalLifecycle.PULSE),
    STORED_IMPACT("stored_impact", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    OVERCHARGE("overcharge", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    VENGEANCE("vengeance", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    BLOOD_RESERVE("blood_reserve", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    DANGER_MEMORY("danger_memory", BodySignalCategory.SENSE, BodySignalLifecycle.STATE),
    ENVIRONMENT_ANCHOR("environment_anchor", BodySignalCategory.GOVERNOR, BodySignalLifecycle.STATE),
    LYMPH_BUFFER("lymph_buffer", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    SEALED_TERRAIN("sealed_terrain", BodySignalCategory.GOVERNOR, BodySignalLifecycle.STATE),

    // ── 机械动力链 ────────────────────────────────────────────────────────────
    // 以太相引擎是永动机:能量池无限,但瞬时**功率**有限。机械路线的成长轴就是
    // 抬高根部流量,再由 converter 类改造把它转成各种中间形态去驱动终端改造。
    //
    // aether_power 是**流量**不是储量,所以用 STATE:每 tick 由引擎覆盖写成当前输出功率,
    // 本 tick 没被转化器取走的部分自然蒸发——这正是"无限能量 ≠ 无限功率"的语义。
    // 三种中间形态则是 RESERVOIR + DECAYING_STATE:可囤积、会缓慢泄漏,囤多了也存不住。
    AETHER_POWER("aether_power", BodySignalCategory.RESERVOIR, BodySignalLifecycle.STATE),
    STEAM_CHARGE("steam_charge", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    HYDRAULIC_PRESSURE("hydraulic_pressure", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    CAPACITOR_CHARGE("capacitor_charge", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),

    ECHO_TRACE("echo_trace", BodySignalCategory.SENSE, BodySignalLifecycle.DECAYING_STATE),
    STRUCTURE_MEMORY("structure_memory", BodySignalCategory.SENSE, BodySignalLifecycle.STATE),
    SPELL_SIGNATURE("spell_signature", BodySignalCategory.RESERVOIR, BodySignalLifecycle.STATE),
    KINETIC_OUTPUT("kinetic_output", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    BIOMASS("biomass", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    PHASE_CHARGE("phase_charge", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    GRUDGE("grudge", BodySignalCategory.RESERVOIR, BodySignalLifecycle.DECAYING_STATE),
    HEAT("heat", BodySignalCategory.PRESSURE, BodySignalLifecycle.DECAYING_STATE),
    REJECTION("rejection", BodySignalCategory.PRESSURE, BodySignalLifecycle.STATE),
    ARCANE_PRESSURE("arcane_pressure", BodySignalCategory.PRESSURE, BodySignalLifecycle.DECAYING_STATE),
    NEURAL_OVERLOAD("neural_overload", BodySignalCategory.PRESSURE, BodySignalLifecycle.STATE),
    COOLING("cooling", BodySignalCategory.GOVERNOR, BodySignalLifecycle.PULSE),
    SUPPRESSION("suppression", BodySignalCategory.GOVERNOR, BodySignalLifecycle.PULSE),
    STABILIZING("stabilizing", BodySignalCategory.GOVERNOR, BodySignalLifecycle.PULSE),
    DIAGNOSTIC_TRACE("diagnostic_trace", BodySignalCategory.SENSE, BodySignalLifecycle.DECAYING_STATE),
    COMBAT_STANCE("combat_stance", BodySignalCategory.STANCE, BodySignalLifecycle.STATE),
    TIDAL_FLOW("tidal_flow", BodySignalCategory.SENSE, BodySignalLifecycle.STATE);

    private final String id;
    private final BodySignalCategory category;
    private final BodySignalLifecycle lifecycle;

    BodySignal(String id, BodySignalCategory category, BodySignalLifecycle lifecycle) {
        this.id = id;
        this.category = category;
        this.lifecycle = lifecycle;
    }

    public String id() {
        return id;
    }

    public BodySignalCategory category() {
        return category;
    }

    public BodySignalLifecycle lifecycle() {
        return lifecycle;
    }

    /** 玩家可见的翻译键:body_signal.arsenalgraft.<id>,缺失时由 UI 回退到 id。 */
    public String translationKey() {
        return "body_signal.arsenalgraft." + id;
    }

    public static BodySignal fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodySignal signal : values()) {
            if (signal.id.equals(normalized)) {
                return signal;
            }
        }
        throw new IllegalArgumentException("Unknown body signal: " + id);
    }
}
