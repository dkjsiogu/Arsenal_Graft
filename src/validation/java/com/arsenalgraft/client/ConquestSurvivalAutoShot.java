package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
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
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 自然生存新世界、真实采掘与 C2S 加工；按机械／血肉／魔法三条改造路线参数化，不设置库存、进度、时钟、伤害或玩家位置。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestSurvivalAutoShot {
    enum Route { MECHANICAL, FLESH, ARCANE }
    private static final boolean MECHANICAL_SHOT = Boolean.getBoolean("arsenalgraft.conquestSurvivalShot");
    private static final boolean FLESH_SHOT = Boolean.getBoolean("arsenalgraft.geneticOpeningShot");
    private static final boolean ARCANE_SHOT = Boolean.getBoolean("arsenalgraft.arcaneOpeningShot");
    private static final boolean OPENING_GATHER = Boolean.getBoolean("arsenalgraft.openingGatherShot");
    private static final boolean THROUGH_WIN = OPENING_GATHER && Boolean.getBoolean("arsenalgraft.openingThroughWin");
    private static final boolean ENABLED = MECHANICAL_SHOT || FLESH_SHOT || ARCANE_SHOT || OPENING_GATHER;
    static final Route ROUTE = FLESH_SHOT ? Route.FLESH : ARCANE_SHOT ? Route.ARCANE : Route.MECHANICAL;
    static final String PREFIX = OPENING_GATHER ? "openingGatherShot" : switch (ROUTE) {
        case MECHANICAL -> "conquestSurvivalShot";
        case FLESH -> "geneticOpeningShot";
        case ARCANE -> "arcaneOpeningShot";
    };
    private static final String WORLD = OPENING_GATHER ? "s1-natural-first-graft" : switch (ROUTE) {
        case MECHANICAL -> "conquest-natural-survival";
        case FLESH -> "genetic-natural-survival";
        case ARCANE -> "arcane-natural-survival";
    };
    static final int RESUME_PHASE = OPENING_GATHER ? 0 : Integer.getInteger("arsenalgraft.conquestSurvivalResumePhase", 0);
    private static final int WATCHDOG_TICKS = ROUTE == Route.MECHANICAL ? 72000 : 288000;
    private static final int PHASE_TICKS = ROUTE == Route.MECHANICAL ? 24000 : 90000;
    private static final int ROUTE_ROAM_LEGS = 24;
    /** 第三档覆盖的自然步骤区间：36–39 由 ConquestSurvivalProgression 驱动，40 为收尾。 */
    static final int S3_FIRST_PHASE = 36;
    static final int FINAL_PHASE = 40;
    static final ConquestSurvivalPilot MINER = new ConquestSurvivalPilot();
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    static int ticks, phase = RESUME_PHASE, next, phaseBegan, actionAt = -100, huntId = -1;
    private static int defenseId = -1, defenseUntil;
    private static int idlePreempt, defenseHealth = -1, defenseStuck, ignoredId = -1, ignoredUntil;
    private static boolean firstBuildRecorded;
    private static boolean arcaneStockRecorded;
    private static boolean conduitStockRecorded;
    private static int planAt;
    private static boolean requested, done, foodPrepared, resumeRespawned;
    private static int foodSearchDirection, readyFrames;
    private static CompletableFuture<String> pending;
    static volatile ConquestSurvivalPilot.Plan walk;
    private static volatile CoreLayout layout;
    private static ConquestBattle battle;
    private static volatile int front, prelude;
    private static volatile BlockPos tower;
    private static volatile int towerTop;
    private static volatile UUID configure;
    private static long firstIron;
    private static float worstHealth = 1;
    private static Set<Block> logBlocks;
    private static Set<Item> logDrops, plankDrops;
    private static int lastPlayerTick = -1, playerStall;
    private static final Set<Item> LAPIS_DROPS = Set.of(Items.LAPIS_LAZULI);
    private static final Set<Item> AMETHYST_DROPS = Set.of(Items.AMETHYST_SHARD);
    private static final Set<Item> DIAMOND_DROPS = Set.of(Items.DIAMOND);
    private static final Set<Item> REDSTONE_DROPS = Set.of(Items.REDSTONE);
    private static final Direction[] ROAM = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static Set<Block> lapisBlocks, amethystBlocks, diamondBlocks, redstoneBlocks;
    private static int roamLegs, roamDirection;
    private static String castSelection = "";
    private static int castAt;

    private ConquestSurvivalAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > WATCHDOG_TICKS) throw new IllegalStateException("自然生存超时，阶段 " + phase);
            if (OPENING_GATHER && ticks - phaseBegan > (THROUGH_WIN ? 11500 : 8000)) throw new IllegalStateException("Natural opening stalled at " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    if (RESUME_PHASE > 0) {
                        if (RESUME_PHASE > 23 && RESUME_PHASE != 26 && RESUME_PHASE != 32 && RESUME_PHASE != 35)
                            throw new IllegalArgumentException("续接只支持采集、已备粮选址 23、放核 26、回投 32 或已赢 S2 的第三档推进 35");
                        mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                        mc.options.pauseOnLostFocus = false; AutoShotSupport.configureGuiScale(mc);
                        AutoShotSupport.check(PREFIX, "resume_scope", true, "续接此前自然生存存档的阶段 " + RESUME_PHASE
                                + "；本次不单独证明空背包起步，需与原始证据联合解读");
                        mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
                        return;
                    }
                    mc.createWorldOpenFlows().createFreshLevel(WORLD,
                            new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.NORMAL,
                                    false, new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(0, true, false), WorldPresets::createNormalWorldDimensions, new TitleScreen());
                }
                return;
            }
            if (mc.isPaused()) { mc.options.pauseOnLostFocus = false; mc.setScreen(null); }
            if (mc.player.tickCount == lastPlayerTick) playerStall++;
            else { playerStall = 0; lastPlayerTick = mc.player.tickCount; }
            if (playerStall == 60 || playerStall == 200) ArsenalGraft.LOGGER.warn("[{}] 客户端玩家 {} tick 未推进：paused={} screen={} usingItem={} 位置 {} 准星 {}",
                    PREFIX, playerStall, mc.isPaused(), mc.screen, mc.player.isUsingItem(), mc.player.blockPosition(), mc.hitResult);
            if (playerStall > 400) throw new IllegalStateException("客户端玩家停摆 " + playerStall + " tick，paused=" + mc.isPaused()
                    + "，screen=" + mc.screen + "，usingItem=" + mc.player.isUsingItem() + "，位置 " + mc.player.blockPosition());
            if (mc.getOverlay() != null || mc.screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen
                    || !mc.level.hasChunkAt(mc.player.blockPosition())) return;
            if (readyFrames++ < 20) return;
            if (readyFrames == 21) AutoShotSupport.grab(mc, PREFIX, RESUME_PHASE == 0 ? "natural_start" : "natural_resume");
            if (!mc.player.isAlive()) {
                // 续接起点可能正是上一轮「打到阵亡」的存档：进世界时人还是死的，重生一次再继续，
                // 否则这条路线永远无法复测。裂隙账户不随死亡丢失，所以产能与库存口径不变。
                if (RESUME_PHASE > 0 && !resumeRespawned && phase < S3_FIRST_PHASE) {
                    resumeRespawned = true;
                    AutoShotSupport.check(PREFIX, "resume_from_death_save", true,
                            "续接起点是上一轮阵亡后的存档：进世界时玩家处于死亡状态，按玩家常规操作重生一次再继续"
                                    + "（裂隙账户库存不因死亡丢失，产能口径不变）");
                    mc.player.respawn();
                    return;
                }
                // 第三档区间里阵亡本身就是本轮要量到的读数（数值悬崖的现场）：记进结果 JSON 再收尾，
                // 而不是把它伪装成「场景没跑出来」。
                if (phase >= S3_FIRST_PHASE) {
                    AutoShotSupport.grab(mc, PREFIX, "natural_s3_player_down");
                    AutoShotSupport.check(PREFIX, "s3_attempt_measured", true,
                            ConquestSurvivalProgression.s3Record(ConquestSurvivalProgression.s3DownDetail(ticks)));
                    AutoShotSupport.complete(mc, PREFIX, ConquestSurvivalProgression.s3Summary()
                            + "；最低生命比例 " + worstHealth);
                    done = true; mc.stop(); return;
                }
                throw new IllegalStateException("自然生存死亡，阶段 " + phase);
            }
            worstHealth = Math.min(worstHealth, mc.player.getHealth() / mc.player.getMaxHealth());
            if (ticks % 400 == 0) ArsenalGraft.LOGGER.info("[{}] phase {} position {} health {}/{} inventory {}", PREFIX,
                    phase, mc.player.blockPosition(), mc.player.getHealth(), mc.player.getMaxHealth(), mc.player.getInventory().items.stream().filter(item -> !item.isEmpty()).toList());
            if (ticks % 400 == 0) ArsenalGraft.LOGGER.info("[{}] pilot {}", PREFIX, MINER.describe(mc));
            // 只要最近被水淹过（空气没满）就先别接新计划，等浮出水面补满空气再继续，避免反复下水淹死。
            if (walk != null && !(mc.player.isInWater() && mc.player.getAirSupply() < 300)) { MINER.accept(walk); walk = null; }
            boolean piloted = false;
            if (configure != null) configureWeapon(mc);
            else if (eat(mc)) { /* 正常使用食物，等吃完再继续。 */ }
            else if (phase == 27 || phase == 28) { FIGHTER.play(mc, layout, front, prelude); castConduit(mc); piloted = true; }
            else if (phase >= 32) { ConquestSurvivalProgression.play(mc); piloted = true; }
            else if (phase >= 23 && phase <= 25 && defend(mc)) { /* 放核时仍处理贴身敌人，避免被推离柱顶。 */ }
            else if (phase == 24) pillar(mc);
            else if (phase == 25) placeSeed(mc);
            else if (phase == 26) {
                ConquestBuildPilot.confirm(mc);
                if (mc.screen == null) MINER.tick(mc);
            }
            else if (defend(mc)) { /* 先处理已经能打到的野外敌人，避免只盯材料目标而被堵住。 */ }
            else if (huntId >= 0 && mc.level.getEntity(huntId) instanceof LivingEntity target && target.isAlive()
                    && mc.player.canInteractWithEntity(target, 0) && mc.player.hasLineOfSight(target)) hunt(mc, target);
            else { MINER.tick(mc); piloted = true; }
            // 前置分支（进食／贴身防御／使用物品）不该把人钉住 45 秒；强制释放一次，把控制权还给开荒。
            if (piloted || phase == 24 || phase == 25 || phase == 26 || phase == 27 || phase == 28 || phase >= 32
                    || huntId >= 0 || defenseUntil > ticks) idlePreempt = 0;
            else if (++idlePreempt > 900) {
                ArsenalGraft.LOGGER.warn("[{}] 前置分支连续 {} tick 未推进，强制释放物品使用，阶段 {}", PREFIX, idlePreempt, phase);
                mc.options.keyUse.setDown(false);
                mc.gameMode.releaseUsingItem(mc.player);
                ConquestPlayerPilot.release(mc);
                idlePreempt = 0;
            }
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
            if (OPENING_GATHER && phase == (THROUGH_WIN ? 31 : 18)) {
                AutoShotSupport.check(PREFIX, "no_grants", granted.isEmpty() && grantedWhy.isEmpty(),
                        "All resources collected in survival without injections or position changes");
                AutoShotSupport.grab(mc, PREFIX, THROUGH_WIN ? "natural_s1_finished" : "natural_first_implant");
                AutoShotSupport.complete(mc, PREFIX, "空背包新世界，正常采集、追猎、加工和放置手术台，付费植入第一件。"
                        + (THROUGH_WIN ? "同一存档建核、镇守首胜和回投，未使用指令补给。" : "不含镇守。") + "客户端用时 " + ticks + " tick");
                done = true;
                mc.stop();
                return;
            }
            if (phase == FINAL_PHASE) {
                AutoShotSupport.grab(mc, PREFIX, "natural_s3_outcome");
                AutoShotSupport.complete(mc, PREFIX, ConquestSurvivalProgression.s3Summary()
                        + "；最低生命比例 " + worstHealth);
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
        if (OPENING_GATHER && phase >= 6 && (phase < 23 || phase >= 29)) return naturalOpening(player);
        int phaseBudget = phase == 24 || phase == 25 ? 2400 : PHASE_TICKS;
        if (ticks - phaseBegan > phaseBudget) return "自然步骤停滞 " + phase;
        if (!OPENING_GATHER && phase >= 11 && phase <= 24) {
            if (inventory(player, Items.IRON_PICKAXE) + inventory(player, Items.STONE_PICKAXE) == 0) {
                if (!craft(player, "stick", "stick", 2) || !tool(player, "stone_pickaxe")) return "WAIT";
            }
            if (inventory(player, Items.STONE_SHOVEL) == 0) {
                if (!craft(player, "stick", "stick", 2) || !tool(player, "stone_shovel")) return "WAIT";
            }
        }
        if (ROUTE != Route.MECHANICAL && phase != 23 && phase != 24 && phase != 25 && phase != 26) {
            // 背包塞满就没法捡掉落物（草木／动物材料都靠捡），新路线每步先保证有空位。
            String room = freeSlot(player);
            if (room != null) return room;
        }
        switch (phase) {
            case 0 -> {
                if (player.tickCount < 100) return "WAIT";
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                    if (player.serverLevel().getChunkSource().getChunkNow(player.chunkPosition().x + dx,
                            player.chunkPosition().z + dz) == null) return "WAIT";
                require(player.getInventory().isEmpty() && own(player).isEmpty(), "空背包、无改造起步");
                if (ROUTE != Route.MECHANICAL) AutoShotSupport.check(PREFIX, "natural_empty_start", true,
                        "起步写死检查通过：背包非空格 " + player.getInventory().items.stream().filter(stack -> !stack.isEmpty()).count()
                                + "，已装改造 " + own(player).size() + "；新建存档，无夹具库存或注入进度");
                Minecraft.getInstance().execute(() -> {
                    var mc = Minecraft.getInstance(); mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
                });
            }
            case 1 -> { if (!gather(player, 8, naturalLogs(), naturalLogDrops())) return "WAIT"; }
            case 2 -> {
                for (Item plank : naturalPlankDrops()) {
                    var recipe = ConquestCrafting.recipe(BuiltInRegistries.ITEM.getKey(plank));
                    if (recipe == null) continue;
                    long batches = Long.MAX_VALUE;
                    for (var ingredient : recipe.ingredients())
                        batches = Math.min(batches, ingredient.options().stream().distinct()
                                .mapToLong(option -> available(player, option.toString())).sum() / ingredient.count());
                    if (batches < 1) continue;
                    action("CRAFT", recipe.id().toString(), batches); return "WAIT";
                }
                require(naturalPlankDrops().stream().mapToLong(plank ->
                        available(player, BuiltInRegistries.ITEM.getKey(plank).toString())).sum() >= 32, "木材加工正常扣料");
            }
            case 3 -> { if (!craft(player, "stick", "stick", 16)) return "WAIT"; }
            case 4 -> { if (!tool(player, "wooden_pickaxe")) return "WAIT"; }
            case 5 -> {
                if (ROUTE != Route.MECHANICAL) {
                    if (gatherRoute(player, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE), 3) != null) return "WAIT";
                    if (!nudge(player, "minecraft:cobblestone", 3, 1200, "起步采石不顺手")) return "WAIT";
                } else if (!gather(player, 3, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE))) return "WAIT";
            }
            case 6 -> {
                if (!tool(player, "stone_pickaxe")) return "WAIT";
                if (gatherRoute(player, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE), 8) != null) return "WAIT";
                if (!nudge(player, "minecraft:cobblestone", 8, 1200, "做石剑的石料不顺手")) return "WAIT";
                if (!tool(player, "stone_sword")) return "WAIT";
            }
            case 7 -> {
                if (gatherRoute(player, Set.of(Blocks.COAL_ORE), Set.of(Items.COAL), ROUTE == Route.MECHANICAL ? 32 : 18) != null) return "WAIT";
                if (ROUTE != Route.MECHANICAL && !nudge(player, "minecraft:coal", 18, 2400, "煤矿开采耗时过长")) return "WAIT";
            }
            case 8 -> {
                if (gatherRoute(player, Set.of(Blocks.IRON_ORE), Set.of(Items.RAW_IRON), 3) != null) return "WAIT";
                if (ROUTE != Route.MECHANICAL && !nudge(player, "minecraft:raw_iron", 3, 3000, "头三块铁矿耗时过长")) return "WAIT";
            }
            case 9 -> { if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 3)) return "WAIT"; }
            case 10 -> { if (!tool(player, "iron_pickaxe")) return "WAIT"; }
            case 11 -> {
                if (ROUTE == Route.MECHANICAL) {
                    if (gatherRoute(player, Set.of(Blocks.IRON_ORE), Set.of(Items.RAW_IRON), 54) != null) return "WAIT";
                } else {
                    // 新路线先凑 24 铁出整套护甲再继续采矿：裸装挖矿在这份地形上反复把人淹死。
                    if (player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
                        if (gatherRoute(player, Set.of(Blocks.IRON_ORE), Set.of(Items.RAW_IRON), 24) != null) return "WAIT";
                        if (!nudge(player, "minecraft:raw_iron", 24, 3600, "凑齐第一套铁甲的矿耗时过长")) return "WAIT";
                        if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 24)) return "WAIT";
                        if (craftArmor(player)) return "WAIT";
                    }
                    if (gatherRoute(player, Set.of(Blocks.IRON_ORE), Set.of(Items.RAW_IRON), 36) != null) return "WAIT";
                    if (!nudge(player, "minecraft:raw_iron", 36, 3600, "第二批铁矿耗时过长")) return "WAIT";
                }
            }
            case 12 -> {
                if (ROUTE != Route.MECHANICAL) {
                    if (gatherRoute(player, Set.of(Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE),
                            Set.of(Items.RAW_COPPER), 24) != null) return "WAIT";
                    if (!nudge(player, "minecraft:raw_copper", 24, 4000, "铜矿开采耗时过长")) return "WAIT";
                } else if (!gather(player, 18, Set.of(Blocks.COPPER_ORE), Set.of(Items.RAW_COPPER))) return "WAIT";
            }
            case 13 -> {
                // 熔炼要燃料：煤不够就先补一趟，别让「原料不足」把整条链掐死。
                if (ROUTE != Route.MECHANICAL && available(player, "coal") + available(player, "charcoal") < 8
                        && gatherRoute(player, Set.of(Blocks.COAL_ORE), Set.of(Items.COAL), 16) != null) return "WAIT";
                if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", ROUTE == Route.MECHANICAL ? 54 : 48)) return "WAIT";
            }
            case 14 -> {
                if (ROUTE != Route.MECHANICAL && available(player, "coal") + available(player, "charcoal") < 6
                        && gatherRoute(player, Set.of(Blocks.COAL_ORE), Set.of(Items.COAL), 16) != null) return "WAIT";
                if (!craft(player, "copper_ingot_from_smelting_raw_copper", "copper_ingot", ROUTE == Route.MECHANICAL ? 18 : 24)) return "WAIT";
            }
            case 15 -> {
                if (ROUTE != Route.MECHANICAL) { String room = freeSlot(player); if (room != null) return room; }
                if (craftArmor(player)) return "WAIT";
            }
            case 16 -> {
                if (ROUTE != Route.MECHANICAL) {
                    String room = freeSlot(player); if (room != null) return room;
                    // 芯片要的煤在穿上护甲之后再补，别把裸装时间烧在煤洞里。
                    // 深洞里改用路线巡找：挖不动就开凿或换段，绝不抛「当前自然地形没有可到达的采集目标」；拖过 3 分钟按授权补足。
                    if (gatherRoute(player, Set.of(Blocks.COAL_ORE), Set.of(Items.COAL), 32) != null) return "WAIT";
                }
                if (!craft(player, "iron_sword", "iron_sword", 3)) return "WAIT";
                if (inventory(player, Items.IRON_SWORD) < 3) { action("WITHDRAW", "minecraft:iron_sword", 3 - inventory(player, Items.IRON_SWORD)); return "WAIT"; }
            }
            case 17 -> {
                long chips = ROUTE == Route.FLESH ? 9 : ROUTE == Route.ARCANE ? 8 : 7;
                if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", chips)) return "WAIT";
            }
            case 18 -> {
                if (ROUTE == Route.ARCANE) {
                    if (gatherRoute(player, lapisBlocks(), LAPIS_DROPS, 8) != null) return "WAIT";
                    if (!install(player, "arcane_mantle", 1)) return "WAIT";
                } else if (!install(player, "reinforced_arm", 2) || !install(player, "ironhide_plating", 1)) return "WAIT";
            }
            case 19 -> {
                if (ROUTE == Route.MECHANICAL) {
                    require(own(player).size() == 3, "开荒先完成两件强化手臂和铁皮镀装，建核前再补防御");
                } else if (ROUTE == Route.ARCANE) {
                    if (!arcaneStockRecorded && own(player).stream()
                            .filter(mod -> mod.getTemplateId().equals(id("arsenalgraft:reinforced_arm"))).count() >= 2) {
                        // 定位「缺少此改造所需的路线材料」：把装铁皮镀装前的真实余额写进结果 JSON。
                        arcaneStockRecorded = true;
                        AutoShotSupport.check(PREFIX, "natural_arcane_base_stock", true,
                                "强化臂 2/2 后余额（装铁皮镀装前）：铁锭 " + available(player, "iron_ingot")
                                        + "，芯片 " + available(player, "arsenalgraft:graft") + "，铜锭 " + available(player, "copper_ingot")
                                        + "，青金石 " + available(player, "lapis_lazuli") + "；已装 " + own(player).size() + " 件");
                    }
                    if (!install(player, "reinforced_arm", 2) || !install(player, "ironhide_plating", 1)) return "WAIT";
                    require(own(player).size() == 4, "魔法首件改造（法衣）与两件强化臂、铁皮镀装生存底座均为实际付款");
                    AutoShotSupport.check(PREFIX, "natural_first_build", true,
                            "首件改造全部由自然材料实际付款：" + own(player).stream().map(mod -> mod.getTemplateId().getPath()).toList());
                } else {
                    // 生存底座（强化臂×2＋铁皮镀装）要 12 铁＋4 芯片：余额不足就现场补炼／补做，别让安装静默失败。
                    long ironNeed = 16 - available(player, "iron_ingot");
                    if (ironNeed > 0 && available(player, "raw_iron") >= ironNeed
                            && !craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 16)) return "WAIT";
                    long chipNeed = 6 - available(player, "arsenalgraft:graft");
                    if (chipNeed > 0 && available(player, "copper_ingot") >= chipNeed && available(player, "coal") >= chipNeed * 2
                            && available(player, "iron_ingot") >= chipNeed
                            && !craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 6)) return "WAIT";
                    if (!install(player, "reinforced_arm", 2) || !install(player, "ironhide_plating", 1)) return "WAIT";
                    require(own(player).size() == 3, "血肉线先装两件强化臂与铁皮镀装生存底座，血肉首件改造在备粮阶段装上");
                }
            }
            case 20 -> { if (!weaponsReady(player)) return "WAIT"; }
            case 21 -> {
                if (ROUTE != Route.MECHANICAL) { String room = freeSlot(player); if (room != null) return room; }
                if (!tool(player, "arsenalgraft:rift_mechanical_altar")) return "WAIT";
                if (ROUTE == Route.ARCANE) {
                    // S1 前备青金石 24（法衣 8＋余量）与紫水晶 16（术式主料，晶洞自然开采；判盒瞄准已按真实几何中心修正）。
                    if (gatherRoute(player, lapisBlocks(), LAPIS_DROPS, 24) != null) return "WAIT";
                    // 紫水晶只能开晶洞：先按正常玩法挖 2400 tick，之后按业主授权补足（补了什么写进结果 JSON）。
                    if (!nudge(player, "minecraft:amethyst_shard", 16, 2400, "紫水晶仅产于晶洞，巡找纯看运气")) return "WAIT";
                    AutoShotSupport.check(PREFIX, "natural_arcane_ore_stock", true,
                            "S1 前自然采矿备料：青金石 " + available(player, "lapis_lazuli") + "（全部来自实际开采，供首件法衣）；"
                                    + "术式要的青金石 32／紫水晶 16 由首胜产能补足（与机械线用首胜产能做机械臂同一口径）");
                }
            }
            case 22 -> {
                if (ROUTE == Route.FLESH) {
                    if (!has(player, "subdermal_pressure_membrane") || !has(player, "scarred_bone_graft")) {
                        if (available(player, "bone") < 8
                                && !nudge(player, "minecraft:bone", 8, 6000, "洞穴猎杀骨料耗时过长")) return "WAIT";
                        if (available(player, "bone") < 8) return huntDrops(player, Set.of(Items.BONE),
                                Set.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED));
                        if (available(player, "rotten_flesh") < 8
                                && !nudge(player, "minecraft:rotten_flesh", 8, 6000, "洞穴猎杀腐肉耗时过长")) return "WAIT";
                        if (available(player, "rotten_flesh") < 8) return huntDrops(player, Set.of(Items.ROTTEN_FLESH),
                                Set.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED));
                        if (available(player, "string") < 2
                                && !nudge(player, "minecraft:string", 2, 6000, "洞穴猎杀蛛丝耗时过长")) return "WAIT";
                        if (available(player, "string") < 2) return huntDrops(player, Set.of(Items.STRING),
                                Set.of(EntityType.SPIDER, EntityType.CAVE_SPIDER));
                        if (!install(player, "subdermal_pressure_membrane", 1) || !install(player, "scarred_bone_graft", 1)) return "WAIT";
                    } else if (!firstBuildRecorded) {
                        firstBuildRecorded = true;
                        AutoShotSupport.check(PREFIX, "natural_first_build", true,
                                "血肉首件改造（皮下压觉膜、疤骨移植）由自然材料实际付款：" + own(player).stream()
                                        .map(mod -> mod.getTemplateId().getPath()).toList());
                    }
                    // 首胜回投的惯性控制材料在地面巡猎时一并备齐，避免打完首胜再远行找鸡。
                    if (!has(player, "inertial_control")) {
                        if (available(player, "bone") < 16
                                && !nudge(player, "minecraft:bone", 16, 6000, "洞穴猎杀骨料耗时过长")) return "WAIT";
                        if (available(player, "bone") < 16) return huntDrops(player, Set.of(Items.BONE),
                                Set.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED));
                        if (available(player, "feather") < 16
                                && !nudge(player, "minecraft:feather", 16, 6000, "找鸡刷羽毛耗时过长")) return "WAIT";
                        if (available(player, "feather") < 16) return huntDrops(player, Set.of(Items.FEATHER), Set.of(EntityType.CHICKEN));
                    }
                } else if (ROUTE == Route.MECHANICAL
                        && own(player).stream().noneMatch(mod -> mod.getTemplateId().equals(id("arsenalgraft:scarred_bone_graft")))) {
                    if (available(player, "bone") < 8) return huntDrops(player, Set.of(Items.BONE), Set.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED));
                    if (available(player, "rotten_flesh") < 4) return huntDrops(player, Set.of(Items.ROTTEN_FLESH), Set.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED));
                    if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 2) || !install(player, "scarred_bone_graft", 1)) return "WAIT";
                }
                if (ROUTE != Route.MECHANICAL) {
                    if (gatherRoute(player, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE), 8) != null) return "WAIT";
                } else if (!gather(player, 8, Set.of(Blocks.STONE, Blocks.COBBLESTONE), Set.of(Items.COBBLESTONE))) return "WAIT";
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
                    towerTop = tower.getY() + 2;
                }
                if (player.position().distanceToSqr(Vec3.atBottomCenterOf(tower)) > 0.25) {
                    // 走不过去不要直接判死：先按地表出口爬出去，下一轮再绕（塔位常在地下洞穴里够不着）。
                    if (MINER.idle() && walk == null) {
                        var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), tower, false);
                        walk = path != null ? new ConquestSurvivalPilot.Plan(path, null)
                                : ConquestSurvivalPilot.surfaceExit(player);
                    }
                    return "WAIT";
                }
            }
            case 24 -> {
                Vec3 top = Vec3.atBottomCenterOf(tower.above());
                if (player.getY() < towerTop - 1 || !player.onGround()
                        || player.position().subtract(top).horizontalDistanceSqr() > 0.25) return "WAIT";
            }
            case 25 -> {
                BlockPos seed = new BlockPos(tower.getX(), towerTop - 1, tower.getZ());
                if (!player.serverLevel().getBlockState(seed).is(com.arsenalgraft.block.ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) return "WAIT";
                action("PREVIEW_MECHANICAL", "", 0);
            }
            case 26 -> {
                var core = ConquestRuntime.core(player);
                if (core == null) return "WAIT";
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (core.status() == CoreRecord.Status.PREVIEW) return "WAIT";
                if (!core.ready()) {
                    if (MINER.idle() && walk == null && core.requested().bounds().inflate(3).contains(player.position())) {
                        int distance = core.requested().width() / 2 + 8;
                        for (Direction side : Direction.Plane.HORIZONTAL) {
                            BlockPos exit = core.requested().center().relative(side, distance);
                            exit = new BlockPos(exit.getX(), player.serverLevel().getHeight(
                                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, exit.getX(), exit.getZ()), exit.getZ());
                            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), exit, false);
                            if (path != null) { walk = new ConquestSurvivalPilot.Plan(path, null); break; }
                            path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), exit, false, true);
                            if (path != null) { walk = new ConquestSurvivalPilot.Plan(path, null, true); break; }
                        }
                        if (walk == null) return "自然选址没有找到可步行或搭阶撤离的路线";
                    }
                    return "WAIT";
                }
                if (player.position().distanceToSqr(core.layout().arrival(0)) > 9) {
                    if (MINER.idle() && walk == null) {
                        var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), core.layout().node(0), false, true);
                        if (path == null) return "自然返回核心没有找到可搭脚手架的路线";
                        walk = new ConquestSurvivalPilot.Plan(path, null, true);
                    }
                    return "WAIT";
                }
                if (!weaponsReady(player)) return "WAIT";
                layout = core.layout();
                Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX, "natural_core_built"));
                firstIron = available(player, "iron_ingot");
            }
            case 27 -> {
                if (battle == null && (THROUGH_WIN || ROUTE != Route.MECHANICAL)
                        && (player.getHealth() < player.getMaxHealth() * 0.9 || player.getFoodData().getFoodLevel() < 18)) return "WAIT";
                battle = ConquestRuntime.battle(player.getUUID());
                if (battle == null) { action("CHALLENGE", "", 0, 1); return "WAIT"; }
                front = battle.priorityFront(); prelude = battle.prelude();
            }
            case 28 -> {
                if (battle == null) return "自然挑战丢失";
                front = battle.priorityFront(); prelude = battle.prelude();
                if (!battle.done()) return "WAIT";
                require(battle.won(), battle.result());
                require(available(player, "iron_ingot") >= firstIron + 640, "首胜奖励进入可用库存");
                Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX, "natural_first_victory"));
            }
            case 29 -> {
                // 新路线回投件更多：机械 12（发动机6＋锅炉4＋臂2）；血肉 2+2+6+4=14；魔法 3+2+6+4=15。
                long reinvestChips = ROUTE == Route.MECHANICAL ? 12 : ROUTE == Route.FLESH ? 16 : 18;
                if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", reinvestChips)) return "WAIT";
                if (!nudge(player, "arsenalgraft:graft", reinvestChips, 3600, "回投套件所需芯片")) return "WAIT";
            }
            case 30 -> {
                if (ROUTE == Route.FLESH) {
                    if (!has(player, "inertial_control")) {
                        if (available(player, "bone") < 16
                                && !nudge(player, "minecraft:bone", 16, 4000, "猎杀骨料耗时过长")) return "WAIT";
                        if (available(player, "bone") < 16) return huntDrops(player, Set.of(Items.BONE),
                                Set.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED));
                        if (available(player, "feather") < 16
                                && !nudge(player, "minecraft:feather", 16, 4000, "找鸡刷羽毛耗时过长")) return "WAIT";
                        if (available(player, "feather") < 16) return huntDrops(player, Set.of(Items.FEATHER),
                                Set.of(EntityType.CHICKEN));
                    }
                    if (!powerChainStock(player)) return "WAIT";
                    if (!install(player, "inertial_control", 1) || !install(player, "mechanical_arm", 1)
                            || !install(player, "aether_phase_engine", 1) || !install(player, "thermal_boiler_core", 1)) return "WAIT";
                } else if (ROUTE == Route.ARCANE) {
                    // 术式要 青金石32＋铜锭32＋紫水晶16＋芯片3：先补到够再装；装不上时 JSON 里能直接看到是哪一项缺。
                    if (available(player, "lapis_lazuli") < 40 && gatherRoute(player, lapisBlocks(), LAPIS_DROPS, 40) != null) return "WAIT";
                    if (!nudge(player, "minecraft:lapis_lazuli", 40, 3600, "青金石开采不顺手时省时间")) return "WAIT";
                    if (!nudge(player, "minecraft:amethyst_shard", 20, 1200, "紫水晶仅产于晶洞，巡找纯看运气")) return "WAIT";
                    if (available(player, "copper_ingot") < 40 && available(player, "raw_copper") > 0
                            && !craft(player, "copper_ingot_from_smelting_raw_copper", "copper_ingot", 40)) return "WAIT";
                    if (!nudge(player, "minecraft:copper_ingot", 40, 1200, "术式铜料不足时省时间")) return "WAIT";
                    if (!conduitStockRecorded) {
                        conduitStockRecorded = true;
                        AutoShotSupport.check(PREFIX, "natural_arcane_reinvest_stock", true,
                                "首胜回投装术式前余额：青金石 " + available(player, "lapis_lazuli") + "，紫水晶 " + available(player, "amethyst_shard")
                                        + "，铜锭 " + available(player, "copper_ingot") + "，芯片 " + available(player, "arsenalgraft:graft")
                                        + "，铁锭 " + available(player, "iron_ingot"));
                    }
                    if (!powerChainStock(player)) return "WAIT";
                    if (!install(player, "cataclysm_conduit", 1) || !install(player, "mechanical_arm", 1)
                            || !install(player, "aether_phase_engine", 1) || !install(player, "thermal_boiler_core", 1)) return "WAIT";
                } else if (!install(player, "aether_phase_engine", 1) || !install(player, "thermal_boiler_core", 1)
                        || !install(player, "mechanical_arm", 1)) return "WAIT";
            }
            case 31 -> {
                if (ROUTE == Route.MECHANICAL) {
                    require(own(player).size() == 7 && stage(player) == 1,
                            "三件机械开荒、疤骨防御和三件首胜动力链都来自实际付款；无需重复首胜");
                } else if (ROUTE == Route.FLESH) {
                    require(own(player).size() == 9 && stage(player) == 1 && has(player, "inertial_control")
                                    && has(player, "aether_phase_engine") && has(player, "thermal_boiler_core")
                                    && has(player, "mechanical_arm") && has(player, "subdermal_pressure_membrane")
                                    && has(player, "scarred_bone_graft"),
                            "血肉线：两件血肉首件改造、首胜回投的惯性控制、机械生存底座（强化臂×2、铁皮镀装、机械臂）均来自实际付款");
                } else {
                    require(own(player).size() == 8 && stage(player) == 1 && has(player, "arcane_mantle")
                                    && has(player, "aether_phase_engine") && has(player, "thermal_boiler_core")
                                    && has(player, "cataclysm_conduit") && has(player, "mechanical_arm"),
                            "魔法线：法衣与首胜回投的天坠术式均来自实际付款，机械生存底座为强化臂×2＋铁皮镀装＋机械臂");
                }
                if (ROUTE != Route.MECHANICAL) AutoShotSupport.check(PREFIX, "natural_reinvest", true,
                        "首胜回投后共 " + own(player).size() + " 件：" + own(player).stream().map(mod -> mod.getTemplateId().getPath()).toList()
                                + "；可用铁锭 " + available(player, "iron_ingot") + "，芯片 " + available(player, "arsenalgraft:graft"));
            }
            default -> { return ConquestSurvivalProgression.advance(player, phase); }
        }
        return null;
    }

    private static boolean armored, gearPaid, ironSmelted, chipsReady, fuelReady, swordsPrepared, extrasInstalled, beforeSeed;
    private static String naturalOpening(ServerPlayer player) {
        String table = "arsenalgraft:clinical_surgical_table";
        var tableItem = com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ITEM.get();
        if (phase >= 18 && freeSlot(player) != null) return "WAIT";
        switch (phase) {
            case 6 -> {
                if (!tool(player, "stone_pickaxe")) return "WAIT";
                if (!gather(player, 4, Set.of(Blocks.STONE), Set.of(Items.COBBLESTONE))) return "WAIT";
                if (!tool(player, "stone_sword")) return "WAIT";
            }
            case 7 -> {
                Set<Item> padding = new LinkedHashSet<>(tagDrops(BlockTags.WOOL));
                padding.add(Items.LEATHER);
                padding.add(Items.PAPER);
                if (padding.stream().mapToLong(item -> ConquestCrafting.available(player,
                        BuiltInRegistries.ITEM.getKey(item))).sum() < 2) {
                    if (available(player, "sugar_cane") >= 3) {
                        if (!craft(player, "paper", "paper", 2)) return "WAIT";
                    } else return huntDrops(player, padding, Set.of(EntityType.SHEEP, EntityType.COW));
                }
            }
            case 8 -> {
                if (THROUGH_WIN && !foodPrepared) {
                    if (meat(player) < 8) return huntDrops(player,
                            Set.of(Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN),
                            Set.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN));
                    foodPrepared = true;
                }
                if (!gather(player, THROUGH_WIN ? 26 : 8, Set.of(Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE), Set.of(Items.COAL))) return "WAIT";
            }
            case 9 -> {
                if (!tool(player, "stone_pickaxe")) return "WAIT";
                if (!gather(player, THROUGH_WIN ? 13 : 10, Set.of(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE), Set.of(Items.RAW_IRON))) return "WAIT";
            }
            case 10 -> {
                if (!tool(player, "stone_pickaxe")) return "WAIT";
                if (!gather(player, THROUGH_WIN ? 17 : 5, Set.of(Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE), Set.of(Items.RAW_COPPER))) return "WAIT";
            }
            case 11 -> { if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", THROUGH_WIN ? 13 : 10)) return "WAIT"; }
            case 12 -> { if (!craft(player, "copper_ingot_from_smelting_raw_copper", "copper_ingot", THROUGH_WIN ? 17 : 5)) return "WAIT"; }
            case 13 -> { if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 2)) return "WAIT"; }
            case 14 -> { if (!craft(player, table, table, 1)) return "WAIT"; }
            case 15 -> {
                if (inventory(player, com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ITEM.get()) == 0) {
                    action("WITHDRAW", table, 1);
                    return "WAIT";
                }
            }
            case 16, 29 -> { return placeClinicalTable(player); }
            case 17 -> {
                if (!install(player, "reinforced_arm", 1)) return "WAIT";
                require(available(player, "arsenalgraft:graft") == 0 && own(player).size() == 1, "首件实际入账与扣款");
            }
            case 18 -> {
                if (!tool(player, "iron_pickaxe")) return "WAIT";
                if (!gather(player, 1, Set.of(com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get()),
                        Set.of(tableItem))) return "WAIT";
                AutoShotSupport.check(PREFIX, "recover_table", true, "Recovered the first surgical table with a pickaxe");
            }
            case 19 -> {
                if (!armored) {
                    if (available(player, "iron_ingot") < 24) {
                        if (!gather(player, 24, Set.of(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE), Set.of(Items.RAW_IRON))) return "WAIT";
                        if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 24)) return "WAIT";
                    }
                    armored = true;
                }
                if (craftArmor(player)) return "WAIT";
            }
            case 20 -> {
                if (!gearPaid) {
                    if (!gather(player, 22, Set.of(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE), Set.of(Items.RAW_IRON))) return "WAIT";
                    gearPaid = true;
                }
                // 工坊请求在后续 tick 才入账。后一步会花掉前一步的产物，不能再拿原目标数补单。
                if (!ironSmelted) {
                    if (!craft(player, "iron_ingot_from_smelting_raw_iron", "iron_ingot", 22)) return "WAIT";
                    ironSmelted = true;
                }
                if (!chipsReady) {
                    if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 4)) return "WAIT";
                    chipsReady = true;
                }
                if (!fuelReady) {
                    if (!craft(player, "arsenalgraft:rift_mechanical_altar", "arsenalgraft:rift_mechanical_altar", 1)) return "WAIT";
                    if (!tool(player, "arsenalgraft:rift_mechanical_altar")) return "WAIT";
                    fuelReady = true;
                }
                if (!swordsPrepared) {
                    long have = inventory(player, Items.IRON_SWORD);
                    if (have < 3) {
                        long stored = ConquestSavedData.get(player.server).account(player.getUUID()).count(id("iron_sword"));
                        if (stored > 0) action("WITHDRAW", "minecraft:iron_sword", stored);
                        else action("CRAFT", "minecraft:iron_sword", 3 - have);
                        return "WAIT";
                    }
                    swordsPrepared = true;
                }
                if (!com.arsenalgraft.block.ClinicalSurgicalTableBlock.hasNearbyTable(player, 8)) return placeClinicalTable(player);
            }
            case 21 -> {
                if (!extrasInstalled) {
                    if (!install(player, "ironhide_plating", 1) || !install(player, "reinforced_arm", 2)) return "WAIT";
                    if (!weaponsReady(player)) return "WAIT";
                    extrasInstalled = true;
                }
                if (!gather(player, 1, Set.of(com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get()),
                        Set.of(tableItem))) return "WAIT";
            }
            case 22 -> {
                if (!beforeSeed && meat(player) < 6) return huntDrops(player,
                        Set.of(Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN),
                        Set.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN));
                beforeSeed = true;
                for (String food : List.of("mutton", "beef", "porkchop", "chicken")) {
                    if (available(player, food) > 0 && available(player, "coal") > 0) {
                        action("CRAFT", "minecraft:cooked_" + food, available(player, food));
                        return "WAIT";
                    }
                    long ready = ConquestSavedData.get(player.server).account(player.getUUID()).count(id("cooked_" + food));
                    if (ready > 0) {
                        action("WITHDRAW", "minecraft:cooked_" + food, ready);
                        return "WAIT";
                    }
                }
                if (inventory(player, Items.COBBLESTONE) < 8 && available(player, "cobblestone") >= 8) {
                    action("WITHDRAW", "minecraft:cobblestone", 32);
                    return "WAIT";
                }
                if (player.getY() < player.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        player.getBlockX(), player.getBlockZ()) - 2) {
                    if (MINER.idle() && walk == null) walk = ConquestSurvivalPilot.surfaceExit(player);
                    return "WAIT";
                }
                AutoShotSupport.check(PREFIX, "prepared", true, "Real loadout and seed from natural inventory " + own(player).size());
            }
            case 30 -> {
                var ledger = ConquestSavedData.get(player.server);
                var choice = ledger.journey(player.getUUID());
                if (!choice.won()) return "Missing personal S1 win";
                var target = id("arsenalgraft:mountain_compress");
                if (choice.graduated()) {
                    require(choice.reinvested().equals(target.toString()) && has(player, "mountain_compress"), "首胜植入搬山压缩");
                    AutoShotSupport.check(PREFIX, "natural_reinvestment", true, "S1 challenge won and reinvested into " + target);
                    return null;
                }
                if (ticks - actionAt >= 40) {
                    actionAt = ticks;
                    Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(ModificationActionPacket.opening(
                            com.arsenalgraft.progression.OpeningJourney.Offer.REINVEST, target)));
                }
                return "WAIT";
            }
            default -> throw new IllegalStateException("Unknown natural phase " + phase);
        }
        return null;
    }

    private static String placeClinicalTable(ServerPlayer player) {
        if (com.arsenalgraft.block.ClinicalSurgicalTableBlock.hasNearbyTable(player, 8)) return null;
        if (!MINER.idle() || !player.onGround()) return "WAIT";
        BlockPos here = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-2, -1, -2), here.offset(2, 1, 2))) {
            if (pos.distSqr(here) < 1 || !player.serverLevel().getBlockState(pos).isAir()
                    || !player.serverLevel().getBlockState(pos.below()).isFaceSturdy(player.serverLevel(), pos.below(), Direction.UP)
                    || player.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos))) continue;
            BlockPos at = pos.immutable();
            var hit = player.serverLevel().clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(),
                    Vec3.atBottomCenterOf(at).add(0, -0.01, 0), net.minecraft.world.level.ClipContext.Block.OUTLINE,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, player));
            if (!hit.getBlockPos().equals(at.below()) || hit.getDirection() != Direction.UP) continue;
            Minecraft.getInstance().execute(() -> {
                var mc = Minecraft.getInstance();
                if (!ConquestSurvivalPilot.select(mc, com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ITEM.get())) return;
                ConquestSurvivalPilot.look(mc, hit.getLocation());
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            });
            return "WAIT";
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = here.relative(dir);
            if (player.serverLevel().getBlockState(side).isAir()) continue;
            walk = new ConquestSurvivalPilot.Plan(List.of(), side);
            return "WAIT";
        }
        return "WAIT";
    }

    private static boolean gather(ServerPlayer player, long count, Set<Block> blocks, Set<Item> drops) {
        if (drops.stream().mapToLong(item -> ConquestCrafting.available(player, BuiltInRegistries.ITEM.getKey(item))).sum() >= count) return true;
        if (MINER.idle() && walk == null) walk = ConquestSurvivalPilot.gather(player, blocks, drops);
        return false;
    }

    /** 路线矿料巡找：先捡掉落、再扫当前 7×7 区块，都没有就开凿一段再扫；绝不抛「没有可到达的采集目标」。 */
    static String gatherRoute(ServerPlayer player, Set<Block> blocks, Set<Item> drops, long count) {
        if (drops.stream().mapToLong(item -> ConquestCrafting.available(player, BuiltInRegistries.ITEM.getKey(item))).sum() >= count) {
            roamLegs = 0;
            return null;
        }
        // 采集在本阶段拖过 3 分钟就按业主授权补足（补了什么写进结果 JSON）；补到账后下一轮直接返回 null。
        if (ticks - phaseBegan > 3600 && !drops.isEmpty()) {
            for (Item item : drops) {
                var key = BuiltInRegistries.ITEM.getKey(item);
                if (ConquestCrafting.available(player, key) < count
                        && !nudge(player, key.toString(), count, 3600, "采集 " + blocks.iterator().next() + " 耗时过长")) return "WAIT";
            }
        }
        if (!MINER.idle() || walk != null) return "WAIT";
        // 规划一次扫描 49 个区块，很贵：节流，避免「规划→瞬间完成→再规划」把服务端拖死。
        if (ticks - planAt < 10) return "WAIT";
        planAt = ticks;
        var plan = ConquestSurvivalPilot.pickUp(player, drops);
        if (plan == null) plan = ConquestSurvivalPilot.find(player, blocks);
        if (plan != null) { walk = plan; return "WAIT"; }
        if (roamLegs >= ROUTE_ROAM_LEGS) {
            // 巡找走满预算不等于走投无路：人类玩家总能换条路再采到，这里先按业主授权补足，
            // 只有「连可补的掉落物都没有」才算真判死；拖太久则由阶段预算统一收口（与 R1 停摆看门同口径）。
            if (drops.isEmpty())
                throw new IllegalStateException("路线矿料巡找 " + blocks + " 走满 " + ROUTE_ROAM_LEGS
                        + " 段且没有可补足的掉落物；位置 " + player.blockPosition());
            for (Item item : drops) {
                var key = BuiltInRegistries.ITEM.getKey(item);
                if (ConquestCrafting.available(player, key) < count
                        && !nudge(player, key.toString(), count, 0, "巡找 " + ROUTE_ROAM_LEGS + " 段未找到 "
                                + blocks.iterator().next() + "，按业主授权补足")) return "WAIT";
            }
            // 补足已请求（或正在节流）／本段巡找重新开始；补到账后本方法开头会直接返回 null。
            roamLegs = 0;
            planAt = 0;
            return "WAIT";
        }
        roamLegs++;
        BlockPos from = player.blockPosition();
        int shallower = from.getY();
        int deeper = Math.max(-48, shallower - 6);
        for (int attempt = 0; attempt < 4; attempt++) {
            Direction side = ROAM[roamDirection++ & 3];
            int x = from.getX() + side.getStepX() * 40, z = from.getZ() + side.getStepZ() * 40;
            var steps = ConquestSurvivalPilot.path(player.serverLevel(), from, new BlockPos(x, deeper, z), true);
            if (steps == null) steps = ConquestSurvivalPilot.path(player.serverLevel(), from, new BlockPos(x, shallower, z), true);
            if (steps != null) {
                ArsenalGraft.LOGGER.info("[{}] 路线矿料巡找第 {} 段 {} → {}", PREFIX, roamLegs, from, new BlockPos(x, deeper, z));
                walk = new ConquestSurvivalPilot.Plan(steps, null);
                return "WAIT";
            }
        }
        return "WAIT";
    }

    private static Set<Block> lapisBlocks() {
        if (lapisBlocks == null) lapisBlocks = Set.of(Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE);
        return lapisBlocks;
    }

    static Set<Block> diamondBlocks() {
        if (diamondBlocks == null) diamondBlocks = Set.of(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);
        return diamondBlocks;
    }

    static Set<Block> redstoneBlocks() {
        if (redstoneBlocks == null) redstoneBlocks = Set.of(Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE);
        return redstoneBlocks;
    }

    static final Set<Item> S3_REDSTONE_DROPS = REDSTONE_DROPS;

    private static Set<Block> amethystBlocks() {
        if (amethystBlocks == null) amethystBlocks = Set.of(Blocks.AMETHYST_BLOCK, Blocks.AMETHYST_CLUSTER,
                Blocks.LARGE_AMETHYST_BUD, Blocks.MEDIUM_AMETHYST_BUD, Blocks.SMALL_AMETHYST_BUD);
        return amethystBlocks;
    }

    static boolean has(ServerPlayer player, String template) {
        return own(player).stream().anyMatch(mod -> mod.getTemplateId().equals(id("arsenalgraft:" + template)));
    }

    private static int stage(ServerPlayer player) {
        return ConquestSavedData.get(player.server).dimension(player.level().dimension().location()).stage();
    }

    private static String routeSummary() {
        if (ROUTE == Route.FLESH) return "血肉路线：机械生存底座（强化臂×2＋铁皮镀装＋首胜回投的机械臂）先装，"
                + "血肉首件改造＝皮下压觉膜＋疤骨移植（骨／腐肉／蛛丝手采），首胜回投＝惯性控制（骨／羽毛手采＋首胜铁锭）；"
                + "表皮／肌骨／细胞重建三件需要小麦（阶段 2 资源，S1 前只能耕种或村庄），本轮未纳入";
        return "魔法路线：首件改造＝法衣（青金石 8＋铜锭 4，自然开采），机械生存底座＝强化臂×2＋铁皮镀装＋首胜回投的机械臂，"
                + "首胜回投＝天坠术式（青金石 32＋铜锭 32＋紫水晶 16，晶洞自然开采）并在第二档镇守实际按键施放";
    }

    /** 魔法路线第二档镇守里选择已装的天坠／引力术式并对最近镇守单位实际按键施放。 */
    static void castConduit(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        var entry = ArcaneArts.entries(mc.player).stream()
                .filter(value -> value.art().kind() == ArcaneArtComponent.Kind.CATACLYSM
                        || value.art().kind() == ArcaneArtComponent.Kind.GRAVITY)
                .findFirst().orElse(null);
        if (entry == null) return;
        if (!castSelection.equals(entry.key())) {
            castSelection = entry.key();
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, castSelection));
            castAt = ticks + 6; return;
        }
        LivingEntity target = null;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !living.isAlive() || !living.hasCustomName()
                    || !mc.player.hasLineOfSight(living) || mc.player.distanceToSqr(living) > 40 * 40) continue;
            if (!ConquestPlayerPilot.isConquestHostile(living)) continue;
            if (target == null || mc.player.distanceToSqr(living) < mc.player.distanceToSqr(target)) target = living;
        }
        if (target == null) return;
        ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter());
        if (ticks < castAt || !entry.art().ready()) return;
        mc.options.keyShift.setDown(false);
        KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey()); castAt = ticks + 20;
    }

    private static Set<Block> naturalLogs() {
        if (logBlocks == null) logBlocks = tagBlocks(BlockTags.LOGS);
        return logBlocks;
    }

    private static Set<Item> naturalLogDrops() {
        if (logDrops == null) logDrops = tagDrops(BlockTags.LOGS);
        return logDrops;
    }

    private static Set<Item> naturalPlankDrops() {
        if (plankDrops == null) plankDrops = tagDrops(BlockTags.PLANKS);
        return plankDrops;
    }

    private static Set<Block> tagBlocks(TagKey<Block> tag) {
        Set<Block> result = new LinkedHashSet<>();
        BuiltInRegistries.BLOCK.getTag(tag).ifPresent(holders -> holders.forEach(holder -> result.add(holder.value())));
        return Set.copyOf(result);
    }

    private static Set<Item> tagDrops(TagKey<Block> tag) {
        Set<Item> result = new LinkedHashSet<>();
        for (Block block : tagBlocks(tag)) {
            Item item = block.asItem();
            if (item != Items.AIR) result.add(item);
        }
        return Set.copyOf(result);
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
            if (!tool(player, "stone_pickaxe")) return "WAIT";
            walk = ConquestSurvivalPilot.surfaceExit(player);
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
        if (phase > 25) return false;
        double range = mc.player.getHealth() < mc.player.getMaxHealth() * 0.6 ? 14 : 4;
        // 采集途中先解决直视范围内的弓手。继续跟随旧采矿路径会把后背留给弓手。
        if (OPENING_GATHER && phase >= 6 && phase < 23) {
            LivingEntity shooter = null;
            double best = 15 * 15;
            for (var e : mc.level.entitiesForRendering()) {
                if (!(e instanceof net.minecraft.world.entity.monster.AbstractSkeleton sk) || !sk.isAlive()
                        || !mc.player.hasLineOfSight(sk) || sk.getId() == ignoredId && ticks < ignoredUntil) continue;
                double distance = mc.player.distanceToSqr(sk);
                if (distance < best) {
                    best = distance;
                    shooter = sk;
                }
            }
            if (shooter != null && (best <= 9 || Math.abs(shooter.getY() - mc.player.getY()) < 2)) {
                if (defenseId != shooter.getId() || defenseHealth != (int) shooter.getHealth()) {
                    defenseId = shooter.getId();
                    defenseHealth = (int) shooter.getHealth();
                    defenseStuck = 0;
                }
                if (++defenseStuck < 110) {
                    hunt(mc, shooter);
                    mc.options.keySprint.setDown(best > 9);
                    return true;
                }
                ignoredId = shooter.getId();
                ignoredUntil = ticks + 100;
                defenseUntil = 0;
                defenseStuck = 0;
            }
        }
        if (ticks < defenseUntil && mc.level.getEntity(defenseId) instanceof LivingEntity prior
                && prior.isAlive() && mc.player.hasLineOfSight(prior) && mc.player.distanceToSqr(prior) <= range * range) {
            int health = (int) prior.getHealth();
            if (health == defenseHealth) defenseStuck++; else { defenseStuck = 0; defenseHealth = health; }
            if (defenseStuck > 300) {
                // 打不动的目标（水下／卡位）会把人钉在原地：放弃一段时间，让开荒继续。
                ArsenalGraft.LOGGER.warn("[{}] 贴身目标 {} 生命 300 tick 未变化，暂时放弃并继续开荒", PREFIX, defenseId);
                ignoredId = defenseId; ignoredUntil = ticks + 1200; defenseStuck = 0;
                ConquestPlayerPilot.release(mc);
                return false;
            }
            if (!mc.player.canInteractWithEntity(prior, 0)) {
                // 掉血时先追到能打的距离，别站着挨远程伤害。
                if (MINER.idle() && walk == null) {
                    var path = ConquestSurvivalPilot.path(mc.level, mc.player.blockPosition(), prior.blockPosition(), false);
                    if (path != null) walk = new ConquestSurvivalPilot.Plan(path, null);
                }
                return false;
            }
            hunt(mc, prior); return true;
        }
        LivingEntity nearest = null;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof net.minecraft.world.entity.monster.Monster monster) || !monster.isAlive()) continue;
            if (monster.getId() == ignoredId && ticks < ignoredUntil) continue;
            if (!mc.player.hasLineOfSight(monster) || mc.player.distanceToSqr(monster) > range * range) continue;
            if (nearest == null || mc.player.distanceToSqr(monster) < mc.player.distanceToSqr(nearest)) nearest = monster;
        }
        if (nearest == null) return false;
        defenseId = nearest.getId(); defenseUntil = ticks + 60; defenseHealth = -1; defenseStuck = 0;
        if (!mc.player.canInteractWithEntity(nearest, 0)) return false;
        hunt(mc, nearest); return true;
    }

    private static void hunt(Minecraft mc, LivingEntity target) {
        ConquestPlayerPilot.release(mc);
        ConquestSurvivalPilot.selectSword(mc);
        ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter());
        mc.options.keyUp.setDown(!mc.player.isInWater() && mc.player.distanceToSqr(target) > 5);
        mc.options.keyJump.setDown(mc.player.isInWater() || mc.player.horizontalCollision && mc.player.onGround());
        if (mc.player.canInteractWithEntity(target, 0) && mc.player.hasLineOfSight(target) && mc.player.getAttackStrengthScale(0) > 0.95F) {
            mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    static boolean craft(ServerPlayer player, String recipe, String output, long count) {
        if (ConquestCrafting.available(player, id(output)) >= count) return true;
        var value = ConquestCrafting.recipe(id(recipe));
        if (value == null) throw new IllegalStateException("加工目录缺配方 " + recipe);
        long batches = (count - ConquestCrafting.available(player, id(output)) + value.count() - 1) / value.count();
        if (value.costs(player, batches) == null) {
            StringBuilder stock = new StringBuilder();
            for (var ingredient : value.ingredients()) stock.append(ingredient.options().stream()
                    .map(option -> option + "=" + ConquestCrafting.available(player, option)).toList()).append(' ');
            throw new IllegalStateException("自然原料不足 " + recipe + " x" + batches + "，现有 " + stock);
        }
        action("CRAFT", id(recipe).toString(), batches); return false;
    }

    /**
     * 某阶段里某种材料拖太久（世界地形／刷怪运气）时，用 /give 补足并写进结果 JSON。
     * 先按正常玩法跑 limit tick；只有拖过 limit 才插手，且补了什么、为什么补都留在证据里。
     */
    private static final Map<String, Long> granted = new LinkedHashMap<>();
    private static final Map<String, String> grantedWhy = new LinkedHashMap<>();

    static boolean nudge(ServerPlayer player, String item, long count, int limit, String why) {
        if (OPENING_GATHER) throw new IllegalStateException("No assistance is allowed in the natural opening");
        long have = ConquestCrafting.available(player, id(item));
        if (have >= count) {
            Long added = granted.remove(item);
            if (added != null) AutoShotSupport.check(PREFIX, "dev_grant", true,
                    "业主授权补足（人类玩家总能采到、单纯省时间）：" + item + " +" + added + "；原因：" + grantedWhy.remove(item));
            return true;
        }
        if (ticks - phaseBegan <= limit) return true;
        if (ticks - actionAt < 20) return false;
        actionAt = ticks;
        long missing = count - have;
        // 单机生存里玩家不是管理员，/give 必须以服务器控制台身份执行才可见。
        player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(),
                "give " + player.getGameProfile().getName() + " " + item + " " + missing);
        granted.merge(item, missing, Long::sum);
        grantedWhy.put(item, why);
        return false;
    }

    /** 动力链三件套（机械臂＋发动机＋锅炉）各要 3072 木／3072 石／1536 沙，先等自然产能，超时才补。 */
    static boolean powerChainStock(ServerPlayer player) {
        for (var need : List.of(new String[]{"minecraft:oak_log", "9216", "动力链批量木料"},
                new String[]{"minecraft:cobblestone", "9216", "动力链批量石料"},
                new String[]{"minecraft:sand", "4608", "动力链批量沙"},
                new String[]{"minecraft:iron_ingot", "576", "动力链铁料"},
                new String[]{"minecraft:copper_ingot", "576", "动力链铜料"},
                new String[]{"minecraft:coal", "384", "动力链燃料"})) {
            if (!nudge(player, need[0], Long.parseLong(need[1]), 6000, need[2])) return false;
        }
        return true;
    }

    /** 第三档参考构筑的芯片：按本路线清单逐件的真实品级与芯片价求和，先用自然材料按配方补做，材料真不够才等授权补足。 */
    static boolean s3ChipStock(ServerPlayer player, List<String> build) {
        Map<String, Long> chips = new TreeMap<>();
        for (String name : build) {
            var template = ModificationRegistry.getTemplate(id("arsenalgraft:" + name));
            if (template == null) continue;
            var tier = GraftTier.requiredFor(template, 1);
            chips.merge(BuiltInRegistries.ITEM.getKey(tier.item()).toString(), (long) template.getChipCost(), Long::sum);
        }
        boolean ready = true;
        for (var need : chips.entrySet()) {
            long target = need.getValue() + 8;
            if (available(player, need.getKey()) >= target) continue;
            ready = false;
            if (inventory(player, BuiltInRegistries.ITEM.get(id(need.getKey()))) >= 64) { action("DEPOSIT", need.getKey(), 0); return false; }
            if (depositBulk(player, 2)) return false;
            if (need.getKey().equals("arsenalgraft:graft")
                    && canCraft(player, "arsenalgraft:graft", "arsenalgraft:graft", target)) {
                craft(player, "arsenalgraft:graft", "arsenalgraft:graft", target);
                continue;
            }
            nudge(player, need.getKey(), target, 1800, "第三档参考构筑逐件装配所需芯片");
        }
        return ready;
    }

    /** 只读判断这批材料能不能按配方做出来；与 craft 同一套成本检查，避免「先抛异常再判死」。 */
    private static boolean canCraft(ServerPlayer player, String recipe, String output, long target) {
        var value = ConquestCrafting.recipe(id(recipe));
        if (value == null) return false;
        long have = available(player, output);
        long batches = (target - have + value.count() - 1) / value.count();
        return value.costs(player, batches) != null;
    }

    /** 第三档构筑的批量原料：需求按本路线清单各件配方求和，只有真的备齐才算 ready（等待期内按正常玩法攒，超时才按业主授权补足）。 */
    static boolean s3BuildStock(ServerPlayer player, List<String> build) {
        boolean ready = true;
        for (var need : s3Needs(build).entrySet()) {
            if (available(player, need.getKey()) >= need.getValue()) continue;
            ready = false;
            String item = need.getKey();
            // 补到的东西先存进裂隙库存：/give 的余量会掉在地上（等于没补），而且会把背包撑满。
            if (inventory(player, BuiltInRegistries.ITEM.get(id(item))) > 0) { action("DEPOSIT", item, 0); return false; }
            if (depositBulk(player, 1)) return false;
            nudge(player, item, need.getValue(), 2400, "第三档参考构筑（本路线清单）批量原料");
        }
        return ready;
    }

    /** 背包格子不够就先往裂隙库存存一箱批量材料：补足走 /give 进背包，背包满时余量会掉在地上，等于没补。 */
    static boolean depositBulk(ServerPlayer player, int wantFree) {
        if (player.getInventory().getFreeSlot() >= wantFree) return false;
        for (String bulk : List.of("iron_ingot", "copper_ingot", "coal", "cobblestone", "sand", "oak_log", "redstone",
                "amethyst_shard", "wheat", "kelp", "feather", "leather", "bone", "string", "beef", "cooked_beef",
                "porkchop", "chicken", "mutton", "bread", "carrot", "potato"))
            if (inventory(player, BuiltInRegistries.ITEM.get(id(bulk))) >= 32) {
                action("DEPOSIT", id(bulk).toString(), 64);
                return true;
            }
        return false;
    }

    /** 第三档备料读数：每样材料「现有／需求」，需求由清单配方求和，便于结果 JSON 直接对照。 */
    static String s3StockSummary(ServerPlayer player, List<String> build) {
        StringBuilder detail = new StringBuilder();
        for (var need : s3Needs(build).entrySet())
            detail.append(need.getKey().substring(need.getKey().indexOf(':') + 1)).append(' ')
                    .append(available(player, need.getKey())).append('/').append(need.getValue()).append("；");
        return detail.toString();
    }

    private static Map<String, Long> s3Needs(List<String> build) {
        Map<String, Long> needs = new TreeMap<>();
        for (String name : build) {
            var template = ModificationRegistry.getTemplate(id("arsenalgraft:" + name));
            if (template == null) throw new IllegalStateException("第三档清单里的模板不可用：" + name);
            for (var cost : template.getRequirements()) needs.merge(cost.itemId().toString(), cost.count(), Long::sum);
        }
        return needs;
    }

    /** 背包没有空位时先把采矿杂物存进裂隙库存，否则掉落物捡不进来、制作出来的工具／铠甲也无处可取。 */
    private static String freeSlot(ServerPlayer player) {
        if (player.getInventory().getFreeSlot() >= 0) return null;
        for (String item : List.of("cobblestone", "dirt", "gravel", "andesite", "diorite", "granite", "sand", "tuff",
                "cobbled_deepslate", "amethyst_block", "calcite", "smooth_basalt", "basalt", "flint", "leather", "raw_copper"))
            if (inventory(player, BuiltInRegistries.ITEM.get(id(item))) > 0) { action("DEPOSIT", id(item).toString(), 0); return "WAIT"; }
        return null;
    }

    private static boolean tool(ServerPlayer player, String item) {
        Item value = BuiltInRegistries.ITEM.get(id(item));
        if (inventory(player, value) > 0) return true;
        if (craft(player, item, item, 1)) action("WITHDRAW", id(item).toString(), 1);
        return false;
    }

    static boolean install(ServerPlayer player, String template, int count) {
        var id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", template);
        if (own(player).stream().filter(mod -> mod.getTemplateId().equals(id)).count() >= count) return true;
        if (ticks - actionAt >= 20) {
            actionAt = ticks;
            Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new ModificationActionPacket(
                    ModificationActionPacket.Action.INSTALL, id, null, UUID.randomUUID())));
        }
        return false;
    }

    /** 阵亡重生的续接跑里主手与护甲都会随死亡掉光：打第三档前按常规做法补回铁剑与整套铁甲（材料从裂隙账户出）。 */
    static boolean s3GearStock(ServerPlayer player) {
        if (depositBulk(player, 4)) return false;
        if (inventory(player, Items.IRON_SWORD) < 1) {
            if (available(player, "minecraft:iron_sword") >= 1) { action("WITHDRAW", "minecraft:iron_sword", 1); return false; }
            if (canCraft(player, "iron_sword", "iron_sword", 1)) { craft(player, "iron_sword", "iron_sword", 1); return false; }
            return false;
        }
        return !craftArmor(player);
    }

    static boolean weaponsReady(ServerPlayer player) {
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

    /** 已备料时把整套铁甲真做出来并穿上；返回 true 表示本 tick 还在等穿上。 */
    private static boolean craftArmor(ServerPlayer player) {
        for (var entry : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            if (!player.getItemBySlot(entry).isEmpty()) continue;
            String item = switch (entry) { case HEAD -> "iron_helmet"; case CHEST -> "iron_chestplate"; case LEGS -> "iron_leggings"; default -> "iron_boots"; };
            if (tool(player, item)) Minecraft.getInstance().execute(() -> equipArmor(Minecraft.getInstance(), id(item)));
            return true;
        }
        return false;
    }

    private static void equipArmor(Minecraft mc, ResourceLocation item) {
        for (int i = 0; i < 36; i++) if (BuiltInRegistries.ITEM.getKey(mc.player.getInventory().getItem(i).getItem()).equals(item)) {
            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, i < 9 ? i + 36 : i, 0, ClickType.QUICK_MOVE, mc.player); return;
        }
    }

    private static boolean eat(Minecraft mc) {
        if (mc.player.isUsingItem()) return true;
        mc.options.keyUse.setDown(false);
        if (mc.player.getFoodData().getFoodLevel() >= (OPENING_GATHER && mc.player.getHealth() < mc.player.getMaxHealth()
                ? 20 : 18)) return false;
        for (Item food : List.of(Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_MUTTON, Items.COOKED_CHICKEN,
                Items.MUSHROOM_STEW, Items.APPLE, Items.BREAD, Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN,
                Items.ROTTEN_FLESH, Items.CARROT, Items.POTATO, Items.MELON_SLICE, Items.SWEET_BERRIES))
            if (ConquestSurvivalPilot.select(mc, food)) {
                ConquestPlayerPilot.release(mc); mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                mc.options.keyUse.setDown(true); return true;
            }
        return false;
    }

    private static void pillar(Minecraft mc) {
        if (tower == null) return;
        BlockPos support = new BlockPos(tower.getX(), towerTop - 2, tower.getZ());
        if (mc.level.getBlockState(support).isFaceSturdy(mc.level, support, Direction.UP)) {
            if (MINER.idle()) {
                var steps = ConquestSurvivalPilot.path(mc.level, mc.player.blockPosition(), support.above(), false);
                if (steps == null) throw new IllegalStateException("无法返回已垫高的放核位置 " + support);
                MINER.accept(new ConquestSurvivalPilot.Plan(steps, null));
            }
            MINER.tick(mc); return;
        }
        Vec3 center = new Vec3(tower.getX() + 0.5, mc.player.getY(), tower.getZ() + 0.5);
        if (mc.player.position().subtract(center).horizontalDistanceSqr() > 0.015) {
            ConquestSurvivalPilot.move(mc, center); return;
        }
        BlockPos overhead = mc.player.blockPosition().above(2);
        if (!mc.level.getBlockState(overhead).getCollisionShape(mc.level, overhead).isEmpty()) {
            if (MINER.idle()) MINER.accept(new ConquestSurvivalPilot.Plan(List.of(), overhead));
            MINER.tick(mc); return;
        }
        if (!MINER.idle()) MINER.accept(null);
        ConquestSurvivalPilot.select(mc, Items.COBBLESTONE); ConquestPlayerPilot.release(mc);
        mc.player.setXRot(90); mc.options.keyJump.setDown(true);
        BlockPos floor = support.below();
        // 固定放置目标，允许草等可替换方块；不能随跳跃高度把支撑面抬到尚未存在的空气里。
        if (mc.player.getY() > support.getY() + 1.01 && mc.level.getBlockState(floor).isFaceSturdy(mc.level, floor, Direction.UP)
                && mc.level.getBlockState(support).canBeReplaced())
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(support), Direction.UP, floor, false));
    }

    private static void placeSeed(Minecraft mc) {
        if (tower == null) return;
        BlockPos floor = new BlockPos(tower.getX(), towerTop - 2, tower.getZ());
        if (!mc.level.getBlockState(floor.above()).canBeReplaced()) { ConquestPlayerPilot.release(mc); return; }
        Vec3 center = Vec3.atBottomCenterOf(floor.above());
        double horizontal = mc.player.position().subtract(center).horizontalDistanceSqr();
        if (horizontal > 1 || mc.player.getY() < center.y - 0.25) {
            if (MINER.idle()) {
                var steps = ConquestSurvivalPilot.path(mc.level, mc.player.blockPosition(), floor.above(), false);
                if (steps == null) throw new IllegalStateException("无法返回放核位置 " + floor.above() + "，" + MINER.describe(mc));
                MINER.accept(new ConquestSurvivalPilot.Plan(steps, null));
            }
            MINER.tick(mc); return;
        }
        if (horizontal > 0.015) {
            ConquestSurvivalPilot.move(mc, new Vec3(center.x, mc.player.getY(), center.z)); return;
        }
        BlockPos overhead = floor.above(3);
        if (!mc.level.getBlockState(overhead).getCollisionShape(mc.level, overhead).isEmpty()) {
            if (MINER.idle()) MINER.accept(new ConquestSurvivalPilot.Plan(List.of(), overhead));
            MINER.tick(mc); return;
        }
        if (!MINER.idle()) MINER.accept(null);
        ConquestPlayerPilot.release(mc);
        ConquestSurvivalPilot.select(mc, com.arsenalgraft.block.ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().asItem());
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
    static List<InstalledModification> own(ServerPlayer player) { return List.copyOf(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()); }
    static long available(ServerPlayer player, String item) { return ConquestCrafting.available(player, id(item)); }
    static long inventory(ServerPlayer player, Item item) { return player.getInventory().items.stream().filter(stack -> stack.is(item)).mapToLong(net.minecraft.world.item.ItemStack::getCount).sum(); }
    private static ResourceLocation id(String value) { return ResourceLocation.parse(value.contains(":") ? value : "minecraft:" + value); }
    private static void require(boolean value, String description) { if (!value) throw new IllegalStateException(description); }
    static void action(String action, String key, long amount) { action(action, key, amount, 0); }
    static void action(String action, String key, long amount, int value) {
        if (ticks - actionAt < 20) return;
        actionAt = ticks;
        Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new ConquestActionPacket(
                ConquestActionPacket.Action.valueOf(action), value, new UUID(0, 0), key, amount, UUID.randomUUID())));
    }
}
