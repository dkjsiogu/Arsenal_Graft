package com.arsenalgraft.client;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.List;

import static com.arsenalgraft.client.ConquestSurvivalAutoShot.*;

/** 沿用自然 S1 的原始库存和身体，用正常加工、装配与战斗补齐 S2 推进。 */
final class ConquestSurvivalProgression {
    private static final String PREFIX = "conquestSurvivalShot";
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    private static volatile CoreLayout layout;
    private static volatile ConquestBattle battle;
    private static boolean guidanceChecked, suppliesPrepared;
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
        if (battle != null && !battle.done()) FIGHTER.play(mc, layout, battle.fronts()[0], battle.prelude());
        else ConquestPlayerPilot.release(mc);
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
                require(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().size() == 7,
                        "沿用原样保存的七件已付费改造");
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
                double steam = PlayerBodySignalRuntime.network(player).read(BodySignal.STEAM_CHARGE)
                        .map(value -> value.strength()).orElse(0.0);
                if (steam <= 0) return "WAIT";
                AutoShotSupport.check(PREFIX, "natural_power_chain", true,
                        "首胜购买的引擎与锅炉产生蒸汽 " + steam + "；机械臂武器来自正常加工及菜单装入");
                firstIron = available(player, "iron_ingot");
            }
            case 34 -> {
                battle = ConquestRuntime.battle(player.getUUID());
                if (battle == null) { action("CHALLENGE", "", 0, 2); return "WAIT"; }
                require(battle.stage() == 2, "正常发起 S2，无注入资格");
            }
            case 35 -> {
                require(battle != null, "自然 S2 挑战记录存在");
                if (!battle.done()) return "WAIT";
                require(battle.won(), battle.result());
                require(dimension.stage() == 2 && available(player, "iron_ingot") >= firstIron + 5120,
                        "S2 解锁且二十分钟铁锭首胜奖励完整到账");
                var core = ConquestRuntime.core(player);
                if (!core.ready()) return "WAIT";
                require(core.layout().stage() == 2, "首胜后原核心自然展开到 S2");
                AutoShotSupport.check(PREFIX, "natural_s2_victory", battle.elapsed() <= battle.budget().limitTicks() * 0.8,
                        "耗时 " + battle.elapsed() + " tick，时限 " + battle.budget().limitTicks()
                                + " tick，核心 " + battle.integrity() + "；没有新增构筑或注入原料");
            }
            default -> { return "未定义自然阶段 " + phase; }
        }
        return null;
    }

    private static void require(boolean passed, String detail) {
        if (!passed) throw new IllegalStateException(detail);
    }
}
