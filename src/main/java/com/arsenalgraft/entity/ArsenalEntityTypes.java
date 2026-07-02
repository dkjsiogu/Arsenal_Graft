package com.arsenalgraft.entity;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.Map;

/** Deferred registration for non-player body host entities and their spawn eggs. */
public final class ArsenalEntityTypes {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ArsenalGraft.MODID);
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(ArsenalGraft.MODID);

    private static final Map<BodyHostEntitySpec, DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>>> TYPES =
            new EnumMap<>(BodyHostEntitySpec.class);
    private static final Map<BodyHostEntitySpec, DeferredHolder<Item, SpawnEggItem>> SPAWN_EGGS =
            new EnumMap<>(BodyHostEntitySpec.class);

    public static final DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> MAGIC_GOLEM =
            registerType(BodyHostEntitySpec.MAGIC_GOLEM);
    public static final DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> MECHANICAL_AUTOMATON =
            registerType(BodyHostEntitySpec.MECHANICAL_AUTOMATON);
    public static final DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> FLESH_GOLEM =
            registerType(BodyHostEntitySpec.FLESH_GOLEM);

    public static final DeferredHolder<Item, SpawnEggItem> MAGIC_GOLEM_SPAWN_EGG =
            registerSpawnEgg(BodyHostEntitySpec.MAGIC_GOLEM, MAGIC_GOLEM);
    public static final DeferredHolder<Item, SpawnEggItem> MECHANICAL_AUTOMATON_SPAWN_EGG =
            registerSpawnEgg(BodyHostEntitySpec.MECHANICAL_AUTOMATON, MECHANICAL_AUTOMATON);
    public static final DeferredHolder<Item, SpawnEggItem> FLESH_GOLEM_SPAWN_EGG =
            registerSpawnEgg(BodyHostEntitySpec.FLESH_GOLEM, FLESH_GOLEM);

    private ArsenalEntityTypes() {
    }

    public static void register(IEventBus modEventBus) {
        ENTITY_TYPES.register(modEventBus);
        ITEMS.register(modEventBus);
        modEventBus.addListener(ArsenalEntityTypes::registerAttributes);
    }

    public static DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> type(BodyHostEntitySpec spec) {
        return TYPES.get(spec);
    }

    public static DeferredHolder<Item, SpawnEggItem> spawnEgg(BodyHostEntitySpec spec) {
        return SPAWN_EGGS.get(spec);
    }

    public static void registerAttributes(EntityAttributeCreationEvent event) {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            event.put(type(spec).get(), BodyHostEntity.createAttributes(spec).build());
        }
    }

    private static DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> registerType(BodyHostEntitySpec spec) {
        DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> holder = ENTITY_TYPES.register(spec.entityId(),
                () -> EntityType.Builder
                        .<BodyHostEntity>of((type, level) -> new BodyHostEntity(type, level, spec),
                                MobCategory.CREATURE)
                        .sized(spec.width(), spec.height())
                        .clientTrackingRange(8)
                        .updateInterval(3)
                        .build(ArsenalGraft.MODID + ":" + spec.entityId()));
        TYPES.put(spec, holder);
        return holder;
    }

    private static DeferredHolder<Item, SpawnEggItem> registerSpawnEgg(
            BodyHostEntitySpec spec,
            DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> entityType
    ) {
        DeferredHolder<Item, SpawnEggItem> holder = ITEMS.register(spec.spawnEggId(),
                () -> new SpawnEggItem(entityType.get(), spec.eggBaseColor(), spec.eggHighlightColor(),
                        new Item.Properties()));
        SPAWN_EGGS.put(spec, holder);
        return holder;
    }
}
