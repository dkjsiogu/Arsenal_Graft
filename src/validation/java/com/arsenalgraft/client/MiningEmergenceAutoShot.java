package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.network.MiningManifestPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Deque;
import java.util.concurrent.CompletableFuture;

/** 真实潜行破坏触发三路线，核对地形、结算、受保护容器和前／触发／余效画面。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class MiningEmergenceAutoShot {
    private static final String PREFIX = "miningAutoShot";
    private static final String WAIT = "wait";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.miningAutoShot");
    private static final BlockPos TARGET = new BlockPos(2, 303, 0);
    private static final BlockPos CHEST = new BlockPos(6, 301, 1);
    private static final BlockPos FOUNDATION = new BlockPos(6, 300, 1);
    private static final String[] TEMPLATES = {"hydraulic_pulverizer", "devouring_gullet", "arcane_extractor"};
    private static final String[] ROUTES = {"mechanical", "flesh", "magic"};
    private static int ticks, step, age, route, initialStone, observedRadius;
    private static long due;
    private static double biomassPeak;
    private static float healthBefore;
    private static volatile boolean sampleBiomass;
    private static boolean done;
    private static CompletableFuture<String> pending;

    private MiningEmergenceAutoShot() {
    }

    @SubscribeEvent
    public static void sampleResult(ServerTickEvent.Post event) {
        if (!ENABLED || !sampleBiomass) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            biomassPeak = Math.max(biomassPeak, PlayerBodySignalRuntime.network(player)
                    .read(BodySignal.BIOMASS).map(BodySignalValue::strength).orElse(0D));
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 2400) { fail(mc, "阶段超时 " + step + " route=" + route); return; }
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            AutoShotSupport.confirmProceedButton(mc); return;
        }
        age++;
        mc.getToasts().clear();
        if (mc.screen != null) mc.setScreen(null);
        mc.options.hideGui = true;
        if (pending != null) {
            if (!pending.isDone()) return;
            String error = pending.join(); pending = null;
            if (WAIT.equals(error)) return;
            if (error != null) { fail(mc, error); return; }
            next(); return;
        }
        try {
            switch (step) {
                case 0 -> {
                    mc.options.fov().set(90);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.keyShift.setDown(false);
                    pending = AutoShotSupport.runOnServer(mc, MiningEmergenceAutoShot::prepare);
                }
                case 1 -> {
                    if (age < 20 || !mc.level.getBlockState(TARGET).is(Blocks.STONE)) return;
                    AutoShotSupport.grab(mc, PREFIX, "mining_ordinary_before");
                    mine(mc); next();
                }
                case 2 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    if (!settled(player, 15)) return WAIT;
                    require("ordinary_mine", initialStone - countStone(player) == 1,
                            "未潜行只移除目标方块，不触发范围采掘");
                    require("ordinary_no_compressed_item", compressedBlocks(player) == 0,
                            "没有未安装的搬山副作用");
                    return null;
                });
                case 3 -> {
                    require("ordinary_no_manifest_effect", activePulseAge() < 0, "普通挖矿未收到显现结算通知");
                    next();
                }
                case 4 -> pending = AutoShotSupport.runOnServer(mc, MiningEmergenceAutoShot::prepare);
                case 5 -> {
                    mc.options.keyShift.setDown(true);
                    if (age < 12) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        if (!player.isShiftKeyDown()) return WAIT;
                        require(ROUTES[route] + "_intent", player.getMainHandItem().is(Items.NETHERITE_PICKAXE)
                                && player.serverLevel().getBlockState(TARGET).is(Blocks.STONE),
                                "真实潜行输入已到服务端，工具和目标有效");
                        return null;
                    });
                }
                case 6 -> {
                    if (age < 8) return;
                    AutoShotSupport.grab(mc, PREFIX, "mining_" + ROUTES[route] + "_before");
                    mine(mc); next();
                }
                case 7 -> {
                    if (activePulseAge() < 2) return;
                    require(ROUTES[route] + "_feedback", observedRadius >= 12,
                            "成功结算的真实 S2C 路线通知，半径=" + observedRadius);
                    AutoShotSupport.grab(mc, PREFIX, "mining_" + ROUTES[route] + "_trigger");
                    next();
                }
                case 8 -> {
                    if (activePulseAge() < 12) return;
                    AutoShotSupport.grab(mc, PREFIX, "mining_" + ROUTES[route] + "_process");
                    next();
                }
                case 9 -> {
                    if (activePulseAge() < 28) return;
                    AutoShotSupport.grab(mc, PREFIX, "mining_" + ROUTES[route] + "_afterglow");
                    mc.options.keyShift.setDown(false);
                    next();
                }
                case 10 -> pending = AutoShotSupport.runOnServer(mc, MiningEmergenceAutoShot::verify);
                case 11 -> {
                    if (++route < TEMPLATES.length) { step = 4; age = 0; due = 0; return; }
                    AutoShotSupport.complete(mc, PREFIX,
                            "普通与真实潜行破坏、三路线准确方块数/产物/代价、容器保护、权威反馈包；摄影夹具扩大交互距离，非默认距离验收；山体 NBT 往返另由 remediationShot 验证");
                    done = true; mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知阶段 " + step);
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static String prepare(ServerPlayer player) {
        var level = player.serverLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        level.setDayTime(6000);
        level.setWeatherParameters(0, 0, false, false);
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
        PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.NETHERITE_PICKAXE));
        player.getInventory().selected = 0;
        player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(64);
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 1200, 20, false, false));
        player.getAttribute(ArcaneEnergy.ENERGY_REGEN).setBaseValue(0);
        ArcaneEnergy.setCurrent(player, 40);
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5);
        player.setHealth(player.getMaxHealth() - (route == 1 ? 30 : 0));
        healthBefore = player.getHealth();
        biomassPeak = 0;
        sampleBiomass = route == 1;
        level.getEntitiesOfClass(ItemEntity.class, new AABB(TARGET).inflate(45)).forEach(ItemEntity::discard);
        for (int x = -20; x < 0; x++) for (int z = -3; z <= 3; z++) {
            level.setBlock(new BlockPos(x, 301, z), Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (BlockPos pos : BlockPos.betweenClosed(0, 288, -15, 30, 318, 15)) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        ItemStack protectedItem = new ItemStack(Items.DIAMOND_SWORD);
        protectedItem.set(DataComponents.CUSTOM_NAME, Component.literal("验收容器原始物品"));
        ((ChestBlockEntity) level.getBlockEntity(CHEST)).setItem(0, protectedItem);
        level.setBlock(FOUNDATION, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        var installed = ModificationRegistry.grantModification(player,
                ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, TEMPLATES[route]));
        require(ROUTES[route] + "_installed", installed != null && installed.isActive(), "真实模板安装并激活");
        player.teleportTo(level, -16, 302, 0, -90, 0);
        player.inventoryMenu.broadcastChanges();
        initialStone = countStone(player);
        require(ROUTES[route] + "_fixture", initialStone == 31 * 31 * 31 - 2, "场地完成后才进入输入阶段");
        return null;
    }

    private static String verify(ServerPlayer player) {
        int removed = initialStone - countStone(player);
        int expected = 0;
        for (BlockPos pos : BlockPos.betweenClosed(0, 288, -15, 30, 318, 15)) {
            if (pos.distSqr(TARGET) <= observedRadius * observedRadius && !pos.equals(CHEST) && !pos.equals(FOUNDATION)) expected++;
        }
        require(ROUTES[route] + "_terrain_exact", removed == expected && removed > 1000,
                "真实移除=" + removed + "，球体与原始石山交集=" + expected);
        var level = player.serverLevel();
        require(ROUTES[route] + "_protected_container", level.getBlockState(CHEST).is(Blocks.CHEST)
                        && ((ChestBlockEntity) level.getBlockEntity(CHEST)).getItem(0).getHoverName().getString().equals("验收容器原始物品")
                        && level.getBlockState(FOUNDATION).is(Blocks.BEDROCK),
                "范围采掘保留容器 NBT 和不可破坏方块");
        var network = PlayerBodySignalRuntime.network(player);
        if (route == 0) {
            int drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(TARGET).inflate(45)).stream()
                    .filter(item -> item.getItem().is(Items.COBBLESTONE)).mapToInt(item -> item.getItem().getCount()).sum();
            require("mechanical_loot", drops == removed, "地面原版掉落+批量掉落=" + drops + "，无丢失或复制");
            require("mechanical_cost", network.read(BodySignal.HEAT).map(BodySignalValue::strength).orElse(0D) > 1,
                    "真实热量代价存在");
        } else if (route == 1) {
            require("flesh_cost", player.getFoodData().getSaturationLevel() < 5,
                    "吞噬产生真实食物消耗，饱和度=" + player.getFoodData().getSaturationLevel());
            require("flesh_output", biomassPeak >= 60,
                    "逐服务端 tick 锁存生物质入账，峰值=" + biomassPeak);
            require("flesh_digestion", player.getHealth() >= healthBefore + 10,
                    "关闭原版自然回血，真实消化恢复生命=" + (player.getHealth() - healthBefore));
            require("flesh_no_compressed_item", compressedBlocks(player) == 0, "血肉路线不铸造魔法压缩体");
        } else {
            require("magic_output_exact", compressedBlocks(player) == removed - 1,
                    "相位压缩体 blocks=" + compressedBlocks(player) + "，原版目标破坏之外全部实际结算");
            require("magic_cost", network.read(BodySignal.ARCANE_PRESSURE).map(BodySignalValue::strength).orElse(0D) > 1,
                    "真实奥术压力代价存在");
        }
        require(ROUTES[route] + "_no_unrelated_mana_charge", Math.abs(ArcaneEnergy.current(player) - 40) < 0.01,
                "未安装搬山压缩不额外扣魔能，实际=" + ArcaneEnergy.current(player));
        return null;
    }

    private static int countStone(ServerPlayer player) {
        int count = 0;
        for (BlockPos pos : BlockPos.betweenClosed(0, 288, -15, 30, 318, 15)) {
            if (player.serverLevel().getBlockState(pos).is(Blocks.STONE)) count++;
        }
        return count;
    }

    private static int compressedBlocks(ServerPlayer player) {
        return player.getInventory().items.stream().filter(stack -> stack.is(ArsenalGraft.COMPRESSED_STRUCTURE.get()))
                .mapToInt(stack -> stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("blocks")).sum();
    }

    private static int activePulseAge() {
        try {
            var activeField = MiningManifestEffects.class.getDeclaredField("ACTIVE");
            activeField.setAccessible(true);
            for (Object pulse : (Deque<?>) activeField.get(null)) {
                var packetField = pulse.getClass().getDeclaredField("packet");
                packetField.setAccessible(true);
                MiningManifestPacket packet = (MiningManifestPacket) packetField.get(pulse);
                if (packet.route().ordinal() != route) continue;
                observedRadius = packet.radius();
                var ageField = pulse.getClass().getDeclaredField("age");
                ageField.setAccessible(true);
                return ageField.getInt(pulse);
            }
            return -1;
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static boolean settled(ServerPlayer player, int delay) {
        if (due == 0) due = player.serverLevel().getGameTime() + delay;
        return player.serverLevel().getGameTime() >= due;
    }

    private static void mine(Minecraft mc) {
        require(ROUTES[route] + "_input", mc.gameMode.startDestroyBlock(TARGET, Direction.WEST),
                "真实客户端破坏输入，不直接调用器官或删除方块");
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }

    private static void next() { step++; age = 0; due = 0; }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        mc.options.keyShift.setDown(false);
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }
}
