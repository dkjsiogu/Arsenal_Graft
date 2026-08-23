package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalCategory;

/**
 * 信号系统的玩家可视化辅助:把信号分类成玩家可读的「感知/执行/代价/抑制」链,
 * 供工坊图标链与概览信号流图共用。
 *
 * <p>信号是契约驱动——装了什么器官就出现什么反馈。所以这里只关心信号的「玩家语义」
 * (感知什么→执行什么→代价/抑制),而不是内部细节。
 */
public final class SignalIcons {

    private SignalIcons() {
    }

    /** 链式角色:决定信号在「感知→执行→代价→抑制」链里的位置。 */
    public enum ChainRole {
        SENSE,
        ACTION,
        COST,
        RELIEF,
        UTILITY
    }

    /** 把一个信号映射到链式角色。 */
    public static ChainRole role(BodySignal signal) {
        return switch (signal) {
            case TARGET_LOCK, THREAT_SCORE, VIBRATION_MAP, INCOMING_PROJECTILE, INCOMING_ATTACK,
                 DIAGNOSTIC_TRACE -> ChainRole.SENSE;
            case ATTACK_REQUEST, CAST_REQUEST, PARRY_REQUEST, SECONDARY_ATTACK,
                 SPELL_SIGNATURE, COMBAT_STANCE,
                 // 蓄能与吸收冲击是攻击链的前奏,算执行动作的一部分。
                 STORED_IMPACT, IMPACT_ABSORBED,
                 // 过充与复仇是"蓄能→爆发"型弹药,同属执行动作前奏。
                 OVERCHARGE, VENGEANCE -> ChainRole.ACTION;
            case HEAT, REJECTION, ARCANE_PRESSURE, NEURAL_OVERLOAD -> ChainRole.COST;
            case COOLING, SUPPRESSION, STABILIZING -> ChainRole.RELIEF;
            default -> ChainRole.UTILITY; // free_limb/grip_state/spell_channel_ready/signal_variable/kinetic_output/biomass/phase_charge
        };
    }

    /** 信号在 UI 上的主色(按链式角色)。 */
    public static int color(ChainRole role) {
        return switch (role) {
            case SENSE -> 0xFF7FB3BE;   // 感知=青
            case ACTION -> 0xFFD8B45A;  // 执行=金
            case COST -> 0xFFD94A38;    // 代价=红
            case RELIEF -> 0xFF8FB98C;  // 抑制=绿
            case UTILITY -> 0xFF9AA0A0; // 工具=灰
        };
    }

    /** 信号的短图标字符(用 Unicode 几何符号,纯代码 UI,无需贴图)。 */
    public static String glyph(BodySignal signal) {
        return switch (signal) {
            case TARGET_LOCK -> "◎";
            case THREAT_SCORE -> "!";
            case VIBRATION_MAP -> "≈";
            case INCOMING_PROJECTILE -> "➹";
            case INCOMING_ATTACK -> "⚠";
            case ATTACK_REQUEST -> "⚔";
            case CAST_REQUEST -> "✦";
            case PARRY_REQUEST -> "◈";
            case SECONDARY_ATTACK -> "⚡";
            case FREE_LIMB -> "≡";
            case GRIP_STATE -> "✛";
            case SPELL_CHANNEL_READY -> "❋";
            case SIGNAL_VARIABLE -> "◌";
            case IMPACT_ABSORBED -> "▣";
            case STORED_IMPACT -> "◉";
            case OVERCHARGE -> "↯";
            case VENGEANCE -> "⟁";
            case SPELL_SIGNATURE -> "❖";
            case KINETIC_OUTPUT -> "◄";
            case BIOMASS -> "◢";
            case PHASE_CHARGE -> "⬟";
            case HEAT -> "▲";
            case REJECTION -> "✖";
            case ARCANE_PRESSURE -> "♆";
            case NEURAL_OVERLOAD -> "◭";
            case COOLING -> "❄";
            case SUPPRESSION -> "❃";
            case STABILIZING -> "✧";
            case DIAGNOSTIC_TRACE -> "∿";
            case COMBAT_STANCE -> "☷";
            case BLOOD_RESERVE -> "♥";
            case DANGER_MEMORY -> "⌖";
            case ENVIRONMENT_ANCHOR -> "☘";
            case TIDAL_FLOW -> "〰";
            case LYMPH_BUFFER -> "◒";
            case SEALED_TERRAIN -> "◈";
            // 机械动力链:功率是源头(齿轮),三种中间形态各给一个形态直觉的符号。
            case AETHER_POWER -> "⚙";
            case STEAM_CHARGE -> "☁";
            case HYDRAULIC_PRESSURE -> "⬢";
            case CAPACITOR_CHARGE -> "⏦";
            case ECHO_TRACE -> "⌬";
            case STRUCTURE_MEMORY -> "≋";
            case GRUDGE -> "♨";
        };
    }

    /** 直接取信号的链角色颜色(给单个信号着色用)。 */
    public static int signalColor(BodySignal signal) {
        return color(role(signal));
    }

    /** 类别是否为玩家应当实时感知的战斗反馈层。 */
    public static boolean isCombatFeedback(BodySignal signal) {
        ChainRole role = role(signal);
        return role == ChainRole.SENSE
                || role == ChainRole.ACTION
                || role == ChainRole.COST
                || role == ChainRole.RELIEF;
    }
}
