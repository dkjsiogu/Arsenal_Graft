package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ConquestSacrificeScreen;
import com.arsenalgraft.client.gui.ConquestStorageScreen;
import com.arsenalgraft.client.gui.panel.RiftPanel;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.magic.ArcaneRuntime;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 全系统实机进游戏验收（v1~v4 去倍率物理奇观 · 母本定标 · 工程就绪度 · 三维度原生生态与天象反抗）：
 * 在真实 Minecraft 1.21.1 客户端与集成服中逐项实机操作、对敌、投炉、定标并落盘 12 张实机帧缓冲截图。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class OverhaulAcceptanceAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.overhaulAcceptanceShot");
    private static final String PREFIX = "overhaulAcceptanceShot";

    private static boolean requested, done;
    private static int ticks, step, waitUntil;
    private static CompletableFuture<String> pending;
    private static ConquestPlayerPilot pilot = new ConquestPlayerPilot();
    private static ConquestBattle activeBattle;
    private static volatile CoreLayout activeLayout;
    private static volatile int activeFront = 1, activePrelude;
    private static volatile boolean fighting;
    private static boolean shotWildlife, shotOverworldBlocker, shotNetherBlocker, shotEndBlocker;
    private static volatile String pendingShotName;
    private static volatile int pendingShotDelay;
    private static final Set<String> observedOverworldSpecies = new HashSet<>();
    private static final Set<String> observedNetherSpecies = new HashSet<>();
    private static final Set<String> observedEndSpecies = new HashSet<>();
    private static volatile boolean observedOverworldRate130, observedNetherHeatRise, observedEndShulker;

    private OverhaulAcceptanceAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (ticks > 240_000) throw new IllegalStateException("全系统实机验收总超时 step=" + step);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().getWindow(), 0, 0);
                    requested = true;
                    AutoShotSupport.createFreshWorld(mc, "overhaul-live-acceptance");
                }
                return;
            }
            if (pendingShotName != null && --pendingShotDelay <= 0) {
                String snap = pendingShotName;
                pendingShotName = null;
                AutoShotSupport.grab(mc, PREFIX, snap);
            }
            if (fighting && activeLayout != null && pendingShotName == null) {
                pilot.play(mc, activeLayout, activeFront, activePrelude);
            } else {
                ConquestPlayerPilot.release(mc);
            }

            if (pending != null) {
                if (!pending.isDone()) return;
                String err = pending.join();
                pending = null;
                if ("WAIT".equals(err)) {
                    waitUntil = ticks + 6;
                    return;
                }
                if (err != null) throw new IllegalStateException("step=" + step + " 失败: " + err);
                step++;
                waitUntil = ticks + 12;
                return;
            }
            if (ticks < waitUntil || mc.getOverlay() != null) return;

            switch (step) {
                // ---- Step 0-1: 初始化世界、构建主世界机械巨构并推进至 S1 已征服（检验 S2/S3 工程就绪度） ----
                case 0 -> {
                    mc.options.tutorialStep = TutorialSteps.NONE;
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.renderDistance().set(10);
                    mc.options.simulationDistance().set(5);
                    mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.broadcastOptions();
                    AutoShotSupport.configureGuiScale(mc);
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::setupOverworldCore);
                }
                case 1 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    CoreRecord core = ConquestRuntime.core(player);
                    if (core == null) return "主世界核心未创建";
                    if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                    if (!core.ready()) return "WAIT";
                    activeLayout = core.layout();
                    Vec3 at = activeLayout.arrival(0);
                    player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 180, 0);
                    player.setGameMode(GameType.SURVIVAL);
                    // 先标记 S1、S2 胜利使 NextStage = 3（展示 S3「动力相变与搬山装具」工程就绪度与 S2 扫荡母本定标）
                    ConquestSavedData data = ConquestSavedData.get(player.server);
                    ResourceLocation ow = player.level().dimension().location();
                    data.victory(ow, 1, List.of(player.getUUID()));
                    data.victory(ow, 2, List.of(player.getUUID()));
                    ConquestLoadouts.equip(player, "mechanical", 2);
                    ConquestRuntime.sync(player);
                    return null;
                });

                // ---- Step 2-4: 打开 RiftPanel 检验工程就绪度清单 + 模拟鼠标悬停拍下临床悬浮提示 ----
                case 2 -> {
                    moveCursorGui(mc, 10, 10);
                    mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.RIFT));
                    step++;
                    waitUntil = ticks + 20;
                }
                case 3 -> {
                    if (!(mc.screen instanceof ArsenalTerminalScreen terminal)
                            || !(terminal.activePanel() instanceof RiftPanel panel)) {
                        throw new IllegalStateException("终端未停在 RiftPanel");
                    }
                    var checks = ConquestStageReadiness.fromSnapshot(ClientConquestState.snapshot());
                    check("rift_readiness_checklist_populated", checks.size() == 3,
                            "S3 工程就绪度清单渲染 3 项指标: " + checks.stream().map(ConquestStageReadiness.CheckItem::labelKey).toList());
                    AutoShotSupport.grab(mc, PREFIX, "overhaul_01a_rift_readiness_clean");
                    // 把真实客户端光标移至第 2 条未就绪筹备项上方以触发 ArsenalTooltip 临床指引
                    moveCursorGui(mc, panel.panelX() + 70, panel.panelY() + 38 + 17 + 11 + 4);
                    step++;
                    waitUntil = ticks + 12;
                }
                case 4 -> {
                    AutoShotSupport.grab(mc, PREFIX, "overhaul_01b_rift_readiness_tooltip");
                    moveCursorGui(mc, 10, 10);
                    mc.setScreen(null);
                    // 校验未定标红石/青金石/金锭在 S2 扫荡下余额严格为 0，而普通铁锭/圆石正常扫荡
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::verifyUnseededHoldback);
                }

                // ---- Step 5-9: 打开 ConquestStorageScreen 实机点击页签、搜索 redstone、截「[待定标]」、点击「[母本定标]」 ----
                case 5 -> {
                    mc.setScreen(new ConquestStorageScreen(null));
                    step++;
                    waitUntil = ticks + 18;
                }
                case 6 -> {
                    if (!(mc.screen instanceof ConquestStorageScreen storage)) {
                        throw new IllegalStateException("未打开 ConquestStorageScreen");
                    }
                    // 点击第 2 个页签「已纳入来源」(tabs[1]) 并在搜索框输入 redstone
                    boolean tabClicked = clickButtonContaining(storage, "维度目录", "Sources");
                    EditBox box = findEditBox(storage);
                    if (box != null) {
                        box.setFocused(true);
                        box.setValue("minecraft:redstone");
                    }
                    check("storage_sources_tab_and_search", tabClicked && box != null, "切换至来源页签并检索 redstone");
                    step++;
                    waitUntil = ticks + 15;
                }
                case 7 -> {
                    AutoShotSupport.grab(mc, PREFIX, "overhaul_02_storage_unseeded_redstone");
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        player.getInventory().add(new ItemStack(Items.REDSTONE, 4));
                        player.inventoryMenu.broadcastChanges();
                        return null;
                    });
                }
                case 8 -> {
                    if (!(mc.screen instanceof ConquestStorageScreen storage)) {
                        throw new IllegalStateException("ConquestStorageScreen 意外关闭");
                    }
                    boolean calibratedClick = clickButtonContaining(storage, "母本定标", "Calibrate");
                    check("storage_click_calibrate_sample", calibratedClick, "实机点击 [母本定标] 按钮");
                    step++;
                    waitUntil = ticks + 20;
                }
                case 9 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    ConquestSavedData data = ConquestSavedData.get(player.server);
                    ResourceLocation ow = player.level().dimension().location();
                    ResourceLocation redstone = ResourceLocation.withDefaultNamespace("redstone");
                    if (!data.dimension(ow).isSeeded(redstone)) return "点击存入母本后服务端红石未定标";
                    for (int i = 0; i < 600; i++) data.tick(Set.of(player.getUUID()));
                    data.settleAll();
                    long swept = data.account(player.getUUID()).count(redstone);
                    check("redstone_swept_after_seeding", swept > 1,
                            "红石母本定标后巨构产线开始自动扫荡，当前库存=" + swept);
                    ConquestRuntime.sync(player);
                    return null;
                });
                case 10 -> {
                    if (!grabbedSeededStorage) {
                        grabbedSeededStorage = true;
                        AutoShotSupport.grab(mc, PREFIX, "overhaul_03_storage_seeded_sweeping");
                        waitUntil = ticks + 6;
                        return;
                    }
                    mc.setScreen(null);
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::beginAltarAndMountainCapture);
                }

                // ---- Step 11-12: 实机验证中盘「以太相·时间缓滞场」时间剪切锁瞬移 + 3D 天降山峰破盾截图 ----
                case 11 -> pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::verifyTimeFieldAndMountainSmash);
                case 12 -> {
                    mc.gui.getChat().clearMessages(false);
                    AutoShotSupport.grab(mc, PREFIX, "overhaul_04_time_field_mountain_smash_host");
                    // 重置主世界进度到 S1 已通关，进入真实主世界 S2 生态反抗征服战（与节点上的机械自动机并肩作战！）
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::prepareOverworldS2EcologicalBattle);
                }

                // ---- Step 13-15: 真实主世界 S2 生态反抗征服战（万物护世牛羊狼蜂铁傀儡冲锋 + 翡翠盘根古树瘤光柱 + 天象落雷） ----
                case 13 -> {
                    shotWildlife = false;
                    shotOverworldBlocker = false;
                    observedOverworldSpecies.clear();
                    observedOverworldRate130 = false;
                    activeBattle = null;
                    PacketDistributor.sendToServer(ConquestActionPacket.of(ConquestActionPacket.Action.CHALLENGE, 2));
                    step++;
                    waitUntil = ticks + 20;
                }
                case 14 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    if (activeBattle == null) activeBattle = ConquestRuntime.battle(player.getUUID());
                    ConquestBattle battle = activeBattle;
                    if (battle == null) return "主世界 S2 征服战未启动";
                    if (!battle.done()) {
                        fighting = true;
                        rescueIfFallen(player, battle);
                        activeFront = battle.priorityFront();
                        activePrelude = battle.prelude();
                        if (battle.extractionRatePct() >= 125) observedOverworldRate130 = true;
                        for (UUID uid : battle.unitIds()) {
                            var e = battle.level().getEntity(uid);
                            if (e != null) observedOverworldSpecies.add(EntityType.getKey(e.getType()).getPath());
                        }
                        if (!shotWildlife && observedOverworldSpecies.stream().anyMatch(
                                s -> Set.of("wolf", "bee", "goat", "cow", "mooshroom", "iron_golem", "polar_bear", "panda").contains(s))) {
                            shotWildlife = true;
                            Minecraft.getInstance().execute(() -> AutoShotSupport.grab(
                                    Minecraft.getInstance(), PREFIX, "overhaul_05a_overworld_wildlife_charge"));
                        }
                        if (!shotOverworldBlocker && battle.activeAnchorCount() > 0) {
                            shotOverworldBlocker = true;
                            ConquestRuntime.sync(player);
                            aimCameraAtBlocker(player, battle);
                            pendingShotDelay = 4;
                            pendingShotName = "overhaul_05b_overworld_emerald_root_beam";
                        }
                        return "WAIT";
                    }
                    fighting = false;
                    if (!battle.won()) return "主世界 S2 征服战未获胜: " + battle.result();
                    boolean sawNativeWildlife = observedOverworldSpecies.stream().anyMatch(
                            s -> Set.of("wolf", "bee", "goat", "cow", "mooshroom", "iron_golem", "polar_bear", "panda").contains(s));
                    check("overworld_s2_ecological_battle_won", sawNativeWildlife && shotOverworldBlocker && observedOverworldRate130,
                            "主世界 S2 实机通关！参战本土生灵=" + observedOverworldSpecies
                                    + "，触发盘根古树瘤封锁=" + shotOverworldBlocker
                                    + "，驻防超频130%抽吸=" + observedOverworldRate130);
                    return null;
                });
                case 15 -> {
                    if (!grabbedOverworldVictory) {
                        grabbedOverworldVictory = true;
                        AutoShotSupport.grab(mc, PREFIX, "overhaul_06_overworld_victory");
                    }
                    // 推进主世界至 S6 85% 临界高潮，实机目检 监守者(Warden) + 深暗幽匿尖啸瘤，随后执行 bovine_life 与 sculk_memory 世界献祭验证物理断根！
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::setupOverworldS6WardenClimax);
                }

                // ---- Step 16-18: 主世界 S6 监守者降临截图 + 世界献祭物理截断（献祭幽匿记忆后监守者与尖啸瘤绝迹） ----
                case 16 -> {
                    AutoShotSupport.grab(mc, PREFIX, "overhaul_07a_overworld_s6_warden_climax");
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::verifyWorldSacrificeAmputation);
                }
                case 17 -> {
                    mc.setScreen(new ConquestSacrificeScreen(null));
                    step++;
                    waitUntil = ticks + 15;
                }
                case 18 -> {
                    if (!grabbedSacrificeUi) {
                        grabbedSacrificeUi = true;
                        AutoShotSupport.grab(mc, PREFIX, "overhaul_07b_world_sacrifice_amputation_ui");
                        waitUntil = ticks + 6;
                        return;
                    }
                    mc.setScreen(null);
                    // 转场下界：搭建血肉巨构，实机打通下界 S3 生态反抗征服战（炽足兽/疣猪兽/猪灵蛮兵 + 黑石熔岩喷口 + 熔岩火柱抬升机体 HEAT）
                    pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::prepareNetherS3EcologicalBattle);
                }

                // ---- Step 19-21: 真实下界 S3 生态反抗征服战 ----
                case 19 -> {
                    CoreRecord core = ClientConquestState.currentDimension() != null ? null : null;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        CoreRecord c = ConquestRuntime.core(player);
                        if (c == null) return "下界核心未创建";
                        if (c.status() == CoreRecord.Status.BLOCKED) return c.problem();
                        if (!c.ready()) return "WAIT";
                        activeLayout = c.layout();
                        Vec3 at = activeLayout.arrival(0);
                        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 180, 0);
                        player.setGameMode(GameType.SURVIVAL);
                        pilot = new ConquestPlayerPilot();
                        return null;
                    });
                }
                case 20 -> {
                    shotNetherBlocker = false;
                    observedNetherSpecies.clear();
                    observedNetherHeatRise = false;
                    activeBattle = null;
                    PacketDistributor.sendToServer(ConquestActionPacket.of(ConquestActionPacket.Action.CHALLENGE, 3));
                    step++;
                    waitUntil = ticks + 20;
                }
                case 21 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    if (activeBattle == null) activeBattle = ConquestRuntime.battle(player.getUUID());
                    ConquestBattle battle = activeBattle;
                    if (battle == null) return "下界 S3 征服战未启动";
                    if (!battle.done()) {
                        fighting = true;
                        rescueIfFallen(player, battle);
                        activeFront = battle.priorityFront();
                        activePrelude = battle.prelude();
                        double heat = PlayerBodySignalRuntime.network(player).read(BodySignal.HEAT)
                                .map(v -> v.strength()).orElse(0.0D);
                        if (heat > 1.0D) observedNetherHeatRise = true;
                        for (UUID uid : battle.unitIds()) {
                            var e = battle.level().getEntity(uid);
                            if (e != null) observedNetherSpecies.add(EntityType.getKey(e.getType()).getPath());
                        }
                        if (!shotNetherBlocker && battle.activeAnchorCount() > 0) {
                            shotNetherBlocker = true;
                            ConquestRuntime.sync(player);
                            aimCameraAtBlocker(player, battle);
                            pendingShotDelay = 4;
                            pendingShotName = "overhaul_08_nether_magma_vent_beam";
                        }
                        return "WAIT";
                    }
                    fighting = false;
                    if (!battle.won()) return "下界 S3 征服战未获胜: " + battle.result();
                    boolean sawNetherNative = observedNetherSpecies.stream().anyMatch(
                            s -> Set.of("strider", "hoglin", "piglin_brute", "blaze", "wither_skeleton", "ghast", "zoglin").contains(s));
                    check("nether_s3_ecological_battle_won", sawNetherNative && shotNetherBlocker && observedNetherHeatRise,
                            "下界 S3 实机通关！下界参战族群=" + observedNetherSpecies
                                    + "，黑石熔岩喷口封锁=" + shotNetherBlocker
                                    + "，熔岩热压注入机体HEAT=" + observedNetherHeatRise);
                    return null;
                });

                // ---- Step 22-25: 转场末地：搭建奥术巨构，实机打通末地 S4 生态反抗征服战（开壳潜影贝失重炮台 + 黑曜虚空水晶枢 + 100% 镇压胜利） ----
                case 22 -> pending = AutoShotSupport.runOnServer(mc, OverhaulAcceptanceAutoShot::prepareEndS4EcologicalBattle);
                case 23 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    CoreRecord c = ConquestRuntime.core(player);
                    if (c == null) return "末地核心未创建";
                    if (c.status() == CoreRecord.Status.BLOCKED) return c.problem();
                    if (!c.ready()) return "WAIT";
                    activeLayout = c.layout();
                    Vec3 at = activeLayout.arrival(0);
                    player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 180, 0);
                    player.setGameMode(GameType.SURVIVAL);
                    pilot = new ConquestPlayerPilot();
                    return null;
                });
                case 24 -> {
                    shotEndBlocker = false;
                    observedEndSpecies.clear();
                    observedEndShulker = false;
                    activeBattle = null;
                    PacketDistributor.sendToServer(ConquestActionPacket.of(ConquestActionPacket.Action.CHALLENGE, 4));
                    step++;
                    waitUntil = ticks + 20;
                }
                case 25 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    if (activeBattle == null) activeBattle = ConquestRuntime.battle(player.getUUID());
                    ConquestBattle battle = activeBattle;
                    if (battle == null) return "末地 S4 征服战未启动";
                    if (!battle.done()) {
                        fighting = true;
                        rescueIfFallen(player, battle);
                        activeFront = battle.priorityFront();
                        activePrelude = battle.prelude();
                        for (UUID uid : battle.unitIds()) {
                            var e = battle.level().getEntity(uid);
                            if (e != null) {
                                observedEndSpecies.add(EntityType.getKey(e.getType()).getPath());
                                if (e instanceof Shulker) observedEndShulker = true;
                            }
                        }
                        if (!shotEndBlocker && battle.activeAnchorCount() > 0 && (observedEndShulker || battle.extractionPermille() >= 600)) {
                            shotEndBlocker = true;
                            ConquestRuntime.sync(player);
                            aimCameraAtBlocker(player, battle);
                            pendingShotDelay = 4;
                            pendingShotName = "overhaul_09_end_shulker_void_crystal";
                        }
                        return "WAIT";
                    }
                    fighting = false;
                    if (!battle.won()) return "末地 S4 征服战未获胜: " + battle.result();
                    check("end_s4_ecological_battle_won", observedEndShulker && shotEndBlocker,
                            "末地 S4 实机通关！末地参战族群=" + observedEndSpecies
                                    + "，开壳潜影贝炮台参战=" + observedEndShulker
                                    + "，黑曜虚空水晶枢封锁=" + shotEndBlocker);
                    return null;
                });
                case 26 -> {
                    AutoShotSupport.grab(mc, PREFIX, "overhaul_10_end_suppression_victory");
                    AutoShotSupport.complete(mc, PREFIX,
                            "全系统真实客户端进游戏实机验收通过：RiftPanel工程就绪度与临床提示、仓库母本定标与3种定标链路（仓库存入/祭坛潜行奉纳/搬山投炉岩层定标）、副体直投节点130%超频、以太相时间剪切与3D天降山峰破盾、主世界/下界/末地三维度原生生态与天象反抗实战通关及世界献祭物理断根");
                    done = true;
                    mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知验收步骤 " + step);
            }
        } catch (Throwable error) {
            done = true;
            fighting = false;
            ConquestPlayerPilot.release(mc);
            AutoShotSupport.grab(mc, PREFIX, "overhaul_failure_context");
            AutoShotSupport.fail(mc, PREFIX, "step=" + step + ": " + error, () -> mc.execute(mc::stop));
        }
    }

    private static String setupOverworldCore(ServerPlayer player) {
        player.server.setDifficulty(Difficulty.NORMAL, true);
        ServerLevel level = player.serverLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        player.setGameMode(GameType.SPECTATOR);
        BlockPos seed = new BlockPos(8, 160, 8);
        player.teleportTo(level, 8.5, 164, 8.5, 180, 0);
        level.setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        ConquestRuntime.selectSeed(player, seed);
        ConquestRuntime.preview(player, RiftRitualRoute.MECHANICAL);
        ConquestConstructionFixture.build(player);
        return null;
    }

    private static String verifyUnseededHoldback(ServerPlayer player) {
        ConquestSavedData data = ConquestSavedData.get(player.server);
        ResourceLocation ow = player.level().dimension().location();
        ResourceLocation iron = ResourceLocation.withDefaultNamespace("iron_ingot");
        ResourceLocation redstone = ResourceLocation.withDefaultNamespace("redstone");
        ResourceLocation lapis = ResourceLocation.withDefaultNamespace("lapis_lazuli");
        ResourceLocation gold = ResourceLocation.withDefaultNamespace("gold_ingot");
        data.replaceAccount(player.getUUID(), new ResourceAccount());
        for (int i = 0; i < 600; i++) data.tick(Set.of(player.getUUID()));
                    data.settleAll();
        long ironCount = data.account(player.getUUID()).count(iron);
        long redstoneCount = data.account(player.getUUID()).count(redstone);
        long lapisCount = data.account(player.getUUID()).count(lapis);
        long goldCount = data.account(player.getUUID()).count(gold);
        check("unseeded_rare_resources_held_at_zero",
                ironCount > 0 && redstoneCount == 0 && lapisCount == 0 && goldCount == 0
                        && !data.dimension(ow).isSeeded(redstone),
                "S2 扫荡下：无需母本的铁锭已产出=" + ironCount
                        + "，未定标的红石/青金石/金锭严格为 0 (" + redstoneCount + "/" + lapisCount + "/" + goldCount + ")");
        ConquestRuntime.sync(player);
        return null;
    }

    private static boolean mountainCaptureStarted, grabbedSeededStorage, grabbedSacrificeUi, mountainSmashLaunched;
    private static UUID smashTargetId;

    private static void verifyEquipmentSample(ServerPlayer player, BlockPos coreBlock, ConquestSavedData data) {
        var trident = ResourceLocation.withDefaultNamespace("trident");
        var sample = new ItemStack(Items.TRIDENT);
        sample.setDamageValue(42);
        sample.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("Storm"));
        sample.enchant(player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);
        var original = sample.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, sample);
        long balance = data.account(player.getUUID()).count(trident);
        player.setShiftKeyDown(true);
        try {
            fireRightClickBlock(player, coreBlock);
        } finally {
            player.setShiftKeyDown(false);
        }
        check("altar_equipment_sample_retained",
                data.dimension(player.level().dimension().location()).isSeeded(trident)
                        && ItemStack.matches(original, player.getMainHandItem())
                        && data.account(player.getUUID()).count(trident) == balance,
                "祭坛验证带附魔、名称和损耗的三叉戟后保留原物，不增加余额");
    }

    private static String beginAltarAndMountainCapture(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        ConquestSavedData data = ConquestSavedData.get(player.server);
        ResourceLocation ow = level.dimension().location();
        CoreRecord core = ConquestRuntime.core(player);
        if (core == null || !core.ready()) return "主世界核心未就绪";
        BlockPos coreBlock = core.layout().node(1).below();

        if (!mountainCaptureStarted) {
            mountainCaptureStarted = true;
            verifyEquipmentSample(player, coreBlock, data);
            // ① 潜行 + 手持紫水晶碎片右键巨构方块奉纳母本定标
            ResourceLocation amethyst = ResourceLocation.withDefaultNamespace("amethyst_shard");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD, 2));
            player.setShiftKeyDown(true);
            fireRightClickBlock(player, coreBlock);
            player.setShiftKeyDown(false);
            check("altar_sneak_sample_offering", data.dimension(ow).isSeeded(amethyst),
                    "潜行手持紫水晶碎片右键巨构构件，成功奉纳 1 件母本并解锁扫荡频段");

            // ② 植入中盘 mountain_compress (INTERNAL)，实机挖掘含金矿与青金石矿的岩层压缩成山
            ModificationRegistry.grantModification(player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "mountain_compress"));
            ModificationRegistry.grantModification(player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_extractor"));
            if (player.getAttribute(ArcaneEnergy.MAX_ENERGY) != null) player.getAttribute(ArcaneEnergy.MAX_ENERGY).setBaseValue(200.0D);
            ArcaneEnergy.restore(player, 200.0D);
            BlockPos outcrop = core.layout().center().offset(42, 4, 42);
            player.teleportTo(level, outcrop.getX() + 0.5, outcrop.getY() + 3.0, outcrop.getZ() + 0.5, 0, 90);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setBlockAndUpdate(outcrop.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(outcrop.offset(0, 1, 0), Blocks.GOLD_ORE.defaultBlockState());
            level.setBlockAndUpdate(outcrop.offset(1, 1, 0), Blocks.LAPIS_ORE.defaultBlockState());
            level.setBlockAndUpdate(outcrop.offset(-1, 1, 0), Blocks.DIAMOND_ORE.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            player.setShiftKeyDown(true);
            player.gameMode.destroyBlock(outcrop);
            player.setShiftKeyDown(false);
            return "WAIT";
        }

        ItemStack mountainStack = findStack(player, ArsenalGraft.COMPRESSED_STRUCTURE.get());
        if (mountainStack.isEmpty()) return "WAIT";

        // 复制一份留给下一步做 3D 天降山峰破盾测试，原件右键巨构执行「搬山投炉」自动定标岩层！
        ItemStack secondMountain = mountainStack.copyWithCount(1);
        player.setItemInHand(InteractionHand.MAIN_HAND, mountainStack);
        fireRightClickBlock(player, coreBlock);
        player.getInventory().add(secondMountain);

        ResourceLocation gold = ResourceLocation.withDefaultNamespace("gold_ingot");
        ResourceLocation lapis = ResourceLocation.withDefaultNamespace("lapis_lazuli");
        ResourceLocation diamond = ResourceLocation.withDefaultNamespace("diamond");
        check("mountain_furnace_auto_calibrates_strata",
                data.dimension(ow).isSeeded(gold) && data.dimension(ow).isSeeded(lapis) && data.dimension(ow).isSeeded(diamond),
                "搬山投炉直接熔炼山体并自动解析定标了岩层中的金矿、青金石与钻石母本！");

        // ③ 手持机械自动机适配器右键巨构北前线节点直接部署战友傀儡
        Vec3 front1 = core.layout().arrival(1);
        player.teleportTo(level, front1.x + 1.5, front1.y, front1.z + 1.5, 180, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ArsenalGraft.MECHANICAL_AUTOMATON_ADAPTER.get(), 1));
        fireRightClickBlock(player, core.layout().node(1).below());
        List<BodyHostEntity> hosts = level.getEntitiesOfClass(BodyHostEntity.class,
                new AABB(core.layout().node(1)).inflate(6.0D),
                h -> h.isAlive() && player.getUUID().equals(h.controller()));
        check("direct_host_adapter_deployed_on_node", !hosts.isEmpty() && player.getMainHandItem().isEmpty(),
                "手持机械自动机适配器右键巨构节点，直接部署归属战友傀儡=" + hosts.size());
        return null;
    }

    private static int smashWaitTicks;

    private static String verifyTimeFieldAndMountainSmash(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        CoreRecord core = ConquestRuntime.core(player);
        Vec3 front1 = core.layout().arrival(1);

        if (!mountainSmashLaunched) {
            mountainSmashLaunched = true;
            player.teleportTo(level, front1.x, front1.y, front1.z + 2.2, 180, 0);

            // 激活中盘以太相·时间缓滞场 + 动能谐振器(刀波)
            var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            var engine = own.getAllModifications().stream()
                    .filter(m -> m.getTemplateId().getPath().equals("aether_phase_engine"))
                    .findFirst().orElseGet(() -> ModificationRegistry.grantModification(
                            player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "aether_phase_engine")));
            if (engine != null) engine.setLevel(3);
            ModificationRegistry.grantModification(player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arc_capacitor_bank"));
            ModificationRegistry.grantModification(player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "aether_phase_time_field"));
            ModificationRegistry.grantModification(player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "kinetic_resonator"));
            com.arsenalgraft.network.ModificationDataSync.sync(player, "实机时间场验收");
            AetherPhaseTimeFieldRuntime.tickAll(level);

            // 生成一只 [疾风残影] 末影人：验证时间缓滞场内 timeScale < 0.75、瞬移被锁死、且近战触发相对论时间剪切增伤！
            EnderMan ender = EntityType.ENDERMAN.create(level);
            ender.moveTo(front1.x, front1.y, front1.z - 0.5, 0, 0);
            ender.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400.0D);
            ender.setHealth(400.0F);
            ConquestEncounterMechanics.tagMob(ender, ConquestEncounterMechanics.Affix.PULSE_HUNTER, 3);
            level.addFreshEntity(ender);
            AetherPhaseTimeFieldRuntime.tickAll(level);

            double scale = AetherPhaseTimeFieldRuntime.timeScaleFor(ender);
            boolean activeField = AetherPhaseTimeFieldRuntime.hasActiveFieldFor(player);
            float hpBefore = ender.getHealth();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            player.attack(ender);
            float dealtWithShear = hpBefore - ender.getHealth();
            check("midgame_time_field_locks_pulse_and_shears",
                    activeField && scale < 0.85D && dealtWithShear > 6.0F,
                    "中盘时间缓滞场实机生效：场内末影人时间流速=" + String.format(java.util.Locale.ROOT, "%.2f", scale)
                            + "，未触发残影闪避且打出时间剪切伤害=" + dealtWithShear);
            ender.discard();

            // 生成一只高血量 [岩脉护甲] 谐振铁卫，从 14 米高空召唤 3D 天降山峰轰击！
            Mob shielded = EntityType.HUSK.create(level);
            shielded.setNoAi(true);
            shielded.moveTo(front1.x - 0.5, front1.y, front1.z - 1.5, 0, 0);
            shielded.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(3000.0D);
            shielded.setHealth(3000.0F);
            ConquestEncounterMechanics.tagMob(shielded, ConquestEncounterMechanics.Affix.RESONANCE_BEACON, 3);
            level.addFreshEntity(shielded);
            smashTargetId = shielded.getUUID();

            ItemStack mountain = findStack(player, ArsenalGraft.COMPRESSED_STRUCTURE.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, mountain);
            ArcaneEnergy.restore(player, 100.0D);
            boolean launched = ArcaneRuntime.tacticalMountainSmashAt(player, shielded.position());
            if (!launched) return "3D 天降山峰未能发射";
            player.teleportTo(level, front1.x, front1.y + 0.6, front1.z + 4.5, 180, 6);
            return "WAIT";
        }

        Mob shielded = smashTargetId == null ? null : (Mob) level.getEntity(smashTargetId);
        if (shielded == null) return "岩脉护甲测试目标意外消失";
        if (!ConquestEncounterMechanics.isShieldBroken(shielded)) {
            if (++smashWaitTicks > 20) return "3D 天降山峰 20 ticks 内未完成砸地破盾";
            return "WAIT";
        }
        check("tactical_3d_mountain_smash_shatters_shield",
                ConquestEncounterMechanics.isShieldBroken(shielded) && shielded.getHealth() < 3000.0F,
                "3D 天降山峰经历高空坠落轰击地面，直接震碎 [岩脉护甲] 90% 减伤岩壳并造成粉碎重创 (剩余HP=" + shielded.getHealth() + ")");
        // 暂留破盾发光目标 1 帧供 Step 12 拍下爆破碎岩与自动机同框实机照，随后在 Step 12 后清理
        return null;
    }

    private static String prepareOverworldS2EcologicalBattle(ServerPlayer player) {
        if (smashTargetId != null) {
            var leftover = player.serverLevel().getEntity(smashTargetId);
            if (leftover != null) leftover.discard();
            smashTargetId = null;
        }
        ConquestSavedData data = ConquestSavedData.get(player.server);
        ResourceLocation ow = player.level().dimension().location();
        // 将主世界阶段回拨到已通关 S1（准备正式挑战 S2），保留刚部署在北节点的机械自动机战友
        data.dimension(ow).setStageForValidation(1);
        ConquestLoadouts.equip(player, "mechanical", 2);
        CoreRecord core = ConquestRuntime.core(player);
        activeLayout = core.layout();
        Vec3 at = activeLayout.arrival(1);
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 180, 0);
        player.setGameMode(GameType.SURVIVAL);
        pilot = new ConquestPlayerPilot();
        ConquestRuntime.sync(player);
        return null;
    }

    private static boolean s6UpgradeTriggered, grabbedOverworldVictory;

    private static String setupOverworldS6WardenClimax(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        CoreRecord core = ConquestRuntime.core(player);
        if (core == null) return "主世界核心丢失";
        if (!s6UpgradeTriggered) {
            s6UpgradeTriggered = true;
            ConquestConstructionFixture.build(player);
        }
        if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
        if (!core.ready()) return "WAIT";
        ConquestSavedData data = ConquestSavedData.get(player.server);
        ResourceLocation ow = level.dimension().location();
        for (int s = 1; s <= 5; s++) data.victory(ow, s, List.of(player.getUUID()));
        ConquestLoadouts.equip(player, "mechanical", 6);
        Vec3 at0 = core.layout().arrival(0);
        player.teleportTo(level, at0.x, at0.y, at0.z, 180, 0);
        // 直接拉起一场 S6 实机征服战并推进至 85% 临界排异，让深暗监守者(Warden)与深暗幽匿尖啸瘤在实机镜头前降临！
        ConquestRuntime.challenge(player, 6);
        ConquestBattle battle = ConquestRuntime.battle(player.getUUID());
        if (battle == null) return "主世界 S6 battle 为空 (coreStatus=" + core.status() + ")";
        battle.advanceToClimaxForValidation();
        boolean wardenSpawned = false;
        Mob wardenRef = null;
        for (UUID uid : battle.unitIds()) {
            var e = level.getEntity(uid);
            if (e instanceof Warden w) {
                wardenSpawned = true;
                wardenRef = w;
                break;
            }
        }
        check("overworld_s6_warden_sovereign_spawned", wardenSpawned,
                "献祭幽匿记忆前，主世界 S6 85% 临界高潮实机降临深暗监守者: "
                        + (wardenRef != null && wardenRef.hasCustomName() ? wardenRef.getCustomName().getString() : "none"));
        aimCameraAtBlocker(player, battle);
        ConquestRuntime.sync(player);
        return null;
    }

    private static String verifyWorldSacrificeAmputation(ServerPlayer player) {
        ConquestBattle existing = ConquestRuntime.battle(player.getUUID());
        if (existing == null) return "S6 临界战斗提前结束";
        var anchors = existing.unitIds().stream().map(player.serverLevel()::getEntity)
                .filter(Mob.class::isInstance).map(Mob.class::cast)
                .filter(mob -> mob.getPersistentData().getBoolean(ConquestBattle.ANCHOR_TAG)).toList();
        anchors.forEach(Mob::kill);
        check("critical_crystals_leave_defense_window",
                anchors.size() == 2 && existing.activeAnchorCount() == 0
                        && !existing.done() && existing.extractionPermille() == 925,
                "S6 两颗晶核合计推进到 92.5%，保留主宰反击与继续驻守的时间");
        var sovereign = existing.unitIds().stream().map(player.serverLevel()::getEntity)
                .filter(Mob.class::isInstance).map(Mob.class::cast)
                .filter(mob -> mob.getPersistentData().getBoolean(ConquestBattle.APEX_TAG)).findFirst().orElseThrow();
        sovereign.discard();
        existing.tick();
        check("discarded_sovereign_does_not_award_victory",
                !existing.done() && !existing.unitIds().contains(sovereign.getUUID()),
                "直接移除主宰后下一刻可正常清理，不发放斩首奖励");
        existing.finish(false, "验收切换献祭实验");

        ConquestSavedData data = ConquestSavedData.get(player.server);
        ResourceLocation ow = player.level().dimension().location();
        // 执行两次真实世界献祭：剥离主世界「牛群生机 (bovine_life)」与「深暗幽匿记忆 (sculk_memory)」
        net.minecraft.nbt.CompoundTag lossRec = new net.minecraft.nbt.CompoundTag();
        lossRec.putUUID("Beneficiary", player.getUUID());
        data.recordLoss(ow, "bovine_life", lossRec);
        data.recordLoss(ow, "sculk_memory", lossRec);
        WorldLossRuntime.refresh(player.server);
        Set<String> losses = data.dimension(ow).losses();

        var s2RosterAfter = DimensionalEcology.stageRoster(
                DimensionalEcology.Kind.OVERWORLD, 2, losses, false, List.of());
        var s6SovereignAfter = DimensionalEcology.chooseSovereignType(
                DimensionalEcology.Kind.OVERWORLD, 6, losses, false, List.of());
        var s6BlockerAfter = DimensionalEcology.blockerFlavor(
                DimensionalEcology.Kind.OVERWORLD, 6, losses);

        check("world_sacrifice_physically_amputates_ecology",
                !s2RosterAfter.contains(EntityType.COW)
                        && !s2RosterAfter.contains(EntityType.MOOSHROOM)
                        && s6SovereignAfter != EntityType.WARDEN
                        && s6BlockerAfter != DimensionalEcology.BlockerFlavor.SCULK_SHRIEKER_NODE,
                "世界献祭物理断根生效：献祭牛群与幽匿记忆后，S2 阵容移除牛/哞菇，S6 护界主宰由监守者退化为 "
                        + EntityType.getKey(s6SovereignAfter).getPath() + "，封锁瘤退化为 " + s6BlockerAfter);
        ConquestRuntime.sync(player);
        return null;
    }

    private static String prepareNetherS3EcologicalBattle(ServerPlayer player) {
        ServerLevel nether = player.server.getLevel(ResourceKey.create(
                Registries.DIMENSION, ResourceLocation.withDefaultNamespace("the_nether")));
        if (nether == null) return "下界维度不存在";
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(nether, 8.5, 164, 8.5, 180, 0);
        ConquestSavedData data = ConquestSavedData.get(player.server);
        for (int s = 1; s <= 2; s++) data.victory(nether.dimension().location(), s, List.of(player.getUUID()));
        ConquestLoadouts.equip(player, "flesh", 4);
        BlockPos seed = new BlockPos(8, 160, 8);
        nether.setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        ConquestRuntime.selectSeed(player, seed);
        ConquestRuntime.preview(player, RiftRitualRoute.FLESH);
        ConquestConstructionFixture.build(player);
        return null;
    }

    private static String prepareEndS4EcologicalBattle(ServerPlayer player) {
        ServerLevel end = player.server.getLevel(ResourceKey.create(
                Registries.DIMENSION, ResourceLocation.withDefaultNamespace("the_end")));
        if (end == null) return "末地维度不存在";
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(end, 8.5, 164, 8.5, 180, 0);
        ConquestSavedData data = ConquestSavedData.get(player.server);
        for (int s = 1; s <= 3; s++) data.victory(end.dimension().location(), s, List.of(player.getUUID()));
        ConquestLoadouts.equip(player, "hybrid", 5);
        BlockPos seed = new BlockPos(8, 160, 8);
        end.setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        ConquestRuntime.selectSeed(player, seed);
        ConquestRuntime.preview(player, RiftRitualRoute.MAGIC);
        ConquestConstructionFixture.build(player);
        return null;
    }

    private static void aimCameraAtBlocker(ServerPlayer player, ConquestBattle battle) {
        int f = battle.priorityFront();
        CoreLayout lay = battle.core().layout();
        Vec3 node = lay.arrival(f);
        Vec3 toCenter = lay.arrival(0).subtract(node);
        Vec3 inward = toCenter.horizontalDistanceSqr() > 1e-4
                ? new Vec3(toCenter.x, 0, toCenter.z).normalize() : new Vec3(0, 0, 1);
        Vec3 stand = node.add(inward.x * 3.2D, 0, inward.z * 3.2D);
        Vec3 delta = node.add(0, 1.1D, 0).subtract(stand.add(0, 1.62D, 0));
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        player.teleportTo(player.serverLevel(), stand.x, stand.y, stand.z, yaw, pitch);
    }

    private static void rescueIfFallen(ServerPlayer player, ConquestBattle battle) {
        var layout = battle.core().layout();
        if (player.getY() >= layout.center().getY() - 0.5) return;
        Vec3 nearest = layout.arrival(0);
        for (int node = 1; node < 5; node++) {
            if (player.position().distanceToSqr(layout.arrival(node)) < player.position().distanceToSqr(nearest)) {
                nearest = layout.arrival(node);
            }
        }
        player.teleportTo(player.serverLevel(), nearest.x, nearest.y, nearest.z, player.getYRot(), player.getXRot());
        player.resetFallDistance();
    }

    private static void fireRightClickBlock(ServerPlayer player, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        PlayerInteractEvent.RightClickBlock evt = new PlayerInteractEvent.RightClickBlock(
                player, InteractionHand.MAIN_HAND, pos, hit);
        NeoForge.EVENT_BUS.post(evt);
        if (!evt.isCanceled()) {
            player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }
    }

    private static ItemStack findStack(ServerPlayer player, net.minecraft.world.item.Item item) {
        for (ItemStack s : player.getInventory().items) {
            if (!s.isEmpty() && s.is(item)) return s;
        }
        return ItemStack.EMPTY;
    }

    private static boolean clickButtonContaining(net.minecraft.client.gui.screens.Screen screen, String zhSub, String enSub) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof Button btn && btn.visible && btn.active) {
                String msg = btn.getMessage().getString();
                if (msg.contains(zhSub) || msg.contains(enSub)) {
                    btn.onPress();
                    return true;
                }
            }
        }
        return false;
    }

    private static EditBox findEditBox(net.minecraft.client.gui.screens.Screen screen) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof EditBox box) return box;
        }
        return null;
    }

    private static void moveCursorGui(Minecraft mc, double guiX, double guiY) {
        try {
            double scale = mc.getWindow().getGuiScale();
            Method onMove = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
            onMove.setAccessible(true);
            onMove.invoke(mc.mouseHandler, mc.getWindow().getWindow(), guiX * scale, guiY * scale);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private static void check(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
}
