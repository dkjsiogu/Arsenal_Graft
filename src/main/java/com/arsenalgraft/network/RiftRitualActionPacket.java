package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualRuntime;
import com.arsenalgraft.rift.RiftRitualStructureScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client request for direct ritual operations exposed by the terminal page. */
public record RiftRitualActionPacket(Action action) implements CustomPacketPayload {
    private static final String BACKLASH_AUTOSHOT_TAG = ArsenalGraft.MODID + "_rift_autoshot_backlash";
    private static final String HOST_AUTOSHOT_TAG = ArsenalGraft.MODID + "_rift_autoshot_host";
    private static final double HOST_AUTOSHOT_CLEANUP_HORIZONTAL = 128.0D;
    private static final double HOST_AUTOSHOT_CLEANUP_VERTICAL = 32.0D;
    private static final int AUTOSHOT_ALTAR_X_OFFSET = 0;
    private static final int AUTOSHOT_ALTAR_Z_OFFSET = 16;
    private static final ResourceLocation VOID_ASPECT =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_aspect");
    private static final ResourceLocation MAGIC_TARGETING =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_targeting_circuit");
    private static final ResourceLocation NEURAL_SIGNAL_RELAY =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "neural_signal_relay");
    private static final ResourceLocation SHIELD_ARM =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "shield_arm");
    private static final ResourceLocation KINETIC_RESERVOIR =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "kinetic_reservoir");
    private static final ResourceLocation COMBAT_INTELLIGENCE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "combat_intelligence");
    private static final ResourceLocation HETEROGRAFT_COMBAT =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "heterograft_combat");
    private static final ResourceLocation BONE_STETHOSCOPE_ARRAY =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "bone_stethoscope_array");
    private static final ResourceLocation ARCANE_STABILIZER =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_stabilizer");

    public static final Type<RiftRitualActionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_ritual_action"));

    public static final StreamCodec<FriendlyByteBuf, RiftRitualActionPacket> STREAM_CODEC =
            StreamCodec.of(RiftRitualActionPacket::encode, RiftRitualActionPacket::decode);

    public RiftRitualActionPacket {
        action = action == null ? Action.RETURN : action;
    }

    private static void encode(FriendlyByteBuf buf, RiftRitualActionPacket packet) {
        buf.writeEnum(packet.action);
    }

    private static RiftRitualActionPacket decode(FriendlyByteBuf buf) {
        return new RiftRitualActionPacket(buf.readEnum(Action.class));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RiftRitualActionPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            switch (packet.action()) {
                case PREPARE_MECHANICAL_SCENE -> prepareMechanicalScene(player);
                case PREPARE_MAGIC_CORE_VISUAL_SCENE -> prepareMagicCoreVisualScene(player);
                case PREPARE_BACKLASH_SCENE -> prepareBacklashScene(player);
                case PREPARE_NETHER_BACKLASH_SCENE -> prepareNetherBacklashScene(player);
                case PREPARE_HOST_RELAY_SCENE -> prepareHostRelayScene(player);
                case PREPARE_HYBRID_STABILIZER -> ensurePlayerStabilizerLoadout(player);
                // 纯调试动作:验收流程用来伪造受击脉冲/直接驱动相位,生存端不受理。
                case FORCE_BACKLASH_PULSE -> {
                    if (autoShotDebugEnabled()) {
                        RiftRitualRuntime.forceBacklashPulse(player, 4);
                    }
                }
                case CLAIM_AUTOSHOT_VESSEL -> claimAutoShotVessel(player);
                case START_MECHANICAL -> startRift(player, RiftRitualRoute.MECHANICAL);
                case START_MAGIC -> startRift(player, RiftRitualRoute.MAGIC);
                case START_SURVIVAL -> startRift(player, RiftRitualRoute.SURVIVAL);
                case START_HETEROGRAFT -> startRift(player, RiftRitualRoute.HETEROGRAFT);
                case START_HYBRID -> startRift(player, RiftRitualRoute.HYBRID);
                case SET_CRITICAL -> {
                    if (autoShotDebugEnabled()) {
                        RiftRitualRuntime.setPhase(player, RiftRitualPhase.CRITICAL);
                    }
                }
                case INTERRUPT -> RiftRitualRuntime.setPhase(player, RiftRitualPhase.INTERRUPTED);
                case MAINTAIN -> RiftRitualRuntime.maintain(player);
                case STABILIZE -> RiftRitualRuntime.stabilize(player);
                case RETURN -> RiftRitualRuntime.requestReturn(player);
            }
        });
    }

    /** 调试动作门控:仅 autoshot 验收环境受理(与 PREPARE_* 场景同一开关族)。 */
    private static boolean autoShotDebugEnabled() {
        return Boolean.getBoolean("arsenalgraft.riftAutoShot")
                || Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot")
                || Boolean.getBoolean("arsenalgraft.magicCoreVisualShot")
                || Boolean.getBoolean("arsenalgraft.voidAspectAutoShot");
    }

    private static void prepareMechanicalScene(ServerPlayer player) {
        boolean mechanicalVisualShot = Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot");
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")
                && !mechanicalVisualShot) {
            return;
        }
        prepareVisualScene(player,
                mechanicalVisualShot ? "[mechanicalCoreVisualShot]" : "[riftAutoShot]",
                mechanicalVisualShot ? "mechanical visual rift" : "rift auto-shot",
                Blocks.DEEPSLATE_TILES.defaultBlockState(),
                7,
                7,
                10);
    }

    private static void prepareMagicCoreVisualScene(ServerPlayer player) {
        String modularPreview = System.getProperty("arsenalgraft.modularResourcePreview", "").trim();
        if (!Boolean.getBoolean("arsenalgraft.magicCoreVisualShot") && modularPreview.isBlank()) {
            return;
        }
        if (!modularPreview.isBlank()) {
            prepareModularPreviewScene(player, modularPreview);
            return;
        }
        String logPrefix = Boolean.getBoolean("arsenalgraft.magicCoreVisualShot")
                ? "[magicCoreVisualShot]" : "[modularResourcePreview]";
        prepareVisualScene(player, logPrefix, "magic visual rift",
                Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),
                12,
                28,
                24);
    }

    private static void prepareVisualScene(ServerPlayer player, String logPrefix, String sceneName,
                                           BlockState floorState, int floorRadius, int clearRadius, int clearHeight) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = autoShotAltar(player);
        RiftRitualRuntime.stop(player);
        level.setDayTime(6000L);
        level.setWeatherParameters(0, 0, false, false);
        ArsenalGraft.LOGGER.info("{} prepared fixed daylight clear-weather scene", logPrefix);
        cleanupBacklashMobs(level, origin);
        cleanupHostSceneMobs(level, origin);
        for (int x = -floorRadius; x <= floorRadius; x++) {
            for (int z = -floorRadius; z <= floorRadius; z++) {
                level.setBlockAndUpdate(origin.offset(x, -1, z), floorState);
            }
        }
        int boundedClearHeight = Math.min(clearHeight, level.getMaxBuildHeight() - origin.getY() - 1);
        for (int x = -clearRadius; x <= clearRadius; x++) {
            for (int z = -clearRadius; z <= clearRadius; z++) {
                for (int y = 0; y <= boundedClearHeight; y++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        prepareRiftStronghold(level, origin);
        prepareObservationPad(level, origin);
        RiftRitualRuntime.syncPreparedStructure(player, origin);
        PacketDistributor.sendToPlayer(player,
                new SyncRiftDebugPreviewPacket("", level.dimension(), BlockPos.ZERO));
        player.teleportTo(level, origin.getX() + 0.5D, origin.getY(), origin.getZ() - 15.5D, 0.0F, 18.0F);
        player.setDeltaMovement(0.0D, 0.0D, 0.0D);
        player.setNoGravity(false);
        ArsenalGraft.LOGGER.info("{} prepared {} scene at {}", logPrefix, sceneName, origin);
    }

    private static void prepareModularPreviewScene(ServerPlayer player, String modularPreview) {
        ServerLevel level = player.serverLevel();
        BlockPos base = autoShotAltar(player);
        int previewY = Math.max(level.getMinBuildHeight() + 8,
                Math.min(260, level.getMaxBuildHeight() - 32));
        BlockPos origin = new BlockPos(base.getX(), previewY, base.getZ());
        RiftRitualRuntime.stop(player);
        level.setDayTime(6000L);
        level.setWeatherParameters(0, 0, false, false);
        cleanupBacklashMobs(level, origin);
        cleanupHostSceneMobs(level, origin);
        int clearRadius = 18;
        int boundedClearHeight = Math.min(24, level.getMaxBuildHeight() - origin.getY() - 1);
        for (int x = -clearRadius; x <= clearRadius; x++) {
            for (int z = -clearRadius; z <= clearRadius; z++) {
                for (int y = -1; y <= boundedClearHeight; y++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        level.setBlockAndUpdate(origin, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        PacketDistributor.sendToPlayer(player,
                new SyncRiftDebugPreviewPacket(modularPreview, level.dimension(), origin));
        player.teleportTo(level, origin.getX() + 0.5D, origin.getY() + 1.0D, origin.getZ() - 7.5D,
                0.0F, 14.0F);
        player.setDeltaMovement(0.0D, 0.0D, 0.0D);
        player.setNoGravity(true);
        ArsenalGraft.LOGGER.info("[modularResourcePreview] prepared isolated modular scene at {}", origin);
    }

    private static void startRift(ServerPlayer player, RiftRitualRoute route) {
        PacketDistributor.sendToPlayer(player,
                new SyncRiftDebugPreviewPacket("", player.serverLevel().dimension(), BlockPos.ZERO));
        RiftRitualRuntime.startDemo(player, route);
    }

    private static void prepareObservationPad(ServerLevel level, BlockPos altar) {
        BlockPos observer = altar.offset(0, 0, -16);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                level.setBlockAndUpdate(observer.offset(x, -1, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
                for (int y = 0; y <= 3; y++) {
                    level.setBlockAndUpdate(observer.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void prepareBacklashScene(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        forceMobFriendlyDifficulty(player);
        BlockPos altar = autoShotAltar(player);
        cleanupBacklashMobs(level, altar);
        cleanupHostSceneMobs(level, altar);
        spawnBacklashMob(level, EntityType.ZOMBIE, altar.offset(-2, 0, -1), altar);
        spawnBacklashMob(level, EntityType.SKELETON, altar.offset(2, 0, -1), altar);
        spawnBacklashMob(level, EntityType.ZOMBIE, altar.offset(-1, 0, 2), altar);
        spawnBacklashMob(level, EntityType.SKELETON, altar.offset(2, 0, 2), altar);
        RiftRitualRuntime.forceBacklashPulse(player, 4);
        ArsenalGraft.LOGGER.info("[riftAutoShot] prepared overworld backlash mobs around {}", altar);
    }

    /**
     * 验收场景生成的攻击者全是 Monster:存档若停在 peaceful,checkDespawn 会在生成的下一 tick
     * 把它们清掉,门永远数到 0。流程必须自足,不依赖 devworld 存档残留的难度设置。
     */
    private static void forceMobFriendlyDifficulty(ServerPlayer player) {
        if (player.server.getWorldData().getDifficulty() == Difficulty.PEACEFUL) {
            player.server.setDifficulty(Difficulty.NORMAL, true);
            ArsenalGraft.LOGGER.info("[riftAutoShot] raised difficulty to NORMAL for backlash mob scenes");
        }
    }

    private static void prepareNetherBacklashScene(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        forceMobFriendlyDifficulty(player);
        BlockPos altar = autoShotAltar(player);
        cleanupBacklashMobs(level, altar);
        cleanupHostSceneMobs(level, altar);
        spawnBacklashMob(level, EntityType.ZOMBIFIED_PIGLIN, altar.offset(-2, 0, -1), altar);
        spawnBacklashMob(level, EntityType.WITHER_SKELETON, altar.offset(2, 0, -1), altar);
        spawnBacklashMob(level, EntityType.BLAZE, altar.offset(-1, 1, 2), altar);
        spawnBacklashMob(level, EntityType.ZOMBIFIED_PIGLIN, altar.offset(2, 0, 2), altar);
        ArsenalGraft.LOGGER.info("[riftAutoShot] prepared nether backlash mobs around {}", altar);
    }

    private static void prepareHostRelayScene(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        forceMobFriendlyDifficulty(player);
        BlockPos altar = autoShotAltar(player);
        cleanupBacklashMobs(level, altar);
        cleanupHostSceneMobs(level, altar);
        prepareHostRelayFloor(level, altar);
        prepareRiftStronghold(level, altar);
        ensurePlayerRelayLoadout(player);

        Mob target = spawnHostRelayTarget(level, altar.offset(0, 0, 8), altar);
        PlayerBodySignalRuntime.recordTargetLock(player, target,
                PlayerBodySignalRuntime.threatScore(player, target, 14.0D));
        PlayerBodySignalRuntime.recordSpellChannels(player, 1);

        spawnHost(level, BodyHostEntitySpec.MAGIC_GOLEM, altar.offset(-2, 0, -2), player.blockPosition(),
                "镇守链路宿主-魔法", NEURAL_SIGNAL_RELAY, VOID_ASPECT);
        BodyHostEntity mechanical = spawnHost(level, BodyHostEntitySpec.MECHANICAL_AUTOMATON,
                altar.offset(-6, 0, 4), player.blockPosition(),
                "镇守部署宿主-机械", BONE_STETHOSCOPE_ARRAY, COMBAT_INTELLIGENCE, SHIELD_ARM, KINETIC_RESERVOIR);
        mechanical.setHealth(mechanical.getMaxHealth() * 0.62F);
        spawnHost(level, BodyHostEntitySpec.FLESH_GOLEM, altar.offset(6, 0, 4), player.blockPosition(),
                "镇守部署宿主-生体", MAGIC_TARGETING, COMBAT_INTELLIGENCE, HETEROGRAFT_COMBAT);
        RiftRitualRuntime.refreshDeployedHosts(player);
        ArsenalGraft.LOGGER.info("[riftAutoShot] prepared host relay scene around {} target={}", altar,
                target.getId());
    }

    private static void prepareRiftStronghold(ServerLevel level, BlockPos altar) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                level.setBlockAndUpdate(altar.offset(x, -1, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(altar, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        setNodes(level, altar, RiftRitualStructureScanner.VESSEL_OFFSETS, ArsenalBlocks.RIFT_VESSEL.get());
        setNodes(level, altar, RiftRitualStructureScanner.PIPELINE_OFFSETS,
                ArsenalBlocks.RIFT_PIPELINE_NODE.get());
        setNodes(level, altar, RiftRitualStructureScanner.BOUNDARY_OFFSETS,
                ArsenalBlocks.RIFT_BOUNDARY_PYLON.get());
        setNodes(level, altar, RiftRitualStructureScanner.HOST_DEPLOYMENT_OFFSETS,
                ArsenalBlocks.RIFT_HOST_DEPLOYMENT_NODE.get());
        setNodes(level, altar, RiftRitualStructureScanner.MAINTENANCE_OFFSETS,
                ArsenalBlocks.RIFT_MAINTENANCE_TABLE.get());
        setNodes(level, altar, RiftRitualStructureScanner.STABILIZER_OFFSETS,
                ArsenalBlocks.RIFT_STABILIZER_NODE.get());
    }

    private static BlockPos autoShotAltar(ServerPlayer player) {
        BlockPos playerPos = player.blockPosition();
        int minY = player.serverLevel().getMinBuildHeight() + 1;
        int maxY = player.serverLevel().getMaxBuildHeight() - 11;
        int safeY = Math.max(minY, Math.min(playerPos.getY(), maxY));
        if (safeY != playerPos.getY()) {
            ArsenalGraft.LOGGER.info("[riftAutoShot] clamped visual scene y from {} to {}",
                    playerPos.getY(), safeY);
        }
        return new BlockPos(
                playerPos.getX() + AUTOSHOT_ALTAR_X_OFFSET,
                safeY,
                playerPos.getZ() + AUTOSHOT_ALTAR_Z_OFFSET);
    }

    private static void claimAutoShotVessel(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        BlockPos vessel = autoShotAltar(player).east(2);
        RiftRitualRuntime.claimVessel(player, vessel);
    }

    private static void setNodes(ServerLevel level, BlockPos altar, BlockPos[] offsets,
                                 net.minecraft.world.level.block.Block block) {
        for (BlockPos offset : offsets) {
            level.setBlockAndUpdate(altar.offset(offset), block.defaultBlockState());
        }
    }

    private static void ensurePlayerStabilizerLoadout(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.hasModification(ARCANE_STABILIZER)) {
            PlayerBodySignalRuntime.refreshInstalledLoad(player);
            ArsenalGraft.LOGGER.info("[riftStabilize] validation player already has arcane_stabilizer");
            return;
        }
        ModificationTemplate template = ModificationRegistry.getTemplate(ARCANE_STABILIZER);
        if (template == null) {
            throw new IllegalStateException("[riftAutoShot] missing arcane_stabilizer template");
        }
        if (data.getInstalledCount() >= data.getMaxModifications()) {
            data.setMaxModifications(data.getInstalledCount() + 1);
        }
        if (data.installModification(template) == null) {
            throw new IllegalStateException("[riftAutoShot] failed to install player arcane_stabilizer template");
        }
        PlayerBodySignalRuntime.refreshInstalledLoad(player);
        ArsenalGraft.LOGGER.info("[riftStabilize] installed temporary player arcane_stabilizer");
    }

    private static void cleanupBacklashMobs(ServerLevel level, BlockPos altar) {
        AABB area = AABB.ofSize(altar.getCenter(), 24.0D, 12.0D, 24.0D);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area,
                entity -> entity.getTags().contains(BACKLASH_AUTOSHOT_TAG))) {
            mob.discard();
        }
    }

    private static void spawnBacklashMob(ServerLevel level, EntityType<? extends Mob> type,
                                         BlockPos position, BlockPos altar) {
        Mob mob = type.create(level);
        if (mob == null) {
            return;
        }
        double x = position.getX() + 0.5D;
        double y = position.getY();
        double z = position.getZ() + 0.5D;
        double dx = altar.getX() + 0.5D - x;
        double dz = altar.getZ() + 0.5D - z;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        mob.moveTo(x, y, z, yaw, 0.0F);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setNoAi(true);
        mob.setSilent(true);
        mob.addTag(BACKLASH_AUTOSHOT_TAG);
        level.addFreshEntity(mob);
    }

    private static void cleanupHostSceneMobs(ServerLevel level, BlockPos altar) {
        AABB area = AABB.ofSize(altar.getCenter(), HOST_AUTOSHOT_CLEANUP_HORIZONTAL,
                HOST_AUTOSHOT_CLEANUP_VERTICAL, HOST_AUTOSHOT_CLEANUP_HORIZONTAL);
        int removedHosts = 0;
        for (BodyHostEntity host : level.getEntitiesOfClass(BodyHostEntity.class, area,
                entity -> entity.isAlive() && !entity.isRemoved())) {
            host.discard();
            removedHosts++;
        }
        int removedTaggedMobs = 0;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area,
                entity -> entity.getTags().contains(HOST_AUTOSHOT_TAG))) {
            mob.discard();
            removedTaggedMobs++;
        }
        if (removedHosts > 0 || removedTaggedMobs > 0) {
            ArsenalGraft.LOGGER.info("[riftAutoShot] cleaned host scene hosts={} taggedMobs={} around {}",
                    removedHosts, removedTaggedMobs, altar);
        }
    }

    private static void prepareHostRelayFloor(ServerLevel level, BlockPos altar) {
        for (int x = -7; x <= 7; x++) {
            for (int z = -6; z <= 14; z++) {
                level.setBlockAndUpdate(altar.offset(x, -1, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
                if (z == 0) {
                    continue;
                }
                for (int y = 0; y <= 3; y++) {
                    level.setBlockAndUpdate(altar.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void ensurePlayerRelayLoadout(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.hasModification(NEURAL_SIGNAL_RELAY)) {
            PlayerBodySignalRuntime.refreshInstalledLoad(player);
            return;
        }
        ModificationTemplate template = ModificationRegistry.getTemplate(NEURAL_SIGNAL_RELAY);
        if (template == null) {
            throw new IllegalStateException("[riftAutoShot] missing neural_signal_relay template");
        }
        if (data.getInstalledCount() >= data.getMaxModifications()) {
            data.setMaxModifications(data.getInstalledCount() + 1);
        }
        if (data.installModification(template) == null) {
            throw new IllegalStateException("[riftAutoShot] failed to install player neural relay template");
        }
        PlayerBodySignalRuntime.refreshInstalledLoad(player);
        ArsenalGraft.LOGGER.info("[riftAutoShot] installed temporary player neural_signal_relay");
    }

    private static BodyHostEntity spawnHost(ServerLevel level, BodyHostEntitySpec spec, BlockPos position,
                                           BlockPos lookAt, String name, ResourceLocation... templates) {
        BodyHostEntity host = ArsenalEntityTypes.type(spec).get().create(level);
        if (host == null) {
            throw new IllegalStateException("[riftAutoShot] failed to spawn body host " + spec.entityId());
        }
        double x = position.getX() + 0.5D;
        double y = position.getY();
        double z = position.getZ() + 0.5D;
        float yaw = yawToward(x, z, lookAt.getX() + 0.5D, lookAt.getZ() + 0.5D);
        host.moveTo(x, y, z, yaw, 0.0F);
        host.setYBodyRot(yaw);
        host.setYHeadRot(yaw);
        host.setNoAi(false);
        host.setSilent(true);
        host.setPersistenceRequired();
        host.setCustomName(Component.literal(name));
        host.addTag(HOST_AUTOSHOT_TAG);
        for (ResourceLocation templateId : templates) {
            ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
            if (template == null) {
                throw new IllegalStateException("[riftAutoShot] missing host template " + templateId);
            }
            if (host.installModification(template) == null) {
                throw new IllegalStateException("[riftAutoShot] host " + spec.entityId()
                        + " rejected template " + templateId);
            }
        }
        host.refreshInstalledLoad();
        level.addFreshEntity(host);
        ArsenalGraft.LOGGER.info("[riftAutoShot] spawned host entity={} type={} installed={}",
                host.getId(), spec.hostType().id(), host.modificationInventory().getInstalledCount());
        return host;
    }

    private static Mob spawnHostRelayTarget(ServerLevel level, BlockPos position, BlockPos altar) {
        Mob target = EntityType.HUSK.create(level);
        if (target == null) {
            throw new IllegalStateException("[riftAutoShot] failed to spawn host relay target");
        }
        double x = position.getX() + 0.5D;
        double y = position.getY();
        double z = position.getZ() + 0.5D;
        float yaw = yawToward(x, z, altar.getX() + 0.5D, altar.getZ() + 0.5D);
        target.moveTo(x, y, z, yaw, 0.0F);
        target.setYBodyRot(yaw);
        target.setYHeadRot(yaw);
        target.setNoAi(true);
        target.setSilent(true);
        target.setPersistenceRequired();
        target.setCustomName(Component.literal("镇守链路靶标"));
        target.addTag(HOST_AUTOSHOT_TAG);
        level.addFreshEntity(target);
        return target;
    }

    private static float yawToward(double x, double z, double targetX, double targetZ) {
        double dx = targetX - x;
        double dz = targetZ - z;
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
    }

    public enum Action {
        PREPARE_MECHANICAL_SCENE,
        PREPARE_MAGIC_CORE_VISUAL_SCENE,
        PREPARE_BACKLASH_SCENE,
        PREPARE_NETHER_BACKLASH_SCENE,
        PREPARE_HOST_RELAY_SCENE,
        PREPARE_HYBRID_STABILIZER,
        FORCE_BACKLASH_PULSE,
        CLAIM_AUTOSHOT_VESSEL,
        START_MECHANICAL,
        START_MAGIC,
        START_SURVIVAL,
        START_HETEROGRAFT,
        START_HYBRID,
        SET_CRITICAL,
        INTERRUPT,
        MAINTAIN,
        STABILIZE,
        RETURN
    }
}
