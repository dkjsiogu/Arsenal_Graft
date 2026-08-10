package com.arsenalgraft.sim;

/**
 * 模拟器可调假设常量。
 *
 * <p>真实数字来自代码（伤害公式/攻速/parry/stored_impact 上限/技能数值），
 * 其余是"建模假设"——因为机械臂伤害依赖玩家手持武器（无硬编码）、施法伤害
 * 依赖 Iron's Spells（本地无值）。假设全部集中在此，跑出的报告若与真实手感
 * 不符，只改这里即可。</p>
 */
public final class SimConstants {

    private SimConstants() {
    }

    // ============ 打桩假设（标注"假设"的都是可调的） ============

    /** 假设：主手 + 每条攻击流（臂/武器槽）手持的武器基础伤害（钻石剑 = 7.0）。 */
    public static final double FLOW_WEAPON_DAMAGE = 7.0;

    /** 假设：没有 combat_intelligence 时，多武器并发攻击的利用率（0..1）。 */
    public static final double MANUAL_MULTIWEAPON_UTILIZATION = 0.7;

    /** combat_intelligence 的 auto_attack 多武器并发利用率（冷却≥90% 全挥）。 */
    public static final double AUTO_MULTIWEAPON_UTILIZATION = 0.9;

    /** 假设：每通道施法 DPS 基数（Iron's Spells 施法伤害本地无值）。 */
    public static final double SPELL_DPS_PER_CHANNEL = 12.0;

    /** 假设：每个超限法术等级带来的通道 DPS 加成比例（echo_chamber +1 级 → +15%）。 */
    public static final double SPELL_LEVEL_DPS_SCALE = 0.15;

    /**
     * 校准自 BodyInertiaSignals：每次 MOVE 事件蓄能 clamp(位移×0.65+转向×0.55, 0.2..1.5)。
     * 玩家持续移动时平均稳态约 2.0（非我此前拍的 6.0）。
     */
    public static final double STORED_IMPACT_AVG = 2.0;

    /** 校准自 BodyInertiaSignals：MOVE 事件频率约每 2 秒蓄一次（40 tick）。 */
    public static final int STORED_IMPACT_INTERVAL_TICKS = 40;

    /**
     * heat 惩罚开关。诚实性说明：当前代码里 heat 只是 BodySignal 数据（多臂/施法会累积
     * heat 压力信号），运行时**没有惩罚**（压力惩罚层已重构移除，heat 保留给方案三）。
     * 所以 HEAT_ENABLED=true 是"设计意图模型"（方案三预热），false 才是 mod 当前真实表现。
     * 跑两版对比可看"当前堆流无代价"vs"未来引入热代价"的平衡差异。
     * 命令行用 -Darsenalgraft.sim.noHeat=true 关掉。
     */
    public static final boolean HEAT_ENABLED = !Boolean.getBoolean("arsenalgraft.sim.noHeat");

    /** 每额外攻击流/施法通道产生的热量（机械与施法各算各的）。 */
    public static final double HEAT_PER_EXTRA_FLOW = 1.0;

    /** 每额外攻击流/施法通道产生的热量（机械与施法各算各的）。 */
    public static final double HEAT_PER_EXTRA_CHANNEL = 1.0;

    /** 治理件（cooling_module / rejection_suppressor / arcane_stabilizer）削减的热量比例。 */
    public static final double HEAT_GOVERNOR_RELIEF = 0.4;

    /** 热量超过该阈值才开始 DPS 折扣（0 = 从第一条额外流就开始，堆越多越亏）。 */
    public static final double HEAT_THRESHOLD = 0.0;

    /** 每超出阈值 1 点热量的 DPS 折扣系数（1/(1+heat×p)，p=0.08 → 10 点热约 -44%）。 */
    public static final double HEAT_OVERFLOW_PENALTY = 0.08;

    /** 假设：单条机械攻击流基础攻速（baseSpeed=4.0，对应 vanilla attackSpeed）。 */
    public static final double BASE_ATTACK_SPEED = 4.0;

    // ============ AoE / 群战假设 ============

    /** 假设：有传感件(索敌)时机械流可同时命中目标数（无传感只能打 1 个）。 */
    public static final double AOE_MELEE_TARGETS = 3.0;

    /** 假设：施法件天生 AoE 可命中目标数。 */
    public static final double AOE_SPELL_TARGETS = 4.0;

    // ============ 对战假设 ============

    /** 基础生命（vanilla 玩家 20 HP）。 */
    public static final double BASE_HEALTH = 20.0;

    /**
     * 决斗 eHP 缩放：打桩 DPS 是数百量级而玩家 eHP 只有 20，量级不匹配会变成
     * "一秒互秒"。缩放让 ttk 落到几十秒量级，防御件（减伤/自愈/盾）才有意义。
     */
    public static final double DUEL_EHP_SCALE = 40.0;

    /** 护甲减伤系数（vanilla 简化：每点护甲 4% 减伤，上限 80%）。 */
    public static final double ARMOR_DR_PER_POINT = 0.04;

    /** 假设：决斗中近战伤害占比（用于 parry 40% 减伤的加权）。 */
    public static final double MELEE_DAMAGE_FRACTION = 0.8;

    /** 护盾技能（shield_arm）：吸收 16 HP，持续 5 秒，冷却 15 秒 → 平均 16/15 HP/s。 */
    public static final double SHIELD_ABSORB = 16.0;
    public static final double SHIELD_COOLDOWN_SECONDS = 15.0;

    /** 决斗采样构筑数 K（跨原型 + DPS 分层）。 */
    public static final int DUEL_SAMPLE_SIZE = 64;

    /**
     * 决斗代表池来源：全量枚举的 reservoir 采样池大小。池子覆盖全量数值分布
     * （坦克/纯施法/玻璃炮都进来），再从池内做画像多样化工挑 K。
     * 只用 top-N 会让代表全是 DPS 顶尖的同质全堆变体。
     */
    public static final int DUEL_RESERVOIR_SIZE = 4000;

    /** 决斗 reservoir 采样的固定 seed（保证同一构筑集每次跑结果稳定）。 */
    public static final long DUEL_RESERVOIR_SEED = 20260809L;

    /** 决斗地板构筑过滤：剔除 DPS < 全量中位数×该倍数的"残废组法"，避免无脑碾压稀释克制关系。 */
    public static final double DUEL_FLOOR_MULTIPLIER = 0.5;

    // ============ 报告假设 ============

    /** Top 百分比内算"顶层构筑"（多样性/主宰判定用百分比）。 */
    public static final double TOP_PERCENT = 0.05;

    /** 死模板/顶层分析用的绝对 top-N（避免 5% 稀释成十万级，几乎必全覆盖）。 */
    public static final int TOP_BUILDS = 500;

    /** 决斗限时（tick，超过判平局，防止自愈 > 输出导致的永不击杀退化）。 */
    public static final int DUEL_TIME_LIMIT_TICKS = 2400;

    /** 决斗胜率 sigmoid 陡度（tick 差除以此值；小=接近五五开，大=接近 0/1）。 */
    public static final double DUEL_SIGMOID_SCALE = 15.0;

    /** 最大安装件数（全局上限，PlayerModificationData 默认）。 */
    public static final int MAX_INSTALLS = 10;

    // ============ 芯片预算（建模假设，修复"忽略成本→全堆碾压"缺口） ============

    /**
     * 玩家可负担的总 graft 芯片预算。真实模板 chipCost：early=1/mid=2/late=3/endgame=6，
     * 玩家不可能装满 10 件——枚举此前忽略成本，导致"全堆攻击件"成为免费最优解，
     * 决斗 96% 碾压。引入预算后，"堆满"不再合法，构筑必须在预算内择优。
     * 命令行用 -Darsenalgraft.sim.noChipBudget=true 关掉（回到无预算现状对照）。
     */
    public static final double CHIP_BUDGET = !Boolean.getBoolean("arsenalgraft.sim.noChipBudget")
            ? 10.0 : Double.MAX_VALUE;
}
