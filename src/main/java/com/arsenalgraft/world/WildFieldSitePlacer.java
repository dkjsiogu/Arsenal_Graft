package com.arsenalgraft.world;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.entity.WildAnomalyEntity;
import com.arsenalgraft.entity.WildAnomalySpec;
import com.arsenalgraft.item.SealedGraftPodItem;
import com.arsenalgraft.network.BodySignalEventPacket;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.progression.ArsenalProgression;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/** Sparse, deterministic wilderness ruins and their one-shot rogue host encounters. */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class WildFieldSitePlacer {
    public static final int SECTOR_SIZE = 256;
    private static final int MAX_SITES = 36;
    private static final int MIN_SITE_DISTANCE = 220;
    private static final int MIN_OUTPOST_DISTANCE = 120;
    private static final int MAX_SLOPE = 4;

    private static final List<BlockState> DEEP_FOUNDATION = List.of(
            Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
            Blocks.COBBLED_DEEPSLATE.defaultBlockState(),
            Blocks.MOSSY_COBBLESTONE.defaultBlockState());

    private static final List<net.minecraft.resources.ResourceLocation> MECHANICAL_POOL = ids(
            "reinforced_arm", "copper_whisker_array", "ironhide_plating", "piercing_needle",
            "cooling_module", "arc_capacitor_bank", "bone_clutch", "bulwark_core");
    private static final List<net.minecraft.resources.ResourceLocation> FLESH_POOL = ids(
            "high_density_musculature", "scarred_bone_graft", "subdermal_pressure_membrane", "adaptive_epidermis",
            "blood_rage_gland", "grudge_spine", "devouring_gullet", "cellular_reconstruction");
    private static final List<net.minecraft.resources.ResourceLocation> AXIOM_POOL = ids(
            "antigravity_pendulum", "territory_pleura", "overlimit_echo", "return_compass_heart",
            "arcane_mantle", "chain_arc_coil", "cryo_halo", "arcane_echo_membrane");

    private WildFieldSitePlacer() {}

    private static List<net.minecraft.resources.ResourceLocation> ids(String... names) {
        return List.of(names).stream()
                .map(name -> net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, name))
                .toList();
    }

    /** Public so data/template tests can audit every physical pod in the three loot pools. */
    public static List<net.minecraft.resources.ResourceLocation> podPool(WildFieldSiteSavedData.SiteType type) {
        return switch (type) {
            case MECHANICAL_RELAY -> MECHANICAL_POOL;
            case FLESH_CHRYSALIS -> FLESH_POOL;
            case AXIOM_OBELISK -> AXIOM_POOL;
        };
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 80 != 0) return;
        ServerLevel level = server.overworld();
        if (!FieldOutpostPlacer.isNormalSurvivalOverworld(level)) return;

        WildFieldSiteSavedData data = WildFieldSiteSavedData.get(server);
        if (data.allSites().size() < MAX_SITES) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.level() != level || player.isCreative() || player.isSpectator()
                        || player.blockPosition().distSqr(level.getSharedSpawnPos()) < 160 * 160) continue;
                if (tryPlaceNearPlayer(level, player, data)) break;
            }
        }
        tickSites(level, data);
    }

    private static boolean tryPlaceNearPlayer(ServerLevel level, ServerPlayer player,
                                               WildFieldSiteSavedData data) {
        BlockPos playerPos = player.blockPosition();
        String currentSector = sectorKey(playerPos);
        if (data.getSector(currentSector) != null) return false;

        long seed = sectorSeed(level.getSeed(), sectorX(playerPos), sectorZ(playerPos));
        int phase = Math.floorMod((int) seed, 8);
        int sectorCenterX = sectorX(playerPos) * SECTOR_SIZE + SECTOR_SIZE / 2;
        int sectorCenterZ = sectorZ(playerPos) * SECTOR_SIZE + SECTOR_SIZE / 2;
        int[] radii = {88, 112, 136};
        for (int ring = 0; ring < radii.length; ring++) {
            int radius = radii[ring];
            for (int i = 0; i < 8; i++) {
                int direction = (i + phase + ring) & 7;
                double angle = direction * Math.PI / 4.0D;
                int x = sectorCenterX + (int) Math.round(Math.cos(angle) * radius);
                int z = sectorCenterZ + (int) Math.round(Math.sin(angle) * radius);
                if (!level.hasChunkAt(new BlockPos(x, level.getMinBuildHeight(), z))) continue;
                BlockPos candidate = findSurface(level, x, z);
                if (candidate == null || !level.hasChunkAt(candidate)) continue;
                String candidateSector = sectorKey(candidate);
                if (data.getSector(candidateSector) != null || data.hasSiteWithin(candidate, MIN_SITE_DISTANCE)) continue;
                ConquestSavedData conquest = ConquestSavedData.get(level.getServer());
                if (conquest.hasFieldOutpost() && conquest.fieldOutpostPos().distSqr(candidate)
                        < MIN_OUTPOST_DISTANCE * MIN_OUTPOST_DISTANCE) continue;
                if (!validPatch(level, candidate)) continue;

                WildFieldSiteSavedData.SiteType type = chooseSiteType(level.getBiome(candidate),
                        sectorSeed(level.getSeed(), sectorX(candidate), sectorZ(candidate)));
                data.recordSite(candidateSector, type, candidate);
                build(level, candidate, type, seed ^ candidate.asLong());
                return true;
            }
        }
        return false;
    }

    private static void tickSites(ServerLevel level, WildFieldSiteSavedData data) {
        for (WildFieldSiteSavedData.SiteRecord site : data.allSites()) {
            BlockPos sitePos = site.pos();
            boolean visible = level.players().stream().anyMatch(player ->
                    player.distanceToSqr(sitePos.getX() + 0.5D, sitePos.getY() + 1.0D,
                            sitePos.getZ() + 0.5D) <= 44 * 44);
            if (visible && !site.cleared()) {
                WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                        sitePos.getX() + 0.5D, sitePos.getY() + 5.2D, sitePos.getZ() + 0.5D,
                        0.0F, 1.0F, 0.0F, 3.2F, 1.0F, site.type().accentColor(), 2, 20);
            }
            for (ServerPlayer player : level.players()) {
                double distanceSqr = player.distanceToSqr(site.pos().getX() + 0.5D,
                        site.pos().getY() + 1.0D, site.pos().getZ() + 0.5D);
                if (distanceSqr > 44 * 44) continue;
                if (distanceSqr <= 38 * 38 && !site.guardianSpawned()) {
                    spawnGuardian(level, site);
                    site = data.getSector(site.sectorKey());
                    if (site == null) break;
                }
                if (distanceSqr <= 24 * 24 && data.markDiscovered(site.sectorKey(), player.getUUID())) {
                    player.sendSystemMessage(Component.translatable(
                            "message.arsenalgraft.wild_site.discovered." + site.type().id()));
                    level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                            SoundSource.PLAYERS, 0.85F, 1.12F);
                    BodySignalEventPacket.send(player, BodySignalEventPacket.EventKind.OUTPOST_DISCOVERED, 1.0F);
                    ArsenalProgression.recordWildSiteDiscovered(player, data.distinctDiscoveredTypes(player.getUUID()));
                    ConquestSavedData conquest = ConquestSavedData.get(level.getServer());
                    ResourceLocation calibrated = calibrateSiteSample(conquest, site.type());
                    if (calibrated != null) {
                        notifyCalibratedAndSync(level.getServer(), player, calibrated);
                    }
                }
            }
        }
    }

    /** 将野外遗迹对应的 S2 浅层晶脉样本直接定标进维度账本，避免探索玩家被重复卡样本。 */
    public static ResourceLocation calibrateSiteSample(ConquestSavedData data, WildFieldSiteSavedData.SiteType type) {
        if (data == null || type == null) return null;
        List<ResourceLocation> candidates = switch (type) {
            case MECHANICAL_RELAY -> List.of(
                    ResourceLocation.withDefaultNamespace("redstone"),
                    ResourceLocation.withDefaultNamespace("lapis_lazuli"));
            case FLESH_CHRYSALIS -> List.of(
                    ResourceLocation.withDefaultNamespace("gold_ingot"),
                    ResourceLocation.withDefaultNamespace("magma_cream"));
            case AXIOM_OBELISK -> List.of(
                    ResourceLocation.withDefaultNamespace("amethyst_shard"),
                    ResourceLocation.withDefaultNamespace("ender_pearl"));
        };
        var seeded = data.allSeededSamples();
        for (ResourceLocation sampleId : candidates) {
            if (!seeded.contains(sampleId)
                    && data.seedSampleAcrossDimensions(Level.OVERWORLD.location(), sampleId)) {
                return sampleId;
            }
        }
        return null;
    }

    private static void notifyCalibratedAndSync(MinecraftServer server, ServerPlayer recipient, ResourceLocation sampleId) {
        if (recipient != null) {
            Component sampleName = Component.translatable(BuiltInRegistries.ITEM.get(sampleId).getDescriptionId());
            recipient.sendSystemMessage(Component.translatable("message.arsenalgraft.wild_site.sample_calibrated", sampleName));
        }
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            ConquestRuntime.sync(sp);
        }
    }

    /** Biome affinity is deliberately a pure lookup, with deterministic rotation for unlabelled biomes. */
    public static WildFieldSiteSavedData.SiteType chooseSiteType(Holder<Biome> biome, long sectorSeed) {
        String path = biome == null ? "" : biome.unwrapKey().map(key -> key.location().getPath()).orElse("")
                .toLowerCase(Locale.ROOT);
        if (containsAny(path, "swamp", "dark_forest", "jungle", "mangrove", "pale_garden", "lush_caves")) {
            return WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS;
        }
        if (containsAny(path, "mountain", "peak", "taiga", "grove", "snow", "birch", "cherry", "windswept", "hill")) {
            return WildFieldSiteSavedData.SiteType.AXIOM_OBELISK;
        }
        if (containsAny(path, "plains", "savanna", "badlands", "desert", "meadow")) {
            return WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY;
        }
        return WildFieldSiteSavedData.SiteType.values()[Math.floorMod(sectorSeed, 3)];
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) if (value.contains(needle)) return true;
        return false;
    }

    public record SitePing(BlockPos pos, WildFieldSiteSavedData.SiteType type, double distance) {}

    public static SitePing findNearestUndiscovered(ServerLevel level, BlockPos origin,
                                                   UUID playerId, double maxRange) {
        if (level == null || origin == null) return null;
        return nearestUndiscovered(WildFieldSiteSavedData.get(level.getServer()).allSites(), origin, playerId, maxRange);
    }

    public static SitePing nearestUndiscovered(Collection<WildFieldSiteSavedData.SiteRecord> sites,
                                               BlockPos origin, UUID playerId, double maxRange) {
        if (sites == null || origin == null || maxRange < 0.0D) return null;
        return sites.stream()
                .filter(site -> playerId == null || !site.discoveredBy().contains(playerId))
                .map(site -> new SitePing(site.pos(), site.type(), Math.sqrt(site.pos().distSqr(origin))))
                .filter(ping -> ping.distance() <= maxRange)
                .min(Comparator.comparingDouble(SitePing::distance))
                .orElse(null);
    }

    /** QA/debug entry point that intentionally bypasses terrain and superflat guards. */
    public static WildFieldSiteSavedData.SiteRecord forcePlaceSite(ServerLevel level, BlockPos origin,
                                                                    WildFieldSiteSavedData.SiteType type) {
        if (level == null || origin == null || type == null) return null;
        WildFieldSiteSavedData data = WildFieldSiteSavedData.get(level.getServer());
        String sector = "cmd:" + origin.getX() + ":" + origin.getZ() + ":" + type.id();
        data.recordSite(sector, type, origin);
        WildFieldSiteSavedData.SiteRecord site = data.getSector(sector);
        if (site == null) return null;
        build(level, origin, type, sectorSeed(level.getSeed(), origin.getX(), origin.getZ()));
        spawnGuardian(level, site);
        return data.getSector(sector);
    }

    public static void onRogueHostDefeated(ServerLevel level, BodyHostEntity host, ServerPlayer killer) {
        if (level == null || host == null) return;
        WildFieldSiteSavedData.SiteType type = switch (host.bodyHostSpec().hostType()) {
            case MECHANICAL_AUTOMATON -> WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY;
            case FLESH_GOLEM -> WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS;
            case MAGIC_GOLEM -> WildFieldSiteSavedData.SiteType.AXIOM_OBELISK;
            default -> WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY;
        };
        WildFieldSiteSavedData data = WildFieldSiteSavedData.get(level.getServer());
        WildFieldSiteSavedData.SiteRecord nearest = data.allSites().stream()
                .filter(site -> site.type() == type && !site.cleared()
                        && site.pos().distSqr(host.blockPosition()) <= 64 * 64)
                .min(Comparator.comparingDouble(site -> site.pos().distSqr(host.blockPosition())))
                .orElse(null);
        if (nearest != null) {
            data.markCleared(nearest.sectorKey());
        }
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.BLOCKER_SHATTER,
                host.getX(), host.getY() + 1.0D, host.getZ(),
                0.0F, 1.0F, 0.0F, 3.8F, 1.0F, type.accentColor(), 2, 24);
        if (killer != null) {
            int amount = 1 + level.random.nextInt(2);
            Item item = level.random.nextBoolean() ? ArsenalGraft.GRAFT.get() : ArsenalGraft.GRAFT_RESONANT.get();
            ItemStack reward = new ItemStack(item, amount);
            if (!killer.getInventory().add(reward)) killer.drop(reward, false);
            killer.sendSystemMessage(Component.translatable("message.arsenalgraft.rogue_host.defeated"));
            ArsenalProgression.recordRogueHostDefeated(killer);
        }
        ResourceLocation calibrated = calibrateSiteSample(ConquestSavedData.get(level.getServer()), type);
        if (calibrated != null) {
            notifyCalibratedAndSync(level.getServer(), killer, calibrated);
        }
    }

    private static void spawnGuardian(ServerLevel level, WildFieldSiteSavedData.SiteRecord site) {
        if (site == null || site.guardianSpawned()) return;
        BodyHostEntitySpec spec = switch (site.type()) {
            case MECHANICAL_RELAY -> BodyHostEntitySpec.MECHANICAL_AUTOMATON;
            case FLESH_CHRYSALIS -> BodyHostEntitySpec.FLESH_GOLEM;
            case AXIOM_OBELISK -> BodyHostEntitySpec.MAGIC_GOLEM;
        };
        BodyHostEntity host = ArsenalEntityTypes.type(spec).get().create(level);
        if (host == null) return;
        BlockPos spawn = site.pos().offset(0, 1, 6);
        host.moveTo(spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D, 180.0F, 0.0F);
        host.setPersistenceRequired();
        host.setRogueWild(true);
        host.setCustomName(Component.translatable("entity.arsenalgraft.rogue_guardian." + site.type().id()));
        host.setCustomNameVisible(true);
        double health = 48.0D + level.random.nextInt(9);
        if (host.getAttribute(Attributes.MAX_HEALTH) != null) host.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        host.setHealth((float) health);
        Random random = new Random(site.pos().asLong() ^ level.getSeed());
        List<net.minecraft.resources.ResourceLocation> pool = podPool(site.type());
        for (int i = 0; i < 3; i++) {
            ModificationTemplate template = ModificationRegistry.getTemplate(pool.get(random.nextInt(pool.size())));
            if (template != null) host.installModification(template);
        }
        if (!level.addFreshEntity(host)) return;
        WildAnomalySpec anomalySpec = switch (site.type()) {
            case MECHANICAL_RELAY -> WildAnomalySpec.SCRAP_STRIDER;
            case FLESH_CHRYSALIS -> WildAnomalySpec.OSSUARY_STALKER;
            case AXIOM_OBELISK -> WildAnomalySpec.ASTROLABE_SENTINEL;
        };
        WildAnomalyEntity escort = ArsenalEntityTypes.anomalyType(anomalySpec).get().create(level);
        if (escort != null) {
            BlockPos escortSpawn = site.pos().offset(3, 1, 2);
            escort.moveTo(escortSpawn.getX() + 0.5D, escortSpawn.getY(), escortSpawn.getZ() + 0.5D,
                    225.0F, 0.0F);
            escort.setPersistenceRequired();
            escort.applyCounterGraft(WildAnomalyEntity.defaultCounterFor(anomalySpec), true, null);
            level.addFreshEntity(escort);
        }
        WildFieldSiteSavedData.get(level.getServer()).markGuardianSpawned(site.sectorKey());
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                host.getX(), host.getY() + host.getBbHeight(), host.getZ(), 0.0F, 1.0F, 0.0F,
                2.8F, 1.0F, site.type().accentColor(), 2, 20);
    }

    private static void build(ServerLevel level, BlockPos origin, WildFieldSiteSavedData.SiteType type, long seed) {
        clearAndFoundation(level, origin, seed);
        switch (type) {
            case MECHANICAL_RELAY -> buildMechanical(level, origin, seed);
            case FLESH_CHRYSALIS -> buildFlesh(level, origin, seed);
            case AXIOM_OBELISK -> buildAxiom(level, origin, seed);
        }
    }

    private static void clearAndFoundation(ServerLevel level, BlockPos origin, long seed) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos column = origin.offset(dx, 0, dz);
                for (int dy = 1; dy <= 8; dy++) {
                    BlockPos above = column.above(dy);
                    if (!level.getBlockState(above).is(Blocks.BEDROCK)) level.setBlock(above, Blocks.AIR.defaultBlockState(), 3);
                }
                for (int dy = 0; dy <= 4; dy++) {
                    level.setBlock(column.below(dy), DEEP_FOUNDATION.get(Math.floorMod((int) (seed + dx * 31L + dz * 17L), DEEP_FOUNDATION.size())), 3);
                }
            }
        }
    }

    private static void buildMechanical(ServerLevel level, BlockPos o, long seed) {
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) {
            for (int y = 1; y <= 4; y++) set(level, o.offset(x, y, z), Blocks.WEATHERED_CUT_COPPER);
            set(level, o.offset(x, 5, z), Blocks.POLISHED_DEEPSLATE);
        }
        // 四周铁栅栏龙门围梁 + 十字形承重顶梁（全部首尾实连，绝无悬空方块）
        for (int x = -2; x <= 2; x++) {
            set(level, o.offset(x, 5, -3), Blocks.IRON_BARS);
            set(level, o.offset(x, 5, 3), Blocks.IRON_BARS);
            set(level, o.offset(x, 5, 0), Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB);
        }
        for (int z = -2; z <= 2; z++) {
            set(level, o.offset(-3, 5, z), Blocks.IRON_BARS);
            set(level, o.offset(3, 5, z), Blocks.IRON_BARS);
            set(level, o.offset(0, 5, z), Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB);
        }
        set(level, o.offset(0, 5, 0), Blocks.POLISHED_DEEPSLATE);
        set(level, o.offset(0, 6, 0), Blocks.LIGHTNING_ROD);
        BlockState bulb = Blocks.COPPER_BULB.defaultBlockState();
        if (bulb.hasProperty(CopperBulbBlock.LIT)) bulb = bulb.setValue(CopperBulbBlock.LIT, true);
        level.setBlock(o.offset(0, 4, 0), bulb, 3);
        // 铁链从 y=5 顶梁垂直垂挂至 y=3（上下实接顶梁，自然垂坠）
        for (int y : new int[]{4, 3}) {
            set(level, o.offset(-2, y, 0), Blocks.CHAIN);
            set(level, o.offset(2, y, 0), Blocks.CHAIN);
        }
        set(level, o.offset(0, 1, -2), Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE);
        fillBarrel(level, o.offset(0, 1, 0), WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY, seed);
    }

    private static void buildFlesh(ServerLevel level, BlockPos o, long seed) {
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) set(level, o.offset(x, 1, z), Blocks.MOSSY_COBBLESTONE);
        // 弧形骨化肋骨笼：从 y=1 扎根地面，向上弯曲包覆中央培养柱（零悬空！）
        int[][] sideRibs = {{-3, -2}, {-3, 0}, {-3, 2}, {3, -2}, {3, 0}, {3, 2}};
        for (int[] rib : sideRibs) {
            set(level, o.offset(rib[0], 1, rib[1]), Blocks.BONE_BLOCK);
            set(level, o.offset(rib[0], 2, rib[1]), Blocks.BONE_BLOCK);
            set(level, o.offset(rib[0], 3, rib[1]), Blocks.BONE_BLOCK);
            int inwardX = rib[0] > 0 ? rib[0] - 1 : rib[0] + 1;
            set(level, o.offset(inwardX, 4, rib[1]), Blocks.BONE_BLOCK);
        }
        int[][] backRibs = {{-2, -3}, {0, -3}, {2, -3}};
        for (int[] rib : backRibs) {
            set(level, o.offset(rib[0], 1, rib[1]), Blocks.BONE_BLOCK);
            set(level, o.offset(rib[0], 2, rib[1]), Blocks.BONE_BLOCK);
            set(level, o.offset(rib[0], 3, rib[1]), Blocks.BONE_BLOCK);
            set(level, o.offset(rib[0], 4, rib[1] + 1), Blocks.BONE_BLOCK);
        }
        set(level, o.offset(-2, 1, 2), Blocks.CRIMSON_STEM);
        set(level, o.offset(2, 1, 2), Blocks.NETHER_WART_BLOCK);
        set(level, o.offset(-2, 2, 2), Blocks.CRIMSON_STEM);
        set(level, o.offset(2, 2, 2), Blocks.NETHER_WART_BLOCK);
        set(level, o.offset(0, 1, 0), Blocks.SHROOMLIGHT);
        set(level, o.offset(0, 2, 0), Blocks.SHROOMLIGHT);
        set(level, o.offset(0, 3, 0), Blocks.RED_NETHER_BRICKS);
        fillBarrel(level, o.offset(0, 1, -1), WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS, seed);
    }

    private static void buildAxiom(ServerLevel level, BlockPos o, long seed) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) <= 3) set(level, o.offset(x, 1, z), Blocks.CHISELED_DEEPSLATE);
            if (Math.max(Math.abs(x), Math.abs(z)) <= 2) set(level, o.offset(x, 2, z), Blocks.POLISHED_DEEPSLATE);
        }
        for (int[] p : new int[][]{{-2, -2}, {-2, 2}, {2, -2}, {2, 2}}) {
            set(level, o.offset(p[0], 3, p[1]), Blocks.AMETHYST_BLOCK);
            set(level, o.offset(p[0], 4, p[1]), Blocks.AMETHYST_BLOCK);
            set(level, o.offset(p[0], 5, p[1]), Blocks.AMETHYST_CLUSTER);
        }
        set(level, o.offset(0, 3, 0), Blocks.CRYING_OBSIDIAN);
        set(level, o.offset(0, 4, 0), Blocks.AMETHYST_CLUSTER);
        fillBarrel(level, o.offset(0, 3, 2), WildFieldSiteSavedData.SiteType.AXIOM_OBELISK, seed);
    }

    private static void set(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.Block block) {
        level.setBlock(pos, block.defaultBlockState(), 3);
    }

    private static void fillBarrel(ServerLevel level, BlockPos pos, WildFieldSiteSavedData.SiteType type, long seed) {
        set(level, pos, Blocks.BARREL);
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)) return;
        List<net.minecraft.resources.ResourceLocation> pool = podPool(type);
        Random random = new Random(seed ^ type.ordinal() * 7919L);
        int start = random.nextInt(pool.size());
        for (int i = 0; i < pool.size(); i++) {
            net.minecraft.resources.ResourceLocation id = pool.get((start + i) % pool.size());
            if (ModificationRegistry.getTemplate(id) != null) {
                barrel.setItem(0, SealedGraftPodItem.create(id, random.nextInt(5) == 0 ? 2 : 1));
                break;
            }
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.CUSTOM_NAME, Component.translatable("item.arsenalgraft.wild_log." + type.id()));
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough("Arsenal Wild Field Log"),
                "Arsenal Field Team", 0,
                List.of(Filterable.passThrough(Component.translatable("book.arsenalgraft.wild_log." + type.id() + ".page1")),
                        Filterable.passThrough(Component.translatable("book.arsenalgraft.wild_log." + type.id() + ".page2"))), false));
        barrel.setItem(1, book);
        switch (type) {
            case MECHANICAL_RELAY -> {
                barrel.setItem(2, new ItemStack(Items.COPPER_INGOT, 2));
                barrel.setItem(3, new ItemStack(Items.IRON_INGOT, 2));
                barrel.setItem(4, new ItemStack(Items.REDSTONE, 3));
            }
            case FLESH_CHRYSALIS -> {
                barrel.setItem(2, new ItemStack(Items.ROTTEN_FLESH, 3));
                barrel.setItem(3, new ItemStack(Items.BONE, 3));
                barrel.setItem(4, new ItemStack(random.nextBoolean() ? Items.BLAZE_POWDER : Items.SPIDER_EYE));
                barrel.setItem(5, new ItemStack(Items.GOLD_INGOT, 2));
                barrel.setItem(6, new ItemStack(Items.MAGMA_CREAM, 1));
            }
            case AXIOM_OBELISK -> {
                barrel.setItem(2, new ItemStack(Items.AMETHYST_SHARD, 3));
                barrel.setItem(3, new ItemStack(Items.LAPIS_LAZULI, 3));
                barrel.setItem(4, new ItemStack(Items.ENDER_PEARL));
            }
        }
        barrel.setChanged();
    }

    private static BlockPos findSurface(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        int steps = 0;
        while (y > level.getMinBuildHeight() + 8 && steps++ < 28) {
            BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.getFluidState().isEmpty()) return null;
            if (state.isAir() || state.canBeReplaced() || state.is(net.minecraft.tags.BlockTags.LEAVES)
                    || state.is(net.minecraft.tags.BlockTags.LOGS) || state.is(Blocks.SNOW)
                    || state.is(Blocks.SNOW_BLOCK)
                    || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
                    || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN)
                    || state.is(Blocks.VINE) || state.is(Blocks.BAMBOO)) {
                y--;
            } else break;
        }
        BlockPos pos = new BlockPos(x, y, z);
        return FieldOutpostPlacer.isValidSurface(level.getBlockState(pos), y) ? pos : null;
    }

    private static boolean validPatch(ServerLevel level, BlockPos origin) {
        int min = origin.getY(), max = origin.getY();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            BlockPos sample = origin.offset(dx, 0, dz);
            if (!level.hasChunkAt(sample)) return false;
            BlockPos pos = findSurface(level, origin.getX() + dx, origin.getZ() + dz);
            if (pos == null) return false;
            min = Math.min(min, pos.getY());
            max = Math.max(max, pos.getY());
        }
        return max - min <= MAX_SLOPE;
    }

    private static String sectorKey(BlockPos pos) {
        return sectorX(pos) + ":" + sectorZ(pos);
    }

    private static int sectorX(BlockPos pos) { return Math.floorDiv(pos.getX(), SECTOR_SIZE); }
    private static int sectorZ(BlockPos pos) { return Math.floorDiv(pos.getZ(), SECTOR_SIZE); }

    private static long sectorSeed(long worldSeed, int x, int z) {
        long mixed = worldSeed ^ (long) x * 341873128712L ^ (long) z * 132897987541L;
        mixed ^= mixed >>> 33;
        mixed *= 0xff51afd7ed558ccdL;
        mixed ^= mixed >>> 33;
        return mixed;
    }
}
