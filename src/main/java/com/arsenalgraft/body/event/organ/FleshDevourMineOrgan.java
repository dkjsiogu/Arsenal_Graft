package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import net.minecraft.server.level.ServerPlayer;

/**
 * Flesh MINE manifestation: the body devours the mountain into biomass (no loot), paid in real
 * hunger. Gate/currency: {@code biomass}.
 */
public final class FleshDevourMineOrgan extends RouteMineManifestOrgan {

    @Override
    protected BodySignal currencySignal() {
        return BodySignal.BIOMASS;
    }

    @Override
    protected TerrainDemolisher.Mode demolitionMode() {
        return TerrainDemolisher.Mode.CONSUME;
    }

    @Override
    protected void onManifested(ServerPlayer player, int blocks, int radius, BodySignalNetwork network) {
        network.addDecayingState(BodySignal.BIOMASS,
                Math.min(MineTuning.fleshBiomassCap(), blocks * MineTuning.fleshBiomassScale()),
                "devouring_gullet", null);
        player.causeFoodExhaustion((float) Math.min(MineTuning.fleshHungerCap(), blocks * MineTuning.fleshHungerScale()));
        ArsenalGraft.LOGGER.info("[miningEmergence] flesh devour: consumed {} blocks (r={}) into biomass, +hunger",
                blocks, radius);
    }
}
