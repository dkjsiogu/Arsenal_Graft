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
        BodyOrganRegistry.register(new CombatStanceSenseBehavior());
        BodyOrganRegistry.register(new CopperLampMemoryBehavior());
        BodyOrganRegistry.register(new GovernorBehavior());
        BodyOrganRegistry.register(new BloodReserveBehavior());
        BodyOrganRegistry.register(new PneumaticLungSacBehavior());
        BodyOrganRegistry.register(new BloodRageGlandBehavior());
        BodyOrganRegistry.register(new ArcaneEchoMembraneBehavior());
        BodyOrganRegistry.register(new ImmuneMemoryGovernorBehavior());
        BodyOrganRegistry.register(new ReturnCompassSenseBehavior());
        BodyOrganRegistry.register(new RootWeaveAnchorBehavior());
        BodyOrganRegistry.register(new WingMembraneScapulaBehavior());
        BodyOrganRegistry.register(new BoneClutchBehavior());
        BodyOrganRegistry.register(new TrialAdrenalBehavior());
        BodyOrganRegistry.register(new PhantomLimbLoomBehavior());
        BodyOrganRegistry.register(new FearEchoBehavior());
        BodyOrganRegistry.register(new LodestoneNavelBehavior());
        BodyOrganRegistry.register(new com.arsenalgraft.synergy.SynergyBehavior());
    }
}
