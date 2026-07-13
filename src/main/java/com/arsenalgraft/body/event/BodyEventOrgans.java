package com.arsenalgraft.body.event;

import com.arsenalgraft.body.event.organ.ArcanePressureCastReactor;
import com.arsenalgraft.body.event.organ.BodyMotionSource;
import com.arsenalgraft.body.event.organ.EchoChamberCastReactor;
import com.arsenalgraft.body.event.organ.FleshDevourMineOrgan;
import com.arsenalgraft.body.event.organ.IncomingThreatSource;
import com.arsenalgraft.body.event.organ.InertialFlywheelMoveReactor;
import com.arsenalgraft.body.event.organ.KineticStoreReactor;
import com.arsenalgraft.body.event.organ.MagicPhaseExtractMineOrgan;
import com.arsenalgraft.body.event.organ.MechanicalHeatReactor;
import com.arsenalgraft.body.event.organ.MechanicalLimbAttackSource;
import com.arsenalgraft.body.event.organ.MechanicalSmashMineOrgan;
import com.arsenalgraft.body.event.organ.ShieldParryModifier;
import com.arsenalgraft.body.event.organ.StoredImpactAttackModifier;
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
        BodyEventRegistry.register(new StoredImpactAttackModifier());
        BodyEventRegistry.register(new MechanicalHeatReactor());
        // MINE bus: same event, route-distinct manifestation.
        BodyEventRegistry.register(new MechanicalSmashMineOrgan());
        BodyEventRegistry.register(new FleshDevourMineOrgan());
        BodyEventRegistry.register(new MagicPhaseExtractMineOrgan());
        // PLACE bus: first consumer of the compressed_structure item.
        BodyEventRegistry.register(new StructureRedeployOrgan());
        // CAST bus: magic casting (Void Aspect / Hex Core), conduit source.
        BodyEventRegistry.register(new VoidAspectCastSource());
        BodyEventRegistry.register(new ArcanePressureCastReactor());
        BodyEventRegistry.register(new EchoChamberCastReactor());
        // DEFEND bus: incoming damage -> shield parry -> reservoir store.
        BodyEventRegistry.register(new IncomingThreatSource());
        BodyEventRegistry.register(new ShieldParryModifier());
        BodyEventRegistry.register(new KineticStoreReactor());
        // MOVE bus: natural body motion -> flywheel storage. Future dodge/sprint organs hook here.
        BodyEventRegistry.register(new BodyMotionSource());
        BodyEventRegistry.register(new InertialFlywheelMoveReactor());
    }
}
