package com.arsenalgraft.world;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.network.BodySignalEventPacket;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Locale;

/**
 * 主世界开局叙事与试手锚点：在出生点周边 68~104 格自动落一座 11×11 废弃身体工程外勤营地。
 *
 * <p>纯原版建筑方阵（风化铜棚、残破手术架、紫水晶样本柱、红石标靶射场与外勤调查日志），不白送
 * 手术台或毕业装备，仅提供“身体工程属于这个世界”的第一眼奇观与即插即用的能力测试场地。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class FieldOutpostPlacer {
    public static final int FOOTPRINT_RADIUS = 5;
    private static final int[] SEARCH_RADII = {56, 76, 96, 108};
    private static final int SAMPLES_PER_RING = 16;
    private static final int MAX_SLOPE = 4;
    private static final List<BlockState> GROUND = List.of(
            Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
            Blocks.COBBLED_DEEPSLATE.defaultBlockState(),
            Blocks.MOSSY_COBBLESTONE.defaultBlockState());

    private FieldOutpostPlacer() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 200 != 0) return;
        ConquestSavedData data = ConquestSavedData.get(server);
        ServerLevel level = server.overworld();
        if (!data.hasFieldOutpost() && !data.fieldOutpostSkipped()) {
            if (!isNormalSurvivalOverworld(level)) {
                if (hasSurvivalPlayer(server)) {
                    data.skipFieldOutpost();
                }
            } else {
                BlockPos candidate = findCandidate(level);
                if (candidate == null) {
                    candidate = findCandidateNearDrySurvivalPlayer(server, level);
                }
                if (candidate != null && data.placeFieldOutpost(candidate)) {
                    build(level, candidate);
                    for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                        ConquestRuntime.sync(player);
                    }
                }
            }
        }
        if (data.hasFieldOutpost()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.level() != level || player.blockPosition().distSqr(data.fieldOutpostPos()) > 22 * 22) continue;
                if (data.discoverFieldOutpost(player.getUUID())) {
                    player.sendSystemMessage(Component.translatable("message.arsenalgraft.field_outpost_discovered"));
                    BodySignalEventPacket.send(player, BodySignalEventPacket.EventKind.OUTPOST_DISCOVERED, 1.0F);
                    ConquestRuntime.sync(player);
                }
            }
        }
    }

    private static boolean hasSurvivalPlayer(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream()
                .anyMatch(player -> !player.isCreative() && !player.isSpectator());
    }

    /** 仅排除验证/自动化截图/QA 世界名，避免 endsWith("shot") 误杀 snapshot 等正常存档。 */
    public static boolean isExcludedWorldName(String levelName) {
        if (levelName == null) return false;
        String worldName = levelName.toLowerCase(Locale.ROOT);
        return worldName.contains("validation") || worldName.contains("autoshot")
                || worldName.contains("blockstudio") || worldName.contains("arrowgrip")
                || worldName.startsWith("qa_");
    }

    /** 仅校验主世界、非超平坦与非测试/截图存档名，不依赖出生点局部地形。 */
    public static boolean isNormalSurvivalOverworld(ServerLevel level) {
        if (level == null || !level.dimension().equals(Level.OVERWORLD)) return false;
        if (isExcludedWorldName(level.getServer().getWorldData().getLevelName())) return false;
        return !(level.getLevelData() instanceof PrimaryLevelData primary && primary.isFlatWorld());
    }

    public static boolean eligibleTerrain(ServerLevel level) {
        if (!isNormalSurvivalOverworld(level)) return false;
        BlockPos spawn = level.getSharedSpawnPos();
        int surface = groundY(level, spawn.getX(), spawn.getZ());
        return surface >= 55 && naturalVariation(level, spawn.getX(), spawn.getZ());
    }

    private static boolean naturalVariation(ServerLevel level, int x, int z) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dx = -5; dx <= 5; dx += 5) for (int dz = -5; dz <= 5; dz += 5) {
            int y = groundY(level, x + dx, z + dz);
            min = Math.min(min, y);
            max = Math.max(max, y);
        }
        return max - min >= 1 || min >= 58;
    }

    public static BlockPos findCandidate(ServerLevel level) {
        return findCandidateAround(level, level.getSharedSpawnPos());
    }

    private static BlockPos findCandidateNearDrySurvivalPlayer(MinecraftServer server, ServerLevel level) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level() != level || player.isCreative() || player.isSpectator()) continue;
            if (player.getY() < 55.0D || !level.hasChunkAt(player.blockPosition())) continue;
            int px = player.getBlockX();
            int pz = player.getBlockZ();
            int py = groundY(level, px, pz);
            if (!isValidGround(level, px, py, pz)) continue;
            BlockPos found = findCandidateAround(level, player.blockPosition());
            if (found != null) return found;
        }
        return null;
    }

    private static boolean isFootprintLoaded(ServerLevel level, int x, int z) {
        int minY = level.getMinBuildHeight();
        return level.hasChunkAt(new BlockPos(x, minY, z))
                && level.hasChunkAt(new BlockPos(x - FOOTPRINT_RADIUS, minY, z - FOOTPRINT_RADIUS))
                && level.hasChunkAt(new BlockPos(x - FOOTPRINT_RADIUS, minY, z + FOOTPRINT_RADIUS))
                && level.hasChunkAt(new BlockPos(x + FOOTPRINT_RADIUS, minY, z - FOOTPRINT_RADIUS))
                && level.hasChunkAt(new BlockPos(x + FOOTPRINT_RADIUS, minY, z + FOOTPRINT_RADIUS));
    }

    private static BlockPos findCandidateAround(ServerLevel level, BlockPos center) {
        for (int radius : SEARCH_RADII) {
            for (int i = 0; i < SAMPLES_PER_RING; i++) {
                double angle = (i * Math.PI * 2.0 / SAMPLES_PER_RING) + (radius % 5) * 0.21;
                int x = center.getX() + (int) Math.round(Math.cos(angle) * radius);
                int z = center.getZ() + (int) Math.round(Math.sin(angle) * radius);
                if (!isFootprintLoaded(level, x, z)) continue;
                int y = groundY(level, x, z);
                if (quickCornerCheck(level, x, y, z) && validPatch(level, x, y, z)) {
                    return new BlockPos(x, y, z);
                }
            }
        }
        return null;
    }

    /** 跳过树冠、树干、积雪与草本，落到真实地表高度（遇流体立即停止以供拒绝）。 */
    private static int groundY(ServerLevel level, int x, int z) {
        int y = level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        int steps = 0;
        while (y > 40 && steps < 24) {
            BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.getFluidState().isEmpty()) {
                return y;
            }
            if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                    || state.is(Blocks.SNOW) || state.is(Blocks.VINE)
                    || state.is(Blocks.BAMBOO) || state.is(Blocks.CACTUS)
                    || state.is(Blocks.SUGAR_CANE) || state.canBeReplaced()) {
                y--;
                steps++;
            } else {
                break;
            }
        }
        return y;
    }

    /** 纯方块级地表合法性判定：拒绝水域、各类海冰/浮冰、细雪、低位海滩等非干地基底。 */
    public static boolean isValidSurface(BlockState state, int y) {
        if (state == null || y < 55) return false;
        if (!state.getFluidState().isEmpty()) return false;
        if (state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE)
                || state.is(Blocks.BLUE_ICE) || state.is(Blocks.FROSTED_ICE)) return false;
        if (state.is(Blocks.BEDROCK) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.LILY_PAD) || state.is(Blocks.POWDER_SNOW)) return false;
        if (state.is(Blocks.SAND) && y < 58) return false;
        return true;
    }

    private static boolean isValidGround(ServerLevel level, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = level.getBlockState(pos);
        if (!isValidSurface(state, y)) return false;
        if (state.is(Blocks.SNOW_BLOCK)) {
            BlockState below = level.getBlockState(pos.below());
            if (!below.getFluidState().isEmpty() || below.is(Blocks.ICE)
                    || below.is(Blocks.PACKED_ICE) || below.is(Blocks.BLUE_ICE)
                    || below.is(Blocks.FROSTED_ICE)) {
                return false;
            }
        }
        return true;
    }

    /** 仅采样中心+四角 5 个点做快速初筛，避免单 tick 无谓读取数万方块导致卡顿。 */
    private static boolean quickCornerCheck(ServerLevel level, int x, int y, int z) {
        if (y < 55) return false;
        int min = y, max = y;
        int[][] offsets = {{0, 0}, {-FOOTPRINT_RADIUS, -FOOTPRINT_RADIUS}, {-FOOTPRINT_RADIUS, FOOTPRINT_RADIUS},
                {FOOTPRINT_RADIUS, -FOOTPRINT_RADIUS}, {FOOTPRINT_RADIUS, FOOTPRINT_RADIUS}};
        for (int[] off : offsets) {
            int gx = x + off[0];
            int gz = z + off[1];
            int sy = groundY(level, gx, gz);
            min = Math.min(min, sy);
            max = Math.max(max, sy);
            if (!isValidGround(level, gx, sy, gz)) return false;
        }
        return max - min <= MAX_SLOPE;
    }

    private static boolean validPatch(ServerLevel level, int x, int y, int z) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dx = -FOOTPRINT_RADIUS; dx <= FOOTPRINT_RADIUS; dx++) {
            for (int dz = -FOOTPRINT_RADIUS; dz <= FOOTPRINT_RADIUS; dz++) {
                int gx = x + dx;
                int gz = z + dz;
                int surface = groundY(level, gx, gz);
                min = Math.min(min, surface);
                max = Math.max(max, surface);
                if (!isValidGround(level, gx, surface, gz)) return false;
            }
        }
        return max - min <= MAX_SLOPE && y >= 55;
    }

    public static boolean footprintContains(BlockPos origin, BlockPos pos) {
        return origin != null && pos != null && Math.abs(pos.getX() - origin.getX()) <= FOOTPRINT_RADIUS
                && Math.abs(pos.getZ() - origin.getZ()) <= FOOTPRINT_RADIUS;
    }

    public static void build(ServerLevel level, BlockPos origin) {
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                BlockPos column = origin.offset(dx, 0, dz);
                int depth = 0;
                while (depth < 5 && (level.getBlockState(column.below(depth + 1)).isAir()
                        || level.getBlockState(column.below(depth + 1)).canBeReplaced())) depth++;
                for (int d = 0; d <= depth; d++) level.setBlock(column.below(d), ground(dx, dz), 3);
                for (int dy = 1; dy <= 10; dy++) {
                    BlockPos air = column.above(dy);
                    if (!level.getBlockState(air).is(Blocks.BEDROCK)) {
                        level.setBlock(air, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        }
        // 北侧风化铜顶棚：四角完整 3 格深板岩柱撑起 4 格高风化切制铜台阶屋顶，绝不浮空
        for (int x : new int[]{-4, 4}) {
            for (int z : new int[]{-4, -1}) {
                level.setBlock(origin.offset(x, 1, z), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 2, z), Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 3, z), Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState(), 3);
            }
        }
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= -1; z++) {
                level.setBlock(origin.offset(x, 4, z), Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB.defaultBlockState(), 3);
            }
        }
        BlockState hangingLantern = Blocks.LANTERN.defaultBlockState();
        if (hangingLantern.hasProperty(LanternBlock.HANGING)) {
            hangingLantern = hangingLantern.setValue(LanternBlock.HANGING, true);
        }
        level.setBlock(origin.offset(-2, 3, -3), hangingLantern, 3);
        BlockState bulb = Blocks.COPPER_BULB.defaultBlockState();
        if (bulb.hasProperty(CopperBulbBlock.LIT)) bulb = bulb.setValue(CopperBulbBlock.LIT, true);
        level.setBlock(origin.offset(2, 3, -3), bulb, 3);
        // 残破外勤手术架意象
        level.setBlock(origin.offset(0, 1, -3), Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE.defaultBlockState(), 3);
        level.setBlock(origin.offset(-1, 1, -3), Blocks.IRON_BARS.defaultBlockState(), 3);
        level.setBlock(origin.offset(-1, 2, -3), Blocks.IRON_BARS.defaultBlockState(), 3);
        level.setBlock(origin.offset(1, 2, -3), Blocks.CHAIN.defaultBlockState(), 3);
        level.setBlock(origin.offset(1, 3, -3), Blocks.CHAIN.defaultBlockState(), 3);
        // 西侧紫水晶与铜块样本台
        level.setBlock(origin.offset(-3, 1, 0), Blocks.CHISELED_DEEPSLATE.defaultBlockState(), 3);
        level.setBlock(origin.offset(-3, 2, 0), Blocks.AMETHYST_CLUSTER.defaultBlockState(), 3);
        level.setBlock(origin.offset(-4, 1, 0), Blocks.COPPER_BLOCK.defaultBlockState(), 3);
        // 东南侧能力试手标靶与露头矿石标本
        level.setBlock(origin.offset(3, 1, 3), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
        level.setBlock(origin.offset(3, 2, 3), Blocks.TARGET.defaultBlockState(), 3);
        level.setBlock(origin.offset(3, 3, 3), Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
        level.setBlock(origin.offset(4, 1, 4), Blocks.COPPER_ORE.defaultBlockState(), 3);
        level.setBlock(origin.offset(5, 1, 4), Blocks.COPPER_ORE.defaultBlockState(), 3);
        level.setBlock(origin.offset(4, 1, 5), Blocks.IRON_ORE.defaultBlockState(), 3);
        // 外勤调查木桶（偏置西侧不遮挡正中手术架；内含本地化勘测日志与少量现场矿样）
        BlockPos barrel = origin.offset(-2, 1, -2);
        level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
        if (level.getBlockEntity(barrel) instanceof BarrelBlockEntity inventory) {
            ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
            book.set(DataComponents.CUSTOM_NAME, Component.translatable("item.arsenalgraft.field_survey_log"));
            book.set(DataComponents.WRITTEN_BOOK_CONTENT,
                    new WrittenBookContent(Filterable.passThrough("Field Survey Log"), "Arsenal Survey Team", 0,
                            List.of(Filterable.passThrough(Component.translatable("book.arsenalgraft.field_survey.page1")),
                                    Filterable.passThrough(Component.translatable("book.arsenalgraft.field_survey.page2"))),
                            false));
            inventory.setItem(0, book);
            inventory.setItem(1, new ItemStack(Items.RAW_IRON, 3));
            inventory.setItem(2, new ItemStack(Items.RAW_COPPER, 3));
            inventory.setItem(3, new ItemStack(Items.COAL, 2));
            inventory.setItem(4, new ItemStack(ArsenalGraft.SEALED_GRAFT_POD.get()));
            inventory.setChanged();
        }
    }

    @SubscribeEvent
    public static void onRightClickOutpostPlate(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getEntity().isSpectator()) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!level.getBlockState(pos).is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)) return;
        ItemStack stack = event.getItemStack();
        if (!stack.is(ArsenalGraft.GRAFT.get())) return;

        if (level.isClientSide) {
            return;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(event.getEntity() instanceof ServerPlayer player)) return;
        ConquestSavedData data = ConquestSavedData.get(serverLevel.getServer());
        if (!data.hasFieldOutpost()
                || !serverLevel.dimension().equals(Level.OVERWORLD)
                || data.isFieldOutpostTableRepaired()
                || !pos.equals(data.fieldOutpostPos().offset(0, 1, -3))) {
            return;
        }

        if (serverLevel.getBlockState(pos.above(2)).is(Blocks.LANTERN)) {
            serverLevel.setBlock(pos.above(2), Blocks.AIR.defaultBlockState(), 3);
        }
        if (!serverLevel.setBlock(pos, ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get().defaultBlockState(), 3)) {
            return;
        }
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        data.markFieldOutpostTableRepaired();
        for (ServerPlayer online : serverLevel.getServer().getPlayerList().getPlayers()) {
            ConquestRuntime.sync(online);
        }
        serverLevel.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0F, 1.15F);
        serverLevel.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9F, 1.3F);
        WorldVfxPacket.broadcast(serverLevel, WorldVfxPacket.Kind.PULSE_RING,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                0.0F, 1.0F, 0.0F, 2.6F, 1.0F, 0x5CE6F5, 1, 22);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.outpost.table_repaired"), true);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    public static boolean hasOutpostSurgeryFrame(Level level, BlockPos pos) {
        boolean hasBars = false;
        boolean hasChain = false;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockState state = level.getBlockState(pos.offset(dx, dy, dz));
                    if (state.is(Blocks.IRON_BARS)) hasBars = true;
                    else if (state.is(Blocks.CHAIN)) hasChain = true;
                    if (hasBars && hasChain) return true;
                }
            }
        }
        return false;
    }

    private static BlockState ground(int x, int z) {
        int index = Math.floorMod(x * 31 + z * 17 + x * z, GROUND.size());
        return GROUND.get(index);
    }
}
