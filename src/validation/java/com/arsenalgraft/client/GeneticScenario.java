package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.genetic.GeneticMovement;
import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 正式制造、原版近战和恢复代价共用的隔离生存靶场。 */
final class GeneticScenario {
    static final String MUSCLE = "high_density_musculature", INERTIA = "inertial_control", REPAIR = "cellular_reconstruction";
    static final String[] INSTALL = {"adaptive_epidermis", MUSCLE, INERTIA, REPAIR};
    static final String[] UPGRADE = {MUSCLE, INERTIA, REPAIR};
    static final Map<String, UUID> MODS = new ConcurrentHashMap<>();
    static final List<Float> HITS = new ArrayList<>();
    static volatile UUID targetId;
    static UUID friendId, splashId, occludedId;
    static float health, food, debt, weakGain, baseHit;
    static long injuryTime;
    private static Map<ResourceLocation, Long> beforePayment;

    private GeneticScenario() {}

    static String setup(ServerPlayer player) {
        var level = player.serverLevel();
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, player.server);
        for (BlockPos pos : BlockPos.betweenClosed(-16, 139, -16, 64, 143, 64))
            level.setBlock(pos, pos.getY() == 139 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        player.teleportTo(level, 0.5, 140, 0.5, 0, 0);
        player.setRespawnPosition(level.dimension(), new BlockPos(0, 140, 0), 0, true, false);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        player.getInventory().setItem(1, new ItemStack(Items.COOKED_BEEF, 8));
        player.getInventory().selected = 3;
        player.getFoodData().setFoodLevel(20); player.getFoodData().setSaturation(5);
        targetId = target(player, new Vec3(0.5, 140, 3), "肌骨近战靶").getUUID();
        friendId = target(player, new Vec3(2, 140, 3.3), "同队观察靶").getUUID();
        splashId = target(player, new Vec3(-1.2, 140, 3.4), "震荡靶").getUUID();
        occludedId = target(player, new Vec3(0.5, 140, 5.5), "墙后靶").getUUID();
        var team = player.getScoreboard().addPlayerTeam("genetic_fixture");
        team.setAllowFriendlyFire(false);
        player.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        player.getScoreboard().addPlayerToTeam(entity(player, friendId).getScoreboardName(), team);
        for (BlockPos pos : BlockPos.betweenClosed(-2, 140, 4, 3, 143, 4))
            level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        check("fixture", true, "生存模式、显式材料与固定靶；正式付款与普通客户端输入，关闭自然回血以核对基因治疗");
        return null;
    }

    static String fund(ServerPlayer player, String name, int level) {
        var template = ModificationRegistry.getTemplate(id(name));
        var costs = level == 1 ? template.getRequirements() : template.getLevelable().requirementsFor(level);
        for (var cost : costs) EquipmentGraftScenario.creditMissing(player, cost.itemId(), cost.count());
        int chips = level == 1 ? template.getChipCost() : template.getLevelable().upgradeChipCost(template.getChipCost(), level);
        EquipmentGraftScenario.creditMissing(player, BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, level).item()), chips);
        beforePayment = EquipmentGraftScenario.money(player); ConquestRuntime.sync(player);
        return null;
    }

    static String paid(ServerPlayer player, String name, int level) {
        var installed = ModificationRegistry.getPlayerModifications(player).stream()
                .filter(mod -> mod.getTemplateId().equals(id(name))).findFirst().orElse(null);
        if (installed == null || installed.getLevel() != level) return "WAIT";
        var old = MODS.putIfAbsent(name, installed.getSlotId());
        check("instance_" + name + "_" + level, old == null || old.equals(installed.getSlotId()), "制造与升级只使用同一个实例");
        var template = installed.getTemplate(); var after = EquipmentGraftScenario.money(player);
        var costs = level == 1 ? template.getRequirements() : template.getLevelable().requirementsFor(level);
        for (var cost : costs) check("payment_" + name + "_" + level + "_" + cost.itemId(),
                beforePayment.getOrDefault(cost.itemId(), 0L) - after.getOrDefault(cost.itemId(), 0L) == cost.count(), "正式付款 " + cost.count());
        var chip = BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, level).item());
        int chips = level == 1 ? template.getChipCost() : template.getLevelable().upgradeChipCost(template.getChipCost(), level);
        check("chips_" + name + "_" + level, beforePayment.getOrDefault(chip, 0L) - after.getOrDefault(chip, 0L) == chips, "支付对应等级芯片");
        return null;
    }

    static String ready(ServerPlayer player) {
        check("level1_movement", !player.mayFly() && !player.getAbilities().mayfly
                        && player.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.1
                        && player.getAttributeValue(Attributes.JUMP_STRENGTH) > 0.5,
                "一级增强普通机动，尚未授予飞行");
        player.setHealth(player.getMaxHealth());
        health = entity(player, targetId).getHealth(); food = foodEnergy(player); HITS.clear();
        return null;
    }

    static String punch(ServerPlayer player) {
        if (HITS.isEmpty()) return "WAIT";
        baseHit = HITS.getFirst();
        check("barehand_strike", baseHit >= 36 && entity(player, targetId).getHealth() < health && player.getMainHandItem().isEmpty(),
                "蓄满的正常空手攻击触发真实基因伤害 " + baseHit);
        check("strike_metabolism", gene(player, MUSCLE).debt() > 0 && foodEnergy(player) < food, "命中实际扣体力并建立代谢债务");
        health = entity(player, targetId).getHealth(); HITS.clear();
        return null;
    }

    static String sword(ServerPlayer player) {
        if (HITS.isEmpty()) return "WAIT";
        check("armed_strike", entity(player, targetId).getHealth() < health && player.getMainHandItem().getDamageValue() > 0
                && HITS.getFirst() == baseHit, "持剑正常攻击保留原剑伤害与磨损，同时兑现肌骨重击");
        HITS.clear();
        return null;
    }

    static String shockwave(ServerPlayer player) {
        if (HITS.isEmpty()) return "WAIT";
        check("sprint_shockwave", entity(player, splashId).getHealth() < entity(player, splashId).getMaxHealth(), "真实疾跑重击波及前方敌对靶");
        check("ally_safe", entity(player, friendId).getHealth() == entity(player, friendId).getMaxHealth(), "冲击不波及队友");
        check("wall_safe", entity(player, occludedId).getHealth() == entity(player, occludedId).getMaxHealth()
                        && player.level().getBlockState(new BlockPos(0, 141, 4)).is(Blocks.STONE_BRICKS),
                "墙体阻挡冲击且地形不被破坏；墙后生命 " + entity(player, occludedId).getHealth() + "/" + entity(player, occludedId).getMaxHealth());
        return null;
    }

    static String injure(ServerPlayer player) {
        player.hurt(player.damageSources().generic(), player.getMaxHealth() * 0.45f);
        health = player.getHealth(); food = foodEnergy(player); injuryTime = player.level().getGameTime();
        check("injury_window", health < player.getMaxHealth() && gene(player, REPAIR).injuryTicks() > 0, "真实受击进入五秒恢复窗口");
        return null;
    }

    static String injuredRecovery(ServerPlayer player) {
        if (player.level().getGameTime() - injuryTime < 40) return "WAIT";
        weakGain = player.getHealth() - health;
        check("limited_combat_healing", weakGain > 0 && weakGain < player.getMaxHealth() * 0.02f,
                "受击窗口内两秒仅有限恢复 " + weakGain);
        check("healing_cost", foodEnergy(player) < food && gene(player, REPAIR).debt() > 0, "实际恢复消耗食物体力和代谢");
        return null;
    }

    static String recoveryWindow(ServerPlayer player) {
        if (gene(player, REPAIR).injuryTicks() > 0) return "WAIT";
        health = player.getHealth(); injuryTime = player.level().getGameTime();
        return null;
    }

    static String restedRecovery(ServerPlayer player) {
        if (player.level().getGameTime() - injuryTime < 40) return "WAIT";
        check("rested_healing", player.getHealth() - health > weakGain * 2, "脱离受击窗口后恢复加快，仍受实际食物和疲劳限制");
        return null;
    }

    static String prepareUpgradedStrike(ServerPlayer player) {
        if (!player.getMainHandItem().isEmpty() || player.getAttackStrengthScale(0.5f) < 0.99f) return "WAIT";
        player.teleportTo(player.serverLevel(), 0.5, 140, 0.5, 0, 0);
        HITS.clear(); health = entity(player, targetId).getHealth();
        check("level2_flight_source", player.mayFly() && !player.getAbilities().mayfly
                && GeneticMovement.controlsFlight(player), "二级器官从临时属性授予生存飞行");
        return null;
    }

    static String upgradedStrike(ServerPlayer player) {
        if (HITS.isEmpty()) return "WAIT";
        check("upgraded_strike", Math.abs(HITS.getFirst() / baseHit - 7) < 0.001 && entity(player, targetId).getHealth() < health,
                "同一肌骨实例升级后真实命中从 " + baseHit + " 变为 " + HITS.getFirst());
        for (UUID id : new UUID[]{targetId, friendId, splashId, occludedId}) entity(player, id).discard();
        player.getScoreboard().removePlayerTeam(player.getScoreboard().getPlayerTeam("genetic_fixture"));
        for (BlockPos pos : BlockPos.betweenClosed(-2, 140, 4, 3, 143, 4)) player.serverLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        player.teleportTo(player.serverLevel(), 0.5, 140, 0.5, 0, 0);
        health = player.getHealth(); food = foodEnergy(player);
        return null;
    }

    static LivingEntity target(ServerPlayer player, Vec3 pos, String name) {
        var target = EntityType.HUSK.create(player.serverLevel());
        target.setNoAi(true); target.setPersistenceRequired(); target.setNoGravity(true);
        target.moveTo(pos.x, pos.y, pos.z, 180, 0);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(target.getMaxHealth()); target.setCustomName(Component.literal(name));
        player.serverLevel().addFreshEntity(target);
        return target;
    }

    static float foodEnergy(ServerPlayer player) {
        return (player.getFoodData().getFoodLevel() + player.getFoodData().getSaturationLevel()) * 4 - player.getFoodData().getExhaustionLevel();
    }
    static LivingEntity entity(ServerPlayer player, UUID id) { return (LivingEntity) player.serverLevel().getEntity(id); }
    static InstalledModification mod(ServerPlayer player, String name) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(MODS.get(name));
    }
    static GeneticComponent gene(ServerPlayer player, String name) { return (GeneticComponent) mod(player, name).getComponent(GeneticComponent.TYPE); }
    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", path); }
    static void check(String name, boolean passed, String detail) {
        AutoShotSupport.check(GeneticAutoShot.PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
}
