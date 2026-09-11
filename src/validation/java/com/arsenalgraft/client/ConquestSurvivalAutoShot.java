package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 普通生存新世界、真实采掘与 C2S 加工；不设置库存、进度、时钟、伤害或玩家位置。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestSurvivalAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestSurvivalShot");
    private static final String PREFIX = "conquestSurvivalShot";
    private static final int RESUME_PHASE = Integer.getInteger("arsenalgraft.conquestSurvivalResumePhase", 0);
    private static final ConquestSurvivalPilot MINER = new ConquestSurvivalPilot();
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    private static int ticks, phase = RESUME_PHASE, next, phaseBegan, actionAt = -100, huntId = -1;
    private static int defenseId = -1, defenseUntil;
    private static boolean requested, done, foodPrepared;
    private static int foodSearchDirection;
    private static CompletableFuture<String> pending;
    private static volatile ConquestSurvivalPilot.Plan walk;
    private static volatile CoreLayout layout;
    private static ConquestBattle battle;
    private static volatile int front, prelude;
    private static volatile BlockPos tower;
    private static volatile int towerTop;
    private static volatile UUID configure;
    private static long firstIron;
    private static float worstHealth = 1;

    private ConquestSurvivalAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 72000) throw new IllegalStateException("自然生存超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    if (RESUME_PHASE > 0) {
                        if (RESUME_PHASE > 22) throw new IllegalArgumentException("续接只支持尚未建核的采集阶段");
                        mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                        mc.options.pauseOnLostFocus = false; AutoShotSupport.configureGuiScale(mc);
                        AutoShotSupport.check(PREFIX, "resume_scope", true, "续接此前自然采集存档的阶段 " + RESUME_PHASE
                                + "；本次不单独证明空背包起步，需与原始证据联合解读");
                        mc.createWorldOpenFlows().openWorld("conquest-natural-survival", () -> mc.setScreen(new TitleScreen()));
                        return;
                    }
                    mc.createWorldOpenFlows().createFreshLevel("conquest-natural-survival",
                            new LevelSettings("conquest-natural-survival", GameType.SURVIVAL, false, Difficulty.NORMAL,
                                    false, new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(0, true, false), WorldPresets::createNormalWorldDimensions, new TitleScreen());
                }
                return;
            }
            if (mc.getOverlay() != null || mc.screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen
                    || !mc.level.hasChunkAt(mc.player.blockPosition())) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("自然生存死亡，阶段 " + phase);
            worstHealth = Math.min(worstHealth, mc.player.getHealth() / mc.player.getMaxHealth());
            if (ticks % 400 == 0) ArsenalGraft.LOGGER.info("[{}] phase {} position {} health {}/{} inventory {}", PREFIX,
                    phase, mc.player.blockPosition(), mc.player.getHealth(), mc.player.getMaxHealth(), mc.player.getInventory().items.stream().filter(item -> !item.isEmpty()).toList());
            if (ticks % 400 == 0) ArsenalGraft.LOGGER.info("[{}] pilot {}", PREFIX, MINER.describe(mc));
            if (walk != null) { MINER.accept(walk); walk = null; }
            if (configure != null) configureWeapon(mc);
            else if (eat(mc)) { /* 正常使用食物，等吃完再继续。 */ }
            else if (phase == 27 || phase == 28) FIGHTER.play(mc, layout, front, prelude);
            else if (phase == 24) pillar(mc);
            else if (phase == 25) placeSeed(mc);
            else if (defend(mc)) { /* 先处理已经能打到的野外敌人，避免只盯材料目标而被堵住。 */ }
            else if (huntId >= 0 && mc.level.getEntity(huntId) instanceof LivingEntity target && target.isAlive()
                    && mc.player.canInteractWithEntity(target, 0) && mc.player.hasLineOfSight(target)) hunt(mc, target);
            else MINER.tick(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 15; return; }
                if (result != null) throw new IllegalStateException(result);
                AutoShotSupport.check(PREFIX, "phase_" + phase, true,
                        "自然步骤 " + phase + "，用时 " + (ticks - phaseBegan) + " tick，位置 " + mc.player.blockPosition());
                phase++; phaseBegan = ticks; next = ticks + 20; huntId = -1; configure = null;
                MINER.accept(null); ConquestPlayerPilot.release(mc);
            }
            if (ticks < next || mc.getOverlay() != null) return;
            if (phase == 32) {
                com.arsenalgraft.client.guidance.GuidedObjectives.tick(mc.player);
                AutoShotSupport.check(PREFIX, "guidance_after_reinvestment",
                        com.arsenalgraft.client.guidance.GuidedObjectives.currentObjective() == 7,
                        "首胜回投后概览引导指向 S2，而非旧仪式外设");
                AutoShotSupport.grab(mc, PREFIX, "natural_reward_reinvested");
                AutoShotSupport.complete(mc, PREFIX, "普通生存、种子 0、结构与昼夜正常：" + (RESUME_PHASE > 0 ? "从保留的自然采集存档阶段 " + RESUME_PHASE + " 续接；" : "空背包起步；")
                        + "实际采掘、野外击杀、C2S 加工及付费安装、搭柱种核、S1 首胜，奖励购买机械臂／引擎／锅炉；最低生命比例 " + worstHealth);
                done = true; mc.stop(); return;
            }
            pending = AutoShotSupport.runOnServer(mc, ConquestSurvivalAutoShot::advance);
        } catch (Throwable error) {
            done = true; ConquestPlayerPilot.release(mc);
            AutoShotSupport.grab(mc, PREFIX, "natural_failure_context");
            AutoShotSupport.fail(mc, PREFIX, error.toString(), mc::stop);
        }
    }

    private static String advance(ServerPlayer player) {
        if (!player.gameMode.isSurvival() || player.getAbilities().instabuild || player.getAbilities().flying)
            return "自然生存模式不成立";
        if (ticks - phaseBegan > 24000) return "自然步骤停滞 " + phase;
        if (phase >= 11 && phase <= 24) {
            if (inventory(player, Items.IRON_PICKAXE) + inventory(player, Items.STONE_PICKAXE) == 0) {
                if (!craft(player, "stick", "stick", 2) || !tool(player, "stone_pickaxe")) return "WAIT";
            }
            if (inventory(player, Items.STONE_SHOVEL) == 0) {
                if (!craft(player, "stick", "stick", 2) || !tool(player, "stone_shovel")) return "WAIT";
            }
        }
        switch (phase) {
            case 0 -> {
                if (player.tickCount < 100) return "WAIT";
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                    if (player.serverLevel().getChunkSource().getChunkNow(player.chunkPosition().x + dx,
                            player.chunkPosition().z + dz) == null) return "WAIT";
                require(player.getInventory().isEmpty() && own(player).isEmpty(), "空背包、无改造起步");
                Minecraft.getInstance().execute(() -> {
                    var mc = Minecraft.getInstance(); mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
                    AutoShotSupport.grab(mc, PREFIX, "natural_start");
                });
            }
            case 1 -> { if (!gather(player, 8, Set.of(Blocks.OAK_LOG, Blocks.BIRCH_LOG), Set.of(Items.OAK_LOG, Items.BIRCH_LOG))) return "WAIT"; }
            case 2 -> {
                for (String wood : List.of("oak", "birch")) {
                    long logs = available(player, wood + "_log");
                    if (logs > 0) { action("CRAFT", "minecraft:" + wood + "_planks", logs); return "WAIT"; }
                }
                require(available(player, "oak_planks") + available(player, "birch_planks") >= 32, "木材加工正常扣料");
            }
            case 3 -> { if (!craft(player, "stick", "stick", 16)) return "WAIT"; }
            case 4 -> { if (!tool(player, "wooden_pickaxe")) return "WAIT"; }
            case 5 -> { if (!gather(player, 3, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE))) return "WAIT"; }
            case 6 -> { if (!tool(player, "stone_pickaxe")) return "WAIT"; }
            case 7 -> { if (!gather(player, 32, Set.of(Blocks.COAL_ORE), Set.of(Items.COAL))) return "WAIT"; }
            case 8 -> { if (!gather(player, 3, Set.of(Blocks.IRON_ORE), Set.of(Items.RAW_IRON))) return "WAIT"; }
            case 9 -> { if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 3)) return "WAIT"; }
            case 10 -> { if (!tool(player, "iron_pickaxe")) return "WAIT"; }
            case 11 -> {
                if (!gather(player, 54, Set.of(Blocks.IRON_ORE), Set.of(Items.RAW_IRON))) return "WAIT";
            }
            case 12 -> { if (!gather(player, 18, Set.of(Blocks.COPPER_ORE), Set.of(Items.RAW_COPPER))) return "WAIT"; }
            case 13 -> { if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 54)) return "WAIT"; }
            case 14 -> { if (!craft(player, "copper_ingot_from_smelting_raw_copper", "copper_ingot", 18)) return "WAIT"; }
            case 15 -> {
                for (var entry : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
                    if (!player.getItemBySlot(entry).isEmpty()) continue;
                    String item = switch (entry) { case HEAD -> "iron_helmet"; case CHEST -> "iron_chestplate"; case LEGS -> "iron_leggings"; default -> "iron_boots"; };
                    if (tool(player, item)) Minecraft.getInstance().execute(() -> equipArmor(Minecraft.getInstance(), id(item)));
                    return "WAIT";
                }
            }
            case 16 -> {
                if (!craft(player, "iron_sword", "iron_sword", 3)) return "WAIT";
                if (inventory(player, Items.IRON_SWORD) < 3) { action("WITHDRAW", "minecraft:iron_sword", 3 - inventory(player, Items.IRON_SWORD)); return "WAIT"; }
            }
            case 17 -> { if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 7)) return "WAIT"; }
            case 18 -> {
                if (!install(player, "reinforced_arm", 2) || !install(player, "ironhide_plating", 1)) return "WAIT";
            }
            case 19 -> {
                require(own(player).size() == 3, "开荒先完成两件强化手臂和铁皮镀装，建核前再补防御");
            }
            case 20 -> { if (!weaponsReady(player)) return "WAIT"; }
            case 21 -> { if (!tool(player, "arsenalgraft:rift_mechanical_altar")) return "WAIT"; }
            case 22 -> {
                if (own(player).stream().noneMatch(mod -> mod.getTemplateId().equals(id("arsenalgraft:scarred_bone_graft")))) {
                    if (available(player, "bone") < 8) return huntDrops(player, Set.of(Items.BONE), Set.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED));
                    if (available(player, "rotten_flesh") < 4) return huntDrops(player, Set.of(Items.ROTTEN_FLESH), Set.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED));
                    if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 2) || !install(player, "scarred_bone_graft", 1)) return "WAIT";
                }
                if (!gather(player, 80, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE))) return "WAIT";
                // 备粮达标一次即可；已经吃过饭且有四份熟肉时也可继续，避免进食后反复补齐配额。
                foodPrepared |= meat(player) >= 8 || player.getFoodData().getFoodLevel() >= 18
                        && List.of("cooked_beef", "cooked_porkchop", "cooked_mutton", "cooked_chicken")
                        .stream().mapToLong(item -> available(player, item)).sum() >= 4;
                if (!foodPrepared) return huntDrops(player, Set.of(Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN),
                        Set.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN));
                for (String meat : List.of("beef", "porkchop", "mutton", "chicken")) if (available(player, meat) > 0) {
                    action("CRAFT", "minecraft:cooked_" + meat, available(player, meat)); return "WAIT";
                }
                for (String meat : List.of("beef", "porkchop", "mutton", "chicken")) if (available(player, "cooked_" + meat) > 0
                        && inventory(player, BuiltInRegistries.ITEM.get(id("cooked_" + meat))) == 0) {
                    action("WITHDRAW", "minecraft:cooked_" + meat, available(player, "cooked_" + meat)); return "WAIT";
                }
            }
            case 23 -> {
                if (tower == null) {
                    int x = Math.floorDiv(player.getBlockX(), 16) * 16 + 8, z = Math.floorDiv(player.getBlockZ(), 16) * 16 + 8;
                    tower = new BlockPos(x, player.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    towerTop = tower.getY() + 48;
                }
                if (player.position().distanceToSqr(Vec3.atBottomCenterOf(tower)) > 0.25) {
                    if (MINER.idle() && walk == null) walk = new ConquestSurvivalPilot.Plan(
                            requirePath(player, tower), null);
                    return "WAIT";
                }
            }
            case 24 -> { if (player.getY() < towerTop - 1 || !player.onGround()) return "WAIT"; }
            case 25 -> {
                BlockPos seed = new BlockPos(tower.getX(), towerTop - 1, tower.getZ());
                if (!player.serverLevel().getBlockState(seed).is(com.arsenalgraft.block.ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) return "WAIT";
                action("PREVIEW_MECHANICAL", "", 0);
            }
            case 26 -> {
                var core = ConquestRuntime.core(player);
                if (core == null) return "WAIT";
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (core.status() == CoreRecord.Status.PREVIEW) action("BUILD", "", 0);
                if (!core.ready()) return "WAIT";
                if (!weaponsReady(player)) return "WAIT";
                layout = core.layout();
                Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX, "natural_core_built"));
                firstIron = available(player, "iron_ingot");
            }
            case 27 -> {
                battle = ConquestRuntime.battle(player.getUUID());
                if (battle == null) { action("CHALLENGE", "", 0, 1); return "WAIT"; }
                front = battle.fronts()[0]; prelude = battle.prelude();
            }
            case 28 -> {
                if (battle == null) return "自然挑战丢失";
                front = battle.fronts()[0]; prelude = battle.prelude();
                if (!battle.done()) return "WAIT";
                require(battle.won(), battle.result());
                require(available(player, "iron_ingot") >= firstIron + 640, "首胜奖励进入可用库存");
                Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX, "natural_first_victory"));
            }
            case 29 -> { if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 12)) return "WAIT"; }
            case 30 -> {
                if (!install(player, "aether_phase_engine", 1) || !install(player, "thermal_boiler_core", 1)
                        || !install(player, "mechanical_arm", 1)) return "WAIT";
            }
            case 31 -> {
                require(own(player).size() == 7 && ConquestSavedData.get(player.server).dimension(player.level().dimension().location()).stage() == 1,
                        "三件机械开荒、疤骨防御和三件首胜动力链都来自实际付款；无需重复首胜");
            }
            default -> { return "未定义自然阶段 " + phase; }
        }
        return null;
    }

    private static boolean gather(ServerPlayer player, long count, Set<Block> blocks, Set<Item> drops) {
        if (drops.stream().mapToLong(item -> ConquestCrafting.available(player, BuiltInRegistries.ITEM.getKey(item))).sum() >= count) return true;
        if (MINER.idle() && walk == null) walk = ConquestSurvivalPilot.gather(player, blocks, drops);
        return false;
    }

    private static List<BlockPos> requirePath(ServerPlayer player, BlockPos target) {
        var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), target, false);
        if (path == null) throw new IllegalStateException("自然路径不可达 " + target);
        return path;
    }

    private static String huntDrops(ServerPlayer player, Set<Item> drops, Set<EntityType<?>> types) {
        var loose = player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(8),
                item -> drops.contains(item.getItem().getItem()));
        if (!MINER.idle() || walk != null) return "WAIT";
        loose.sort(Comparator.comparingDouble(player::distanceToSqr));
        for (var item : loose) {
            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), item.blockPosition(), false);
            if (path != null) {
                huntId = -1; walk = new ConquestSurvivalPilot.Plan(path, null); return "WAIT";
            }
        }
        var targets = player.serverLevel().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(64),
                entity -> entity.isAlive() && types.contains(entity.getType()));
        targets.sort(Comparator.comparingDouble(player::distanceToSqr));
        for (var target : targets.stream().limit(8).toList()) {
            if (player.canInteractWithEntity(target, 0) && player.hasLineOfSight(target)) {
                huntId = target.getId(); return "WAIT";
            }
            // 近距离但隔着墙或低顶时，继续挖通实际路线；只有够得着且可见才交给攻击操作。
            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), target.blockPosition(), false);
            if (path != null) {
                huntId = target.getId(); walk = new ConquestSurvivalPilot.Plan(path, null); return "WAIT";
            }
        }
        if (ticks % 100 < 20) ArsenalGraft.LOGGER.info("[{}] 等待可到达的自然生物，世界时间 {}，位置 {}，目标 {}，掉落 {}", PREFIX,
                player.serverLevel().getDayTime(), player.blockPosition(),
                targets.stream().limit(8).map(entity -> entity.blockPosition().toString()).toList(),
                loose.stream().map(entity -> entity.blockPosition().toString()).toList());
        BlockPos surface = new BlockPos(player.getBlockX(), player.serverLevel().getHeight(
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()), player.getBlockZ());
        if (surface.getY() > player.getY() + 3) {
            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), surface, false);
            if (path != null) walk = new ConquestSurvivalPilot.Plan(path, null);
        } else {
            // 地表附近的生物耗尽后继续探索，不能站在同一位置等待自然刷新。
            Direction[] directions = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
            for (int attempt = 0; attempt < directions.length; attempt++) {
                int direction = (foodSearchDirection + attempt) % directions.length;
                BlockPos next = player.blockPosition().relative(directions[direction], 40);
                if (!player.serverLevel().hasChunkAt(next)) continue;
                next = new BlockPos(next.getX(), player.serverLevel().getHeight(
                        Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, next.getX(), next.getZ()), next.getZ());
                var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), next, false);
                if (path != null) {
                    foodSearchDirection = direction; huntId = -1; walk = new ConquestSurvivalPilot.Plan(path, null); break;
                }
            }
        }
        return "WAIT";
    }

    private static boolean defend(Minecraft mc) {
        if (phase > 22) return false;
        if (ticks < defenseUntil && mc.level.getEntity(defenseId) instanceof LivingEntity prior
                && prior.isAlive() && mc.player.distanceToSqr(prior) < 64 && mc.player.hasLineOfSight(prior)) {
            hunt(mc, prior); return true;
        }
        LivingEntity nearest = null;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof net.minecraft.world.entity.monster.Monster monster) || !monster.isAlive()
                    || !mc.player.canInteractWithEntity(monster, 0) || !mc.player.hasLineOfSight(monster)) continue;
            if (nearest == null || mc.player.distanceToSqr(monster) < mc.player.distanceToSqr(nearest)) nearest = monster;
        }
        if (nearest == null) return false;
        defenseId = nearest.getId(); defenseUntil = ticks + 60;
        hunt(mc, nearest); return true;
    }

    private static void hunt(Minecraft mc, LivingEntity target) {
        ConquestPlayerPilot.release(mc);
        ConquestSurvivalPilot.select(mc, Items.IRON_SWORD);
        ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter());
        mc.options.keyUp.setDown(mc.player.distanceToSqr(target) > 5);
        mc.options.keyJump.setDown(mc.player.horizontalCollision && mc.player.onGround());
        if (mc.player.canInteractWithEntity(target, 0) && mc.player.hasLineOfSight(target) && mc.player.getAttackStrengthScale(0) > 0.95F) {
            mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static boolean craft(ServerPlayer player, String recipe, String output, long count) {
        if (ConquestCrafting.available(player, id(output)) >= count) return true;
        var value = ConquestCrafting.recipe(id(recipe));
        if (value == null) throw new IllegalStateException("加工目录缺配方 " + recipe);
        long batches = (count - ConquestCrafting.available(player, id(output)) + value.count() - 1) / value.count();
        if (value.costs(player, batches) == null) throw new IllegalStateException("自然原料不足 " + recipe + " x" + batches);
        action("CRAFT", id(recipe).toString(), batches); return false;
    }

    private static boolean tool(ServerPlayer player, String item) {
        Item value = BuiltInRegistries.ITEM.get(id(item));
        if (inventory(player, value) > 0) return true;
        if (craft(player, item, item, 1)) action("WITHDRAW", id(item).toString(), 1);
        return false;
    }

    private static boolean install(ServerPlayer player, String template, int count) {
        var id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", template);
        if (own(player).stream().filter(mod -> mod.getTemplateId().equals(id)).count() >= count) return true;
        if (ticks - actionAt >= 20) {
            actionAt = ticks;
            Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new ModificationActionPacket(
                    ModificationActionPacket.Action.INSTALL, id, null, UUID.randomUUID())));
        }
        return false;
    }

    private static boolean weaponsReady(ServerPlayer player) {
        for (var mod : own(player)) for (var component : mod.getComponents().values())
            if (component instanceof InventoryComponent inventory && inventory.getItem(0).isEmpty()) { configure = mod.getSlotId(); return false; }
        return true;
    }

    private static void configureWeapon(Minecraft mc) {
        if (mc.player.containerMenu instanceof ModificationComponentMenu menu && menu.modificationId().equals(configure)) {
            if (!menu.getSlot(0).getItem().isEmpty()) { mc.player.closeContainer(); configure = null; return; }
            for (int slot = menu.componentSlots(); slot < menu.slots.size(); slot++) if (menu.getSlot(slot).getItem().is(Items.IRON_SWORD)) {
                if (ticks % 10 == 0) mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
                return;
            }
        } else if (ticks % 20 == 0) PacketDistributor.sendToServer(new OpenModificationConfigPacket(configure.toString()));
    }

    private static void equipArmor(Minecraft mc, ResourceLocation item) {
        for (int i = 0; i < 36; i++) if (BuiltInRegistries.ITEM.getKey(mc.player.getInventory().getItem(i).getItem()).equals(item)) {
            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, i < 9 ? i + 36 : i, 0, ClickType.QUICK_MOVE, mc.player); return;
        }
    }

    private static boolean eat(Minecraft mc) {
        if (mc.player.isUsingItem()) return true;
        mc.options.keyUse.setDown(false);
        if (mc.player.getFoodData().getFoodLevel() >= 18) return false;
        for (Item food : List.of(Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_MUTTON, Items.COOKED_CHICKEN))
            if (ConquestSurvivalPilot.select(mc, food)) {
                ConquestPlayerPilot.release(mc); mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                mc.options.keyUse.setDown(true); return true;
            }
        return false;
    }

    private static void pillar(Minecraft mc) {
        if (tower == null || !mc.level.getBlockState(new BlockPos(tower.getX(), towerTop - 2, tower.getZ())).isAir()) {
            ConquestPlayerPilot.release(mc); return;
        }
        BlockPos overhead = mc.player.blockPosition().above(2);
        if (!mc.level.getBlockState(overhead).getCollisionShape(mc.level, overhead).isEmpty()) {
            if (MINER.idle()) MINER.accept(new ConquestSurvivalPilot.Plan(List.of(), overhead));
            MINER.tick(mc); return;
        }
        if (!MINER.idle()) MINER.accept(null);
        ConquestSurvivalPilot.select(mc, Items.COBBLESTONE); ConquestPlayerPilot.release(mc);
        mc.player.setXRot(90); mc.options.keyJump.setDown(true);
        BlockPos floor = new BlockPos(tower.getX(), (int) Math.floor(mc.player.getY()) - 2, tower.getZ());
        if (mc.player.getY() > floor.getY() + 2.01 && !mc.level.getBlockState(floor).isAir()
                && mc.level.getBlockState(floor.above()).isAir())
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false));
    }

    private static void placeSeed(Minecraft mc) {
        if (tower == null) return;
        ConquestPlayerPilot.release(mc);
        ConquestSurvivalPilot.select(mc, com.arsenalgraft.block.ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().asItem());
        BlockPos floor = new BlockPos(tower.getX(), towerTop - 2, tower.getZ());
        if (!mc.level.getBlockState(floor.above()).isAir()) return;
        // 柱顶最后一格使用种核，避免普通圆石侵占巨构底板而阻挡施工。
        mc.player.setXRot(90); mc.options.keyJump.setDown(true);
        if (mc.player.getY() > towerTop + 0.01 && ticks % 5 == 0)
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false));
    }

    private static long meat(ServerPlayer player) {
        return List.of("beef", "porkchop", "mutton", "chicken", "cooked_beef", "cooked_porkchop", "cooked_mutton", "cooked_chicken")
                .stream().mapToLong(item -> available(player, item)).sum();
    }
    private static List<InstalledModification> own(ServerPlayer player) { return List.copyOf(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()); }
    private static long available(ServerPlayer player, String item) { return ConquestCrafting.available(player, id(item)); }
    private static long inventory(ServerPlayer player, Item item) { return player.getInventory().items.stream().filter(stack -> stack.is(item)).mapToLong(net.minecraft.world.item.ItemStack::getCount).sum(); }
    private static ResourceLocation id(String value) { return ResourceLocation.parse(value.contains(":") ? value : "minecraft:" + value); }
    private static void require(boolean value, String description) { if (!value) throw new IllegalStateException(description); }
    private static void action(String action, String key, long amount) { action(action, key, amount, 0); }
    private static void action(String action, String key, long amount, int value) {
        if (ticks - actionAt < 20) return;
        actionAt = ticks;
        Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new ConquestActionPacket(
                ConquestActionPacket.Action.valueOf(action), value, new UUID(0, 0), key, amount, UUID.randomUUID())));
    }
}
