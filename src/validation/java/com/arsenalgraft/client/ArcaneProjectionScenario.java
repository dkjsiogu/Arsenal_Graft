package com.arsenalgraft.client;

import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.magic.ArcaneRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.arsenalgraft.client.ArcaneArtsScenario.*;

/** 法身的真实移动、共享施法、受击与生命周期观测，不制造玩家或复制改造库存。 */
final class ArcaneProjectionScenario {
    static Vec3 ownerStart, projectionStart;
    static volatile Vec3 guardAim;
    private static BlockPos cage;
    private static UUID priorityTarget, ordinaryTarget, projectionId;
    private static boolean priorityTracking, priorityObserved, combat, shared, retaliated, returning;
    private static boolean saving, loggedOutClean, loadedClean;
    private static int peak, logoutCooldown, loginCooldown;
    private static float projectionHealth, leastHealth, playerMaxHealth;
    private static long combatStarted;
    private static double combatMana;
    private static List<String> inventory;
    private static Set<UUID> originals;

    private ArcaneProjectionScenario() {}

    static void captureInventory(ServerPlayer player) {
        inventory = player.getInventory().items.stream().map(Object::toString).toList();
        originals = new HashSet<>(MODS.values());
        peak = 0;
    }

    static void sample(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        peak = Math.max(peak, player.serverLevel().getEntitiesOfClass(ArcaneIncarnationEntity.class,
                player.getBoundingBox().inflate(128), value -> value.ownerId().equals(player.getUUID())).size());
        if (projection == null) return;
        if (priorityTracking && projection.getTarget() != null)
            priorityObserved |= projection.getTarget().getUUID().equals(priorityTarget);
        if (cage != null) returning |= projection.command() == ArcaneIncarnationEntity.Command.RETURN;
        if (!combat) return;
        leastHealth = Math.min(leastHealth, projection.getHealth());
        shared |= art(player, CAT).cooldown() > 0 && projection.castingTicks() > 0;
        var enemy = entity(player, targetId);
        retaliated |= enemy instanceof Mob mob && mob.getTarget() == projection;
    }

    static String ready(ServerPlayer player) {
        if (!art(player, INC).ready() || ArcaneRuntime.projection(player.getUUID()) != null) return "WAIT";
        ArcaneEnergy.setCurrent(player, ArcaneEnergy.max(player));
        mana = ArcaneEnergy.current(player); ownerStart = player.position();
        return null;
    }

    static String summoned(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.tickCount < 3) return "WAIT";
        projectionStart = projection.position(); projectionId = projection.getUUID();
        check("summon_source", projection.sourceId().equals(MODS.get(INC)) && projection.ownerId().equals(player.getUUID()),
                "法身引用本体原实例与拥有者");
        double spent = mana - ArcaneEnergy.current(player);
        check("summon_cost", spent >= art(player, INC).mana() && spent <= art(player, INC).mana() + 12,
                "召唤扣费及实际经过的维护消耗 " + spent);
        unchanged(player, "summoned");
        return null;
    }

    static String recalled(ServerPlayer player) {
        if (ArcaneRuntime.projection(player.getUUID()) != null) return "WAIT";
        check("unique_projection", peak == 1, "重复施法触发回归，法身活动峰值始终为一");
        unchanged(player, "recalled");
        return null;
    }

    static String followed(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.distanceToSqr(player) > 16) return "WAIT";
        check("real_follow", player.position().distanceTo(ownerStart) > 6 && projection.position().distanceTo(projectionStart) > 4,
                "玩家真实按键移动，法身寻路跟随 " + projectionStart + " → " + projection.position());
        guardAim = player.position().add(7, -0.01, 0);
        return null;
    }

    static String guarded(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.command() != ArcaneIncarnationEntity.Command.GUARD
                || projection.position().distanceToSqr(Vec3.atBottomCenterOf(projection.guardPosition())) > 4) return "WAIT";
        check("real_guard", projection.guardPosition().distToCenterSqr(guardAim) < 3,
                "服务端从视线确定守点，法身实际走到 " + projection.guardPosition());
        return null;
    }

    static String stayed(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        check("guard_stays", projection != null && projection.command() == ArcaneIncarnationEntity.Command.GUARD
                        && projection.distanceToSqr(player) > 64
                        && projection.position().distanceToSqr(Vec3.atBottomCenterOf(projection.guardPosition())) < 4,
                "玩家继续移动，法身留守原点");
        return null;
    }

    static String following(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.command() != ArcaneIncarnationEntity.Command.FOLLOW || projection.distanceToSqr(player) > 16) return "WAIT";
        check("follow_command", true, "面板跟随指令令法身从守点返回本体附近");
        return null;
    }

    static String priorityFixture(ServerPlayer player) {
        player.teleportTo(player.serverLevel(), 0.5, 140, 0.5, 0, 0);
        ordinaryTarget = target(player, new Vec3(3.5, 140, 10.5), "普通敌人", false).getUUID();
        priorityTarget = target(player, new Vec3(0.5, 140, 18.5), "镇守敌人", false).getUUID();
        entity(player, priorityTarget).getPersistentData().putUUID("ConquestBattle", UUID.randomUUID());
        priorityTracking = true; priorityObserved = false;
        return null;
    }

    static String priority(ServerPlayer player) {
        if (!priorityObserved) return "WAIT";
        check("conquest_priority", true, "法身在更近普通敌人与远处镇守敌人之间选择镇守目标");
        priorityTracking = false;
        entity(player, priorityTarget).discard(); entity(player, ordinaryTarget).discard();
        return null;
    }

    static String combatFixture(ServerPlayer player) {
        if (!art(player, CAT).ready() || !spells(player).isEmpty()) return "WAIT";
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null) throw new IllegalStateException("战斗前法身丢失");
        ArcaneEnergy.setCurrent(player, ArcaneEnergy.max(player));
        combatMana = ArcaneEnergy.current(player); projectionHealth = projection.getHealth(); leastHealth = projectionHealth;
        targetId = target(player, projection.position().add(4, 0, 0), "真实仇恨与承伤敌人", true).getUUID();
        combat = true; shared = false; retaliated = false; combatStarted = player.level().getGameTime(); HITS.clear();
        return null;
    }

    static String sharedCast(ServerPlayer player) {
        if (!shared) return "WAIT";
        check("shared_cooldown", art(player, CAT).cooldown() > 0 && spells(player).stream()
                        .anyMatch(spell -> spell.sourceId().equals(MODS.get(CAT))), "法身施法使本体原术式组件进入同一恢复期");
        check("shared_energy", combatMana - ArcaneEnergy.current(player) >= art(player, CAT).mana(),
                "法身真实消费本体魔能，余额 " + ArcaneEnergy.current(player));
        return null;
    }

    static String fought(ServerPlayer player) {
        if (player.level().getGameTime() - combatStarted < 100 || !retaliated || leastHealth >= projectionHealth || HITS.isEmpty()) return "WAIT";
        check("projection_real_damage", !HITS.isEmpty(), "法身真实施法伤害 " + HITS);
        check("projection_aggro_damage", retaliated && leastHealth < projectionHealth,
                "敌人实际转向法身并近战命中，法身生命 " + projectionHealth + " → " + leastHealth);
        unchanged(player, "combat"); combat = false;
        return null;
    }

    static String focus(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.command() != ArcaneIncarnationEntity.Command.FOCUS || projection.getTarget() == null) return "WAIT";
        check("focus_command", projection.getTarget().getUUID().equals(targetId),
                "客户端集火指令选中服务端视线敌人");
        entity(player, targetId).discard(); targetId = null;
        return null;
    }

    static String focusFixture(ServerPlayer player) {
        var target = (Mob) entity(player, targetId);
        target.goalSelector.removeAllGoals(goal -> true);
        target.targetSelector.removeAllGoals(goal -> true);
        target.getNavigation().stop(); target.setTarget(null);
        target.setPos(6.5, 140, 8.5); target.setDeltaMovement(Vec3.ZERO);
        check("focus_fixture", true, "已完成真实承伤后，将同一敌人移至独立射线并暂停自主寻敌，单独核对面板集火");
        return null;
    }

    static String targetLost(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.command() != ArcaneIncarnationEntity.Command.FOLLOW) return "WAIT";
        check("target_loss", projection.getTarget() == null, "指定目标移除后回到跟随状态");
        return null;
    }

    static String drain(ServerPlayer player) {
        ArcaneEnergy.setCurrent(player, 0); began = player.level().getGameTime();
        return null;
    }

    static String starved(ServerPlayer player) {
        if (ArcaneRuntime.projection(player.getUUID()) != null) return "WAIT";
        check("no_energy_cleanup", player.level().getGameTime() - began >= 80 && ArcaneEnergy.current(player) == 0,
                "持续无法支付维护费，法身消散");
        unchanged(player, "starved");
        return null;
    }

    static String cageFixture(ServerPlayer player) {
        var projection = ArcaneRuntime.projection(player.getUUID());
        cage = projection.blockPosition(); returning = false;
        for (BlockPos pos : BlockPos.betweenClosed(cage.offset(-1, 0, -1), cage.offset(1, 3, 1)))
            if (pos.getX() != cage.getX() || pos.getZ() != cage.getZ()) player.serverLevel().setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        player.teleportTo(player.serverLevel(), cage.getX() + 10.5, 140, cage.getZ() + 0.5, 0, 0);
        guardAim = player.position().add(0, -0.01, 4);
        return null;
    }

    static String blocked(ServerPlayer player) {
        if (ArcaneRuntime.projection(player.getUUID()) != null) return "WAIT";
        check("no_path_cleanup", returning, "真实封闭地形无法通行，先回归再消散");
        for (BlockPos pos : BlockPos.betweenClosed(cage.offset(-1, 0, -1), cage.offset(1, 3, 1)))
            player.serverLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        cage = null;
        player.teleportTo(player.serverLevel(), 0.5, 140, 0.5, 0, 0);
        return null;
    }

    static String disabled(ServerPlayer player) {
        if (mod(player, INC).isActive()) return "WAIT";
        check("disabled_cleanup", ArcaneRuntime.projection(player.getUUID()) == null && art(player, INC).cooldown() > 0,
                "停用立即清理法身并保留恢复期");
        return null;
    }

    static String stowed(ServerPlayer player) {
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.getModification(MODS.get(INC)) != null) return "WAIT";
        check("stowed_original", data.getStoredModifications().stream().anyMatch(mod -> mod.getSlotId().equals(MODS.get(INC)))
                && art(player, INC).cooldown() > 0, "卸载保存原 UUID 与剩余恢复期");
        unchanged(player, "stowed");
        return null;
    }

    static String equipped(ServerPlayer player) {
        if (player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(MODS.get(INC)) == null) return "WAIT";
        check("equipped_original", !mod(player, INC).isActive() && art(player, INC).cooldown() > 0,
                "重新装备同一停用实例，未刷新冷却或自动召唤");
        unchanged(player, "equipped");
        return null;
    }

    static String dimension(ServerPlayer player) {
        var level = player.server.getLevel(Level.NETHER);
        for (BlockPos pos : BlockPos.betweenClosed(0, 139, 0, 2, 142, 2))
            level.setBlock(pos, pos.getY() == 139 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        player.teleportTo(level, 1.5, 140, 1.5, 0, 0);
        return null;
    }

    static String dimensionClean(ServerPlayer player) {
        if (player.level().dimension() != Level.NETHER) return "WAIT";
        check("dimension_cleanup", ArcaneRuntime.projection(player.getUUID()) == null && ArcaneRuntime.activeSpells(player.getUUID()) == 0,
                "真实维度切换清理原维度法身与活动术式");
        player.teleportTo(player.server.overworld(), 0.5, 140, 0.5, 0, 0);
        return null;
    }

    static String kill(ServerPlayer player) {
        playerMaxHealth = player.getMaxHealth();
        player.hurt(player.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
        return null;
    }

    static String dead(ServerPlayer player) {
        if (player.isAlive()) return "WAIT";
        check("death_cleanup", ArcaneRuntime.projection(player.getUUID()) == null && ArcaneRuntime.activeSpells(player.getUUID()) == 0,
                "实际死亡清理法身和所有术式");
        return null;
    }

    static String respawned(ServerPlayer player) {
        if (!player.isAlive()) return "WAIT";
        check("respawn_attributes", player.getMaxHealth() == playerMaxHealth, "死亡重生保留激活属性 " + playerMaxHealth);
        unchanged(player, "respawned");
        return null;
    }

    static String save(ServerPlayer player) {
        check("active_before_save", ArcaneRuntime.projection(player.getUUID()) != null && art(player, INC).cooldown() > 0,
                "在真实法身活动与恢复期间退出");
        saving = true; return null;
    }

    static void logout(ServerPlayer player) {
        if (!saving) return;
        loggedOutClean = ArcaneRuntime.projection(player.getUUID()) == null && ArcaneRuntime.activeSpells(player.getUUID()) == 0;
        logoutCooldown = art(player, INC).cooldown();
    }

    static void login(ServerPlayer player) {
        if (!saving) return;
        loadedClean = ArcaneRuntime.projection(player.getUUID()) == null && ArcaneRuntime.activeSpells(player.getUUID()) == 0;
        loginCooldown = art(player, INC).cooldown();
    }

    static String reopened(ServerPlayer player) {
        check("logout_cleanup", loggedOutClean && loadedClean && ArcaneRuntime.projection(player.getUUID()) == null, "退出后清理活动实体，重开未恢复副本");
        check("reopen_cooldown", logoutCooldown > 0 && loginCooldown == logoutCooldown,
                "原实例恢复期保存到 NBT，登录首 tick 前 " + logoutCooldown + " → " + loginCooldown);
        check("reopen_attributes", player.getMaxHealth() == playerMaxHealth, "重开保留激活属性");
        unchanged(player, "reopened");
        return null;
    }

    private static void unchanged(ServerPlayer player, String suffix) {
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        var ids = new HashSet<UUID>();
        data.getAllModifications().forEach(mod -> ids.add(mod.getSlotId()));
        data.getStoredModifications().forEach(mod -> ids.add(mod.getSlotId()));
        check("no_duplicate_" + suffix, ids.equals(originals)
                        && data.getAllModifications().size() + data.getStoredModifications().size() == originals.size()
                        && player.getInventory().items.stream().map(Object::toString).toList().equals(inventory),
                "原改造 UUID 集合、实例数量和真实物品逐槽保持一致");
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection != null) {
            boolean empty = true;
            for (var stack : projection.getAllSlots()) empty &= stack.isEmpty();
            check("no_equipment_" + suffix, empty, "法身所有槽位没有实物装备");
        }
    }
}
