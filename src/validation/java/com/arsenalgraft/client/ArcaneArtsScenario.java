package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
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

/** 显式生存靶场经正式制造、玩家输入和逐 tick 观测验证术式消耗及实际命中。 */
final class ArcaneArtsScenario {
    static final String CAT = "cataclysm_conduit", GRAVITY = "gravitic_lattice", INC = "arcane_incarnation";
    static final String[] INSTALL = {"arcane_mantle", CAT, GRAVITY, INC};
    static final String[] UPGRADE = {CAT, GRAVITY, INC};
    static final Map<String, UUID> MODS = new ConcurrentHashMap<>();
    static final List<Float> HITS = new ArrayList<>();
    static volatile UUID targetId;
    static UUID friendId, splashId, wallId;
    static double mana;
    static float health, baseHit;
    static long began;
    static Vec3 initialSplash;
    private static Map<ResourceLocation, Long> beforePayment;
    private static ArcaneSpellEntity.Spell observed;
    private static int prewindupSamples, peakSpells;
    private static boolean earlyDamage;

    private ArcaneArtsScenario() {}

    static String setup(ServerPlayer player) {
        var level = player.serverLevel();
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, player.server);
        for (BlockPos pos : BlockPos.betweenClosed(-24, 139, -24, 40, 143, 40))
            level.setBlock(pos, pos.getY() == 139 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(new BlockPos(2, 140, 0),
                com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get().defaultBlockState(), 3);
        player.teleportTo(level, 0.5, 140, 0.5, 0, 0);
        player.setRespawnPosition(level.dimension(), new BlockPos(0, 140, 0), 0, true, false);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        player.getInventory().setItem(1, new ItemStack(Items.COOKED_BEEF, 8));
        player.getInventory().selected = 3;
        player.getFoodData().setFoodLevel(20); player.getFoodData().setSaturation(20);
        player.getAttribute(ArcaneEnergy.MAX_ENERGY).setBaseValue(1000);
        player.getAttribute(ArcaneEnergy.ENERGY_REGEN).setBaseValue(0);
        targetId = target(player, new Vec3(0.5, 140, 12.5), "术式命中靶", false).getUUID();
        friendId = target(player, new Vec3(2, 140, 12.5), "同队保护靶", false).getUUID();
        splashId = target(player, new Vec3(-2, 140, 12.5), "牵引观测靶", false).getUUID();
        wallId = target(player, new Vec3(0.5, 140, 15.5), "墙后保护靶", false).getUUID();
        var team = player.getScoreboard().addPlayerTeam("arcane_fixture");
        team.setAllowFriendlyFire(false);
        player.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        player.getScoreboard().addPlayerToTeam(entity(player, friendId).getScoreboardName(), team);
        for (BlockPos pos : BlockPos.betweenClosed(-4, 140, 14, 4, 144, 14))
            level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        check("fixture", true, "生存靶场、靶生命和魔能容量为显式夹具；关闭回能用于精确核对，安装与升级由真实客户端付费");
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
        check("instance_" + name + "_" + level, old == null || old.equals(installed.getSlotId()), "制造与升级保留同一原实例");
        var template = installed.getTemplate(); var after = EquipmentGraftScenario.money(player);
        var costs = level == 1 ? template.getRequirements() : template.getLevelable().requirementsFor(level);
        for (var cost : costs) check("payment_" + name + "_" + level + "_" + cost.itemId(),
                beforePayment.getOrDefault(cost.itemId(), 0L) - after.getOrDefault(cost.itemId(), 0L) == cost.count(), "正式付款 " + cost.count());
        var chip = BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, level).item());
        int chips = level == 1 ? template.getChipCost() : template.getLevelable().upgradeChipCost(template.getChipCost(), level);
        check("chips_" + name + "_" + level, beforePayment.getOrDefault(chip, 0L) - after.getOrDefault(chip, 0L) == chips, "支付对应等级芯片");
        return null;
    }

    static String selected(ServerPlayer player, String name) {
        var choice = ArcaneArts.selected(player);
        if (choice == null || choice.entry() == null || !choice.entry().modification().getSlotId().equals(MODS.get(name))) return "WAIT";
        check("selected_" + name, true, "客户端选择经正式网络包更新服务端");
        return null;
    }

    static String prepareSpell(ServerPlayer player, ArcaneSpellEntity.Spell kind) {
        String name = kind == ArcaneSpellEntity.Spell.CATACLYSM ? CAT : GRAVITY;
        if (!art(player, name).ready() || ArcaneRuntime.activeSpells(player.getUUID()) != 0) return "WAIT";
        player.setHealth(player.getMaxHealth());
        player.teleportTo(player.serverLevel(), 0.5, 140, 0.5, 0, 0);
        resetTarget(player, targetId, new Vec3(0.5, 140, 12.5));
        resetTarget(player, splashId, new Vec3(-2, 140, 12.5));
        ArcaneEnergy.setCurrent(player, ArcaneEnergy.max(player));
        mana = ArcaneEnergy.current(player); health = entity(player, targetId).getHealth();
        initialSplash = entity(player, splashId).position();
        observed = kind; HITS.clear(); prewindupSamples = 0; earlyDamage = false; peakSpells = 0;
        began = player.level().getGameTime();
        return null;
    }

    static void sample(ServerPlayer player) {
        ArcaneProjectionScenario.sample(player);
        if (observed == null) return;
        var spells = spells(player);
        peakSpells = Math.max(peakSpells, spells.size());
        for (var spell : spells) if (spell.spell() == observed && spell.age() > 0 && spell.age() < observed.windup()) {
            prewindupSamples++;
            var target = entity(player, targetId);
            earlyDamage |= target != null && target.getHealth() != health;
        }
    }

    static String castStarted(ServerPlayer player) {
        if (spells(player).isEmpty()) return "WAIT";
        String name = observed == ArcaneSpellEntity.Spell.CATACLYSM ? CAT : GRAVITY;
        check("mana_" + name + "_" + mod(player, name).getLevel(),
                Math.abs(mana - ArcaneEnergy.current(player) - art(player, name).mana()) < 0.001,
                "一次施法真实扣除 " + (mana - ArcaneEnergy.current(player)));
        check("cooldown_started_" + name, art(player, name).cooldown() > 0 && art(player, name).cooldown() <= art(player, name).recovery(),
                "原组件进入恢复期 " + art(player, name).cooldown());
        return null;
    }

    static String resolved(ServerPlayer player) {
        if (player.level().getGameTime() - began < observed.lifetime() + 8 || !spells(player).isEmpty()) return "WAIT";
        String name = observed == ArcaneSpellEntity.Spell.CATACLYSM ? CAT : GRAVITY;
        check("windup_" + name, prewindupSamples > 0 && !earlyDamage, "逐服务端 tick 观察到 " + prewindupSamples + " 次前摇且未提前伤害");
        check("hit_" + name, !HITS.isEmpty() && entity(player, targetId).getHealth() < health, "真实命中 " + HITS);
        check("single_cast_" + name, peakSpells == 1 && Math.abs(mana - ArcaneEnergy.current(player) - art(player, name).mana()) < 0.001,
                "恢复期间重复按键没有叠加实体或重复扣费，活动峰值 " + peakSpells);
        check("ally_safe_" + name, entity(player, friendId).getHealth() == entity(player, friendId).getMaxHealth(), "同队目标未受伤");
        check("wall_safe_" + name, entity(player, wallId).getHealth() == entity(player, wallId).getMaxHealth()
                        && player.level().getBlockState(new BlockPos(0, 141, 14)).is(Blocks.STONE_BRICKS), "墙后目标与实体墙保留");
        if (observed == ArcaneSpellEntity.Spell.CATACLYSM) {
            if (mod(player, CAT).getLevel() == 1) baseHit = HITS.getFirst();
            else {
                var catMod = mod(player, CAT);
                double expected = Math.pow(catMod.getTemplate().getLevelable().growth(), catMod.getLevel() - 1);
                check("upgrade_damage", Math.abs(HITS.getFirst() / baseHit - expected) < 0.01,
                        "同一升级实例实际伤害 " + baseHit + " → " + HITS.getFirst() + "（期望倍率 " + expected + "）");
            }
            check("one_impact", HITS.size() == 1, "天坠只在前摇结束时命中一次");
        } else {
            check("gravity_pull", entity(player, splashId).position().distanceTo(initialSplash) > 1,
                    "目标真实位移 " + initialSplash + " → " + entity(player, splashId).position());
            check("gravity_periodic", HITS.size() >= 4, "持续期有多次实际伤害 " + HITS.size());
        }
        observed = null;
        return null;
    }

    static String idleProjectionFixture(ServerPlayer player) {
        for (UUID id : new UUID[]{targetId, splashId, friendId, wallId}) {
            var entity = entity(player, id); if (entity != null) entity.discard();
        }
        for (BlockPos pos : BlockPos.betweenClosed(-4, 140, 14, 4, 144, 14)) player.serverLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        targetId = null;
        player.teleportTo(player.serverLevel(), 0.5, 140, 0.5, 0, 0);
        ArcaneEnergy.setCurrent(player, ArcaneEnergy.max(player));
        ArcaneProjectionScenario.captureInventory(player);
        return null;
    }

    static List<ArcaneSpellEntity> spells(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(ArcaneSpellEntity.class, player.getBoundingBox().inflate(128),
                entity -> entity.ownerId().equals(player.getUUID()));
    }

    static LivingEntity target(ServerPlayer player, Vec3 at, String name, boolean ai) {
        var target = EntityType.HUSK.create(player.serverLevel());
        target.setPersistenceRequired();
        if (!ai) {
            target.goalSelector.removeAllGoals(goal -> true);
            target.targetSelector.removeAllGoals(goal -> true);
        }
        target.moveTo(at.x, at.y, at.z, 180, 0);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(target.getMaxHealth()); target.setCustomName(Component.literal(name));
        player.serverLevel().addFreshEntity(target);
        return target;
    }

    private static void resetTarget(ServerPlayer player, UUID id, Vec3 at) {
        var target = entity(player, id); target.setPos(at); target.setDeltaMovement(Vec3.ZERO); target.setHealth(target.getMaxHealth());
    }

    static LivingEntity entity(ServerPlayer player, UUID id) { return id == null ? null : (LivingEntity) player.serverLevel().getEntity(id); }
    static InstalledModification mod(ServerPlayer player, String name) { return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getOwnedModification(MODS.get(name)); }
    static ArcaneArtComponent art(ServerPlayer player, String name) { return (ArcaneArtComponent) mod(player, name).getComponent(ArcaneArtComponent.TYPE); }
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", name); }
    static void check(String name, boolean value, String detail) {
        AutoShotSupport.check(ArcaneArtsAutoShot.PREFIX, name, value, detail);
        if (!value) throw new IllegalStateException(name + ": " + detail);
    }
}
