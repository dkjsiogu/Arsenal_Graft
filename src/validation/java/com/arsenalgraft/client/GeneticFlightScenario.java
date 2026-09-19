package com.arsenalgraft.client;

import com.arsenalgraft.body.genetic.GeneticCombat;
import com.arsenalgraft.body.genetic.GeneticMovement;
import com.arsenalgraft.capability.ArsenalCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import static com.arsenalgraft.client.GeneticScenario.*;

/** 实际服务器位移、边界碰撞、食物耗尽与基因权限生命周期的观测。 */
final class GeneticFlightScenario {
    private static final ResourceLocation EXTERNAL = ResourceLocation.parse("validation:external_flight");
    private static final List<Vec3> MOTION = new ArrayList<>();
    private static final List<Vec3> CLIENT_MOTION = Collections.synchronizedList(new ArrayList<>());
    private static Vec3 clientPrevious;
    private static Vec3 origin, previous;
    private static long began;
    private static int wallX, ceilingY;
    private static float frozenDebt, savedDebt, savedFood;
    private static float bodyMaximum, bodyArmor;
    private static int savedSteak;
    private static ServerPlayer prior;
    private static boolean logoutReset, loginReset;
    private static final LinkedHashMap<String, UUID> SAVED_IDS = new LinkedHashMap<>();

    private GeneticFlightScenario() {}

    static void sample(ServerPlayer player) {
        if (previous != null && player.isAlive()) {
            if (MOTION.size() < 2000) MOTION.add(player.position().subtract(previous));
            previous = player.position();
        }
    }

    static String measure(ServerPlayer player) {
        origin = previous = player.position(); began = player.level().getGameTime(); MOTION.clear();
        synchronized (CLIENT_MOTION) { CLIENT_MOTION.clear(); clientPrevious = null; }
        return null;
    }

    static void sampleClient(net.minecraft.world.entity.player.Player player) {
        synchronized (CLIENT_MOTION) {
            if (clientPrevious != null && CLIENT_MOTION.size() < 2000) CLIENT_MOTION.add(player.position().subtract(clientPrevious));
            clientPrevious = player.position();
        }
    }

    static String airborne(ServerPlayer player) {
        if (!player.getAbilities().flying || player.getY() < 141) return "WAIT";
        check("real_takeoff", GeneticMovement.controlsFlight(player) && !player.getAbilities().mayfly
                && foodEnergy(player) < food, "正常双击跳跃进入基因飞行并消耗体力");
        return measure(player);
    }

    static String accelerated(ServerPlayer player) {
        if (player.level().getGameTime() - began < 24) return "WAIT";
        double speed;
        synchronized (CLIENT_MOTION) { speed = CLIENT_MOTION.stream().mapToDouble(Vec3::length).max().orElse(0); }
        double batch = MOTION.stream().mapToDouble(Vec3::length).max().orElse(0);
        check("flight_acceleration", CLIENT_MOTION.size() >= 16 && player.position().distanceTo(origin) > 8 && speed > 0.65 && speed < 1.15,
                "客户端真实逐 tick 最大位移 " + speed + "，服务端收包批次最大位移 " + batch + "，总位移 " + player.position().distanceTo(origin));
        check("flight_cost", gene(player, INERTIA).debt() > 0 && foodEnergy(player) < food, "持续高速飞行有代谢与食物消耗");
        return measure(player);
    }

    static String turned(ServerPlayer player) {
        if (player.level().getGameTime() - began < 10) return "WAIT";
        check("turning_inertia", MOTION.stream().anyMatch(v -> v.x > 0.05 && v.z > 0.4)
                        && player.getX() > origin.x + 0.5,
                "向东转头后逐步转弯，仍保留原南向惯性");
        return null;
    }

    static String hovered(ServerPlayer player) {
        check("brake_hover", player.getAbilities().flying && GeneticCombat.speed(player) < 0.06 && player.getY() > 142,
                "潜行与跳跃急停悬停，真实速度 " + GeneticCombat.speed(player));
        return null;
    }

    static String collisionSetup(ServerPlayer player) {
        origin = player.position();
        targetId = target(player, origin.add(10, 0, 0), "飞行撞击靶").getUUID();
        friendId = target(player, origin.add(5, 0, 0), "航线队友").getUUID();
        var team = player.getScoreboard().addPlayerTeam("genetic_air"); team.setAllowFriendlyFire(false);
        player.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        player.getScoreboard().addPlayerToTeam(entity(player, friendId).getScoreboardName(), team);
        HITS.clear();
        return null;
    }

    static String collided(ServerPlayer player) {
        if (entity(player, targetId).getHealth() == entity(player, targetId).getMaxHealth()) return "WAIT";
        check("real_collision", !HITS.isEmpty() && HITS.getFirst() >= 168 && player.position().distanceTo(origin) > 7,
                "真实加速飞行扫掠到敌人，产生冲击 " + HITS);
        check("flight_friend_safe", entity(player, friendId).getHealth() == entity(player, friendId).getMaxHealth(), "高速经过队友没有附加碰撞伤害");
        return null;
    }

    static String wallSetup(ServerPlayer player) {
        entity(player, targetId).discard(); entity(player, friendId).discard();
        player.getScoreboard().removePlayerTeam(player.getScoreboard().getPlayerTeam("genetic_air"));
        origin = player.position(); wallX = (int) Math.ceil(origin.x + 8);
        for (BlockPos pos : BlockPos.betweenClosed(wallX, 139, (int) origin.z - 3, wallX, (int) origin.y + 4, (int) origin.z + 3))
            player.serverLevel().setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        targetId = target(player, new Vec3(wallX + 2, origin.y, origin.z), "飞行墙后靶").getUUID();
        return null;
    }

    static String wallStopped(ServerPlayer player) {
        check("physical_wall_collision", player.getX() <= wallX - 0.29 && player.getX() > wallX - 0.4,
                "飞行动力学交给原版实体碰撞，墙面处停止：x=" + player.getX() + "，wall=" + wallX);
        check("no_wall_damage", entity(player, targetId).getHealth() == entity(player, targetId).getMaxHealth()
                        && player.level().getBlockState(new BlockPos(wallX, (int) origin.y, (int) origin.z)).is(Blocks.STONE_BRICKS),
                "撞墙不隔墙击敌，也不毁坏地形");
        entity(player, targetId).discard();
        for (BlockPos pos : BlockPos.betweenClosed(wallX, 139, (int) origin.z - 3, wallX, (int) origin.y + 4, (int) origin.z + 3))
            player.serverLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        ceilingY = (int) Math.ceil(player.getY() + 4);
        origin = player.position();
        for (BlockPos pos : BlockPos.betweenClosed((int) origin.x - 3, ceilingY, (int) origin.z - 3,
                (int) origin.x + 3, ceilingY, (int) origin.z + 3)) player.serverLevel().setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        return null;
    }

    static String ceilingStopped(ServerPlayer player) {
        double top = player.getBoundingBox().maxY;
        check("low_ceiling", top <= ceilingY + 0.01 && top > ceilingY - 0.1, "真实向上飞行被低顶截住，顶面=" + top + "，低顶=" + ceilingY);
        for (BlockPos pos : BlockPos.betweenClosed((int) origin.x - 3, ceilingY, (int) origin.z - 3,
                (int) origin.x + 3, ceilingY, (int) origin.z + 3)) player.serverLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        targetId = target(player, new Vec3(player.getX() + 1.5, 140, player.getZ()), "落地震荡靶").getUUID();
        HITS.clear();
        return null;
    }

    static String landed(ServerPlayer player) {
        if (!player.onGround()) return "WAIT";
        check("landing_impact", entity(player, targetId).getHealth() < entity(player, targetId).getMaxHealth()
                        && !HITS.isEmpty() && !player.getAbilities().flying,
                "普通双击退出飞行后真实落地，触发近地冲击 " + HITS);
        previous = null;
        return null;
    }

    static String fatigued(ServerPlayer player) {
        if (!gene(player, INERTIA).fatigued() || player.mayFly()) return "WAIT";
        check("flight_exhaustion", !player.getAbilities().flying && gene(player, INERTIA).debt() > 90,
                "持续实际飞行耗尽代谢后自动撤销飞行，债务=" + gene(player, INERTIA).debt());
        entity(player, targetId).discard();
        return null;
    }

    static String hunger(ServerPlayer player) {
        if (!player.onGround()) return "WAIT";
        player.getFoodData().setFoodLevel(6); player.getFoodData().setSaturation(0);
        player.hurt(player.damageSources().generic(), player.getMaxHealth() * 0.2f);
        frozenDebt = gene(player, INERTIA).debt(); health = player.getHealth(); began = player.level().getGameTime();
        savedSteak = player.getInventory().getItem(1).getCount();
        return null;
    }

    static String hungryStopped(ServerPlayer player) {
        if (player.level().getGameTime() - began < 40) return "WAIT";
        check("hunger_stops_gene", !player.mayFly() && player.getHealth() == health && gene(player, INERTIA).debt() == frozenDebt,
                "饥饿值 6 时不回血、不恢复代谢，也不能飞行");
        return null;
    }

    static String ate(ServerPlayer player) {
        if (player.getFoodData().getFoodLevel() <= 6) return "WAIT";
        check("real_food", player.getInventory().getItem(1).getCount() < savedSteak && gene(player, INERTIA).debt() < frozenDebt,
                "客户端真实食用熟牛肉，体力和代谢恢复重新开始");
        return null;
    }

    static String recovered(ServerPlayer player) {
        if (gene(player, INERTIA).fatigued()) return "WAIT";
        check("real_fatigue_recovery", gene(player, INERTIA).debt() <= 35 && player.mayFly(), "正常休息到债务 35 后恢复能力");
        return null;
    }

    static String disabled(ServerPlayer player) {
        if (mod(player, INERTIA).isActive()) return "WAIT";
        check("deactivation_release", !player.mayFly() && !player.getAbilities().flying
                        && !player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(GeneticMovement.FLIGHT),
                "正式停用立即收回基因飞行和临时属性");
        frozenDebt = gene(player, INERTIA).debt();
        GeneticMovement.update(player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT), EXTERNAL, 1, AttributeModifier.Operation.ADD_VALUE);
        GeneticMovement.update(player.getAttribute(Attributes.MOVEMENT_SPEED), EXTERNAL, 0.02, AttributeModifier.Operation.ADD_VALUE);
        return null;
    }

    static String stowed(ServerPlayer player) {
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (mod(player, INERTIA) != null) return "WAIT";
        var stored = data.getOwnedModification(MODS.get(INERTIA));
        check("stowed_same_instance", stored != null && data.getStoredModifications().stream().filter(mod -> mod.getSlotId().equals(stored.getSlotId())).count() == 1
                        && ((com.arsenalgraft.component.impl.GeneticComponent) stored.getComponent("genetic")).debt() == frozenDebt,
                "卸载移动原实例，代谢债务不重置");
        check("external_sources_preserved", player.mayFly() && player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(EXTERNAL)
                        && Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.12) < 0.0001,
                "外部飞行与移动来源仍保留");
        GeneticMovement.update(player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT), EXTERNAL, 0, AttributeModifier.Operation.ADD_VALUE);
        GeneticMovement.update(player.getAttribute(Attributes.MOVEMENT_SPEED), EXTERNAL, 0, AttributeModifier.Operation.ADD_VALUE);
        return null;
    }

    static String equipped(ServerPlayer player) {
        var mod = mod(player, INERTIA);
        if (mod == null) return "WAIT";
        check("equip_preserves_disabled", !mod.isActive() && !player.mayFly() && gene(player, INERTIA).debt() == frozenDebt,
                "重新装入相同二级实例仍停用，尚未开始恢复债务");
        return null;
    }

    static String kill(ServerPlayer player) {
        prior = player;
        bodyMaximum = player.getMaxHealth(); bodyArmor = (float) player.getAttributeValue(Attributes.ARMOR);
        player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
        return null;
    }

    static String dead(ServerPlayer player) {
        check("death_release", !prior.isAlive() && !prior.mayFly() && !prior.getAbilities().flying, "真实死亡回收旧身体的飞行权限");
        return null;
    }

    static String respawned(ServerPlayer player) {
        if (!player.isAlive() || player == prior) return "WAIT";
        check("respawn_instance", mod(player, INERTIA) != null && mod(player, INERTIA).getLevel() == 2
                && !player.getAbilities().flying && player.mayFly(), "新身体保留原实例与等级，重新判断飞行权限且不自动起飞");
        check("respawn_passive_attributes", Math.abs(player.getMaxHealth() - bodyMaximum) < 0.1
                        && player.getAttributeValue(Attributes.ARMOR) >= bodyArmor,
                "新身体的表皮生命上限与护甲真实恢复，生命上限 " + bodyMaximum + " → " + player.getMaxHealth());
        return null;
    }

    static String save(ServerPlayer player) {
        if (!player.getAbilities().flying || GeneticCombat.speed(player) < 0.65) return "WAIT";
        prior = player; savedDebt = gene(player, INERTIA).debt(); savedFood = foodEnergy(player);
        SAVED_IDS.putAll(MODS);
        check("save_airborne", savedDebt > 0, "高速飞行中带真实代谢余额退出世界，债务=" + savedDebt + "，速度=" + GeneticCombat.speed(player));
        return null;
    }

    static void logout(ServerPlayer player) {
        if (SAVED_IDS.isEmpty() || player != prior) return;
        logoutReset = GeneticCombat.speed(player) == 0;
    }

    static void login(ServerPlayer player) {
        if (SAVED_IDS.isEmpty() || player == prior) return;
        loginReset = GeneticCombat.speed(player) == 0;
    }

    static String reopened(ServerPlayer player) {
        check("logout_old_entity", prior != player && !prior.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(GeneticMovement.FLIGHT), "旧会话身体已释放基因飞行来源");
        for (var entry : SAVED_IDS.entrySet()) check("reload_" + entry.getKey(), mod(player, entry.getKey()) != null
                && mod(player, entry.getKey()).getSlotId().equals(entry.getValue()), "重开后仍只有原改造实例");
        check("reload_metabolism", Math.abs(gene(player, INERTIA).debt() - savedDebt) < 5
                && foodEnergy(player) <= savedFood + 0.01, "关闭重开保留食物与代谢，只允许在线 tick 正常推进");
        check("reload_passive_attributes", Math.abs(player.getMaxHealth() - bodyMaximum) < 0.1
                        && player.getAttributeValue(Attributes.ARMOR) >= bodyArmor,
                "重开保留被动属性且不会重复叠加，生命上限 " + player.getMaxHealth());
        check("reload_motion", logoutReset && loginReset,
                "高速冲击历史在登出时清空，登录首 tick 前仍为空；后续正常运动重新采样，当前速度="
                        + GeneticCombat.speed(player) + "，原版速度向量=" + player.getDeltaMovement());
        return null;
    }
}
