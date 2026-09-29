package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** 自然开荒只读地形规划；行走、跳跃、挖掘和背包操作全部由真实客户端发出。 */
final class ConquestSurvivalPilot {
    record Plan(List<BlockPos> steps, BlockPos mine, boolean scaffolding) {
        Plan(List<BlockPos> steps, BlockPos mine) { this(steps, mine, false); }
    }
    private volatile Plan plan;
    private int step, stalled;
    private Vec3 lastPosition;
    private Vec3 lastProgressPosition;
    private int progressTicks;
    private static final List<BlockPos> STUCK = new ArrayList<>();
    private static final int MAX_STEP_UP = 1;
    private static int climbs;
    private BlockPos breaking;
    private BlockPos lastBreaking;
    private int breakingTicks;
    private BlockPos legOrigin;
    private boolean resurfacing;
    private int repathAttempts;
    private int scaffoldFailures;
    private String placementResult = "none";
    private BlockPos bridgeSupport;
    private Vec3 bridgeApproach;

    void accept(Plan value) { plan = value; step = stalled = 0; breaking = null; legOrigin = null; }
    boolean idle() { return plan == null; }

    /** 当前计划的下一步（诊断用）；没有计划或已走完时返回 null。 */
    BlockPos planStep() {
        Plan current = plan;
        return current == null || step >= current.steps().size() ? null : current.steps().get(step);
    }

    /** 卡在窄井底时的直上脱困：凿开头顶再原地起跳；做不了就返回 false，交回计划推进。 */
    private boolean climb(Minecraft mc) {
        BlockPos here = mc.player.blockPosition();
        if (mc.player.getY() - here.getY() > 0.5) return false;
        if (pathsThrough(mc, here.west()) || pathsThrough(mc, here.east())
                || pathsThrough(mc, here.north()) || pathsThrough(mc, here.south())) return false;
        if (!canStandOn(mc.level, here.below())) return false;
        for (int i = 1; i <= MAX_STEP_UP + 1; i++) {
            var state = mc.level.getBlockState(here.above(i));
            if (state.getCollisionShape(mc.level, here.above(i)).isEmpty()) {
                if (i <= MAX_STEP_UP) return false;
                mc.options.keyUp.setDown(false);
                mc.options.keyShift.setDown(false);
                mc.options.keyJump.setDown(true);
                return true;
            }
            if (i > MAX_STEP_UP + 1) return false;
        }
        for (int i = 1; i <= MAX_STEP_UP + 1; i++) {
            BlockPos head = here.above(i);
            if (!mc.level.getBlockState(head).getCollisionShape(mc.level, head).isEmpty()) {
                if (climbs++ % 40 == 0) {
                    ArsenalGraft.LOGGER.warn("[pilot] 窄井直上脱困第 {} 次：位置 {}，凿 {}，计划 {}",
                            climbs, here, head, planStep());
                }
                mine(mc, head);
                return true;
            }
        }
        return false;
    }

    private static boolean pathsThrough(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty()
                && mc.level.getBlockState(pos.above()).getCollisionShape(mc.level, pos.above()).isEmpty();
    }
    void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        if (mc.player.isUnderWater() && mc.player.getAirSupply() <= 250) resurfacing = true;
        if (mc.screen != null) mc.setScreen(null);
        if (resurfacing) {
            ConquestPlayerPilot.release(mc); stalled = 0;
            // 在水面补满空气后才继续，避免在同一阈值附近反复浮沉并打断挖掘。
            if (mc.player.getAirSupply() >= 280) { resurfacing = false; plan = null; breaking = null; }
            else {
                BlockPos head = mc.player.blockPosition().above(2);
                if (mc.level.getBlockState(head).getCollisionShape(mc.level, head).isEmpty()
                        || mc.level.getFluidState(head).is(FluidTags.WATER)) {
                    breaking = null;
                } else {
                    mine(mc, head);
                    mc.options.keyShift.setDown(false);
                }
                mc.options.keyJump.setDown(true);
            }
            return;
        }
        if (plan == null) { ConquestPlayerPilot.release(mc); return; }
        if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
        if (lastPosition != null && mc.player.position().distanceToSqr(lastPosition) < 0.0001) stalled++;
        else stalled = 0;
        lastPosition = mc.player.position();
        if (lastProgressPosition == null || mc.player.position().subtract(lastProgressPosition).horizontalDistanceSqr() > 0.25
                || Math.abs(mc.player.getY() - lastProgressPosition.y) > 3) {
            lastProgressPosition = mc.player.position(); repathAttempts = 0; progressTicks = 0;
        } else progressTicks++;
        // 计划可能是在别处算的、也可能被卡住的水流／墙体顶住：一小段时间内没走出半格就重新规划（原地起跳不算进展）。
        if (progressTicks > 600 && repathAttempts++ < 30) {
            // 这一趟走不通／挖不动：把该目标拉黑，下一次规划换一处，否则会一直在同一个坑里重规划。
            if (plan != null && plan.mine() != null) markStuck(plan.mine());
            plan = null; breaking = null; stalled = 0; progressTicks = 0; ConquestPlayerPilot.release(mc); return;
        }
        if (progressTicks > 12000) throw new IllegalStateException("开荒寻路停滞：" + describe(mc));
        if (stalled > 40 && !mc.options.keyAttack.isDown() && repathAttempts++ < 6) {
            plan = null; breaking = null; stalled = 0; ConquestPlayerPilot.release(mc); return;
        }
        // 只按「站着不动」判定会误伤原地凿竖井／清头顶：交给上面的进度看门狗与阶段预算兜底。
        if (stalled > 2400) throw new IllegalStateException("开荒寻路停滞：" + describe(mc));
        if (breaking != null && breaking.equals(lastBreaking) && !mc.level.getBlockState(breaking).isAir()) breakingTicks++;
        else { lastBreaking = breaking == null ? null : breaking.immutable(); breakingTicks = 0; }
        if (breakingTicks > 400) {
            // 这一格挖不动（幽灵方块／被卡位）：拉黑附近目标，下一次规划换一格，别死磕。
            if (breaking != null) markStuck(breaking);
            if (repathAttempts++ < 30) { plan = null; breaking = null; breakingTicks = 0; ConquestPlayerPilot.release(mc); return; }
        }
        if (breakingTicks > 2000) throw new IllegalStateException("同一方块久挖不破：" + describe(mc));
        // 计划是一格一格斜着爬的：人卡在窄井底时每一步都被井壁挡回，斜着永远出不来，改成凿头顶原地起跳。
        if (progressTicks > 60 && climb(mc)) return;
        while (step < plan.steps().size()) {
            BlockPos next = plan.steps().get(step);
            BlockPos here = mc.player.blockPosition();
            // 计划可能是在别处算的，或被击退／水流漂移后已不连续：先重规划，别对着墙一直走。
            if (Math.abs(next.getX() - here.getX()) > 1 || Math.abs(next.getY() - here.getY()) > 1
                    || Math.abs(next.getZ() - here.getZ()) > 1) {
                plan = null; breaking = null; ConquestPlayerPilot.release(mc); return;
            }
            if (legOrigin == null) legOrigin = here;
            if (next.getY() > legOrigin.getY() + 1 || next.getY() > mc.player.blockPosition().getY() + 1
                    || mc.player.isInWater() && next.getY() < mc.player.getY() - 2) {
                plan = null; breaking = null; ConquestPlayerPilot.release(mc); return;
            }
            Vec3 goal = Vec3.atBottomCenterOf(next);
            boolean swimmingUp = mc.player.isInWater() && next.equals(mc.player.blockPosition())
                    && step + 1 < plan.steps().size() && plan.steps().get(step + 1).getY() > next.getY();
            if (mc.player.position().distanceToSqr(goal) < 0.04 || mc.player.isInWater()
                    && mc.player.position().subtract(goal).horizontalDistanceSqr() < 0.04
                    && Math.abs(mc.player.getY() - goal.y) < 0.9 || swimmingUp
                    && mc.player.position().subtract(goal).horizontalDistanceSqr() < 0.25) { legOrigin = next; step++; continue; }
            List<BlockPos> swept = new ArrayList<>();
            // 先清脚前方块，避免用头顶材质选工具却持续挖到挡住准星的下层方块。
            for (int y = next.getY(); y <= Math.max(next.getY() + 1, (int) Math.floor(mc.player.getBoundingBox().maxY)); y++)
                swept.add(new BlockPos(next.getX(), y, next.getZ()));
            if (next.getY() > mc.player.blockPosition().getY()) swept.add(mc.player.blockPosition().above(2));
            for (BlockPos obstruction : swept) {
                // 下台阶时先走出原来的柱顶；低于脚底的方块不会挡住这一步横向移动。
                if (next.getY() < mc.player.getY() && obstruction.getY() + 1 <= mc.player.getY()
                        && (next.getX() != mc.player.getBlockX() || next.getZ() != mc.player.getBlockZ())) continue;
                if (!mc.level.getBlockState(obstruction).getCollisionShape(mc.level, obstruction).isEmpty()) {
                    mine(mc, obstruction); return;
                }
            }
            // 先挖出脚部与头部净空，否则上层岩石会挡住补台阶时对下方支撑面的射线。
            if (!canStandOn(mc.level, next.below())
                    && !mc.level.getFluidState(next).is(FluidTags.WATER)) {
                if (plan.scaffolding()) {
                    if (placeSupport(mc, next.below())) { scaffoldFailures = 0; return; }
                    if (++scaffoldFailures > 40) throw new IllegalStateException("没有可触达的脚手架支撑面："
                            + next.below() + "，" + describe(mc));
                }
                plan = null; breaking = null; ConquestPlayerPilot.release(mc); return;
            }
            Vec3 steering = goal;
            if (mc.player.isInWater()) {
                // 横向水流能抵消斜向输入；先沿垂直于通道的方向回中，再继续前进。
                if (next.getX() == legOrigin.getX() && Math.abs(goal.x - mc.player.getX()) > 0.1)
                    steering = new Vec3(goal.x, goal.y, mc.player.getZ());
                else if (next.getZ() == legOrigin.getZ() && Math.abs(goal.z - mc.player.getZ()) > 0.1)
                    steering = new Vec3(mc.player.getX(), goal.y, goal.z);
            }
            move(mc, steering);
            return;
        }
        if (plan.mine() != null && !mc.level.getBlockState(plan.mine()).isAir()) {
            Vec3 end = Vec3.atCenterOf(plan.mine());
            var hit = mc.level.clip(new ClipContext(mc.player.getEyePosition(), end,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            mine(mc, hit.getBlockPos());
            return;
        }
        plan = null; breaking = null; mc.gameMode.stopDestroyBlock(); ConquestPlayerPilot.release(mc);
    }

    String describe(Minecraft mc) {
        return mc.player.position() + " step=" + step + " plan=" + plan + " breaking=" + breaking
                + " hit=" + (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit ? hit.getBlockPos() : mc.hitResult)
                + " attack=" + mc.options.keyAttack.isDown()
                + " water=" + mc.player.isInWater() + " grounded=" + mc.player.onGround()
                + " air=" + mc.player.getAirSupply() + " resurfacing=" + resurfacing
                + " up=" + mc.options.keyUp.isDown() + " jump=" + mc.options.keyJump.isDown()
                + " shift=" + mc.options.keyShift.isDown() + " velocity=" + mc.player.getDeltaMovement()
                + " placement=" + placementResult
                + " grabbed=" + mc.mouseHandler.isMouseGrabbed();
    }

    private void mine(Minecraft mc, BlockPos pos) {
        ConquestPlayerPilot.release(mc);
        mc.options.keyShift.setDown(mc.player.isUnderWater() && !mc.player.onGround());
        if (mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > 20.25) {
            plan = null; return;
        }
        var state = mc.level.getBlockState(pos);
        int best = -1; float speed = 0;
        for (int i = 0; i < 36; i++) {
            var item = mc.player.getInventory().getItem(i);
            float value = item.getDestroySpeed(state);
            if (value > speed) { speed = value; best = i; }
        }
        if (best >= 0) select(mc, best);
        // 按真实几何中心瞄准（紫水晶簇／台阶这类小判定盒只有这样才能打中），再朝玩家一侧偏一点点防擦角。
        var shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
        Vec3 center = shape.isEmpty() ? Vec3.atCenterOf(pos) : shape.bounds().move(pos).getCenter();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 toward = eye.subtract(center);
        look(mc, toward.lengthSqr() < 1.0E-4 ? center : center.add(toward.normalize().scale(0.1)));
        // 斜下台阶时准星常先打到目标上方那格；打实际命中的方块才会推进，否则会原地挖不动。
        BlockPos aim = pos;
        var ray = mc.level.clip(new ClipContext(mc.player.getEyePosition(), center,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (ray.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && !ray.getBlockPos().equals(pos))
            aim = ray.getBlockPos();
        mc.options.keyAttack.setDown(true);
        breaking = aim.immutable();
        // 原版每 tick 按当前准星推进破坏；不要再用第二次 start/stop 重置同一方块的进度。
    }

    static void select(Minecraft mc, int inventorySlot) {
        if (inventorySlot < 9) mc.player.getInventory().selected = inventorySlot;
        else {
            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, inventorySlot,
                    mc.player.getInventory().selected, ClickType.SWAP, mc.player);
        }
    }

    private boolean placeSupport(Minecraft mc, BlockPos support) {
        ConquestPlayerPilot.release(mc);
        if (!mc.level.getBlockState(support).canBeReplaced()) return false;
        if (support.getY() >= mc.player.getBlockY()
                && mc.level.getBlockState(support.below()).canBeReplaced()) {
            // 先完成下层桥面；探出边缘时不能用尚未放置的上层台阶碰撞箱把玩家拉回。
            return placeSupport(mc, support.below());
        }
        if (mc.player.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(support).inflate(0.04, 0, 0.04))) {
            // 路径容差会让玩家停在方块边缘；先退回站位中心再搭阶，避免放置被自身碰撞箱拒绝。
            move(mc, Vec3.atBottomCenterOf(legOrigin == null ? mc.player.blockPosition() : legOrigin));
            placementResult = "退回站位中心 " + support;
            return true;
        }
        boolean selected = select(mc, Items.COBBLESTONE) || select(mc, Items.DIRT) || select(mc, Items.STONE);
        if (!selected) throw new IllegalStateException("自然脚手架缺少背包方块");
        for (Direction side : Direction.values()) {
            BlockPos adjacent = support.relative(side);
            var state = mc.level.getBlockState(adjacent);
            if (state.hasBlockEntity() || !state.isFaceSturdy(mc.level, adjacent, side.getOpposite())) continue;
            Vec3 hit = Vec3.atCenterOf(adjacent).relative(side.getOpposite(), 0.5);
            if (mc.player.getEyePosition().distanceToSqr(hit) > 20.25) continue;
            var ray = mc.level.clip(new ClipContext(mc.player.getEyePosition(), hit.relative(side, 0.001),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            if (!ray.getBlockPos().equals(adjacent) || ray.getDirection() != side.getOpposite()) continue;
            look(mc, hit); mc.options.keyShift.setDown(true);
            // 等实际玩家进入潜行后再右键，否则点击核心支撑面会打开终端而不放方块。
            if (!mc.player.isShiftKeyDown()) {
                placementResult = "等待潜行后放置 " + support;
                return true;
            }
            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(hit, side.getOpposite(), adjacent, false));
            placementResult = support + " " + result;
            if (result.consumesAction()) { bridgeSupport = null; bridgeApproach = null; }
            return result.consumesAction();
        }
        if (support.getY() < mc.player.getY()) {
            if (!support.equals(bridgeSupport)) {
                Vec3 center = Vec3.atBottomCenterOf(mc.player.blockPosition());
                Vec3 direction = new Vec3(support.getX() + 0.5 - center.x, 0, support.getZ() + 0.5 - center.z).normalize();
                bridgeSupport = support;
                bridgeApproach = center.add(direction.scale(0.78));
            }
            if (mc.player.position().subtract(bridgeApproach).horizontalDistanceSqr() > 0.004) {
                // 搭平桥时从方块中心看不到脚下方块的侧面；潜行探出边缘后才能正常右键放置。
                move(mc, bridgeApproach); mc.options.keyShift.setDown(true);
                placementResult = "潜行探出支撑边缘 " + support;
                return true;
            }
        }
        return false;
    }

    static boolean select(Minecraft mc, Item item) {
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(item)) { select(mc, i); return true; }
        return false;
    }

    /** 优先铁剑，其次石剑／木剑：没有剑时近战会拿着镐子打，早期野外极易被打死。 */
    static boolean selectSword(Minecraft mc) {
        return select(mc, Items.IRON_SWORD) || select(mc, Items.STONE_SWORD) || select(mc, Items.WOODEN_SWORD);
    }

    static void look(Minecraft mc, Vec3 at) {
        Vec3 delta = at.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    static void move(Minecraft mc, Vec3 at) {
        mc.options.keyAttack.setDown(false);
        look(mc, at.add(0, mc.player.getEyeHeight(), 0));
        mc.options.keyUp.setDown(mc.player.position().subtract(at).horizontalDistanceSqr() > 0.0025);
        mc.options.keyDown.setDown(false); mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyJump.setDown(at.y > mc.player.getY() + (mc.player.isInWater() ? 0.01 : 0.2));
        // 浅水台阶继续行走；潜行的防跌落行为会把下台阶误锁在边缘。
        mc.options.keyShift.setDown(mc.player.isUnderWater() && !mc.player.onGround() && at.y < mc.player.getY() - 1.5);
    }

    static Plan gather(ServerPlayer player, Set<Block> blocks, Set<Item> drops) {
        Plan picked = pickUp(player, drops);
        if (picked != null) return picked;
        List<BlockPos> targets = scan(player, blocks);
        Plan plan = reach(player, targets);
        if (plan != null) return plan;
        throw new IllegalStateException("当前自然地形没有可到达的采集目标 " + blocks + "，候选 " + targets.size()
                + "，位置 " + player.blockPosition());
    }

    /** 与 {@link #gather} 同一套地形扫描，但找不到可达目标时返回 null，供路线矿料巡找使用。 */
    static Plan find(ServerPlayer player, Set<Block> blocks) {
        return reach(player, scan(player, blocks));
    }

    /** 先走到附近已掉落的同类物品，再谈挖掘；掉落不存在时返回 null。 */
    static Plan pickUp(ServerPlayer player, Set<Item> drops) {
        var level = player.serverLevel();
        var loose = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(8),
                item -> drops.contains(item.getItem().getItem()));
        loose.sort(Comparator.comparingDouble(player::distanceToSqr));
        for (ItemEntity item : loose) {
            var walk = path(level, player.blockPosition(), item.blockPosition(), false);
            if (walk != null) return new Plan(walk, null);
        }
        return null;
    }

    private static List<BlockPos> scan(ServerPlayer player, Set<Block> blocks) {
        var level = player.serverLevel();
        List<BlockPos> targets = new ArrayList<>();
        int cx = player.chunkPosition().x, cz = player.chunkPosition().z;
        for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) {
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            for (int sectionId = 0; sectionId < chunk.getSections().length; sectionId++) {
                int baseY = chunk.getSectionYFromSectionIndex(sectionId) * 16;
                if (baseY > player.getY() + 40 || baseY + 16 < player.getY() - 48) continue;
                var section = chunk.getSections()[sectionId];
                if (!section.maybeHas(state -> blocks.contains(state.getBlock()))) continue;
                for (int dx = 0; dx < 16; dx++) for (int dy = 0; dy < 16; dy++) for (int dz = 0; dz < 16; dz++) {
                    if (!blocks.contains(section.getBlockState(dx, dy, dz).getBlock())) continue;
                    BlockPos at = new BlockPos(x * 16 + dx, baseY + dy, z * 16 + dz);
                    if (stuckNear(at, 3)) continue;
                    targets.add(at);
                }
            }
        }
        targets.sort(Comparator.comparingDouble(pos -> pos.distSqr(player.blockPosition())));
        return targets;
    }

    /** 挖不动的目标（幽灵方块／卡位）不再重复选，否则每次重新规划都会回到同一格。 */
    private static boolean stuckNear(BlockPos at, int radius) {
        int limit = radius * radius;
        for (BlockPos stuck : STUCK) if (stuck.distSqr(at) <= limit) return true;
        return false;
    }

    static void markStuck(BlockPos at) {
        STUCK.add(at.immutable());
        if (STUCK.size() > 64) STUCK.remove(0);
    }

    private static Plan reach(ServerPlayer player, List<BlockPos> targets) {
        var level = player.serverLevel();
        // 每次最多试最近的 10 个候选：48 个候选各跑一次 A* 会把服务端拖住，巡找因此慢到 1 格／分钟。
        for (BlockPos target : targets.stream().limit(10).toList()) {
            var walk = path(level, player.blockPosition(), target, true);
            if (walk == null) continue;
            // 路线上还会撞上挖不动的那几格时换目标：让调用方去巡找，而不是原地反复重规划。
            boolean blocked = false;
            for (BlockPos step : walk) if (stuckNear(step, 1)) { blocked = true; break; }
            if (blocked) continue;
            return new Plan(walk, target);
        }
        return null;
    }

    /** 搜索普通台阶和水中升降；必要时先挖脚部和头部方块，不生成道路或传送。 */
    static List<BlockPos> path(Level level, BlockPos start, BlockPos target, boolean mining) {
        return path(level, start, target, mining, false);
    }

    private static boolean canStandOn(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.isFaceSturdy(level, pos, Direction.UP) || state.is(BlockTags.LEAVES);
    }

    static Plan surfaceExit(ServerPlayer player) {
        Level level = player.level();
        List<BlockPos> best = null;
        double bestCost = Double.MAX_VALUE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos at = player.blockPosition();
            List<BlockPos> steps = new ArrayList<>();
            double cost = 0;
            for (int i = 0; i < 24; i++) {
                BlockPos next = at.relative(direction).above();
                if (!level.hasChunkAt(next) || next.getY() + 2 >= level.getMaxBuildHeight()) break;
                boolean safe = true;
                for (BlockPos body : List.of(next, next.above(), at.above(2), next.below(), next.below(2))) {
                    var state = level.getBlockState(body);
                    if (!state.getFluidState().isEmpty() && !state.getFluidState().is(FluidTags.WATER)
                            || state.is(Blocks.BEDROCK) || state.hasBlockEntity()
                            || state.getDestroySpeed(level, body) < 0) { safe = false; break; }
                    if (!state.getCollisionShape(level, body).isEmpty()) cost += state.getDestroySpeed(level, body);
                    if (state.getFluidState().is(FluidTags.WATER)) cost += 12;
                }
                if (!safe) break;
                steps.add(next); at = next;
                if (at.getY() >= level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        at.getX(), at.getZ())) break;
            }
            if (!steps.isEmpty() && (best == null || steps.size() > best.size()
                    || steps.size() == best.size() && cost < bestCost)) {
                best = steps; bestCost = cost;
            }
        }
        if (best == null) throw new IllegalStateException("自然地表出口四个方向均有不可开凿障碍：" + player.blockPosition());
        return new Plan(best, null, true);
    }

    static List<BlockPos> path(Level level, BlockPos start, BlockPos target, boolean mining, boolean scaffolding) {
        record Visit(BlockPos at, double score) {}
        var queue = new PriorityQueue<Visit>(Comparator.comparingDouble(Visit::score));
        Map<BlockPos, Double> costs = new HashMap<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Set<BlockPos> closed = new HashSet<>();
        queue.add(new Visit(start, 0)); costs.put(start, 0.0);
        // 已在水中时不额外罚含水层：先出水，别把退路算贵。
        boolean submerged = level.getFluidState(start).is(FluidTags.WATER)
                || level.getFluidState(start.above()).is(FluidTags.WATER);
        while (!queue.isEmpty() && closed.size() < 50000) {
            BlockPos at = queue.remove().at();
            if (!closed.add(at)) continue;
            if (mining ? Vec3.atBottomCenterOf(at).add(0, 1.62, 0)
                    .distanceToSqr(Vec3.atCenterOf(target)) <= 12.25 : at.equals(target)) {
                List<BlockPos> result = new ArrayList<>();
                while (!at.equals(start)) { result.add(at); at = parent.get(at); }
                Collections.reverse(result); return result;
            }
            List<BlockPos> neighbors = new ArrayList<>(14);
            // 挖开通道后水流会改变，统一逐格下降，避免原本干燥的深降路线在执行时变成不可达水路。
            for (Direction direction : Direction.Plane.HORIZONTAL) for (int dy : new int[]{0, -1, 1})
                neighbors.add(at.relative(direction).offset(0, dy, 0));
            // 水柱允许原地上浮；只搜索横向台阶会让换气后的角色找不到出水路线。
            if (level.getFluidState(at).is(FluidTags.WATER) || level.getFluidState(at.below()).is(FluidTags.WATER)) {
                neighbors.add(at.above()); neighbors.add(at.below());
            }
            for (BlockPos next : neighbors) {
                int dy = next.getY() - at.getY();
                if (closed.contains(next) || Math.abs(next.getX() - start.getX()) > 64
                        || Math.abs(next.getZ() - start.getZ()) > 64 || Math.abs(next.getY() - start.getY()) > 56
                        || !level.hasChunkAt(next)) continue;
                double weight = 1 + Math.abs(dy) * 0.2;
                if (!canStandOn(level, next.below())
                        && !level.getFluidState(next).is(FluidTags.WATER)) {
                    if (!scaffolding || !level.getBlockState(next.below()).canBeReplaced()) continue;
                    // 水面上方不能悬空站立；搭阶也不能在未跳起时把方块放进自身脚下。
                    if (next.getX() == at.getX() && next.getZ() == at.getZ() && dy > 0) continue;
                    boolean face = dy == 0;
                    for (Direction side : Direction.values()) {
                        BlockPos support = next.below().relative(side);
                        face |= level.getBlockState(support).isFaceSturdy(level, support, side.getOpposite());
                    }
                    if (!face) continue;
                    weight += 25;
                }
                boolean clear = true;
                List<BlockPos> bodySweep = new ArrayList<>();
                for (int y = next.getY(); y <= Math.max(next.getY() + 1, at.getY() + 1); y++)
                    bodySweep.add(new BlockPos(next.getX(), y, next.getZ()));
                if (dy > 0) bodySweep.add(at.above(2));
                for (BlockPos body : bodySweep) {
                    var state = level.getBlockState(body);
                    if (!state.getFluidState().isEmpty() && !state.getFluidState().is(FluidTags.WATER)
                            || state.is(Blocks.BEDROCK) || state.hasBlockEntity()
                            || state.getDestroySpeed(level, body) < 0) { clear = false; break; }
                    if (state.getFluidState().is(FluidTags.WATER)) {
                        // 干燥时把水路算得很贵（能绕就绕），但不禁止：种子 0 出生点附近有水区域里若一律禁水，会连矿都找不到。
                        weight += submerged ? 8 : 600;
                    }
                    if (!state.getCollisionShape(level, body).isEmpty()) {
                        weight += state.getDestroySpeed(level, body) * 3 + 20;
                        // 挖开贴着水的实心块等于把水引进通道；不在水里时几乎当成挖不通，宁可绕路。
                        if (!submerged) for (Direction side : Direction.values())
                            if (level.getFluidState(body.relative(side)).is(FluidTags.WATER)) { weight += 2000; break; }
                    }
                }
                if (!clear) continue;
                double cost = costs.get(at) + weight;
                if (cost >= costs.getOrDefault(next, Double.MAX_VALUE)) continue;
                costs.put(next, cost); parent.put(next, at);
                double heuristic = Math.abs(next.getX() - target.getX()) + Math.abs(next.getZ() - target.getZ())
                        + Math.abs(next.getY() - target.getY());
                // 倾向目标的有限搜索，避免为寻找地下到地表的路径耗尽预算在低成本洞穴里绕行。
                queue.add(new Visit(next, cost + heuristic * 10));
            }
        }
        return null;
    }
}
