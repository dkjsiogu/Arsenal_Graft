package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.capability.ArsenalCapabilities;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nonnull;
import java.util.Collection;

/**
 * Magic MINE manifestation: spatial phase-compression. The whole volume becomes a single
 * {@code compressed_structure} item (not loot), paid in {@code arcane_pressure}. Gate/currency:
 * {@code phase_charge} plus explicit {@code arcane_extractor} or {@code phase_extract_mine} tag
 * so mobility grafts such as {@code counter_wing_shear} never trigger mass terrain excavation.
 */
public final class MagicPhaseExtractMineOrgan extends RouteMineManifestOrgan {

    public static final ResourceLocation ARCANE_EXTRACTOR_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_extractor");
    public static final String PHASE_EXTRACT_TAG = "phase_extract_mine";

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        if (player == null || event.origin() == null || !player.isShiftKeyDown()) {
            return false;
        }
        return canPhaseExtract(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications());
    }

    public static boolean canPhaseExtract(Collection<InstalledModification> modifications) {
        if (modifications == null || modifications.isEmpty()) {
            return false;
        }
        for (InstalledModification mod : modifications) {
            if (!mod.isActive()) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template == null) {
                continue;
            }
            if (ARCANE_EXTRACTOR_ID.equals(mod.getTemplateId())
                    || template.getTags().contains(PHASE_EXTRACT_TAG)) {
                return true;
            }
        }
        return false;
    }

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
