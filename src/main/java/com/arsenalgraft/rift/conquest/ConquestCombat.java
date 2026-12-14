package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.combat.CombatTuning;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 六档固定战斗预算，不读玩家当前生命、世界天数或出生点距离。 */
public final class ConquestCombat {
    public static final int MAX_ADDS = 12;
    public static final int MAX_PROJECTILES = 6;
    public static final int TRANSITION_TICKS = 160;
    public static final int TRAVEL_TICKS = 40;
    public static final int LEAVE_TICKS = 300;
    private static final double HEALTH_FLOOR_RATIO = 0.9;
    private static final List<Budget> BUDGETS = load();

    private ConquestCombat() {}

    public static Budget budget(int stage) { return BUDGETS.get(stage - 1); }

    /** 门槛显示:实际值未达标但四舍五入后看着达标时显示 "<floor",避免面板说够、服务端说不够。 */
    public static String displayHealth(float health, int floor) {
        long shown = Math.round((double) health);
        return health < floor && shown >= floor ? "<" + floor : Long.toString(shown);
    }

    public static double difficulty(ResourceLocation dimension) {
        return switch (dimension.toString()) {
            case "minecraft:the_nether" -> 1.5;
            case "minecraft:the_end" -> 2.0;
            default -> 1.0;
        };
    }

    public static double partyHealth(int players) { return 1 + 0.7 * (players - 1); }

    /** 近战输出估算：主手单击伤害 × 攻速 × 挥出的武器数（主手加机械臂）；不含规则伤害与放大器。 */
    public static double meleeOutput(double attackDamage, double attackSpeed, int armWeapons) {
        return attackDamage * attackSpeed * (1 + armWeapons);
    }

    private static List<Budget> load() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(ConquestCombat.class.getResourceAsStream(
                "/data/arsenalgraft/conquest/battles.json")), StandardCharsets.UTF_8)) {
            List<Budget> budgets = new ArrayList<>();
            for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
                var row = element.getAsJsonObject();
                budgets.add(new Budget(row.get("stage").getAsInt(), row.get("name").getAsString(),
                        row.get("player_hp").getAsDouble(), row.get("adds").getAsInt(), row.get("add_hp").getAsDouble(), row.get("boss_hp").getAsDouble(),
                        row.get("hit").getAsDouble(), row.get("heavy_hit").getAsDouble(),
                        row.get("limit_seconds").getAsInt() * 20, row.get("output_floor").getAsDouble(), row.get("measured_floor").getAsDouble()));
            }
            return List.copyOf(budgets);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot load conquest combat", e);
        }
    }

    public record Budget(int stage, String name, double playerHealth, int adds, double addHealth, double bossHealth,
                         double hit, double heavyHit, int limitTicks, double outputFloor, double measuredFloor) {
        /** 显式的原始伤害预算，不再用隐藏倍率反推护甲后的落血。 */
        public float rawHit(boolean heavy, double dimension) {
            return (float) ((heavy ? heavyHit : hit) * dimension);
        }

        /** 全局承伤系数之后、护甲之前的单击落点；覆盖事件伤害时必须用它，否则系数会丢失。 */
        public float incomingHit(boolean heavy, double dimension) {
            return (float) (rawHit(heavy, dimension) * CombatTuning.DAMAGE_TAKEN_SCALE);
        }

        /** 把原版普通伤害换成阶段预算，保留已经作用在这次伤害上的倍率。 */
        public float budgetedAmount(float current, float original, double dimension) {
            if (original <= 0) return incomingHit(false, dimension);
            return current * rawHit(false, dimension) / original;
        }

        /** 开战前提示的生命门槛：设计生命的九成，三个维度相同；实测 13271 生命在下界、末地 S1 最低仍剩九成。 */
        public int healthFloor() {
            return (int) Math.round(playerHealth * HEALTH_FLOOR_RATIO);
        }

        /** S1–S2 构筑以近战为主，按近战估算；之后输出主要来自规则与放大器，估算看不到，改用当前构筑的实测峰值。 */
        public boolean measuredOutput() {
            return measuredFloor > 0;
        }

        /** 开战前提示的输出门槛：近战档用 output_floor，敌人血量随维度放大，门槛同步放大；实测档用 measured_floor，划在上下两档构筑的实测峰值之间（相差约四倍），维度不改变分档。 */
        public int outputFloor(double dimension) {
            return (int) Math.round(measuredOutput() ? measuredFloor : outputFloor * dimension);
        }
    }
}
