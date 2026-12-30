package com.arsenalgraft.entity;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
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
    private static final Map<WildAnomalySpec, DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>>> ANOMALY_TYPES =
            new EnumMap<>(WildAnomalySpec.class);
    private static final Map<WildAnomalySpec, DeferredHolder<Item, SpawnEggItem>> ANOMALY_SPAWN_EGGS =
            new EnumMap<>(WildAnomalySpec.class);

    public static final DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> MAGIC_GOLEM =
            registerType(BodyHostEntitySpec.MAGIC_GOLEM);
    public static final DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> MECHANICAL_AUTOMATON =
            registerType(BodyHostEntitySpec.MECHANICAL_AUTOMATON);
    public static final DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> FLESH_GOLEM =
            registerType(BodyHostEntitySpec.FLESH_GOLEM);
    public static final DeferredHolder<EntityType<?>, EntityType<GuidedMissileEntity>> GUIDED_MISSILE =
            ENTITY_TYPES.register("guided_missile", () -> EntityType.Builder
                    .<GuidedMissileEntity>of(GuidedMissileEntity::new, MobCategory.MISC).sized(0.25f, 0.25f)
                    .clientTrackingRange(8).updateInterval(1).noSave().build("arsenalgraft:guided_missile"));
    public static final DeferredHolder<EntityType<?>, EntityType<ArcaneSpellEntity>> ARCANE_SPELL =
            ENTITY_TYPES.register("arcane_spell", () -> EntityType.Builder
                    .<ArcaneSpellEntity>of(ArcaneSpellEntity::new, MobCategory.MISC).sized(0.2f, 0.2f)
                    .clientTrackingRange(12).updateInterval(1).noSave().build("arsenalgraft:arcane_spell"));
    public static final DeferredHolder<EntityType<?>, EntityType<ArcaneIncarnationEntity>> ARCANE_INCARNATION =
            ENTITY_TYPES.register("arcane_incarnation", () -> EntityType.Builder
                    .<ArcaneIncarnationEntity>of(ArcaneIncarnationEntity::new, MobCategory.MISC).sized(0.6f, 1.8f)
                    .clientTrackingRange(10).updateInterval(2).noSave().build("arsenalgraft:arcane_incarnation"));
    public static final DeferredHolder<EntityType<?>, EntityType<RealmGateEntity>> REALM_GATE =
            ENTITY_TYPES.register("realm_gate", () -> EntityType.Builder
                    .<RealmGateEntity>of(RealmGateEntity::new, MobCategory.MISC).sized(5.6f, 5.6f)
                    .clientTrackingRange(8).updateInterval(4).noSave().build("arsenalgraft:realm_gate"));

    public static final DeferredHolder<Item, SpawnEggItem> MAGIC_GOLEM_SPAWN_EGG =
            registerSpawnEgg(BodyHostEntitySpec.MAGIC_GOLEM, MAGIC_GOLEM);
    public static final DeferredHolder<Item, SpawnEggItem> MECHANICAL_AUTOMATON_SPAWN_EGG =
            registerSpawnEgg(BodyHostEntitySpec.MECHANICAL_AUTOMATON, MECHANICAL_AUTOMATON);
    public static final DeferredHolder<Item, SpawnEggItem> FLESH_GOLEM_SPAWN_EGG =
            registerSpawnEgg(BodyHostEntitySpec.FLESH_GOLEM, FLESH_GOLEM);

    public static final DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> SCRAP_STRIDER =
            registerAnomalyType(WildAnomalySpec.SCRAP_STRIDER);
    public static final DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> OSSUARY_STALKER =
            registerAnomalyType(WildAnomalySpec.OSSUARY_STALKER);
    public static final DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> ASTROLABE_SENTINEL =
            registerAnomalyType(WildAnomalySpec.ASTROLABE_SENTINEL);
    public static final DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> PYROCLAST_CRAB =
            registerAnomalyType(WildAnomalySpec.PYROCLAST_CRAB);
    public static final DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> PHASE_RAY =
            registerAnomalyType(WildAnomalySpec.PHASE_RAY);

    public static final DeferredHolder<Item, SpawnEggItem> SCRAP_STRIDER_SPAWN_EGG =
            registerAnomalySpawnEgg(WildAnomalySpec.SCRAP_STRIDER);
    public static final DeferredHolder<Item, SpawnEggItem> OSSUARY_STALKER_SPAWN_EGG =
            registerAnomalySpawnEgg(WildAnomalySpec.OSSUARY_STALKER);
    public static final DeferredHolder<Item, SpawnEggItem> ASTROLABE_SENTINEL_SPAWN_EGG =
            registerAnomalySpawnEgg(WildAnomalySpec.ASTROLABE_SENTINEL);
    public static final DeferredHolder<Item, SpawnEggItem> PYROCLAST_CRAB_SPAWN_EGG =
            registerAnomalySpawnEgg(WildAnomalySpec.PYROCLAST_CRAB);
    public static final DeferredHolder<Item, SpawnEggItem> PHASE_RAY_SPAWN_EGG =
            registerAnomalySpawnEgg(WildAnomalySpec.PHASE_RAY);

    private ArsenalEntityTypes() {
    }

    public static void register(IEventBus modEventBus) {
        ENTITY_TYPES.register(modEventBus);
        ITEMS.register(modEventBus);
        modEventBus.addListener(ArsenalEntityTypes::registerAttributes);
        modEventBus.addListener(ArsenalEntityTypes::registerSpawnPlacements);
    }

    public static DeferredHolder<EntityType<?>, EntityType<BodyHostEntity>> type(BodyHostEntitySpec spec) {
        return TYPES.get(spec);
    }

    public static DeferredHolder<Item, SpawnEggItem> spawnEgg(BodyHostEntitySpec spec) {
        return SPAWN_EGGS.get(spec);
    }

    public static DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> anomalyType(WildAnomalySpec spec) {
        return ANOMALY_TYPES.get(spec);
    }

    public static DeferredHolder<Item, SpawnEggItem> anomalySpawnEgg(WildAnomalySpec spec) {
        return ANOMALY_SPAWN_EGGS.get(spec);
    }

    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ARCANE_INCARNATION.get(), ArcaneIncarnationEntity.createAttributes().build());
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            event.put(type(spec).get(), BodyHostEntity.createAttributes(spec).build());
        }
        for (WildAnomalySpec spec : WildAnomalySpec.values()) {
            event.put(anomalyType(spec).get(), WildAnomalyEntity.createAttributes(spec).build());
        }
    }

    public static void registerSpawnPlacements(RegisterSpawnPlacementsEvent event) {
        for (WildAnomalySpec spec : WildAnomalySpec.values()) {
            event.register(anomalyType(spec).get(),
                    spec.hovering() ? SpawnPlacementTypes.NO_RESTRICTIONS : SpawnPlacementTypes.ON_GROUND,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    WildAnomalyEntity::checkAnomalySpawnRules,
                    RegisterSpawnPlacementsEvent.Operation.REPLACE);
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

    private static DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> registerAnomalyType(
            WildAnomalySpec spec) {
        DeferredHolder<EntityType<?>, EntityType<WildAnomalyEntity>> holder = ENTITY_TYPES.register(spec.entityId(),
                () -> EntityType.Builder
                        .<WildAnomalyEntity>of((type, level) -> new WildAnomalyEntity(type, level, spec),
                                MobCategory.MONSTER)
                        .sized(spec.width(), spec.height())
                        .clientTrackingRange(8)
                        .updateInterval(2)
                        .build(ArsenalGraft.MODID + ":" + spec.entityId()));
        ANOMALY_TYPES.put(spec, holder);
        return holder;
    }

    private static DeferredHolder<Item, SpawnEggItem> registerAnomalySpawnEgg(WildAnomalySpec spec) {
        DeferredHolder<Item, SpawnEggItem> holder = ITEMS.register(spec.spawnEggId(),
                () -> new SpawnEggItem(anomalyType(spec).get(), spec.eggBaseColor(), spec.eggHighlightColor(),
                        new Item.Properties()));
        ANOMALY_SPAWN_EGGS.put(spec, holder);
        return holder;
    }
}
