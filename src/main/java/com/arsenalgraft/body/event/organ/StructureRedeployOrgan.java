package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nonnull;

/**
 * The magic route's manifestation of a PLACE event, and the first consumer of the
 * {@code compressed_structure} item: phase-redeploy. Holding a compressed structure and placing
 * (right-clicking a block), a magic body re-materialises the stored volume back into the world — a
 * mountain mined here reappears there. Paid for with {@code arcane_pressure}.
 *
 * <p>This closes the first output→input bridge across the route×event matrix: {@code (magic × mine)}
 * produces the item, {@code (magic × place)} consumes it. Contract gate is the data-driven
 * {@code consumes: [arsenalgraft:compressed_structure]} declaration, so any future item producer or
 * consumer composes without either knowing about the other.</p>
 */
public final class StructureRedeployOrgan implements BodyEventOrgan {

    private static final ResourceLocation COMPRESSED_STRUCTURE_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "compressed_structure");
    private static final int MIN_RADIUS = 4;
    private static final int MAX_RADIUS = 18;

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.PLACE;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        return player != null && event.origin() != null
                && consumesCompressedStructure(context)
                && player.getMainHandItem().is(itemFor())
                && isVolumeData(player.getMainHandItem());
    }

    static boolean isVolumeData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        var tag = data.copyTag();
        // 精确山体快照由 MountainDeployOrgan 处理，不能被体积球还原器抢先吃掉。
        return !tag.contains("mountain_data") && tag.getInt("blocks") > 0;
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!held.is(itemFor())) {
            return;
        }
        int blocks = storedBlocks(held);
        held.shrink(1);

        int radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS,
                (int) Math.cbrt(3.0 * blocks / (4.0 * Math.PI))));
        BlockPos center = origin.above(radius + 1);
        var level = player.serverLevel();
        var owner = player.getUUID();
        TerrainBuilder.buildSphere(level, center, radius, Blocks.STONE.defaultBlockState(),
                placed -> {
                    ServerPlayer finisher = level.getServer().getPlayerList().getPlayer(owner);
                    if (finisher == null || finisher.serverLevel() != level) return;
                    BodySignalNetwork network = PlayerBodySignalRuntime.network(finisher);
                    network.addDecayingState(BodySignal.ARCANE_PRESSURE, Math.min(50.0, placed * 0.02),
                            "arcane_extractor", null);
                    ArsenalGraft.LOGGER.info("[structureRedeploy] rebuilt {} blocks (r={}) from a compressed structure of {}, +arcane_pressure",
                            placed, radius, blocks);
                });
    }

    private static boolean consumesCompressedStructure(BodyContext context) {
        for (ModificationBodyProfile profile : context.profiles()) {
            if (profile.consumesItem(COMPRESSED_STRUCTURE_ID)) {
                return true;
            }
        }
        return false;
    }

    private static net.minecraft.world.item.Item itemFor() {
        return BuiltInRegistries.ITEM.get(COMPRESSED_STRUCTURE_ID);
    }

    private static int storedBlocks(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return 0;
        }
        return data.copyTag().getInt("blocks");
    }
}
