package com.arsenalgraft.sim;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.SlotCapacity;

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

    /** 流利用率物理衰减率（评审团数值流杠杆①）：util_eff = util0/(1+rate×(flows−1))。 */
    public static final double FLOW_DIMINISHING_RATE = 0.25;

    /** 协同集中度封顶衰减率（杠杆②）：第 k 个协同的乘区按 0.85^(k−1) 衰减（amount 降序）。 */
    public static final double SYNERGY_DIMINISHING_RATE = 0.85;

    /** 髓鞘凝缩（assimilated_myelin）：内腔每空一格 +10% 攻速。 */
    public static final double MYELIN_SPEED_PER_EMPTY = 0.10;

    /**
     * 内腔容量：直接读运行时槽位容量表 {@link SlotCapacity#baseCapacity(SlotType)}（INTERNAL=10，
     * 2187de9c 已从 5 上调，30 件大构筑目标）。此前这里硬编码 5 与运行时失配——生产布局一改
     * 模拟器静默偏离（commit-review M17）。注意 {@code AssimilatedMyelinBehavior} 内的私有
     * INTERNAL_CAPACITY 仍是 5（生产侧遗留差异，不在本任务修改范围），模拟器以槽位容量表为准。
     */
    public static final int INTERNAL_CAPACITY = SlotCapacity.baseCapacity(SlotType.INTERNAL);

    /**
     * 铁魔法真实魔法经济（源码校准，irons-spells-n-spellbooks 1.21.1-3.16.1）：
     * MAX_MANA 默认 100，恢复 = 每 10 tick（MANA_REGEN_TICKS）回 maxMana×mana_regen(1.0)×0.01×1.0
     * = 2 mana/秒。代表法术满级 5：魔法飞弹（力量12 伤害6 瞬发 18mana → 9s/发 → 0.67 DPS）、
     * 闪电箭（力量10 75mana → 37.5s/发 → 0.27 DPS）、火球（力量5 2s施法 120mana 冷却25s → 25s/发 → 0.2 DPS）。
     * 铁魔法是"爆发资源制"不是持续 DPS——mana 是瓶颈。此前 SPELL_DPS_PER_CHANNEL=12 是拍脑袋，
     * 把魔法高估 17-60 倍。真实施法 DPS 由 mana 恢复率(2/s)和法术 mana 成本共同决定。
     */
    public static final double SPELL_DPS_PER_CHANNEL = 0.5;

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
     * <b>默认关 = mod 当前真实</b>（2026-08-14 起：默认报告必须模拟玩家玩得到的游戏，
     * 与等级化默认关同一原则）。设计意图模型（方案三预热）用 -PsimHeat 显式开启。
     * 命令行用 -Darsenalgraft.sim.heat=true 开启、-Darsenalgraft.sim.noHeat=true 关闭。
     *
     * <p><b>2026-08-24 起这条注释与运行时不再一致，改动前请先读这段。</b>
     * 机械动力链落地后 heat <b>有了真实后果</b>：转化器在 heat 超过阈值时停机
     * （见 thermal_boiler_core 等模板的 rules），无散热时稳态占空比约 42%。
     * 同理等级也不再"玩家拿不到"——以太相引擎可升级，且整条动力链的��出功率
     * 由等级决定。</p>
     *
     * <p>但模拟器<b>完全没有建模信号链</b>（既不建 aether_power 流量、也不建
     * 转化器/中间形态/终端的消费关系），所以这两个开关无论开关都无法反映动力链。
     * 也就是说：默认报告已经不等于"玩家玩得到的游戏"，它反映的是动力链之外的那部分。
     * 在给动力链调数值时<b>不要引用这份报告</b>——它对此没有意见。</p>
     */
    public static final boolean HEAT_ENABLED = Boolean.getBoolean("arsenalgraft.sim.heat")
            && !Boolean.getBoolean("arsenalgraft.sim.noHeat");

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

    /** 护盾技能单场决斗最多使用次数(真实:冷却限制,不是无限每秒)。 */
    public static final int SHIELD_USES_MAX = 8;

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

    /** 决斗开局爆发窗口(tick):攻方乘区集中度在该窗口内放大 DPS——专精流克制全能流的模型化。 */
    public static final int DUEL_BURST_WINDOW_TICKS = 1200;

    /**
     * 决斗胜率的决定性指数 k(比值模型):{@code p = 1/(1 + (attTtk/defTtk)^k)}。
     *
     * <p>取代了此前的绝对 tick 差 sigmoid。差值模型是**尺度相关**的:它假设 ttk 在几十 tick
     * 量级,一旦构筑内容改变导致 DPS 整体缩放,同一个绝对尺度就会把所有对局压成必胜/必败,
     * "决斗主宰"警告随之常亮而失去信息量。比值模型尺度无关——整体 DPS 缩放 10 倍不改变任何
     * 一对构筑的胜率。</p>
     *
     * <p>k=1.5:ttk 相同 → 0.5;快一倍 → 0.74;快四倍 → 0.89;快十倍 → 0.97。</p>
     */
    public static final double DUEL_DECISIVENESS = 1.5;

    /** 最大安装件数（全局上限，PlayerModificationData 默认）。30 件大构筑目标。 */
    public static final int MAX_INSTALLS = 30;

    // ============ 芯片预算（建模假设，修复"忽略成本→全堆碾压"缺口） ============

    /**
     * 玩家可负担的总 graft 芯片预算。真实模板 chipCost：early=1/mid=2/late=3/endgame=6，
     * 玩家不可能装满 10 件——枚举此前忽略成本，导致"全堆攻击件"成为免费最优解，
     * 决斗 96% 碾压。引入预算后，"堆满"不再合法，构筑必须在预算内择优。
     * 命令行用 -Darsenalgraft.sim.noChipBudget=true 关掉（回到无预算现状对照）。
     */
    public static final double CHIP_BUDGET = !Boolean.getBoolean("arsenalgraft.sim.noChipBudget")
            ? 30.0 : Double.MAX_VALUE;

    // ============ 放大器 / 等级化(深度构筑,见 docs/deep-build-framework.md §1.1/§3) ============

    /**
     * 放大器求解深度衰减 δ:第 d 轮强化强度 ×0.6。r·δ < 1 保证任意强化环收敛
     * (压缩映射)——这是防失控的数学根,不是拍脑袋。
     */
    public static final double AMP_DEPTH_DECAY = 0.35;

    /** 放大器求解最大迭代深度(框架 §3 求解层,默认 4)。 */
    public static final int AMP_MAX_DEPTH = 4;

    /** 放大器单条目速率上界 rate ∈ (0, 1.0](JSON 层校验)。 */
    public static final double AMP_RATE_MAX = 1.0;

    /** 类目乘区封顶 M_K ≤ 128(框架 §3 封顶层,2026-08-15 指数律调优)。 */
    public static final double AMP_CLASS_CAP = 128.0;

    /** 事件乘区封顶(总线结算)≤ 16384 = 128²(框架 §3 封顶层,2026-08-15 指数律调优)。 */
    public static final double AMP_EVENT_CAP = 16384.0;

    /** 器官最高等级 maxLevel ≤ 5(框架 §1.3/§3 封顶层)。 */
    public static final int AMP_LEVEL_MAX = 5;

    /** 等级化默认成长倍率 growth(每级 amplifies 速率 ×growth;待 levelable 落地后由 JSON 提供)。 */
    public static final double AMP_LEVEL_GROWTH_DEFAULT = 1.5;

    /**
     * 模拟器结算的总线类目(框架 §2):近战在 ATTACK 结算、施法在 CAST 结算,
     * stored_impact 是 ATTACK 的 bonus 路径。内置总线类目按类目名直接结算;
     * kinetic/arcane/flesh 等主题类目经 {@code AmplifierClassRegistry}(amplifier_classes.json
     * 同构)按 buses 映射到总线——与运行时 amp_multiplier 表达式同一套命中规则。
     */
    public static final java.util.Set<String> AMP_BUILTIN_BUSES = java.util.Set.of("attack", "cast");
}
