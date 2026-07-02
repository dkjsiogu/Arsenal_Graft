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
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client request for direct ritual operations exposed by the terminal page. */
public record RiftRitualActionPacket(Action action) implements CustomPacketPayload {
    private static final String BACKLASH_AUTOSHOT_TAG = ArsenalGraft.MODID + "_rift_autoshot_backlash";
    private static final String HOST_AUTOSHOT_TAG = ArsenalGraft.MODID + "_rift_autoshot_host";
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
                case PREPARE_BACKLASH_SCENE -> prepareBacklashScene(player);
                case PREPARE_NETHER_BACKLASH_SCENE -> prepareNetherBacklashScene(player);
                case PREPARE_HOST_RELAY_SCENE -> prepareHostRelayScene(player);
                case START_MECHANICAL -> RiftRitualRuntime.startDemo(player, RiftRitualRoute.MECHANICAL);
                case START_MAGIC -> RiftRitualRuntime.startDemo(player, RiftRitualRoute.MAGIC);
                case START_SURVIVAL -> RiftRitualRuntime.startDemo(player, RiftRitualRoute.SURVIVAL);
                case START_HETEROGRAFT -> RiftRitualRuntime.startDemo(player, RiftRitualRoute.HETEROGRAFT);
                case START_HYBRID -> RiftRitualRuntime.startDemo(player, RiftRitualRoute.HYBRID);
                case SET_CRITICAL -> RiftRitualRuntime.setPhase(player, RiftRitualPhase.CRITICAL);
                case INTERRUPT -> RiftRitualRuntime.setPhase(player, RiftRitualPhase.INTERRUPTED);
                case MAINTAIN -> RiftRitualRuntime.maintain(player);
                case RETURN -> RiftRitualRuntime.requestReturn(player);
            }
        });
    }

    private static void prepareMechanicalScene(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition().offset(0, 0, 5);
        cleanupBacklashMobs(level, origin);
        cleanupHostSceneMobs(level, origin);
        for (int x = -3; x <= 5; x++) {
            for (int z = -3; z <= 3; z++) {
                level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
                for (int y = 0; y <= 4; y++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        level.setBlockAndUpdate(origin, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        level.setBlockAndUpdate(origin.east(2), ArsenalBlocks.RIFT_VESSEL.get().defaultBlockState());
        ArsenalGraft.LOGGER.info("[riftAutoShot] prepared mechanical rift scene at {}", origin);
    }

    private static void prepareBacklashScene(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos altar = player.blockPosition().offset(0, 0, 5);
        cleanupBacklashMobs(level, altar);
        cleanupHostSceneMobs(level, altar);
        spawnBacklashMob(level, EntityType.ZOMBIE, altar.offset(-2, 0, -1), altar);
        spawnBacklashMob(level, EntityType.SKELETON, altar.offset(2, 0, -1), altar);
        spawnBacklashMob(level, EntityType.ZOMBIE, altar.offset(-1, 0, 2), altar);
        spawnBacklashMob(level, EntityType.SKELETON, altar.offset(2, 0, 2), altar);
        ArsenalGraft.LOGGER.info("[riftAutoShot] prepared overworld backlash mobs around {}", altar);
    }

    private static void prepareNetherBacklashScene(ServerPlayer player) {
        if (!Boolean.getBoolean("arsenalgraft.riftAutoShot")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos altar = player.blockPosition().offset(0, 0, 5);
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
        BlockPos altar = player.blockPosition().offset(0, 0, 5);
        cleanupBacklashMobs(level, altar);
        cleanupHostSceneMobs(level, altar);
        prepareHostRelayFloor(level, altar);
        ensurePlayerRelayLoadout(player);

        Mob target = spawnHostRelayTarget(level, altar.offset(0, 0, 13), altar);
        PlayerBodySignalRuntime.recordTargetLock(player, target,
                PlayerBodySignalRuntime.threatScore(player, target, 14.0D));
        PlayerBodySignalRuntime.recordSpellChannels(player, 1);

        spawnHost(level, BodyHostEntitySpec.MAGIC_GOLEM, altar.offset(0, 0, 9), player.blockPosition(),
                "镇守链路宿主-魔法", NEURAL_SIGNAL_RELAY, VOID_ASPECT);
        spawnHost(level, BodyHostEntitySpec.MECHANICAL_AUTOMATON, altar.offset(-6, 0, 8), player.blockPosition(),
                "镇守部署宿主-机械", BONE_STETHOSCOPE_ARRAY, COMBAT_INTELLIGENCE, SHIELD_ARM, KINETIC_RESERVOIR);
        spawnHost(level, BodyHostEntitySpec.FLESH_GOLEM, altar.offset(6, 0, 8), player.blockPosition(),
                "镇守部署宿主-生体", MAGIC_TARGETING, COMBAT_INTELLIGENCE, HETEROGRAFT_COMBAT);
        ArsenalGraft.LOGGER.info("[riftAutoShot] prepared host relay scene around {} target={}", altar,
                target.getId());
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
        AABB area = AABB.ofSize(altar.getCenter(), 32.0D, 16.0D, 32.0D);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area,
                entity -> entity.getTags().contains(HOST_AUTOSHOT_TAG))) {
            mob.discard();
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
        PREPARE_BACKLASH_SCENE,
        PREPARE_NETHER_BACKLASH_SCENE,
        PREPARE_HOST_RELAY_SCENE,
        START_MECHANICAL,
        START_MAGIC,
        START_SURVIVAL,
        START_HETEROGRAFT,
        START_HYBRID,
        SET_CRITICAL,
        INTERRUPT,
        MAINTAIN,
        RETURN
    }
}
