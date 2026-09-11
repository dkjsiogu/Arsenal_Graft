package com.arsenalgraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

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
    record Plan(List<BlockPos> steps, BlockPos mine) {}
    private volatile Plan plan;
    private int step, stalled;
    private Vec3 lastPosition;
    private Vec3 lastProgressPosition;
    private BlockPos breaking;
    private BlockPos legOrigin;
    private boolean resurfacing;
    private int repathAttempts;

    void accept(Plan value) { plan = value; step = stalled = 0; breaking = null; legOrigin = null; }
    boolean idle() { return plan == null; }

    void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        if (plan == null) { ConquestPlayerPilot.release(mc); return; }
        if (mc.screen != null) mc.setScreen(null);
        if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
        if (mc.player.isUnderWater() && mc.player.getAirSupply() <= 100) resurfacing = true;
        if (resurfacing) {
            ConquestPlayerPilot.release(mc); stalled = 0; breaking = null;
            // 在水面补满空气后才继续，避免在同一阈值附近反复浮沉并打断挖掘。
            if (mc.player.getAirSupply() >= 280) { resurfacing = false; plan = null; }
            else mc.options.keyJump.setDown(true);
            return;
        }
        if (lastPosition != null && mc.player.position().subtract(lastPosition).horizontalDistanceSqr() < 0.0001) stalled++;
        else stalled = 0;
        lastPosition = mc.player.position();
        if (lastProgressPosition == null || mc.player.position().subtract(lastProgressPosition).horizontalDistanceSqr() > 0.25) {
            lastProgressPosition = mc.player.position(); repathAttempts = 0;
        }
        if (stalled > 40 && !mc.options.keyAttack.isDown() && repathAttempts++ < 6) {
            plan = null; breaking = null; stalled = 0; ConquestPlayerPilot.release(mc); return;
        }
        if (stalled > (mc.player.isInWater() && mc.options.keyAttack.isDown() ? 800 : 200))
            throw new IllegalStateException("开荒寻路停滞：" + describe(mc));
        while (step < plan.steps().size()) {
            BlockPos next = plan.steps().get(step);
            if (legOrigin == null) legOrigin = mc.player.blockPosition();
            if (next.getY() > mc.player.getBlockY() + 1
                    || mc.player.isInWater() && next.getY() < mc.player.getY() - 2
                    || !mc.level.getBlockState(next.below()).isFaceSturdy(mc.level, next.below(), Direction.UP)
                    && !mc.level.getFluidState(next.below()).is(FluidTags.WATER)
                    && !mc.level.getFluidState(next).is(FluidTags.WATER)) {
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
            for (int y = Math.max(next.getY() + 1, (int) Math.floor(mc.player.getBoundingBox().maxY)); y >= next.getY(); y--)
                swept.add(new BlockPos(next.getX(), y, next.getZ()));
            if (next.getY() > mc.player.blockPosition().getY()) swept.add(mc.player.blockPosition().above(2));
            for (BlockPos obstruction : swept) {
                if (!mc.level.getBlockState(obstruction).getCollisionShape(mc.level, obstruction).isEmpty()) {
                    mine(mc, obstruction); return;
                }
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
        look(mc, Vec3.atCenterOf(pos));
        mc.options.keyAttack.setDown(true);
        breaking = pos.immutable();
        // 原版每 tick 按当前准星推进破坏；不要再用第二次 start/stop 重置同一方块的进度。
    }

    static void select(Minecraft mc, int inventorySlot) {
        if (inventorySlot < 9) mc.player.getInventory().selected = inventorySlot;
        else {
            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, inventorySlot,
                    mc.player.getInventory().selected, ClickType.SWAP, mc.player);
        }
    }

    static boolean select(Minecraft mc, Item item) {
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(item)) { select(mc, i); return true; }
        return false;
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
        var level = player.serverLevel();
        var loose = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(8),
                item -> drops.contains(item.getItem().getItem()));
        loose.sort(Comparator.comparingDouble(player::distanceToSqr));
        for (ItemEntity item : loose) {
            var walk = path(level, player.blockPosition(), item.blockPosition(), false);
            if (walk != null) return new Plan(walk, null);
        }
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
                for (int dx = 0; dx < 16; dx++) for (int dy = 0; dy < 16; dy++) for (int dz = 0; dz < 16; dz++)
                    if (blocks.contains(section.getBlockState(dx, dy, dz).getBlock()))
                        targets.add(new BlockPos(x * 16 + dx, baseY + dy, z * 16 + dz));
            }
        }
        targets.sort(Comparator.comparingDouble(pos -> pos.distSqr(player.blockPosition())));
        for (BlockPos target : targets.stream().limit(48).toList()) {
            var walk = path(level, player.blockPosition(), target, true);
            if (walk != null) return new Plan(walk, target);
        }
        throw new IllegalStateException("当前自然地形没有可到达的采集目标 " + blocks + "，候选 " + targets.size()
                + "，位置 " + player.blockPosition());
    }

    /** 搜索普通玩家能走的一格台阶；必要时先挖脚部和头部方块，不生成道路或传送。 */
    static List<BlockPos> path(Level level, BlockPos start, BlockPos target, boolean mining) {
        record Visit(BlockPos at, double score) {}
        var queue = new PriorityQueue<Visit>(Comparator.comparingDouble(Visit::score));
        Map<BlockPos, Double> costs = new HashMap<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Set<BlockPos> closed = new HashSet<>();
        queue.add(new Visit(start, 0)); costs.put(start, 0.0);
        while (!queue.isEmpty() && closed.size() < 50000) {
            BlockPos at = queue.remove().at();
            if (!closed.add(at)) continue;
            if (mining ? Vec3.atBottomCenterOf(at).add(0, 1.62, 0)
                    .distanceToSqr(Vec3.atCenterOf(target)) <= 12.25 : at.equals(target)) {
                List<BlockPos> result = new ArrayList<>();
                while (!at.equals(start)) { result.add(at); at = parent.get(at); }
                Collections.reverse(result); return result;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) for (int dy : new int[]{0, -1, 1}) {
                BlockPos next = at.relative(direction).offset(0, dy, 0);
                if (closed.contains(next) || Math.abs(next.getX() - start.getX()) > 64
                        || Math.abs(next.getZ() - start.getZ()) > 64 || Math.abs(next.getY() - start.getY()) > 56
                        || !level.hasChunkAt(next) || !level.getBlockState(next.below()).isFaceSturdy(level, next.below(), Direction.UP)
                        && !level.getFluidState(next).is(FluidTags.WATER) && !level.getFluidState(next.below()).is(FluidTags.WATER)) continue;
                double weight = 1 + Math.abs(dy) * 0.2;
                boolean clear = true;
                for (BlockPos body : List.of(next, next.above(), dy > 0 ? at.above(2) : dy < 0 ? next.above(2) : next.above())) {
                    var state = level.getBlockState(body);
                    if (!state.getFluidState().isEmpty() && !state.getFluidState().is(FluidTags.WATER)
                            || state.is(Blocks.BEDROCK) || state.hasBlockEntity()
                            || state.getDestroySpeed(level, body) < 0) { clear = false; break; }
                    if (state.getFluidState().is(FluidTags.WATER)) weight += 8;
                    if (!state.getCollisionShape(level, body).isEmpty()) weight += state.getDestroySpeed(level, body) * 3 + 2;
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
