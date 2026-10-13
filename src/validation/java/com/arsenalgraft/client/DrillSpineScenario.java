package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Locale;

/**
 * 地脉钻脊「遁地」实机验收夹具与断言。
 *
 * <p>为什么有这一场:遁地的节流哨兵用过 {@code getOrDefault(..., Long.MIN_VALUE)},与 gameTime
 * 相减溢出 ⇒ 判据恒真、该终局器官一次都不会钻(同款缺陷 2026-10-10 在根网锚定被抓到,本处 2026-10-14 修)。
 * 单测只能锁住纯函数;这里用真实客户端输入(按住前进＋疾跑撞墙)把「方块真的被钻掉、排异真的积起来」
 * 跑成实机读数。</p>
 *
 * <p>本场同时抓到第二个缺陷(2026-10-14 实测):遁地原本还要求 {@code player.horizontalCollision},
 * 但服务端回放的是客户端**已经夹好**的位移(handleMovePlayer 里 move(新位置−lastGood)),collide() 结果
 * 与输入相同 ⇒ 该标志对客户端驱动的移动**恒为假**(实测 0 tick);而且客户端一撞墙就取消疾跑
 * (LocalPlayer:horizontalCollision 且非擦碰 ⇒ setSprinting(false),实测疾跑 15 tick 后断)。
 * 触发判据因此改成服务端看得见的「疾跑 ＋ 正前方一格确有可钻方块」,本场就是它的牙。</p>
 */
final class DrillSpineScenario {

    static final String PREFIX = "drillSpineShot";
    static final String WORLD = "drill-spine";
    static final String DRILL = "earth_vein_drill_spine";

    /** 石墙场地:玩家脚在 (0,100,0),正南 z+1..z+3 三层石墙。 */
    private static final BlockPos STONE_ARENA = new BlockPos(0, 100, 0);
    /** 矿石场地:玩家脚在 (16,100,0),正南一格铁矿墙(契约要求拒钻)。 */
    private static final BlockPos ORE_ARENA = new BlockPos(16, 100, 0);
    /** 石墙实心厚度:比一次推进窗口能钻穿的层数更深,玩家钻完仍留在岩体里(回望帧才看得到隧道)。 */
    private static final int STONE_DEPTH = 20;
    /** 每次泵入的蓄能:远高于 4.0 门槛,够连钻数格。 */
    static final double RESERVE_PUMP = 40.0D;

    private static int sprintTicks;
    private static int collisionTicks;
    private static double rejectionPeak;
    private static int stoneDepth;
    private static double startZ;

    private DrillSpineScenario() {}

    // ==================== 夹具 ====================

    static String fixture(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.server.setDifficulty(Difficulty.PEACEFUL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_FALL_DAMAGE).set(false, player.server);
        level.setDayTime(6000);
        level.setWeatherParameters(0, 0, false, false);

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.clearAllModifications(player);
        PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
        player.getInventory().clearContent();
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20);
        player.setHealth(player.getMaxHealth());

        stoneArena(level);
        oreArena(level);
        teleport(player, STONE_ARENA.offset(0, 0, -3));
        creditInstallCost(player, DRILL);
        resetDriveWindow(player);

        require("fixture_stone_wall",
                level.getBlockState(STONE_ARENA.offset(0, 0, 1)).is(Blocks.STONE)
                        && level.getBlockState(STONE_ARENA.offset(0, 1, 1)).is(Blocks.STONE),
                "石墙就位:正南脚／头两格都是石头");
        require("fixture_ore_wall",
                level.getBlockState(ORE_ARENA.offset(0, 0, 1)).is(Blocks.IRON_ORE),
                "矿石墙就位:正南一格是铁矿(契约拒钻)");
        require("fixture_clean_body", data.getAllModifications().isEmpty(),
                "清空身体改造后没有任何已装件");
        require("fixture_credited",
                account(player).count(ResourceLocation.parse("minecraft:iron_ingot")) >= 262144L,
                "安装费已记到裂隙账户(真实付款仍走 C2S 安装链路)");
        return null;
    }

    /** 走真实 C2S 安装链路后:已装、启用。 */
    static String installedCheck(ServerPlayer player) {
        InstalledModification mod = installed(player, DRILL);
        require("drill_installed", mod != null && mod.isActive(),
                "地脉钻脊经 C2S 安装链路装上并启用");
        return null;
    }

    /** 推进窗口开始:记起点位置、清零计数与峰值。 */
    static void resetDriveWindow(ServerPlayer player) {
        sprintTicks = 0;
        collisionTicks = 0;
        rejectionPeak = 0.0D;
        startZ = player.getZ();
    }

    /** 逐服务端 tick 的夹具泵:蓄能充足 + 采样真实疾跑／碰撞／排异峰值。 */
    static void pump(ServerPlayer player) {
        inject(player, BodySignal.STORED_IMPACT, RESERVE_PUMP);
        if (player.isSprinting()) {
            sprintTicks++;
        }
        if (player.horizontalCollision) {
            collisionTicks++;
        }
        rejectionPeak = Math.max(rejectionPeak, signal(player, BodySignal.REJECTION));
    }

    /** 石墙段读数:撞墙必须真的把正前方钻掉,且只钻一列。 */
    static String stoneDigRead(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        boolean foot = level.getBlockState(STONE_ARENA.offset(0, 0, 1)).isAir();
        boolean head = level.getBlockState(STONE_ARENA.offset(0, 1, 1)).isAir();
        boolean sides = level.getBlockState(STONE_ARENA.offset(-1, 0, 1)).is(Blocks.STONE)
                && level.getBlockState(STONE_ARENA.offset(1, 0, 1)).is(Blocks.STONE);
        stoneDepth = 0;
        for (int dz = 1; dz <= STONE_DEPTH; dz++) {
            if (level.getBlockState(STONE_ARENA.offset(0, 0, dz)).isAir()
                    && level.getBlockState(STONE_ARENA.offset(0, 1, dz)).isAir()) {
                stoneDepth++;
            } else {
                break;
            }
        }
        require("drill_sprint_observed", sprintTicks > 0,
                "服务端看到玩家真的在疾跑(" + sprintTicks + " tick;服务端水平碰撞标志 "
                        + collisionTicks + " tick——它对客户端驱动的移动恒为假,所以触发判据不读它)");
        require("drill_advanced", player.getZ() - startZ >= 2.0D,
                "真实前进输入把玩家从 " + round(startZ) + " 推到 " + round(player.getZ())
                        + "(跑了 " + round(player.getZ() - startZ) + " 格,不是原地空按)");
        require("drill_foot_cell_dug", foot,
                "正南脚下那格被钻成空气(修前:节流哨兵溢出、一次都不钻、仍是石头)");
        require("drill_head_cell_dug", head,
                "正南头顶那格也被钻成空气(一个身体高的洞)");
        require("drill_side_wall_intact", sides,
                "只钻正前方一列:左右两格石墙原样(不是整片消失)");
        require("drill_rejection_raised", rejectionPeak > 0.0D,
                "排异真的积起来了(峰值 " + round(rejectionPeak) + ",每格 0.5)");
        return null;
    }

    /** 换到矿石场地:条件同样满足,但契约要求拒钻。 */
    static String moveToOre(ServerPlayer player) {
        teleport(player, ORE_ARENA.offset(0, 0, -3));
        resetDriveWindow(player);
        return null;
    }

    static String oreRefusedRead(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        boolean ore = level.getBlockState(ORE_ARENA.offset(0, 0, 1)).is(Blocks.IRON_ORE);
        require("ore_advanced", player.getZ() - startZ >= 2.0D,
                "矿石段:真实前进输入把玩家推到矿墙前(" + round(player.getZ() - startZ) + " 格)");
        require("ore_refused", ore,
                "契约拒钻矿石:条件全满足时铁矿墙原样不动");
        return null;
    }

    static String tunnelReading() {
        return "本轮石墙实际钻穿 " + stoneDepth + " 层(每层脚＋头两格)";
    }

    // ==================== 场地与工具 ====================

    private static void stoneArena(ServerLevel level) {
        arena(level, STONE_ARENA);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = 1; dz <= STONE_DEPTH; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    level.setBlock(STONE_ARENA.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void oreArena(ServerLevel level) {
        arena(level, ORE_ARENA);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                level.setBlock(ORE_ARENA.offset(dx, dy, 1), Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** 石地板 + 站人／通道净空:免得传送点落在天然地形里窒息。 */
    private static void arena(ServerLevel level, BlockPos base) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -3; dz <= STONE_DEPTH + 2; dz++) {
                level.setBlock(base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int dy = 0; dy <= 2; dy++) {
                    level.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void teleport(ServerPlayer player, BlockPos base) {
        player.teleportTo(player.serverLevel(), base.getX() + 0.5D, base.getY(), base.getZ() + 0.5D, 0.0F, 0.0F);
    }

    /** 把一件改造的安装费(模板 requirements ＋ 芯片)记到玩家裂隙账户上;付款本身仍走 C2S 链路。 */
    private static void creditInstallCost(ServerPlayer player, String name) {
        ModificationTemplate template = template(name);
        var account = account(player);
        template.getRequirements().forEach(requirement -> account.credit(requirement.itemId(), requirement.count()));
        account.credit(BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 1).item()), template.getChipCost());
    }

    static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, name);
    }

    private static ModificationTemplate template(String name) {
        ModificationTemplate template = ModificationRegistry.getTemplate(id(name));
        if (template == null) {
            throw new IllegalStateException("模板不可用：" + name);
        }
        return template;
    }

    private static InstalledModification installed(ServerPlayer player, String name) {
        for (InstalledModification mod : data(player).getAllModifications()) {
            if (mod.getTemplateId().equals(id(name))) {
                return mod;
            }
        }
        return null;
    }

    private static PlayerModificationData data(ServerPlayer player) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
    }

    private static com.arsenalgraft.rift.conquest.ResourceAccount account(ServerPlayer player) {
        return ConquestSavedData.get(player.server).account(player.getUUID());
    }

    private static double signal(ServerPlayer player, BodySignal signal) {
        return PlayerBodySignalRuntime.network(player).read(signal)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
    }

    private static void inject(ServerPlayer player, BodySignal signal, double strength) {
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        if (signal.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(signal, strength, "fixture", null);
        } else {
            network.setState(signal, strength, "fixture", null);
        }
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) {
            ArsenalGraft.LOGGER.warn("[{}] 判据未过（继续跑完）：{} — {}", PREFIX, name, detail);
        }
    }

    private static String round(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
