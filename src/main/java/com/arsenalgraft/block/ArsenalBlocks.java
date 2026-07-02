package com.arsenalgraft.block;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Deferred registration for rift ritual world structures. */
public final class ArsenalBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ArsenalGraft.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ArsenalGraft.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ArsenalGraft.MODID);

    public static final DeferredHolder<Block, RiftMechanicalAltarBlock> RIFT_MECHANICAL_ALTAR =
            BLOCKS.register("rift_mechanical_altar", () -> new RiftMechanicalAltarBlock(
                    BlockBehaviour.Properties.of()
                            .strength(4.0F, 8.0F)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.METAL)
                            .lightLevel(state -> 4)));

    public static final DeferredHolder<Block, RiftVesselBlock> RIFT_VESSEL =
            BLOCKS.register("rift_vessel", () -> new RiftVesselBlock(
                    BlockBehaviour.Properties.of()
                            .strength(3.5F, 7.0F)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.METAL)
                            .lightLevel(state -> 3)));

    public static final DeferredHolder<Item, BlockItem> RIFT_MECHANICAL_ALTAR_ITEM =
            ITEMS.register("rift_mechanical_altar",
                    () -> new BlockItem(RIFT_MECHANICAL_ALTAR.get(), new Item.Properties()));

    public static final DeferredHolder<Item, BlockItem> RIFT_VESSEL_ITEM =
            ITEMS.register("rift_vessel",
                    () -> new BlockItem(RIFT_VESSEL.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RiftMechanicalAltarBlockEntity>>
            RIFT_MECHANICAL_ALTAR_ENTITY = BLOCK_ENTITY_TYPES.register("rift_mechanical_altar",
            () -> BlockEntityType.Builder.of(RiftMechanicalAltarBlockEntity::new,
                    RIFT_MECHANICAL_ALTAR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RiftVesselBlockEntity>>
            RIFT_VESSEL_ENTITY = BLOCK_ENTITY_TYPES.register("rift_vessel",
            () -> BlockEntityType.Builder.of(RiftVesselBlockEntity::new,
                    RIFT_VESSEL.get()).build(null));

    private ArsenalBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
    }
}
