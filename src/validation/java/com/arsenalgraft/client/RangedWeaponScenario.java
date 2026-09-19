package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.entity.GuidedMissileEntity;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 机械武装的显式生存靶场，安装、装载和操作均由正式客户端路径完成。 */
final class RangedWeaponScenario {
    static final String[] INSTALL = {"aether_phase_engine", "arc_capacitor_bank", "thermal_boiler_core",
            "mechanical_arm", "focused_beam_cannon", "shoulder_missile_pod", "cooling_module"};
    static final Map<String, UUID> MODS = new ConcurrentHashMap<>();
    static final Map<UUID, GuidedMissileEntity> MISSILES = new ConcurrentHashMap<>();
    static final List<Float> DAMAGE = new ArrayList<>();
    static UUID targetId, friendId, intercepted;
    private static Map<ResourceLocation, Long> beforePayment;
    private static float health;
    private static int armWear, savedAmmo, savedCooldown;
    private static ItemStack savedArm;
    private static Map<String, UUID> savedIds;

    private RangedWeaponScenario() {}

    static String setup(ServerPlayer player) {
        var level = player.serverLevel();
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        for (BlockPos pos : BlockPos.betweenClosed(-8, 88, -6, 8, 94, 30))
            level.setBlock(pos, pos.getY() == 88 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        player.teleportTo(level, 0.5, 89, 0.5, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        ItemStack arm = new ItemStack(Items.IRON_SWORD);
        arm.set(DataComponents.CUSTOM_NAME, Component.literal("炮臂协同实物"));
        player.getInventory().setItem(1, arm);
        player.getInventory().setItem(2, new ItemStack(Items.FIREWORK_ROCKET, 5));
        var target = EntityType.IRON_GOLEM.create(level);
        target.setNoAi(true); target.setPersistenceRequired();
        target.setCustomName(Component.literal("兵器验收靶"));
        target.moveTo(0.5, 89, 20.5, 180, 0);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200000);
        target.setHealth(200000);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        level.addFreshEntity(target); targetId = target.getUUID();
        health = target.getHealth();
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        check("fixture", true, "隔离生存靶场提供材料和无 AI 靶；玩家通过正式安装、机械臂菜单、攻击键及原版攻击操作武装");
        return null;
    }

    static String fund(ServerPlayer player, int index) {
        var template = ModificationRegistry.getTemplate(id(INSTALL[index]));
        for (var cost : template.getRequirements()) EquipmentGraftScenario.creditMissing(player, cost.itemId(), cost.count());
        EquipmentGraftScenario.creditMissing(player, BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 1).item()), template.getChipCost());
        beforePayment = EquipmentGraftScenario.money(player); ConquestRuntime.sync(player);
        return null;
    }

    static String installed(ServerPlayer player, int index) {
        var template = ModificationRegistry.getTemplate(id(INSTALL[index]));
        var installed = ModificationRegistry.getPlayerModifications(player).stream()
                .filter(mod -> mod.getTemplateId().equals(template.getId())).findFirst().orElse(null);
        if (installed == null) return "WAIT";
        MODS.put(INSTALL[index], installed.getSlotId());
        var after = EquipmentGraftScenario.money(player);
        for (var cost : template.getRequirements()) check("payment_" + index + "_" + cost.itemId(),
                beforePayment.getOrDefault(cost.itemId(), 0L) - after.getOrDefault(cost.itemId(), 0L) == cost.count(),
                "正式安装恰好支付 " + cost.count());
        var chip = BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 1).item());
        check("chip_" + index, beforePayment.getOrDefault(chip, 0L) - after.getOrDefault(chip, 0L) == template.getChipCost(), "正式安装支付对应芯片");
        return null;
    }

    static String ready(ServerPlayer player) {
        var network = PlayerBodySignalRuntime.network(player);
        if (RangedWeaponRuntime.strength(network, BodySignal.CAPACITOR_CHARGE) < 10
                || RangedWeaponRuntime.strength(network, BodySignal.STEAM_CHARGE) < 10) return "WAIT";
        check("supply_chain", true, "以太引擎、电容与锅炉通过正常 tick 产生两种储备");
        check("real_arm", arm(player).is(Items.IRON_SWORD) && arm(player).getHoverName().getString().equals("炮臂协同实物"),
                "真实机械臂菜单装入原剑，背包只剩主手钻石剑");
        armWear = arm(player).getDamageValue();
        return null;
    }

    static String beam(ServerPlayer player) {
        if (target(player).getHealth() >= health) return "WAIT";
        check("beam_damage", DAMAGE.stream().anyMatch(amount -> Math.abs(amount - 26) < 0.01), "客户端按住攻击后真实束流产生 26 点基础命中");
        check("beam_before_missile", MISSILES.isEmpty() && RangedWeaponRuntime.ammunition(player) == 5, "短收束先开束流，长锁定尚未发弹");
        return null;
    }

    static String missilesLanded(ServerPlayer player) {
        if (MISSILES.size() < 3 || MISSILES.values().stream().anyMatch(entity -> !entity.isRemoved())) return "WAIT";
        check("missile_ammunition", RangedWeaponRuntime.ammunition(player) == 2, "一轮三联导弹实际消耗三枚火箭");
        var stopped = MISSILES.get(intercepted);
        check("missile_intercept", stopped != null && stopped.isRemoved() && stopped.tickCount < 8
                        && stopped.position().distanceTo(player.position()) < 5,
                "正常客户端攻击击落近身导弹，未飞至靶点爆炸");
        check("missile_flight_damage", DAMAGE.stream().anyMatch(amount -> amount > 40 && amount <= 80)
                        && MISSILES.values().stream().anyMatch(entity -> entity.tickCount > 8 && entity.position().distanceTo(player.position()) > 10),
                "余下导弹经过真实飞行再造成范围伤害");
        health = target(player).getHealth();
        return null;
    }

    static String quiet(ServerPlayer player, String label) {
        check(label, target(player).getHealth() == health, "停止攻击期间靶生命保持 " + health);
        return null;
    }

    static String wall(ServerPlayer player, boolean present) {
        for (BlockPos pos : BlockPos.betweenClosed(-2, 89, 8, 2, 93, 8))
            player.serverLevel().setBlock(pos, present ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        health = target(player).getHealth();
        return null;
    }

    static String wallBlocked(ServerPlayer player) {
        quiet(player, "beam_wall_occlusion");
        check("wall_unchanged", player.serverLevel().getBlockState(new BlockPos(0, 90, 8)).is(Blocks.STONE_BRICKS), "束流命中没有毁坏遮挡墙");
        return null;
    }

    static String friend(ServerPlayer player) {
        wall(player, false);
        var friend = EntityType.IRON_GOLEM.create(player.level());
        friend.setNoAi(true); friend.setPersistenceRequired(); friend.moveTo(0.5, 89, 8.5, 180, 0);
        friend.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        friend.setCustomName(Component.literal("同队遮挡靶"));
        player.serverLevel().addFreshEntity(friend); friendId = friend.getUUID();
        var board = player.getScoreboard(); var team = board.addPlayerTeam("weapon_fixture");
        board.addPlayerToTeam(player.getScoreboardName(), team); board.addPlayerToTeam(friend.getScoreboardName(), team);
        health = target(player).getHealth();
        return null;
    }

    static String friendBlocked(ServerPlayer player) {
        var friend = (LivingEntity) player.serverLevel().getEntity(friendId);
        check("friendly_obstruction", friend.getHealth() == friend.getMaxHealth() && target(player).getHealth() == health,
                "队友位于射线上时阻挡束流，自身和身后目标均未受伤");
        friend.discard(); player.getScoreboard().removePlayerTeam(player.getScoreboard().getPlayerTeam("weapon_fixture"));
        return null;
    }

    static String overheat(ServerPlayer player) {
        if (weapon(player, "focused_beam_cannon").state() != RangedWeaponComponent.State.OVERHEATED) return "WAIT";
        check("natural_overheat", RangedWeaponRuntime.strength(PlayerBodySignalRuntime.network(player), BodySignal.HEAT) > 45,
                "停止主动冷却后，持续开火积热触发停机");
        health = target(player).getHealth();
        return null;
    }

    static String cooled(ServerPlayer player) {
        if (RangedWeaponRuntime.strength(PlayerBodySignalRuntime.network(player), BodySignal.HEAT) > 45) return "WAIT";
        check("cooled", weapon(player, "focused_beam_cannon").state() != RangedWeaponComponent.State.OVERHEATED,
                "重新启用冷却模块后退回可用热区");
        return null;
    }

    static String powerEmpty(ServerPlayer player) {
        if (weapon(player, "focused_beam_cannon").state() != RangedWeaponComponent.State.POWER) return "WAIT";
        health = target(player).getHealth();
        check("power_empty", RangedWeaponRuntime.strength(PlayerBodySignalRuntime.network(player), BodySignal.CAPACITOR_CHARGE) < 2,
                "切断引擎与充电器后耗尽旧储备，自动停火且余额不为负");
        return null;
    }

    static String fundUpgrade(ServerPlayer player) {
        var mod = mod(player, "focused_beam_cannon"); var template = mod.getTemplate();
        for (var cost : template.getLevelable().requirementsFor(2)) EquipmentGraftScenario.creditMissing(player, cost.itemId(), cost.count());
        EquipmentGraftScenario.creditMissing(player, BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 2).item()),
                template.getLevelable().upgradeChipCost(template.getChipCost(), 2));
        beforePayment = EquipmentGraftScenario.money(player); DAMAGE.clear();
        return null;
    }

    static String upgraded(ServerPlayer player) {
        var mod = mod(player, "focused_beam_cannon");
        if (mod.getLevel() != 2) return "WAIT";
        var after = EquipmentGraftScenario.money(player);
        for (var cost : mod.getTemplate().getLevelable().requirementsFor(2)) check("upgrade_" + cost.itemId(),
                beforePayment.getOrDefault(cost.itemId(), 0L) - after.getOrDefault(cost.itemId(), 0L) == cost.count(), "正式升级支付目标等级材料");
        return null;
    }

    static String upgradedHit(ServerPlayer player) {
        if (DAMAGE.stream().noneMatch(amount -> Math.abs(amount - 182) < 0.01)) return "WAIT";
        check("upgraded_beam", true, "同一改造实例升级后束流基础伤害从 26 变为 182");
        check("independent_weapon_immunity", target(player).invulnerableTime == 0,
                "独立冷却束流不占用普通近战免伤窗口，持续射击时仍可协同机械手");
        player.teleportTo(player.serverLevel(), 0.5, 89, 18, 0, 0);
        health = target(player).getHealth();
        return null;
    }

    static String armHit(ServerPlayer player) {
        if (arm(player).getDamageValue() <= armWear) return "WAIT";
        check("arm_real_hit", arm(player).getDamageValue() > armWear && target(player).getHealth() < health,
                "持续束流期间原版客户端近战同时驱动机械手原剑，剑产生真实磨损");
        check("melee_immunity_preserved", target(player).invulnerableTime > 0,
                "后续束流命中仍保留刚刚近战建立的免伤窗口，不会清空普通攻击的保护时间");
        player.teleportTo(player.serverLevel(), 0.5, 89, 0.5, 0, 0);
        player.getInventory().add(new ItemStack(Items.FIREWORK_ROCKET, 3));
        return null;
    }

    static String saveReady(ServerPlayer player) {
        if (weapon(player, "shoulder_missile_pod").cooldown() < 40 || RangedWeaponRuntime.ammunition(player) != 2) return "WAIT";
        savedCooldown = weapon(player, "shoulder_missile_pod").cooldown();
        savedAmmo = RangedWeaponRuntime.ammunition(player); savedArm = arm(player).copy();
        savedIds = new LinkedHashMap<>(MODS);
        check("save_live_cooldown", true, "导弹再次扣弹后、冷却尚余 " + savedCooldown + " tick 时退出，投射物不保存离线打击");
        return null;
    }

    static String reopened(ServerPlayer player) {
        for (var entry : savedIds.entrySet()) check("reload_" + entry.getKey(), mod(player, entry.getKey()).getSlotId().equals(entry.getValue()), "重开仍为同一个改造实例");
        check("reload_cooldown", weapon(player, "shoulder_missile_pod").cooldown() > 0
                && weapon(player, "shoulder_missile_pod").cooldown() <= savedCooldown, "重开保留未消耗的发射冷却");
        check("reload_ammo", RangedWeaponRuntime.ammunition(player) == savedAmmo, "退出重开不退还或重复消费弹药");
        check("reload_arm", ItemStack.matches(savedArm, arm(player)), "机械手实物、名称与磨损重开不变");
        check("reload_upgrade", mod(player, "focused_beam_cannon").getLevel() == 2, "升级等级保存");
        check("reload_projectiles", player.serverLevel().getEntitiesOfClass(GuidedMissileEntity.class, player.getBoundingBox().inflate(96)).isEmpty(),
                "重开没有离线存留的导弹或重新发射");
        return null;
    }

    static LivingEntity target(ServerPlayer player) { return (LivingEntity) player.serverLevel().getEntity(targetId); }
    static ItemStack arm(ServerPlayer player) { return ((InventoryComponent) mod(player, "mechanical_arm").getComponent(InventoryComponent.TYPE)).getItem(0); }
    static InstalledModification mod(ServerPlayer player, String template) {
        return ModificationRegistry.getPlayerModifications(player).stream().filter(mod -> mod.getSlotId().equals(MODS.get(template))).findFirst().orElseThrow();
    }
    static RangedWeaponComponent weapon(ServerPlayer player, String template) { return (RangedWeaponComponent) mod(player, template).getComponent(RangedWeaponComponent.TYPE); }
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", name); }
    static void check(String name, boolean passed, String detail) {
        AutoShotSupport.check(RangedWeaponAutoShot.PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
}
