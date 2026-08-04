package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Magic MINE manifestation: spatial phase-compression. The whole volume becomes a single
 * {@code compressed_structure} item (not loot), paid in {@code arcane_pressure}. Gate/currency:
 * {@code phase_charge}. What the item unpacks into is the job of a PLACE consumer
 * ({@code StructureRedeployOrgan}) — this is the producer half of the output→input bridge.
 */
public final class MagicPhaseExtractMineOrgan extends RouteMineManifestOrgan {

    @Override
    protected BodySignal currencySignal() {
        return BodySignal.PHASE_CHARGE;
    }

    @Override
    protected TerrainDemolisher.Mode demolitionMode() {
        return TerrainDemolisher.Mode.CONSUME;
    }

    @Override
    protected void onManifested(ServerPlayer player, int blocks, int radius, BodySignalNetwork network) {
        giveCompressedStructure(player, blocks);
        network.addDecayingState(BodySignal.PHASE_CHARGE,
                Math.min(MineTuning.magicPhaseCap(), blocks * MineTuning.magicPhaseScale()),
                "arcane_extractor", null);
        network.addDecayingState(BodySignal.ARCANE_PRESSURE,
                Math.min(MineTuning.magicArcaneCap(), blocks * MineTuning.magicArcaneScale()),
                "arcane_extractor", null);
        ArsenalGraft.LOGGER.info("[miningEmergence] magic extract: phased {} blocks (r={}) into one compressed structure, +arcane_pressure",
                blocks, radius);
    }

    private static void giveCompressedStructure(ServerPlayer player, int blocks) {
        ItemStack core = new ItemStack(ArsenalGraft.COMPRESSED_STRUCTURE.get());
        CompoundTag tag = new CompoundTag();
        tag.putInt("blocks", blocks);
        core.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (!player.getInventory().add(core) && !core.isEmpty()) {
            player.drop(core, false);
        }
    }
}
