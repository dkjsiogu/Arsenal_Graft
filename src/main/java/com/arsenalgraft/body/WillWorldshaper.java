package com.arsenalgraft.body;

import com.arsenalgraft.block.ClinicalSurgicalTableBlock;
import com.arsenalgraft.block.CorePartBlock;
import com.arsenalgraft.block.RiftMechanicalAltarBlock;
import com.arsenalgraft.body.event.BodyMiningHandler;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.realm.HomeCreatorRuntime;
import com.arsenalgraft.realm.RealmConstruction;
import com.arsenalgraft.realm.RealmProtection;
import com.arsenalgraft.realm.SovereignDecreeRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 安全意志塑世（Will Worldshaper）：统一受 {@link WorldEditGuard} 与 {@link RealmProtection} 守护，
 * 含服务端冷却、魔能门槛与防刷矿/防覆盖校验的凭虚筑桥、平山整地、局部垂直带群系创世及最多 3 次无损回溯。
 */
public final class WillWorldshaper {

    public static final int MAX_BLOCKS_PER_OP = 81;
    public static final int MAX_UNDO_HISTORY = 3;
    public static final int BRIDGE_LENGTH = 7;
    public static final int BRIDGE_HALF_WIDTH = 1;
    public static final int PLATFORM_HALF = 2;

    public static final long BRIDGE_COOLDOWN_TICKS = 30L;
    public static final long PLATFORM_COOLDOWN_TICKS = 30L;
    public static final long BIOME_COOLDOWN_TICKS = 60L;

    public static final double BRIDGE_ENERGY_COST = 10.0D;
    public static final double PLATFORM_ENERGY_COST = 12.0D;
    public static final double BIOME_ENERGY_COST = 20.0D;

    public static final List<String> GENESIS_BIOMES = List.of(
            "cherry_grove",
            "lush_caves",
            "mushroom_fields",
            "meadow"
    );

    public record BlockSnapshot(BlockPos pos, BlockState previousState, BlockState producedState) {}

    public record UndoEntry(ResourceLocation dimension, List<BlockSnapshot> snapshots) {}

    /** 会话级回溯栈（纯数据结构，便于单测）。 */
    public static final class UndoStack {
        private final int maxEntries;
        private final Deque<UndoEntry> entries = new ArrayDeque<>();

        public UndoStack(int maxEntries) {
            this.maxEntries = Math.max(1, maxEntries);
        }

        public void push(UndoEntry entry) {
            if (entry == null || entry.snapshots().isEmpty()) return;
            while (entries.size() >= maxEntries) {
                entries.removeFirst();
            }
            entries.addLast(entry);
        }

        public UndoEntry pop() {
            return entries.pollLast();
        }

        public int size() {
            return entries.size();
        }

        public void clear() {
            entries.clear();
        }
    }

    /** 统一安全守卫：绝不绕过家园保护，绝不覆盖容器/不可破坏块/巨构/手术台/施工锁/世界边界外或未加载区块。 */
    public static final class WorldEditGuard {
        private WorldEditGuard() {}

        public static boolean isProtectedState(boolean hasBlockEntity, float destroySpeed,
                                               boolean isStructureBlock, boolean isSurgeryTable,
                                               boolean isConstructionLocked) {
            return hasBlockEntity || destroySpeed < 0.0F || isStructureBlock
                    || isSurgeryTable || isConstructionLocked;
        }

        public static boolean canUndoBlock(BlockState current, BlockState produced) {
            return current != null && produced != null && current.equals(produced);
        }

        public static boolean canEditBlock(ServerLevel level, ServerPlayer player, BlockPos pos,
                                           boolean allowDestroyExisting) {
            if (!player.isAlive() || player.isSpectator() || !RealmProtection.mayBuild(player)) {
                return false;
            }
            if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos)
                    || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.mayInteract(player, pos)
                    || player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())) {
                return false;
            }
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            boolean structureBlock = block instanceof CorePartBlock
                    || block instanceof RiftMechanicalAltarBlock
                    || ConquestSavedData.get(level.getServer())
                            .collisionLayout(level.dimension().location(), pos) != null;
            boolean surgeryTable = block instanceof ClinicalSurgicalTableBlock;
            boolean locked = RealmConstruction.locked(level, pos);
            boolean hasBe = state.hasBlockEntity() || level.getBlockEntity(pos) != null;
            float destroySpeed = state.isAir() ? 0.0F : state.getDestroySpeed(level, pos);

            if (isProtectedState(hasBe, destroySpeed, structureBlock, surgeryTable, locked)) {
                return false;
            }
            if (!allowDestroyExisting) {
                return state.isAir() || state.canBeReplaced();
            }
            if (!state.isAir() && !state.canBeReplaced()) {
                return BodyMiningHandler.mayBreak(level, pos, state, player);
            }
            return true;
        }
    }

    private static final Map<UUID, UndoStack> UNDO_MAP = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> BRIDGE_READY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> PLATFORM_READY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> BIOME_READY = new ConcurrentHashMap<>();

    static {
        PlayerCleanupRegistry.register("WillWorldshaper", uuid -> {
            UNDO_MAP.remove(uuid);
            BRIDGE_READY.remove(uuid);
            PLATFORM_READY.remove(uuid);
            BIOME_READY.remove(uuid);
        });
    }

    private WillWorldshaper() {}

    public static int undoCount(UUID playerId) {
        UndoStack stack = UNDO_MAP.get(playerId);
        return stack == null ? 0 : stack.size();
    }

    private static UndoStack stackFor(UUID playerId) {
        return UNDO_MAP.computeIfAbsent(playerId, ignored -> new UndoStack(MAX_UNDO_HISTORY));
    }

    private static boolean onCooldown(Map<UUID, Long> map, UUID playerId, long now) {
        Long readyAt = map.get(playerId);
        return readyAt != null && now < readyAt;
    }

    public static List<BlockPos> bridgePositions(BlockPos feetPos, Direction facing, int length) {
        Direction dir = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        Direction side = dir.getClockWise();
        int clampedLen = Math.max(5, Math.min(9, length));
        List<BlockPos> positions = new ArrayList<>(clampedLen * 3);
        BlockPos start = feetPos.below();
        for (int i = 1; i <= clampedLen; i++) {
            BlockPos center = start.relative(dir, i);
            for (int w = -BRIDGE_HALF_WIDTH; w <= BRIDGE_HALF_WIDTH; w++) {
                positions.add(center.relative(side, w).immutable());
            }
        }
        return positions;
    }

    public static BlockPos platformCenter(Vec3 eyePos, Vec3 lookDir, BlockPos feetPos) {
        Direction horiz = Direction.getNearest(lookDir.x, 0.0D, lookDir.z);
        if (horiz.getAxis().isVertical()) horiz = Direction.NORTH;
        return feetPos.relative(horiz, 5).below();
    }

    public static boolean castBridge(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        boolean inHome = HomeCreatorRuntime.isInAuthorizedHome(player);
        if (!OrganCapabilityResolver.canBridge(player, inHome)) {
            denyOrgan(player, "message.arsenalgraft.will_world.need_bridge_organ");
            return false;
        }
        if (!RealmProtection.mayBuild(player)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (onCooldown(BRIDGE_READY, player.getUUID(), now)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.cooldown")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        if (!player.isCreative() && ArcaneEnergy.current(player) < BRIDGE_ENERGY_COST) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.low_energy",
                    (int) BRIDGE_ENERGY_COST).withStyle(ChatFormatting.RED), true);
            return false;
        }

        Direction facing = player.getDirection();
        Direction side = facing.getAxis().isHorizontal() ? facing.getClockWise() : Direction.EAST;
        BlockPos startCenter = player.blockPosition().below();
        List<BlockPos> eligible = new ArrayList<>();
        for (BlockPos pos : bridgePositions(player.blockPosition(), facing, BRIDGE_LENGTH)) {
            if (eligible.size() >= MAX_BLOCKS_PER_OP) break;
            if (WorldEditGuard.canEditBlock(level, player, pos, false)) {
                eligible.add(pos);
            }
        }
        if (eligible.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }

        List<BlockSnapshot> snapshots = new ArrayList<>();
        for (BlockPos pos : eligible) {
            if (!WorldEditGuard.canEditBlock(level, player, pos, false)) continue;
            BlockState previous = level.getBlockState(pos);
            int lateral = Math.abs((pos.getX() - startCenter.getX()) * side.getStepX()
                    + (pos.getZ() - startCenter.getZ()) * side.getStepZ());
            BlockState next = (lateral == BRIDGE_HALF_WIDTH)
                    ? Blocks.CHISELED_DEEPSLATE.defaultBlockState()
                    : Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            if (level.setBlock(pos, next, Block.UPDATE_ALL)) {
                snapshots.add(new BlockSnapshot(pos.immutable(), previous, next));
            }
        }
        if (snapshots.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        if (!player.isCreative()) {
            ArcaneEnergy.consume(player, BRIDGE_ENERGY_COST);
        }
        BRIDGE_READY.put(player.getUUID(), now + BRIDGE_COOLDOWN_TICKS);
        stackFor(player.getUUID()).push(new UndoEntry(level.dimension().location(), snapshots));
        BlockPos fx = player.blockPosition().relative(facing, 4);
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                fx.getX() + 0.5D, fx.getY() + 0.1D, fx.getZ() + 0.5D,
                0.0F, 1.0F, 0.0F, 4.5F, 1.0F, 0x5CE6F5, 2, 22);
        level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_PLACE,
                SoundSource.PLAYERS, 0.85F, 1.15F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.bridge_done",
                snapshots.size()).withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    public static boolean castPlatform(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        boolean inHome = HomeCreatorRuntime.isInAuthorizedHome(player);
        if (!OrganCapabilityResolver.canPlatform(player, inHome)) {
            denyOrgan(player, "message.arsenalgraft.will_world.need_platform_organ");
            return false;
        }
        if (!RealmProtection.mayBuild(player)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (onCooldown(PLATFORM_READY, player.getUUID(), now)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.cooldown")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        // 必须先校验能量再扫描/触发任何 BreakEvent，避免零能量空刷事件。
        if (!player.isCreative() && ArcaneEnergy.current(player) < PLATFORM_ENERGY_COST) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.low_energy",
                    (int) PLATFORM_ENERGY_COST).withStyle(ChatFormatting.RED), true);
            return false;
        }

        BlockPos center = platformCenter(player.getEyePosition(), player.getLookAngle(), player.blockPosition());
        List<BlockPos> toClear = new ArrayList<>();
        for (int dy = 1; dy <= 3; dy++) {
            for (int dx = -PLATFORM_HALF; dx <= PLATFORM_HALF; dx++) {
                for (int dz = -PLATFORM_HALF; dz <= PLATFORM_HALF; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    BlockState prev = level.getBlockState(pos);
                    if (prev.isAir()) continue;
                    if (WorldEditGuard.canEditBlock(level, player, pos, true)) {
                        toClear.add(pos);
                    }
                }
            }
        }
        List<BlockPos> toPlace = new ArrayList<>();
        for (int dx = -PLATFORM_HALF; dx <= PLATFORM_HALF; dx++) {
            for (int dz = -PLATFORM_HALF; dz <= PLATFORM_HALF; dz++) {
                BlockPos pos = center.offset(dx, 0, dz);
                if (WorldEditGuard.canEditBlock(level, player, pos, false)) {
                    toPlace.add(pos);
                }
            }
        }
        if (toClear.isEmpty() && toPlace.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }

        int cleared = 0;
        for (BlockPos pos : toClear) {
            if (!WorldEditGuard.canEditBlock(level, player, pos, true)) continue;
            BlockState prev = level.getBlockState(pos);
            if (prev.isAir()) continue;
            if (level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)) {
                cleared++;
                if (!player.isCreative()) {
                    List<ItemStack> drops = Block.getDrops(prev, level, pos, null, player, player.getMainHandItem());
                    for (ItemStack drop : drops) {
                        if (!player.getInventory().add(drop) && !drop.isEmpty()) {
                            player.drop(drop, false);
                        }
                    }
                }
            }
        }
        // 仅记录“空气/可替换 -> 平台深板岩”的放置格进入回溯栈；已挖掘掉落的清除格绝不入撤回栈（防刷矿）！
        List<BlockSnapshot> placedSnapshots = new ArrayList<>();
        for (BlockPos pos : toPlace) {
            if (!WorldEditGuard.canEditBlock(level, player, pos, false)) continue;
            int dx = pos.getX() - center.getX();
            int dz = pos.getZ() - center.getZ();
            BlockState prev = level.getBlockState(pos);
            BlockState next = (Math.abs(dx) == PLATFORM_HALF || Math.abs(dz) == PLATFORM_HALF)
                    ? Blocks.DEEPSLATE_TILES.defaultBlockState()
                    : Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            if (level.setBlock(pos, next, Block.UPDATE_ALL)) {
                placedSnapshots.add(new BlockSnapshot(pos.immutable(), prev, next));
            }
        }
        if (cleared == 0 && placedSnapshots.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        if (!player.isCreative()) {
            ArcaneEnergy.consume(player, PLATFORM_ENERGY_COST);
        }
        PLATFORM_READY.put(player.getUUID(), now + PLATFORM_COOLDOWN_TICKS);
        if (!placedSnapshots.isEmpty()) {
            stackFor(player.getUUID()).push(new UndoEntry(level.dimension().location(), placedSnapshots));
        }
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                center.getX() + 0.5D, center.getY() + 1.05D, center.getZ() + 0.5D,
                0.0F, 1.0F, 0.0F, 4.8F, 1.0F, 0x7CF6FF, 2, 24);
        level.playSound(null, center, SoundEvents.DEEPSLATE_TILES_PLACE,
                SoundSource.PLAYERS, 0.9F, 1.0F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.platform_done",
                placedSnapshots.size(), cleared).withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    public static boolean castBiomeGenesis(ServerPlayer player, String biomePath) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        boolean inHome = HomeCreatorRuntime.isInAuthorizedHome(player);
        if (!OrganCapabilityResolver.canBiome(player, inHome)) {
            denyOrgan(player, "message.arsenalgraft.will_world.need_biome_organ");
            return false;
        }
        ServerLevel level = player.serverLevel();
        if (!SovereignDecreeRuntime.canIssue(player)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.decree.denied")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        long now = level.getGameTime();
        if (onCooldown(BIOME_READY, player.getUUID(), now)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.cooldown")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        if (!player.isCreative() && ArcaneEnergy.current(player) < BIOME_ENERGY_COST) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.low_energy",
                    (int) BIOME_ENERGY_COST).withStyle(ChatFormatting.RED), true);
            return false;
        }

        String sanitized = GENESIS_BIOMES.contains(biomePath) ? biomePath : GENESIS_BIOMES.get(0);
        ResourceKey<Biome> biomeKey = ResourceKey.create(Registries.BIOME,
                ResourceLocation.withDefaultNamespace(sanitized));
        Holder<Biome> biomeHolder = level.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(biomeKey).orElse(null);
        if (biomeHolder == null) return false;

        int span = OrganCapabilityResolver.biomeSpan(player, inHome);
        boolean wide = span >= 32;
        ChunkPos centerChunk = new ChunkPos(player.blockPosition());
        int minQuartY = QuartPos.fromBlock(player.getBlockY() - 32);
        int maxQuartY = QuartPos.fromBlock(player.getBlockY() + 64);

        Set<LevelChunk> modified = new LinkedHashSet<>();
        int maxX = wide ? 1 : 0;
        int maxZ = wide ? 1 : 0;
        for (int dx = 0; dx <= maxX; dx++) {
            for (int dz = 0; dz <= maxZ; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centerChunk.x + dx, centerChunk.z + dz);
                if (chunk == null) continue;
                // 仅改写玩家周边垂直高度带 [playerY-32, playerY+64]，保留深暗洞穴群系。
                chunk.fillBiomesFromNoise((qx, qy, qz, sampler) ->
                                (qy >= minQuartY && qy <= maxQuartY) ? biomeHolder : chunk.getNoiseBiome(qx, qy, qz),
                        level.getChunkSource().randomState().sampler());
                chunk.setUnsaved(true);
                modified.add(chunk);
            }
        }
        if (modified.isEmpty()) return false;
        if (!player.isCreative()) {
            ArcaneEnergy.consume(player, BIOME_ENERGY_COST);
        }
        BIOME_READY.put(player.getUUID(), now + BIOME_COOLDOWN_TICKS);
        level.getChunkSource().chunkMap.resendBiomesForChunks(new ArrayList<>(modified));
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                player.getX(), player.getY() + 0.3D, player.getZ(),
                0.0F, 1.0F, 0.0F, wide ? 16.0F : 9.0F, 1.0F, 0x8CF5A2, 2, 34);
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.85F, 1.25F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.biome_done",
                Component.translatable("biome.minecraft." + sanitized),
                span, span).withStyle(ChatFormatting.GREEN), true);
        return true;
    }

    public static boolean undo(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        if (!RealmProtection.mayBuild(player)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.no_change")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        UndoStack stack = UNDO_MAP.get(player.getUUID());
        if (stack == null || stack.size() == 0) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.undo_empty")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        UndoEntry entry = stack.pop();
        ServerLevel level = player.serverLevel();
        if (!entry.dimension().equals(level.dimension().location())) {
            stack.push(entry);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.undo_wrong_dim")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        int restored = 0;
        List<BlockSnapshot> list = entry.snapshots();
        for (int i = list.size() - 1; i >= 0; i--) {
            BlockSnapshot snap = list.get(i);
            if (!level.hasChunkAt(snap.pos()) || level.isOutsideBuildHeight(snap.pos())
                    || !level.mayInteract(player, snap.pos())
                    || RealmConstruction.locked(level, snap.pos())) {
                continue;
            }
            // 仅当当前方块仍是塑世写入的产物时才回滚，绝不覆盖玩家后来摆放的箱子/方块。
            if (!WorldEditGuard.canUndoBlock(level.getBlockState(snap.pos()), snap.producedState())) {
                continue;
            }
            if (level.setBlock(snap.pos(), snap.previousState(), Block.UPDATE_ALL)) {
                restored++;
            }
        }
        level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.7F, 0.8F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.undo_done",
                restored).withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    private static void denyOrgan(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
    }
}
