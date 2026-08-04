package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import net.minecraft.server.level.ServerPlayer;

/**
 * Mechanical MINE manifestation: raw output shatters the mountain into a crater whose loot piles at
 * the centre, paid in {@code heat}. Gate/currency: {@code kinetic_output}.
 *
 * <p>Worked example of {@link RouteMineManifestOrgan} — three fill-ins and nothing else.</p>
 */
public final class MechanicalSmashMineOrgan extends RouteMineManifestOrgan {

    @Override
    protected BodySignal currencySignal() {
        return BodySignal.KINETIC_OUTPUT;
    }

    @Override
    protected TerrainDemolisher.Mode demolitionMode() {
        return TerrainDemolisher.Mode.DROP;
    }

    @Override
    protected void onManifested(ServerPlayer player, int blocks, int radius, BodySignalNetwork network) {
        network.addDecayingState(BodySignal.KINETIC_OUTPUT,
                Math.min(MineTuning.mechanicalKineticCap(), blocks * MineTuning.mechanicalKineticScale()),
                "hydraulic_pulverizer", null);
        network.addDecayingState(BodySignal.HEAT,
                Math.min(MineTuning.mechanicalHeatCap(), blocks * MineTuning.mechanicalHeatScale()),
                "hydraulic_pulverizer", null);
        ArsenalGraft.LOGGER.info("[miningEmergence] mechanical smash: leveled {} blocks (r={}), loot dropped at crater, +kinetic +heat",
                blocks, radius);
    }
}
