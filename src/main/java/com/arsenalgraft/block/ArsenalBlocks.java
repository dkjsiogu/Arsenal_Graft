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

    private static final java.util.Map<String, DeferredHolder<Block, CorePartBlock>> CORE_PARTS = registerCoreParts();

    private static java.util.Map<String, DeferredHolder<Block, CorePartBlock>> registerCoreParts() {
        var parts = new java.util.LinkedHashMap<String, DeferredHolder<Block, CorePartBlock>>();
        for (var route : com.arsenalgraft.rift.RiftRitualRoute.values()) {
            for (var part : com.arsenalgraft.rift.conquest.CoreBlueprint.Part.values()) {
                String id = "core_" + route.id() + "_" + part.name().toLowerCase(java.util.Locale.ROOT);
                parts.put(id, BLOCKS.register(id, () -> new CorePartBlock(coreProperties(route, part),
                        part == com.arsenalgraft.rift.conquest.CoreBlueprint.Part.MODEL)));
            }
        }
        return parts;
    }

    private static BlockBehaviour.Properties coreProperties(com.arsenalgraft.rift.RiftRitualRoute route,
            com.arsenalgraft.rift.conquest.CoreBlueprint.Part part) {
        var properties = BlockBehaviour.Properties.of()
                        .strength(-1, 3_600_000).noLootTable().sound(route == com.arsenalgraft.rift.RiftRitualRoute.FLESH
                                ? SoundType.WART_BLOCK : route == com.arsenalgraft.rift.RiftRitualRoute.MAGIC
                                ? SoundType.AMETHYST : SoundType.METAL)
                        .lightLevel(state -> part == com.arsenalgraft.rift.conquest.CoreBlueprint.Part.CONDUIT
                                || part == com.arsenalgraft.rift.conquest.CoreBlueprint.Part.TRANSIT ? 10 : 0);
        if (part == com.arsenalgraft.rift.conquest.CoreBlueprint.Part.VESSEL) properties.noOcclusion();
        if (part == com.arsenalgraft.rift.conquest.CoreBlueprint.Part.MODEL) properties.noOcclusion().dynamicShape();
        return properties;
    }

    public static Block corePart(com.arsenalgraft.rift.RiftRitualRoute route,
                                 com.arsenalgraft.rift.conquest.CoreBlueprint.Part part) {
        return CORE_PARTS.get("core_" + route.id() + "_" + part.name().toLowerCase(java.util.Locale.ROOT)).get();
    }

    public static final DeferredHolder<Block, RiftMechanicalAltarBlock> RIFT_MECHANICAL_ALTAR =
            BLOCKS.register("rift_mechanical_altar", () -> new RiftMechanicalAltarBlock(
                    BlockBehaviour.Properties.of()
                            .strength(4.0F, 8.0F)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.METAL)
                            .noOcclusion()
                            .lightLevel(state -> 4)));

    public static final DeferredHolder<Block, RiftHostDeploymentNodeBlock> RIFT_HOST_DEPLOYMENT_NODE =
            BLOCKS.register("rift_host_deployment_node", () -> new RiftHostDeploymentNodeBlock(
                    nodeProperties(SoundType.METAL, 6).noOcclusion()));

    public static final DeferredHolder<Block, CorePhaseBedrockBlock> CORE_PHASE_BEDROCK =
            BLOCKS.register("core_phase_bedrock", CorePhaseBedrockBlock::new);

    public static final DeferredHolder<Block, ClinicalSurgicalTableBlock> CLINICAL_SURGICAL_TABLE =
            BLOCKS.register("clinical_surgical_table", () -> new ClinicalSurgicalTableBlock(
                    BlockBehaviour.Properties.of()
                            .strength(3.5F, 6.0F)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.METAL)
                            .noOcclusion()
                            .lightLevel(state -> 6)));

    public static final DeferredHolder<Item, BlockItem> RIFT_MECHANICAL_ALTAR_ITEM =
            ITEMS.register("rift_mechanical_altar",
                    () -> new BlockItem(RIFT_MECHANICAL_ALTAR.get(), new Item.Properties()));

    public static final DeferredHolder<Item, BlockItem> RIFT_HOST_DEPLOYMENT_NODE_ITEM =
            ITEMS.register("rift_host_deployment_node",
                    () -> new BlockItem(RIFT_HOST_DEPLOYMENT_NODE.get(), new Item.Properties()));

    public static final DeferredHolder<Item, BlockItem> CLINICAL_SURGICAL_TABLE_ITEM =
            ITEMS.register("clinical_surgical_table",
                    () -> new BlockItem(CLINICAL_SURGICAL_TABLE.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RiftMechanicalAltarBlockEntity>>
            RIFT_MECHANICAL_ALTAR_ENTITY = BLOCK_ENTITY_TYPES.register("rift_mechanical_altar",
            () -> BlockEntityType.Builder.of(RiftMechanicalAltarBlockEntity::new,
                    RIFT_MECHANICAL_ALTAR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ClinicalSurgicalTableBlockEntity>>
            CLINICAL_SURGICAL_TABLE_ENTITY = BLOCK_ENTITY_TYPES.register("clinical_surgical_table",
            () -> BlockEntityType.Builder.of(ClinicalSurgicalTableBlockEntity::new,
                    CLINICAL_SURGICAL_TABLE.get()).build(null));

    private static final String[] RETIRED_RIFT_NODES = {
            "rift_vessel",
            "rift_pipeline_node",
            "rift_boundary_pylon",
            "rift_maintenance_table",
            "rift_stabilizer_node"
    };

    static {
        var air = net.minecraft.resources.ResourceLocation.withDefaultNamespace("air");
        for (String legacy : RETIRED_RIFT_NODES) {
            var oldId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, legacy);
            BLOCKS.addAlias(oldId, air);
            ITEMS.addAlias(oldId, air);
        }
    }

    private ArsenalBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
    }

    private static BlockBehaviour.Properties nodeProperties(SoundType sound, int light) {
        return BlockBehaviour.Properties.of()
                .strength(3.0F, 6.0F)
                .requiresCorrectToolForDrops()
                .sound(sound)
                .lightLevel(state -> light);
    }
}
