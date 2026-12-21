package com.arsenalgraft.client;

import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.rift.conquest.CoreLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** 单人、多人和生存验收共用正常客户端操作，不读取服务端敌人内部状态。 */
final class ConquestPlayerPilot {
    private static final int STALL_TICKS = 300;
    private static final int PATH_RETRIES = 100;
    private int pathFailures;
    private int travelAt = -200;
    private Vec3 dodgePoint;
    private int lastFront = -1;
    private boolean transferring;
    private boolean chasing;
    private int lastAttack;
    private final ConquestSurvivalPilot navigator = new ConquestSurvivalPilot();

    /** 只用正常客户端的移动、转向、攻击与公开的节点通行。 */
    int play(Minecraft mc, CoreLayout layout, int front, int prelude) {
        if (mc.player == null || mc.level == null || layout == null) return 0;
        int ticks = mc.player.tickCount;
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen)) mc.setScreen(null);
        if (!mc.player.isAlive()) { release(mc); return 0; }
        if (!mc.player.isUsingItem()) {
            for (var sword : new net.minecraft.world.item.Item[]{Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD})
                if (ConquestSurvivalPilot.select(mc, sword)) break;
            if (mc.player.getFoodData().getFoodLevel() <= 18 && mc.player.getOffhandItem().is(Items.COOKED_BEEF))
                mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
        }
        mc.options.keyUse.setDown(mc.player.isUsingItem());
        // 原版 AI 的远程与游走单位不会走近节点；久未出手就离开节点追击，否则这一波永远结束不了。
        if (prelude > 0) lastAttack = ticks;
        if (prelude == 0 && !mc.player.isUsingItem() && (chasing || ticks - lastAttack > STALL_TICKS)) {
            LivingEntity stray = nearestUnit(mc, null, Double.MAX_VALUE);
            if (stray != null) {
                chasing = true;
                move(mc, stray.position().add(0, stray.getBbHeight() * 0.55, 0), true);
                mc.options.keySprint.setDown(true);
                mc.options.keyJump.setDown(mc.player.horizontalCollision);
                boolean reach = mc.player.canInteractWithEntity(stray, 0) && mc.player.hasLineOfSight(stray)
                        && mc.player.getAttackStrengthScale(0.5F) >= 0.95F;
                if (reach) { mc.gameMode.attack(mc.player, stray); mc.player.swing(InteractionHand.MAIN_HAND); return 1; }
                return 0;
            }
            if (chasing) { chasing = false; lastAttack = ticks; transferring = true; navigator.accept(null); release(mc); }
        }
        Vec3 arrival = layout.arrival(front);
        if (lastFront != front) { lastFront = front; transferring = true; navigator.accept(null); }
        if (mc.player.position().distanceToSqr(arrival) <= 16) transferring = false;
        if (mc.player.position().distanceToSqr(arrival) > 144) transferring = true;
        if (mc.player.getY() < arrival.y - 0.45) transferring = true;
        if (transferring) {
            int closest = 0;
            for (int i = 1; i < 5; i++) if (mc.player.position().distanceToSqr(layout.arrival(i))
                    < mc.player.position().distanceToSqr(layout.arrival(closest))) closest = i;
            if (mc.player.position().distanceToSqr(layout.arrival(closest)) <= 35.9) {
                release(mc);
                navigator.accept(null);
                if (ticks - travelAt > 60) { send(ConquestActionPacket.Action.TRAVEL, front); travelAt = ticks; }
            } else {
                if (navigator.idle()) {
                    // 击退腾空时没有可步行的起点，先落地再规划返程，避免把瞬时位置判成断路。
                    release(mc);
                    if (!mc.player.onGround()) return 0;
                    var path = ConquestSurvivalPilot.path(mc.level, mc.player.blockPosition(), layout.node(closest), false);
                    if (path == null) {
                        if (++pathFailures > 15 && ticks - travelAt > 60) {
                            send(ConquestActionPacket.Action.TRAVEL, front);
                            travelAt = ticks;
                        }
                        if (pathFailures > PATH_RETRIES) throw new IllegalStateException("无法回到核心通行节点：" + mc.player.position() + " → " + layout.node(closest));
                        return 0;
                    }
                    pathFailures = 0;
                    navigator.accept(new ConquestSurvivalPilot.Plan(path, null));
                }
                navigator.tick(mc);
            }
            return 0;
        }
        LivingEntity target = nearestUnit(mc, arrival, 24 * 24);
        if (prelude == 0 && ticks - lastAttack > 70 && ticks - travelAt > 70
                && (mc.player.horizontalCollision || (target != null && !mc.player.hasLineOfSight(target)))) {
            release(mc);
            send(ConquestActionPacket.Action.TRAVEL, front);
            travelAt = ticks;
            return 0;
        }
        Vec3 stance = stance(mc, arrival, target);
        Vec3 offset = mc.player.position().subtract(arrival);
        if (Math.max(Math.abs(offset.x), Math.abs(offset.z)) > 3.4 || target == null) {
            move(mc, stance, false); mc.options.keyAttack.setDown(false); return 0;
        }
        if (com.arsenalgraft.api.LocalText.keyOf(target.getCustomName()).endsWith(".charging")) {
            if (dodgePoint == null) dodgePoint = escape(mc, arrival, target);
            move(mc, dodgePoint, false);
            mc.options.keySprint.setDown(true); mc.options.keyAttack.setDown(false);
            return 0;
        }
        dodgePoint = null;
        move(mc, target.position().add(0, target.getBbHeight() * 0.55, 0), true);
        steer(mc, stance);
        if (mc.player.isUsingItem()) { mc.options.keyAttack.setDown(false); return 0; }
        mc.options.keyAttack.setDown(true);
        if (mc.player.canInteractWithEntity(target, 0) && mc.player.hasLineOfSight(target) && mc.player.getAttackStrengthScale(0.5F) >= 0.95F) {
            mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND); lastAttack = ticks; return 1;
        }
        return 0;
    }

    static boolean isConquestHostile(LivingEntity living) {
        if (living == null || !living.isAlive() || !living.hasCustomName()) return false;
        if (living instanceof net.minecraft.world.entity.player.Player
                || living instanceof com.arsenalgraft.entity.BodyHostEntity
                || living instanceof net.minecraft.world.entity.decoration.ArmorStand) return false;
        String name = living.getCustomName().getString();
        return name.startsWith("◆") || name.startsWith("★") || name.startsWith("[")
                || name.startsWith("维度") || name.startsWith("反抗")
                || name.startsWith("Dimension ") || name.startsWith("Resistance ");
    }

    static boolean isConquestBlocker(LivingEntity living) {
        return isConquestHostile(living) && living.getCustomName().getString().startsWith("◆");
    }

    private static LivingEntity nearestUnit(Minecraft mc, Vec3 around, double radiusSqr) {
        LivingEntity nearest = null;
        boolean nearestIsBlocker = false;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !isConquestHostile(living)) continue;
            if (around != null && living.position().distanceToSqr(around) > radiusSqr) continue;
            boolean blocker = isConquestBlocker(living);
            if (nearest == null
                    || (blocker && !nearestIsBlocker)
                    || (blocker == nearestIsBlocker && mc.player.distanceToSqr(entity) < mc.player.distanceToSqr(nearest))) {
                nearest = living;
                nearestIsBlocker = blocker;
            }
        }
        return nearest;
    }

    private static Vec3 stance(Minecraft mc, Vec3 node, LivingEntity target) {
        Vec3 best = node;
        double score = Double.MAX_VALUE;
        for (double x : new double[]{-3.25, 0, 3.25}) for (double z : new double[]{-3.25, 0, 3.25}) {
            if (x == 0 && z == 0) continue;
            Vec3 at = node.add(x, 0, z);
            if (!canStand(mc, at)) continue;
            double candidate = mc.player.position().distanceToSqr(at) * 0.4
                    + (target == null ? 0 : target.position().distanceToSqr(at));
            if (candidate < score) { score = candidate; best = at; }
        }
        return best;
    }

    private static boolean canStand(Minecraft mc, Vec3 at) {
        // 高层节点中央接入斜坡，只有头顶净空不代表脚下仍与平台同高。
        var floor = net.minecraft.core.BlockPos.containing(at.add(0, -0.2, 0));
        return mc.level.getBlockState(floor).isFaceSturdy(mc.level, floor, net.minecraft.core.Direction.UP)
                && mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(at.subtract(mc.player.position())));
    }

    private static void steer(Minecraft mc, Vec3 at) {
        // 迎战位置留在节点三格以外；把重击落点引离核心，同时保留对敌瞄准。
        Vec3 delta = at.subtract(mc.player.position());
        double yaw = Math.toRadians(mc.player.getYRot());
        double forward = -Math.sin(yaw) * delta.x + Math.cos(yaw) * delta.z;
        double left = Math.cos(yaw) * delta.x + Math.sin(yaw) * delta.z;
        mc.options.keyUp.setDown(forward > 0.08); mc.options.keyDown.setDown(forward < -0.08);
        mc.options.keyLeft.setDown(left > 0.08); mc.options.keyRight.setDown(left < -0.08);
        mc.options.keySprint.setDown(false);
    }

    private static Vec3 escape(Minecraft mc, Vec3 node, LivingEntity target) {
        Vec3 from = mc.player.position();
        Vec3 best = node;
        double score = -1;
        for (double x : new double[]{-3.25, 0, 3.25}) for (double z : new double[]{-3.25, 0, 3.25}) {
            if (x == 0 && z == 0) continue;
            Vec3 at = node.add(x, 0, z);
            if (!canStand(mc, at)) continue;
            if (target.getBoundingBox().inflate(0.35).clip(from.add(0, 0.5, 0), at.add(0, 0.5, 0)).isPresent()) continue;
            double candidate = from.distanceToSqr(at);
            if (candidate > score) { score = candidate; best = at; }
        }
        return best;
    }

    private static void move(Minecraft mc, Vec3 target, boolean aim) {
        Vec3 delta = target.subtract(aim ? mc.player.getEyePosition() : mc.player.position());
        mc.player.setYRot((float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90));
        mc.player.setXRot(aim ? (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))) : 0);
        mc.options.keyUp.setDown(delta.horizontalDistanceSqr() > 0.01);
        mc.options.keyDown.setDown(false);
        mc.options.keySprint.setDown(delta.horizontalDistanceSqr() > 25);
        // 前线是平面；碰到围挡继续跳会爬上装饰构件并翻出平台，返程台阶交给 navigator。
        mc.options.keyJump.setDown(false);
        mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false);
    }

    private static void send(ConquestActionPacket.Action action, int value) {
        PacketDistributor.sendToServer(ConquestActionPacket.of(action, value));
    }

    static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false); mc.options.keyAttack.setDown(false); mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keySprint.setDown(false); mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false);
    }

}
