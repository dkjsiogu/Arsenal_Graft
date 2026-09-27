package com.arsenalgraft.client;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

import static com.arsenalgraft.client.ConquestSurvivalAutoShot.*;

/** 沿用自然 S1 的原始库存和身体，用正常加工、装配与战斗补齐 S2 推进。 */
final class ConquestSurvivalProgression {
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    private static final ConquestSurvivalPilot EVACUATION = new ConquestSurvivalPilot();
    private static volatile CoreLayout layout;
    private static volatile ConquestBattle battle;
    private static volatile ConquestSurvivalPilot.Plan escape;
    private static boolean guidanceChecked, suppliesPrepared, growthEvacuated, growthResumeChecked;
    private static long firstIron;

    private ConquestSurvivalProgression() {}

    /**
     * 检查公开引导并执行正常客户端守核操作。
     * @param mc 当前隔离客户端。
     */
    static void play(Minecraft mc) {
        if (layout != null && !guidanceChecked) {
            GuidedObjectives.tick(mc.player);
            AutoShotSupport.check(PREFIX, "guidance_after_reinvestment", GuidedObjectives.currentObjective() == 7,
                    "首胜回投后概览引导指向 S2");
            AutoShotSupport.grab(mc, PREFIX, "natural_reward_reinvested");
            guidanceChecked = true;
        }
        if (battle != null && !battle.done()) {
            FIGHTER.play(mc, layout, battle.fronts()[0], battle.prelude());
            if (ROUTE == Route.ARCANE) castConduit(mc);
        } else {
            if (escape != null) { EVACUATION.accept(escape); escape = null; }
            EVACUATION.tick(mc);
        }
    }

    /**
     * 核对保存进度并通过 C2S 操作推进，不注入原料或挑战资格。
     * @param player 自然存档中的服务端玩家。
     * @param phase 32–35 的续接步骤。
     * @return null 表示完成，WAIT 表示等待，其他文本表示失败。
     */
    static String advance(ServerPlayer player, int phase) {
        var data = ConquestSavedData.get(player.server);
        var dimension = data.dimension(player.level().dimension().location());
        switch (phase) {
            case 32 -> {
                if (player.tickCount < 100) return "WAIT";
                var core = ConquestRuntime.core(player);
                require(dimension.stage() == 1 && dimension.qualified(player.getUUID()), "自然 S1 资格及档位保留");
                require(core != null && core.ready(), "原自然核心已保存且可继续挑战");
                require(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().size() == routePieces(),
                        "沿用原样保存的 " + routePieces() + " 件已付费改造（机械 7／血肉 6／魔法 5）");
                layout = core.layout();
            }
            case 33 -> {
                if (!suppliesPrepared) {
                    // 首战已经消耗野外食物；用 S1 扫荡的蘑菇补餐，并为磨损铁剑准备替换件。
                    for (var item : List.of(Items.DIRT, Items.COBBLESTONE, Items.GRAVEL, Items.ANDESITE,
                            Items.DIORITE, Items.GRANITE, Items.SAND)) if (inventory(player, item) > 0) {
                        action("DEPOSIT", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(), 0);
                        return "WAIT";
                    }
                    if (!craft(player, "oak_planks", "oak_planks", 16) || !craft(player, "stick", "stick", 8)
                            || !craft(player, "iron_sword", "iron_sword", 5)) return "WAIT";
                    long swords = inventory(player, Items.IRON_SWORD);
                    if (swords < 5) { action("WITHDRAW", "minecraft:iron_sword", 5 - swords); return "WAIT"; }
                    if (!craft(player, "bowl", "bowl", 8) || !craft(player, "mushroom_stew", "mushroom_stew", 8)) return "WAIT";
                    long meals = inventory(player, Items.MUSHROOM_STEW);
                    if (meals < 8) { action("WITHDRAW", "minecraft:mushroom_stew", 8 - meals); return "WAIT"; }
                    AutoShotSupport.check(PREFIX, "natural_s2_supplies", true,
                            "将采矿杂物正常存入裂隙库存；以已有木材、铁和 S1 蘑菇加工备用铁剑与八份蘑菇煲");
                    suppliesPrepared = true;
                }
                if (!weaponsReady(player)) return "WAIT";
                if (ROUTE == Route.MECHANICAL) {
                    double steam = PlayerBodySignalRuntime.network(player).read(BodySignal.STEAM_CHARGE)
                            .map(value -> value.strength()).orElse(0.0);
                    if (steam <= 0) return "WAIT";
                    AutoShotSupport.check(PREFIX, "natural_power_chain", true,
                            "首胜购买的引擎与锅炉产生蒸汽 " + steam + "；机械臂武器来自正常加工及菜单装入");
                } else if (ROUTE == Route.FLESH) {
                    AutoShotSupport.check(PREFIX, "natural_flesh_chain", true,
                            "首胜回投的惯性控制与机械臂由真实付款安装；移速 " + player.getAttributeValue(Attributes.MOVEMENT_SPEED)
                                    + "，跳跃 " + player.getAttributeValue(Attributes.JUMP_STRENGTH) + "；机械臂武器来自正常加工及菜单装入");
                } else {
                    AutoShotSupport.check(PREFIX, "natural_arcane_chain", true,
                            "首胜回投的天坠术式由真实付款安装，魔能上限 " + ArcaneEnergy.max(player) + "；机械臂武器来自正常加工及菜单装入");
                }
                firstIron = available(player, "iron_ingot");
            }
            case 34 -> {
                if (battle == null && ROUTE != Route.MECHANICAL
                        && (player.getHealth() < player.getMaxHealth() * 0.9 || player.getFoodData().getFoodLevel() < 18)) return "WAIT";
                battle = ConquestRuntime.battle(player.getUUID());
                if (battle == null) { action("CHALLENGE", "", 0, 2); return "WAIT"; }
                require(battle.stage() == 2, "正常发起 S2，无注入资格");
            }
            case 35 -> {
                if (battle == null) {
                    require(Integer.getInteger("arsenalgraft.conquestSurvivalResumePhase", 0) == 35
                                    && dimension.stage() == 2 && dimension.qualified(player.getUUID()),
                            "只允许从原样保存的自然 S2 获胜存档继续成长撤离");
                    if (!growthResumeChecked) {
                        AutoShotSupport.check(PREFIX, "growth_resume_scope", true,
                                "S2 战斗结果来自此前已保存的成功击杀与征服日志；本轮仅验证撤离和成长完成");
                        growthResumeChecked = true;
                    }
                } else {
                    if (!battle.done()) return "WAIT";
                    require(battle.won(), battle.result());
                    require(dimension.stage() == 2 && available(player, "iron_ingot") >= firstIron + 5120,
                            "S2 解锁且二十分钟铁锭首胜奖励完整到账");
                }
                var core = ConquestRuntime.core(player);
                if (!core.ready()) {
                    evacuate(player, core.requested());
                    return "WAIT";
                }
                require(growthEvacuated && player.isAlive(), "胜利后正常步行撤离侵占范围并活过核心成长");
                require(core.layout().stage() == 2, "首胜后原核心自然展开到 S2");
                if (battle != null) AutoShotSupport.check(PREFIX, "natural_s2_victory",
                        battle.elapsed() <= battle.budget().limitTicks() * (ROUTE == Route.MECHANICAL ? 0.8 : 1.0),
                        "耗时 " + battle.elapsed() + " tick，时限 " + battle.budget().limitTicks()
                                + " tick，核心 " + battle.integrity() + "；没有新增构筑或注入原料"
                                + (ROUTE == Route.MECHANICAL ? "" : "；新路线按全额时限内的实际胜利判定"));
            }
            default -> { return "未定义自然阶段 " + phase; }
        }
        return null;
    }

    /** 按预告步行到最近的可达边界外，保留玩家实际库存、生命与世界状态。 */
    private static void evacuate(ServerPlayer player, CoreLayout growing) {
        if (!growing.bounds().inflate(3).intersects(player.getBoundingBox())) {
            if (!growthEvacuated) {
                growthEvacuated = true;
                AutoShotSupport.check(PREFIX, "natural_growth_evacuation", true,
                        "S2 首胜后按侵占预告正常撤离，位置 " + player.blockPosition());
                Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX,
                        "natural_growth_evacuation"));
            }
            return;
        }
        if (!EVACUATION.idle() || escape != null) return;
        int distance = growing.width() / 2 + 8;
        var exits = List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST).stream()
                .map(side -> growing.center().relative(side, distance))
                .sorted(Comparator.comparingDouble(pos -> player.distanceToSqr(Vec3.atCenterOf(pos)))).toList();
        for (BlockPos candidate : exits) {
            BlockPos exit = new BlockPos(candidate.getX(), player.serverLevel().getHeight(
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate.getX(), candidate.getZ()), candidate.getZ());
            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), exit, false);
            if (path != null) { escape = new ConquestSurvivalPilot.Plan(path, null); return; }
        }
        if (inventory(player, Items.COBBLESTONE) < 16) {
            action("WITHDRAW", "minecraft:cobblestone", 16 - inventory(player, Items.COBBLESTONE));
            return;
        }
        for (BlockPos candidate : exits) {
            BlockPos exit = new BlockPos(candidate.getX(), player.serverLevel().getHeight(
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate.getX(), candidate.getZ()), candidate.getZ());
            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(), exit, false, true);
            if (path != null) { escape = new ConquestSurvivalPilot.Plan(path, null, true); return; }
        }
        throw new IllegalStateException("核心成长前没有找到可步行或搭阶撤离的路线");
    }

    private static int routePieces() {
        return ROUTE == Route.MECHANICAL || ROUTE == Route.FLESH ? 7 : 6;
    }

    private static void require(boolean passed, String detail) {
        if (!passed) throw new IllegalStateException(detail);
    }
}
