package com.arsenalgraft.rule;

/** {@code victim} 值表达式可读的承伤者状态(仅伤害挂载点有效)。 */
public enum VictimStat {
    HEALTH("health"),
    MAX_HEALTH("max_health"),
    HEALTH_RATIO("health_ratio"),
    ARMOR("armor");

    private final String id;

    VictimStat(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static VictimStat fromId(String id) {
        for (VictimStat stat : values()) {
            if (stat.id.equals(id)) {
                return stat;
            }
        }
        throw new IllegalArgumentException("unknown victim stat: " + id);
    }

    public static String ids() {
        return String.join(", ", java.util.Arrays.stream(values()).map(VictimStat::id).toList());
    }
}
