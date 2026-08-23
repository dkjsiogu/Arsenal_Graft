package com.arsenalgraft.body.organ;

/**
 * 集中注册全部器官行为，mod 构造期调用一次。
 *
 * <p>回响腔刻意不在此列：它由施法结果事件驱动（MagicTargetingController / NPC 大脑调用），
 * 搬进每 tick 流水线会把持久的 SPELL_SIGNATURE 状态重复回响。</p>
 */
public final class BodyOrgans {

    private static boolean bootstrapped = false;

    private BodyOrgans() {}

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        BodyOrganRegistry.register(new InstalledLoadSenseBehavior());
        BodyOrganRegistry.register(new ThreatPredictionSenseBehavior());
        BodyOrganRegistry.register(new MoveEventBehavior());
        BodyOrganRegistry.register(new GripStateSenseBehavior());
        BodyOrganRegistry.register(new VibrationSenseBehavior());
        BodyOrganRegistry.register(new OwlEyeBehavior());
        BodyOrganRegistry.register(new CombatStanceSenseBehavior());
        BodyOrganRegistry.register(new CopperLampMemoryBehavior());
        BodyOrganRegistry.register(new GovernorBehavior());
        BodyOrganRegistry.register(new BloodReserveBehavior());
        BodyOrganRegistry.register(new PneumaticLungSacBehavior());
        // 血怒腺已迁移成数据规则（blood_rage_gland.json 的 rules），不再需要 Java 行为类。
        // 等价性由 BloodRageGlandMigrationTest 直接对发布的模板 JSON 锁定。
        BodyOrganRegistry.register(new ArcaneEchoMembraneBehavior());
        BodyOrganRegistry.register(new com.arsenalgraft.body.event.organ.EchoThroatBehavior());
        BodyOrganRegistry.register(new ImmuneMemoryGovernorBehavior());
        BodyOrganRegistry.register(new ReturnCompassSenseBehavior());
        BodyOrganRegistry.register(new RootWeaveAnchorBehavior());
        BodyOrganRegistry.register(new TidalLungBehavior());
        BodyOrganRegistry.register(new AtomizedLymphBehavior());
        BodyOrganRegistry.register(new ChemicalLiverLobeBehavior());
        BodyOrganRegistry.register(new TerritoryPleuraBehavior());
        BodyOrganRegistry.register(new EchoCartographyEyeBehavior());
        BodyOrganRegistry.register(new SnifferTurbinateBehavior());
        BodyOrganRegistry.register(new AssimilatedMyelinBehavior());
        BodyOrganRegistry.register(new WingMembraneScapulaBehavior());
        BodyOrganRegistry.register(new BoneClutchBehavior());
        BodyOrganRegistry.register(new TrialAdrenalBehavior());
        BodyOrganRegistry.register(new PhantomLimbLoomBehavior());
        BodyOrganRegistry.register(new FearEchoBehavior());
        BodyOrganRegistry.register(new SilentVeilBehavior());
        BodyOrganRegistry.register(new LodestoneNavelBehavior());
        // 超限回响已迁移成数据规则（overlimit_echo.json 的 rules）。
        BodyOrganRegistry.register(new MomentumBurnGlandBehavior());
        BodyOrganRegistry.register(new EarthVeinDrillSpineBehavior());
        BodyOrganRegistry.register(new GovernorAmplifierBehavior());
        // 压力熔炉已迁移成数据规则（pressure_forge.json 的 rules）。
        BodyOrganRegistry.register(new com.arsenalgraft.synergy.SynergyBehavior());
        // 规则桥：每个相位一个通道，跑改造模板 rules 里挂在该相位的数据规则。
        // DECAY 是流水线尾巴，不是行为槽，故跳过。
        for (BodyTickPhase phase : BodyTickPhase.values()) {
            if (phase != BodyTickPhase.DECAY) {
                BodyOrganRegistry.register(new com.arsenalgraft.rule.RuleDrivenOrganBehavior(phase));
            }
        }
        // 机械动力链源头:以太相引擎把当前输出功率写上黑板,供 HUB 相位的转化器取用。
        BodyOrganRegistry.register(new AetherPhaseEngineBehavior());
        // 大威能器官:飞行/加速
        BodyOrganRegistry.register(new ArcaneWingsBehavior());
        BodyOrganRegistry.register(new ArcaneSprintBehavior());
    }
}
