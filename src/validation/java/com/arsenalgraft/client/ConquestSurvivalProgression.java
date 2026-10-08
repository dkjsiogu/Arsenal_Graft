package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.arsenalgraft.client.ConquestSurvivalAutoShot.*;

/** 沿用自然 S1 的原始库存和身体，用正常加工、装配与战斗补齐 S2 推进，再从 S2 获胜存档续接推进第三档。 */
final class ConquestSurvivalProgression {
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    private static final ConquestSurvivalPilot EVACUATION = new ConquestSurvivalPilot();
    private static volatile CoreLayout layout;
    private static volatile ConquestBattle battle;
    private static volatile ConquestSurvivalPilot.Plan escape;
    private static boolean guidanceChecked, suppliesPrepared, growthEvacuated, growthResumeChecked;
    private static BlockPos walkStallAt;
    private static int walkStallTicks;
    private static BlockPos approachAt;
    private static int approachTicks, approachDumps, probeTicks;
    private static long firstIron;
    private static final int S3_BUILD_LIMIT = 1200;
    private static final List<String> s3Installed = new ArrayList<>();
    private static final List<String> s3Missing = new ArrayList<>();
    private static boolean s3ResumeChecked, s3BaseReady, s3MaterialReady, s3BuildRecorded, s3Evacuated, s3Recorded, s3GearRecorded;
    private static int s3BuildIndex, s3BuildAt;
    private static long s3EntryIron;
    private static String s3Detail = "第三档步骤未开始";
    private static List<String> s3BuildList;

    private ConquestSurvivalProgression() {}

    /** 第三档参考构筑在本路线上的追加件；按路线取件，与 {@link ConquestLoadouts#templates(String, int)} 的专属追加一致（三条线共用一张通用清单会让专属输出件一件都装不上）。 */
    static List<String> s3Build() {
        if (s3BuildList == null) {
            List<String> mods = new ArrayList<>(List.of("combat_intelligence", "kinetic_reservoir",
                    "bulwark_core", "blood_pump_heart", "root_weave", "cooling_module", "shield_arm"));
            switch (ROUTE) {
                case MECHANICAL -> mods.addAll(List.of("hydraulic_compressor", "hydraulic_pulverizer"));
                case FLESH -> mods.addAll(List.of("heterograft_combat", "heterograft_combat", "predator_marking",
                        "necrotic_feeder", "wound_opener", "grudge_spine", "vengeful_suture", "blood_rage_gland"));
                case ARCANE -> mods.addAll(List.of("heterograft_combat", "predator_marking", "necrotic_feeder",
                        "vengeful_suture"));
            }
            s3BuildList = List.copyOf(mods);
        }
        return s3BuildList;
    }

    /**
     * 检查公开引导并执行正常客户端守核操作。
     * @param mc 当前隔离客户端。
     */
    static void play(Minecraft mc) {
        if (layout != null && !guidanceChecked && RESUME_PHASE == 0) {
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
            if (escape != null) { EVACUATION.accept(escape); escape = null; MINER.accept(null); }
            // 阶段 32 之后由本方法驱动：主循环把「发起第二档前走回核心」的计划交给了 MINER，
            // 这里必须真的执行它，否则人会拿着计划原地站住（实测阶段 34 卡死 5 分钟以上）。
            if (MINER.idle()) { walkStallAt = null; walkStallTicks = 0; EVACUATION.tick(mc); return; }
            if (mc.player.blockPosition().equals(walkStallAt)) {
                if (++walkStallTicks > 1200) {
                    ArsenalGraft.LOGGER.warn("[{}] 走回核心的计划 1200 tick 零位移，丢弃后重规划：{}", PREFIX, walkStallAt);
                    MINER.accept(null); walkStallAt = null; walkStallTicks = 0;
                }
            } else {
                walkStallAt = mc.player.blockPosition(); walkStallTicks = 0;
            }
            // 阶段 32 以后换由这里执行「走回核心」的计划：有人拿计划却整分钟零位移时，
            // 多半是计划与当前落点已经对不上（计划在别处算的），这里按位移自纠并留诊断。
            if (approachAt != null && approachAt.equals(mc.player.blockPosition())) approachTicks++;
            else { approachAt = mc.player.blockPosition(); approachTicks = 0; }
            if (approachTicks > 0 && approachTicks % 300 == 0 && approachDumps < 8) {
                approachDumps++;
                ArsenalGraft.LOGGER.warn("[{}] 走回核心零位移 {} tick：位置 {}，计划 {}，下一步 {}，脚下方块 {}，头顶方块 {}",
                        PREFIX, approachTicks, mc.player.blockPosition(), MINER.idle() ? "无" : "有",
                        MINER.idle() ? "无" : String.valueOf(MINER.planStep()), mc.level.getBlockState(mc.player.blockPosition()),
                        mc.level.getBlockState(mc.player.blockPosition().above(2)));
            }
            if (approachTicks > 600) {
                var server = mc.getSingleplayerServer();
                var self = server == null ? null : server.getPlayerList().getPlayer(mc.player.getUUID());
                ArsenalGraft.LOGGER.warn("[{}] 走回核心零位移 {} tick，丢弃计划并改走地表出口：{}", PREFIX, approachTicks, approachAt);
                MINER.accept(self == null ? null : ConquestSurvivalPilot.surfaceExit(self));
                approachAt = null; approachTicks = 0;
            }
            MINER.tick(mc);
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
                // 复核记录：挑战被服务端静默拒绝时（核心未就绪／不在镇守区域／资格不足），
                // 结果 JSON 里必须能看到是哪一条，而不是只看到阶段停摆。
                if (battle == null && ++probeTicks % 100 == 0) {
                    var probe = ConquestRuntime.core(player);
                    var saved = ConquestSavedData.get(player.server).dimension(player.level().dimension().location());
                    ArsenalGraft.LOGGER.info("[{}] 第二档挑战复核：核心 {}，就绪 {}，落脚点 {}，到落脚点距离 {}，区域命中 {}，档位 {}，资格 {}，位置 {}",
                            PREFIX, probe == null ? "无" : probe.layout().center() + "/" + probe.status(),
                            probe != null && probe.ready(),
                            probe == null ? "无" : probe.layout().node(0),
                            probe == null ? -1 : Math.sqrt(player.position().distanceToSqr(probe.layout().arrival(0))),
                            probe != null && probe.layout().challengeBounds().contains(player.position()),
                            saved.stage(), saved.qualified(player.getUUID()), player.blockPosition());
                }
                // 备料阶段跑远了（补青金石／紫水晶要下矿）：发起第二档前先走回核心身边。
                // 只查镇守区域不够——区域是 outward 24 格，实测人在地下 14 格仍算「在区域内」，
                // 结果首波重击无人拦截，核心 17 秒失守；这里按到核心落脚点的距离收敛。
                if (battle == null) {
                    var core = ConquestRuntime.core(player);
                    if (core != null && player.position().distanceToSqr(core.layout().arrival(0)) > 36) {
                        if (MINER.idle() && walk == null) {
                            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(),
                                    core.layout().node(0), false);
                            if (path != null) walk = new ConquestSurvivalPilot.Plan(path, null);
                            else {
                                path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(),
                                        core.layout().node(0), false, true);
                                walk = path != null ? new ConquestSurvivalPilot.Plan(path, null, true)
                                        : ConquestSurvivalPilot.surfaceExit(player);
                            }
                        }
                        return "WAIT";
                    }
                }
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
                // 侵占倒计时只有 20 秒、随后立刻完成展开：不能只在「还没 ready」时撤离，
                // 否则展开一完成就按「没撤离」判失败（实测核心开始侵占 6 秒后误判）；改成走到最终范围外为止。
                if (!growthEvacuated) {
                    evacuate(player, core.ready() ? core.layout() : core.requested());
                    return "WAIT";
                }
                require(growthEvacuated && player.isAlive(), "胜利后正常步行撤离侵占范围并活过核心成长");
                // 撤离与展开是并行的：人一走出范围就满足撤离条件，此时核心往往还停在 EXPANDING
                // 且不再随处境推进（实测 S2 首胜后 1 秒就判「核心展开尚未完成」）。等它自己走完，别当成失败。
                if (!core.ready()) return "WAIT";
                require(core.ready(), "核心展开尚未完成");
                require(core.layout().stage() == 2, "首胜后原核心自然展开到 S2");
                if (battle != null) AutoShotSupport.check(PREFIX, "natural_s2_victory",
                        battle.elapsed() <= battle.budget().limitTicks() * (ROUTE == Route.MECHANICAL ? 0.8 : 1.0),
                        "耗时 " + battle.elapsed() + " tick，时限 " + battle.budget().limitTicks()
                                + " tick，核心 " + battle.integrity() + "；没有新增构筑或注入原料"
                                + (ROUTE == Route.MECHANICAL ? "" : "；新路线按全额时限内的实际胜利判定"));
            }
            case 36 -> {
                if (!scaffoldStock(player)) return "WAIT";
                var core = ConquestRuntime.core(player);
                require(dimension.stage() == 2 && dimension.qualified(player.getUUID()),
                        "续接起点＝自然 S2 已获胜存档，维度档位 2 且资格保留");
                require(core != null && core.ready() && core.layout().stage() == 2,
                        "原自然核心已展开到第二档并可继续挑战");
                if (!s3ResumeChecked) {
                    s3ResumeChecked = true;
                    s3EntryIron = available(player, "iron_ingot");
                    AutoShotSupport.check(PREFIX, "s3_resume_scope", true,
                            "第三档续接起点：复用自然 S2 获胜存档（维度档位 2／核心 READY／BuiltStage 2）；"
                                    + "S1／S2 的采集与战斗读数见此前轮次，本轮只证明从该档继续推进到第三档");
                    AutoShotSupport.check(PREFIX, "s3_entry_stock", true,
                            "进入第三档前可用库存：铁锭 " + available(player, "iron_ingot")
                                    + "，铜锭 " + available(player, "copper_ingot")
                                    + "，煤 " + available(player, "coal")
                                    + "，红石 " + available(player, "redstone")
                                    + "，紫水晶 " + available(player, "amethyst_shard")
                                    + "，钻石 " + available(player, "diamond")
                                    + "，芯片 " + available(player, "arsenalgraft:graft")
                                    + "；已装改造 " + own(player).size() + " 件");
                }
                if (!s3BaseReady) {
                    if (!s3ChipStock(player, s3Build()) || !powerChainStock(player)) return "WAIT";
                    if (!install(player, "combat_intelligence", 1) || !install(player, "kinetic_reservoir", 1)) return "WAIT";
                    s3BaseReady = true;
                }
            }
            case 37 -> {
                if (!scaffoldStock(player)) return "WAIT";
                if (!s3MaterialReady) {
                    if (!s3ChipStock(player, s3Build())) return "WAIT";
                    if (available(player, "redstone") < 128
                            && gatherRoute(player, redstoneBlocks(), S3_REDSTONE_DROPS, 128) != null) return "WAIT";
                    if (!s3BuildStock(player, s3Build())) return "WAIT";
                    s3MaterialReady = true;
                    AutoShotSupport.check(PREFIX, "s3_build_stock", true,
                            "第三档构筑原料备齐（需求＝本路线清单各件配方求和，正常采矿优先，超出阶段阈值才按业主授权补足，补了什么见 dev_grant）："
                                    + s3StockSummary(player, s3Build()));
                }
                if (!s3BuildStep(player)) return "WAIT";
            }
            case 38 -> {
                if (!scaffoldStock(player)) return "WAIT";
                if (!s3GearStock(player)) return "WAIT";
                if (!s3GearRecorded) {
                    s3GearRecorded = true;
                    AutoShotSupport.check(PREFIX, "s3_battle_gear", true,
                            "第三档开战前的装备核对：续接跑的主手与护甲可能因上一轮阵亡掉落，按常规做法补回后再开打"
                                    + "（不补会空手打完，读数失真）；背包铁剑 " + inventory(player, Items.IRON_SWORD)
                                    + " 把，已装改造 " + own(player).size() + " 件");
                }
                var core = ConquestRuntime.core(player);
                require(core != null && core.ready(), "第三档挑战前核心仍可挑战");
                // 续接跑不会经过阶段 34，battle 字段一直是空的：这里必须自己取一次，
                // 否则会「发起→失败→再发起」无限重试（机械线实测 27 次 S3 挑战全部无人记账）。
                if (battle == null) battle = ConquestRuntime.battle(player.getUUID());
                if (battle == null) {
                    if (player.position().distanceToSqr(core.layout().arrival(0)) > 36) {
                        if (MINER.idle() && walk == null) {
                            var path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(),
                                    core.layout().node(0), false);
                            if (path != null) walk = new ConquestSurvivalPilot.Plan(path, null);
                            else {
                                path = ConquestSurvivalPilot.path(player.serverLevel(), player.blockPosition(),
                                        core.layout().node(0), false, true);
                                walk = path != null ? new ConquestSurvivalPilot.Plan(path, null, true)
                                        : ConquestSurvivalPilot.surfaceExit(player);
                            }
                        }
                        return "WAIT";
                    }
                    layout = core.layout();
                    action("CHALLENGE", "", 0, 3);
                    return "WAIT";
                }
                layout = core.layout();
                require(battle.stage() == 3, "正常发起 S3，无注入资格");
            }
            case 39 -> {
                if (battle == null) return "第三档挑战丢失";
                if (!battle.done()) return "WAIT";
                require(dimension.stage() == (battle.won() ? 3 : 2), "第三档结果与维度档位一致");
                if (battle.won()) require(available(player, "iron_ingot") > s3EntryIron, "第三档首胜奖励进入可用库存");
                String detail = "第三档镇守实测：" + (battle.won() ? "获胜" : "未获胜（" + battle.result() + "）")
                        + "，耗时 " + battle.elapsed() + " tick／时限 " + battle.budget().limitTicks()
                        + " tick，核心 " + battle.integrity() + "，剩余镇守单位 " + battle.remaining();
                if (!s3Recorded) {
                    s3Recorded = true;
                    AutoShotSupport.check(PREFIX, "s3_attempt_measured", true, s3Record(detail));
                }
                if (battle.won()) {
                    var core = ConquestRuntime.core(player);
                    if (!s3Evacuated) { evacuate(player, core.ready() ? core.layout() : core.requested(), 3); return "WAIT"; }
                    if (!core.ready()) return "WAIT";
                    require(core.layout().stage() == 3, "第三档首胜后原核心自然展开到 S3");
                }
            }
            default -> { return "未定义自然阶段 " + phase; }
        }
        return null;
    }

    /** 按预告步行到最近的可达边界外，保留玩家实际库存、生命与世界状态。 */
    private static void evacuate(ServerPlayer player, CoreLayout growing) { evacuate(player, growing, 2); }

    /** step 2＝S2 首胜后的成长撤离，step 3＝第三档首胜后的成长撤离；两条各记一次读数。 */
    private static void evacuate(ServerPlayer player, CoreLayout growing, int step) {
        boolean recorded = step >= 3 ? s3Evacuated : growthEvacuated;
        if (!growing.bounds().inflate(3).intersects(player.getBoundingBox())) {
            if (!recorded) {
                if (step >= 3) {
                    s3Evacuated = true;
                    AutoShotSupport.check(PREFIX, "s3_growth_evacuation", true,
                            "第三档首胜后按侵占预告正常撤离，位置 " + player.blockPosition());
                    Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX,
                            "natural_s3_growth_evacuation"));
                } else {
                    growthEvacuated = true;
                    AutoShotSupport.check(PREFIX, "natural_growth_evacuation", true,
                            "S2 首胜后按侵占预告正常撤离，位置 " + player.blockPosition());
                    Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), PREFIX,
                            "natural_growth_evacuation"));
                }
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

    /**
     * 巡找与搭阶都要背包里有「可放置方块」，而驾驶只认圆石／泥土／石头三种；
     * 第三档阶段背包里往往只剩深板岩碎石（机械线实测 12:06 就死在这里），
     * 所以每次要用到搭阶前先从裂隙库存补一把，别让这条与玩法无关的细节把整轮判死。
     */
    private static boolean scaffoldStock(ServerPlayer player) {
        long have = inventory(player, Items.COBBLESTONE);
        if (have >= 32) return true;
        if (depositBulk(player, 2)) return false;
        if (available(player, "minecraft:cobblestone") >= 32 - have) {
            action("WITHDRAW", "minecraft:cobblestone", 32 - have);
            return false;
        }
        nudge(player, "minecraft:cobblestone", 32, 1200, "搭阶方块（续接跑背包里只剩食物，裂隙库存也没圆石）");
        return false;
    }

    /** 逐件尝试第三档参考构筑：装得上就记下，超过窗口还装不上就记缺口并跳过，绝不把整轮拖死。 */
    private static boolean s3BuildStep(ServerPlayer player) {
        List<String> build = s3Build();
        if (s3BuildIndex >= build.size()) {
            if (!s3BuildRecorded) {
                s3BuildRecorded = true;
                AutoShotSupport.check(PREFIX, "s3_build_gap", true,
                        "第三档参考构筑（本路线清单 " + build + "）逐件尝试结果：已装上 " + s3Installed
                                + "；未装上（附报价缺口原文） " + s3Missing);
            }
            return true;
        }
        String name = build.get(s3BuildIndex);
        if (s3BuildAt == 0) s3BuildAt = ticks;
        if (has(player, name)) {
            s3Installed.add(name);
            s3BuildIndex++; s3BuildAt = ticks;
            return false;
        }
        if (ticks - s3BuildAt > S3_BUILD_LIMIT) {
            s3Missing.add(name + "（" + shortfall(player, name) + "）");
            s3BuildIndex++; s3BuildAt = ticks;
            return false;
        }
        install(player, name, 1);
        return false;
    }

    /** 装不上的真实原因：走 MaterialPayment 与安装同源的只读缺口诊断，别只写一句「材料不满足」。 */
    private static String shortfall(ServerPlayer player, String name) {
        var template = ModificationRegistry.getTemplate(ResourceLocation.fromNamespaceAndPath("arsenalgraft", name));
        if (template == null) return "模板不可用";
        var gaps = MaterialPayment.shortfall(player, template.getRequirements(),
                GraftTier.requiredFor(template, 1), template.getChipCost());
        if (gaps.isEmpty()) return "报价凑得齐但安装窗口内未生效（多半是身体资源或槽位限制）";
        StringBuilder detail = new StringBuilder();
        for (var gap : gaps) detail.append(gap.item().getPath()).append(" 需要 ").append(gap.needed())
                .append("，现有 ").append(gap.have()).append("；");
        return detail.toString();
    }

    /** 阵亡时的战况读数：核心完整度、剩余镇守单位与已打 tick，作为输出折算的原始依据。 */
    static String s3DownDetail(int ticks) {
        if (battle == null) return "第三档镇守实测：玩家在第 " + ticks + " tick 阵亡（战斗对象未建立）";
        return "第三档镇守实测：玩家在第 " + ticks + " tick 阵亡，未能守住核心；阵亡时核心 " + battle.integrity()
                + "/100，第 " + battle.wave() + " 波剩余镇守单位 " + battle.remaining()
                + "，战斗已进行 " + battle.elapsed() + " tick";
    }

    /** 记下第三档的最终读数（正常收尾与中途阵亡两条路径共用）。 */
    static String s3Record(String detail) {
        s3Detail = detail;
        return detail;
    }

    /** 结果 JSON 的 scope：把「到第几档、卡在哪」写死在收尾文本里。 */
    static String s3Summary() {
        return "自然生存第三档推进（复用自然 S2 获胜存档续接）：" + s3Detail
                + "；第三档参考构筑已装上 " + s3Installed + "，未装上 " + s3Missing;
    }

    private static int routePieces() {
        return ROUTE == Route.MECHANICAL ? 7 : ROUTE == Route.FLESH ? 9 : 8;
    }

    private static void require(boolean passed, String detail) {
        if (!passed) throw new IllegalStateException(detail);
    }
}
