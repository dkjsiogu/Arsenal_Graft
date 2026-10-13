package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SENSE：地脉钻脊(遁地,机动维终局动词)——疾跑且正前方一格有可钻方块、蓄能冲击
 * 充足时,身体钻进前方方块:方块瞬时消失无掉落,隧道留在世界里,每格扣蓄能并积少量排异。
 * 矿石/黑曜石/基岩/容器拒钻;滑翔/坠落/游泳/鞘翅中不能钻(禁飞遁同开)。
 */
public final class EarthVeinDrillSpineBehavior implements OrganBehavior {

    private static final String SOURCE = "earth_vein_drill_spine";
    private static final double RESERVE_THRESHOLD = 4.0D;
    private static final double COST_PER_BLOCK = 2.0D;
    private static final double REJECTION_PER_BLOCK = 0.5D;
    private static final double REJECTION_CAP = 8.0D;
    private static final int BURROW_INTERVAL_TICKS = 4;
    private static final double MAX_DESCENT_SPEED = -0.1D;
    private static final double LUNGE_HORIZONTAL = 0.4D;
    private static final int SET_BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final List<TagKey<Block>> ORE_TAGS = List.of(
            BlockTags.COAL_ORES, BlockTags.IRON_ORES, BlockTags.COPPER_ORES, BlockTags.GOLD_ORES,
            BlockTags.REDSTONE_ORES, BlockTags.EMERALD_ORES, BlockTags.LAPIS_ORES, BlockTags.DIAMOND_ORES);

    private static final Map<UUID, Long> LAST_BURROW_TICK = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 23;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：完整签名唯一匹配地脉钻脊(mechanical/endgame/converter 听 stored_impact 输出 rejection)。
     *  宽松的"听蓄能+产排异"会命中六臂移植体,让装六臂的玩家疾跑撞墙直接遁地。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.MECHANICAL
                        && profile.stage() == BodyStage.ENDGAME
                        && profile.role() == BodyOrganRole.CONVERTER
                        && profile.listens().size() == 1
                        && profile.listens().contains(BodySignal.STORED_IMPACT)
                        && profile.outputs().size() == 1
                        && profile.outputs().contains(BodySignal.REJECTION));
    }

    /** 节流判定:缺键=从未钻过,必须允许第一次。哨兵不能用 Long.MIN_VALUE ——
     *  gameTime - Long.MIN_VALUE 溢出成负数、判据恒真 ⇒ 一次都不钻(同款缺陷 2026-10-10 在
     *  RootWeaveAnchorBehavior 被实机抓到,本处 2026-10-14 修)。 */
    static boolean burrowReady(long gameTime, Long lastBurrowTick) {
        return lastBurrowTick == null || gameTime - lastBurrowTick >= BURROW_INTERVAL_TICKS;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double reserve = network.read(BodySignal.STORED_IMPACT)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (reserve < RESERVE_THRESHOLD) {
            return;
        }
        ServerPlayer player = context.player();
        // 撞墙判据不能用 player.horizontalCollision:服务端回放的是客户端已经夹好的位移,
        // collide() 结果与输入相同 ⇒ 该标志对客户端驱动的移动恒为假;而且客户端一撞墙就取消疾跑。
        // 2026-10-14 drillSpineShot 实测:疾跑 15 tick、水平碰撞 0 tick、方块一次都没钻掉。
        // 服务端看得见的等价判据 = 疾跑 + 正前方一格确有可钻方块(见下方 burrowFront)。
        if (!player.isSprinting()) {
            return;
        }
        // 禁飞遁同开:垂直速度过低 = 滑翔/坠落中,不能钻;游泳/鞘翅同理。
        if (player.getDeltaMovement().y() < MAX_DESCENT_SPEED
                || player.isSwimming() || player.isFallFlying()) {
            return;
        }
        UUID playerId = player.getUUID();
        long gameTime = context.gameTime();
        if (!burrowReady(gameTime, LAST_BURROW_TICK.get(playerId))) {
            return;
        }
        Direction heading = Direction.getNearest(
                player.getLookAngle().x, 0.0D, player.getLookAngle().z);
        BlockPos front = player.blockPosition().relative(heading);
        int removed = burrowFront(player.serverLevel(), front);
        if (removed <= 0) {
            return;
        }
        LAST_BURROW_TICK.put(playerId, gameTime);
        spend(network, reserve, removed);
        player.setDeltaMovement(lunge(player.getDeltaMovement(), player.getLookAngle()));
        player.hurtMarked = true;
    }

    /** 钻掉前方一列的实心可钻方块(脚下级 + 头顶级,开出一个身体高的洞),返回移除格数。 */
    private static int burrowFront(ServerLevel level, BlockPos front) {
        int removed = 0;
        for (BlockPos pos : new BlockPos[] { front, front.above() }) {
            BlockState state = level.getBlockState(pos);
            if (!burrowable(state, level, pos)) {
                continue;
            }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), SET_BLOCK_FLAGS);
            removed++;
        }
        return removed;
    }

    /** 拒钻规则:空气/无碰撞(植物)、流体、不可破坏(基岩/传送门)、矿石、黑曜石族、容器。 */
    static boolean burrowable(BlockState state, ServerLevel level, BlockPos pos) {
        if (state.isAir() || state.getCollisionShape(level, pos).isEmpty()
                || !state.getFluidState().isEmpty()) {
            return false;
        }
        if (state.getDestroySpeed(level, pos) < 0.0F) {
            return false;
        }
        if (isOre(state)) {
            return false;
        }
        Block block = state.getBlock();
        if (block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN
                || block == Blocks.RESPAWN_ANCHOR) {
            return false;
        }
        return !(level.getBlockEntity(pos) instanceof Container);
    }

    /** 分材质矿石标签:1.21.1 **没有** 通用的 {@code minecraft:ores} 方块标签(2026-10-14 drillSpineShot
     *  实测铁矿墙被直接钻穿),只有 iron_ores/coal_ores 这类分材质标签;石英矿原版无标签,单独点名。 */
    private static boolean isOre(BlockState state) {
        for (TagKey<Block> tag : ORE_TAGS) {
            if (state.is(tag)) {
                return true;
            }
        }
        return state.is(Blocks.NETHER_QUARTZ_ORE);
    }

    /** 消耗:每格蓄能 + 少量排异(封顶),蓄能烧尽即停。 */
    private static void spend(BodySignalNetwork network, double reserve, int removed) {
        double remaining = Math.max(0.0D, reserve - COST_PER_BLOCK * removed);
        if (remaining <= 0.0D) {
            network.clear(BodySignal.STORED_IMPACT);
        } else {
            network.setDecayingState(BodySignal.STORED_IMPACT, remaining, SOURCE, null);
        }
        double rejection = network.read(BodySignal.REJECTION)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        network.setState(BodySignal.REJECTION,
                Math.min(REJECTION_CAP, rejection + REJECTION_PER_BLOCK * removed), SOURCE, null);
    }

    /** 身体钻进:保留垂直分量的五成,朝面朝方向扑出一格的速度脉冲。 */
    private static Vec3 lunge(Vec3 motion, Vec3 look) {
        return new Vec3(look.x * LUNGE_HORIZONTAL, motion.y * 0.5D, look.z * LUNGE_HORIZONTAL);
    }

    /** 玩家登出/重生时清掉其遁地节拍。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("EarthVeinDrillSpineBehavior", EarthVeinDrillSpineBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        LAST_BURROW_TICK.remove(playerId);
    }
}
