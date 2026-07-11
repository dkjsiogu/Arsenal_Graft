package com.arsenalgraft.body.event;

import com.arsenalgraft.body.event.organ.FleshDevourMineOrgan;
import com.arsenalgraft.body.event.organ.MagicPhaseExtractMineOrgan;
import com.arsenalgraft.body.event.organ.MechanicalHeatReactor;
import com.arsenalgraft.body.event.organ.MechanicalLimbAttackSource;
import com.arsenalgraft.body.event.organ.MechanicalSmashMineOrgan;
import com.arsenalgraft.body.event.organ.StoredImpactAttackModifier;
import com.arsenalgraft.body.event.organ.StructureRedeployOrgan;

/** Central registration of all event organs, called once at mod construction. */
public final class BodyEventOrgans {

    private static boolean bootstrapped = false;

    private BodyEventOrgans() {}

    public static synchronized void bootstrap() {
        if (bootstrapped) {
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
    }
}
