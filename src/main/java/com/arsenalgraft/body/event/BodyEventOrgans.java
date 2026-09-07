package com.arsenalgraft.body.event;

import com.arsenalgraft.body.event.organ.BloodBastionReactor;
import com.arsenalgraft.body.event.organ.ImpactOverdriveAttackReactor;
import com.arsenalgraft.body.event.organ.BodyMotionSource;
import com.arsenalgraft.body.event.organ.EchoChamberCastReactor;
import com.arsenalgraft.body.event.organ.FleshDevourMineOrgan;
import com.arsenalgraft.body.event.organ.IncomingThreatSource;
import com.arsenalgraft.body.event.organ.MagicPhaseExtractMineOrgan;
import com.arsenalgraft.body.event.organ.MechanicalLimbAttackSource;
import com.arsenalgraft.body.event.organ.MechanicalSmashMineOrgan;
import com.arsenalgraft.body.event.organ.MountainCompressOrgan;
import com.arsenalgraft.body.event.organ.MountainDeployOrgan;
import com.arsenalgraft.body.event.organ.StructureRedeployOrgan;
import com.arsenalgraft.body.event.organ.VoidAspectCastSource;

/** Central registration of all event organs, called once at mod construction. */
public final class BodyEventOrgans {

    private static boolean bootstrapped = false;

    private BodyEventOrgans() {}

    public static synchronized void bootstrap() {
        // Re-bootstrap when the registry is empty: a test's clearForTest() without restore must not
        // leave every later bootstrap() a permanent no-op.
        if (bootstrapped && !BodyEventRegistry.isEmpty()) {
            return;
        }
        bootstrapped = true;
        // ATTACK bus.
        BodyEventRegistry.register(new MechanicalLimbAttackSource());
        BodyEventRegistry.register(new ImpactOverdriveAttackReactor());
        // MINE bus: same event, route-distinct manifestation.
        // 快照必须早于其他路线提交地形拆除。
        BodyEventRegistry.register(new MountainCompressOrgan());
        BodyEventRegistry.register(new MechanicalSmashMineOrgan());
        BodyEventRegistry.register(new FleshDevourMineOrgan());
        BodyEventRegistry.register(new MagicPhaseExtractMineOrgan());
        // PLACE bus: first consumer of the compressed_structure item.
        BodyEventRegistry.register(new StructureRedeployOrgan());
        // MINE bus: mountain compression (大威能搬山).
        // PLACE bus: mountain deployment (大威能还原).
        BodyEventRegistry.register(new MountainDeployOrgan());
        // CAST bus: magic casting (Void Aspect / Hex Core), conduit source.
        BodyEventRegistry.register(new VoidAspectCastSource());
        BodyEventRegistry.register(new EchoChamberCastReactor());
        BodyEventRegistry.register(new com.arsenalgraft.body.event.organ.EchoThroatCastReactor());
        // DEFEND bus: incoming damage -> shield parry -> reservoir store.
        BodyEventRegistry.register(new IncomingThreatSource());
        BodyEventRegistry.register(new BloodBastionReactor());
        // MOVE bus: natural body motion -> flywheel storage. Future dodge/sprint organs hook here.
        BodyEventRegistry.register(new BodyMotionSource());
        // 已迁移成数据规则（data/arsenalgraft/arsenal_rules/），Java 类已删除：
        //   StoredImpactAttackModifier / MechanicalHeatReactor  -> mechanical_attack.json
        //   ShieldParryModifier / KineticStoreReactor           -> defense_chain.json
        //   ArcanePressureCastReactor                            -> cast_pressure.json
        //   InertialFlywheelMoveReactor                          -> inertial_flywheel.json
        //   AmplifierPassOrgan                                   -> amplifier_pass.json
        //     (放大器至此不再是 Java 品类:amp_multiplier 表达式 + multiply_event 效果)
        // 规则桥:每个 (总线 × 角色) 一个通道,跑改造模板 rules 里挂在该点上的数据规则。
        // 有了它,一条新的事件行为不再需要新的 Java 器官类——写数据即可。
        for (BodyEventType type : BodyEventType.values()) {
            for (BodyEventRole role : BodyEventRole.values()) {
                BodyEventRegistry.register(new com.arsenalgraft.rule.RuleDrivenEventOrgan(type, role));
            }
        }
    }
}
