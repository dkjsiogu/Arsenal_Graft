package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualRuntime;
import com.arsenalgraft.rift.RiftRitualState;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * 镇守仪式生命周期实机验收:持久化往返、跨维度挂起、归还闭环收尾、宿主部署点容量。
 *
 * <p>{@code -Darsenalgraft.riftLifecycleShot=true} 激活,结束自动退出。
 *
 * <p>这四条路径单测覆盖不到——它们要么依赖真实方块注册表(存档里的 BlockState),
 * 要么依赖真实维度切换与登录/登出时序。服务端断言全部丢回集成服务器线程串行执行,
 * 客户端只轮询 {@link CompletableFuture} 结果,避免读到半更新的运行时条目。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftLifecycleAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.riftLifecycleShot");
    /** 验收存档名,与其他实机流程共用。 */
    private static final String WORLD =
            System.getProperty("arsenalgraft.quickPlaySingleplayer", "devworld").isBlank()
                    ? "devworld"
                    : System.getProperty("arsenalgraft.quickPlaySingleplayer", "devworld");
    /** 原版 quickPlay 是否会自己进世界(gradle 任务默认会传 --quickPlaySingleplayer)。 */
    private static final boolean QUICK_PLAY_ACTIVE =
            !System.getProperty("arsenalgraft.quickPlaySingleplayer", "").isBlank();
    /** 标题界面等待上限:进不去世界要报错,不要静默卡到 gradle 超时。 */
    private static final int MENU_TIMEOUT_TICKS = 900;
    /** 锚点远离其他验收区,避免 devworld 跨运行残留污染。 */
    private static final int AX = -240;
    private static final int AY = 96;
    private static final int AZ = 240;

    private static int ticks = -1;
    private static boolean done = false;
    private static int menuTicks = 0;
    private static boolean worldOpenRequested = false;
    private static CompletableFuture<String> pending;
    private static int suspendedPhaseTicks = -1;

    private RiftLifecycleAutoShot() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            openWorld(mc);
            return;
        }
        if (mc.getSingleplayerServer() == null) {
            return;
        }
        if (pending != null) {
            if (!pending.isDone()) {
                return;
            }
            String failure = pending.join();
            pending = null;
            if (failure != null) {
                fail(mc, failure);
                return;
            }
        }
        ticks++;

        // —— 场景搭建 ——
        // 显式指定维度:上一轮可能结束在下界,裸 tp 只会在当前维度里挪位置。
        // 带朝向:yaw 0 = +Z,正对祭坛;截图要拍到据点而不是身后的地形。
        if (ticks == 30) send(mc, String.format(
                "execute in minecraft:overworld run tp @s %d %d %d 0 18", AX, AY + 2, AZ - 6));
        if (ticks == 55) send(mc, "gamemode creative @s");
        // 从源头掐掉命令回显:场景是用几十条 setblock 搭的,回显会把每张截图糊满,
        // 而清聊天只能清掉已经到达的消息,赶不上后面的。
        if (ticks == 60) send(mc, "gamerule sendCommandFeedback false");
        if (ticks == 70) send(mc, String.format("fill %d %d %d %d %d %d minecraft:air",
                AX - 6, AY - 1, AZ - 8, AX + 6, AY + 3, AZ + 6));
        if (ticks == 80) send(mc, String.format("fill %d %d %d %d %d %d minecraft:stone",
                AX - 6, AY - 1, AZ - 8, AX + 6, AY - 1, AZ + 6));
        if (ticks == 90) send(mc, String.format("setblock %d %d %d arsenalgraft:rift_mechanical_altar", AX, AY, AZ));
        if (ticks == 96) send(mc, sb(2, 0, "rift_vessel"));
        if (ticks == 100) send(mc, sb(1, 0, "rift_pipeline_node"));
        if (ticks == 104) send(mc, sb(-1, 0, "rift_pipeline_node"));
        if (ticks == 108) send(mc, sb(0, 1, "rift_pipeline_node"));
        if (ticks == 112) send(mc, sb(0, -1, "rift_pipeline_node"));
        if (ticks == 116) send(mc, sb(2, 2, "rift_boundary_pylon"));
        if (ticks == 120) send(mc, sb(2, -2, "rift_boundary_pylon"));
        if (ticks == 124) send(mc, sb(-2, 2, "rift_boundary_pylon"));
        if (ticks == 128) send(mc, sb(-2, -2, "rift_boundary_pylon"));
        if (ticks == 132) send(mc, sb(0, 3, "rift_host_deployment_node"));
        if (ticks == 136) send(mc, sb(0, -3, "rift_host_deployment_node"));
        if (ticks == 140) send(mc, String.format("setblock %d %d %d arsenalgraft:rift_maintenance_table",
                AX - 3, AY, AZ + 1));
        if (ticks == 144) send(mc, sb(4, 0, "rift_stabilizer_node"));

        if (ticks == 155) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
        }

        // —— 阶段 1:宿主部署点容量 ——
        if (ticks == 240) prepareCapture(mc);
        if (ticks == 250) {
            RiftRitualState state = ClientRiftRitualState.current();
            if (state.phase() != RiftRitualPhase.RUNNING) {
                fail(mc, "ritual not RUNNING before lifecycle checks, phase=" + state.phase());
                return;
            }
            if (state.structure().hostCapacity() != 4) {
                fail(mc, "two host nodes should give capacity 4, got " + state.structure().hostCapacity());
                return;
            }
            ArsenalGraft.LOGGER.info("[riftLifecycleShot] verified host capacity={} with {} host nodes",
                    state.structure().hostCapacity(), state.structure().hostDeploymentNodes());
            grab(mc, "rift_lifecycle_running");
        }

        // —— 阶段 2:持久化往返(= 登出后重登的完整路径)——
        if (ticks == 300) {
            runOnServer(mc, player -> {
                RiftRitualState live = RiftRitualRuntime.current(player);
                if (live.phase() == RiftRitualPhase.INACTIVE) {
                    return "no live ritual to persist";
                }
                RiftRitualRuntime.persistAndUnload(player);
                if (RiftRitualRuntime.current(player).phase() != RiftRitualPhase.INACTIVE) {
                    return "entry still resident after persistAndUnload";
                }
                RiftRitualRuntime.restore(player);
                RiftRitualState restored = RiftRitualRuntime.current(player);
                if (restored.phase() != live.phase()) {
                    return "phase lost across persist: " + live.phase() + " -> " + restored.phase();
                }
                if (restored.route() != live.route()) {
                    return "route lost across persist: " + live.route() + " -> " + restored.route();
                }
                if (restored.phaseTicks() != live.phaseTicks()) {
                    return "phaseTicks lost across persist: " + live.phaseTicks()
                            + " -> " + restored.phaseTicks() + " (entry was recreated, not restored)";
                }
                ArsenalGraft.LOGGER.info(
                        "[riftLifecycleShot] persist round-trip ok phase={} route={} ticks={} fill={}",
                        restored.phase(), restored.route(), restored.phaseTicks(), restored.vesselFill());
                return null;
            });
        }

        // —— 阶段 3:跨维度挂起 ——
        if (ticks == 340) {
            send(mc, String.format("execute in minecraft:the_nether run tp @s %d 80 %d", AX, AZ));
        }
        // 基线在传送落地之后、从服务端取。客户端同步态每 10 tick 才更新一次,拿它当基线
        // 会把同步滞后和传送延迟一起算成"仪式还在推进"。
        if (ticks == 400) {
            runOnServer(mc, player -> {
                if (player.level().dimension() != Level.NETHER) {
                    return "teleport to the nether did not take effect, dimension="
                            + player.level().dimension().location();
                }
                suspendedPhaseTicks = RiftRitualRuntime.current(player).phaseTicks();
                return null;
            });
        }
        if (ticks == 460) {
            runOnServer(mc, player -> {
                RiftRitualState state = RiftRitualRuntime.current(player);
                if (state.phaseTicks() != suspendedPhaseTicks) {
                    return "ritual kept advancing in another dimension: " + suspendedPhaseTicks
                            + " -> " + state.phaseTicks();
                }
                RiftRitualPhase before = state.phase();
                RiftRitualRuntime.maintain(player);
                if (RiftRitualRuntime.current(player).phase() != before) {
                    return "maintain was accepted from the wrong dimension";
                }
                ArsenalGraft.LOGGER.info(
                        "[riftLifecycleShot] cross-dimension suspend ok: frozen at {} over 60 ticks, phase={}",
                        suspendedPhaseTicks, state.phase());
                return null;
            });
        }
        if (ticks == 470) send(mc, String.format("execute in minecraft:overworld run tp @s %d %d %d",
                AX, AY + 1, AZ - 6));
        if (ticks == 540) {
            runOnServer(mc, player -> {
                RiftRitualState state = RiftRitualRuntime.current(player);
                if (state.phase() == RiftRitualPhase.INACTIVE) {
                    return "ritual lost after returning to the altar dimension";
                }
                if (state.phaseTicks() <= suspendedPhaseTicks) {
                    return "ritual did not resume after returning, ticks=" + state.phaseTicks();
                }
                ArsenalGraft.LOGGER.info("[riftLifecycleShot] resume ok ticks={} phase={}",
                        state.phaseTicks(), state.phase());
                return null;
            });
        }

        // —— 阶段 4:归还闭环收尾 ——
        if (ticks == 560) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(RiftRitualActionPacket.Action.RETURN));
        }
        if (ticks == 570) prepareCapture(mc);
        if (ticks == 580) {
            RiftRitualState state = ClientRiftRitualState.current();
            if (state.phase() != RiftRitualPhase.RETURNING) {
                fail(mc, "RETURN did not enter RETURNING, phase=" + state.phase());
                return;
            }
            grab(mc, "rift_lifecycle_returning");
        }
        // 归还按 RETURN_INTERVAL_TICKS 逐块进行,给足节点还完 + 收尾判定的余量。
        if (ticks == 900) {
            runOnServer(mc, player -> {
                RiftRitualState state = RiftRitualRuntime.current(player);
                if (state.phase() != RiftRitualPhase.INACTIVE) {
                    return "return cycle did not finish, phase=" + state.phase()
                            + " ticks=" + state.phaseTicks();
                }
                // 收尾必须清账:重开是一轮全新的产线。
                player.teleportTo(player.serverLevel(), AX + 0.5, AY + 1, AZ - 4.5, 0, 30);
                RiftRitualRuntime.startDemo(player, RiftRitualRoute.MECHANICAL);
                RiftRitualState restarted = RiftRitualRuntime.current(player);
                if (restarted.phase() != RiftRitualPhase.PRIMING) {
                    return "restart after completed return failed, phase=" + restarted.phase();
                }
                if (restarted.vesselFill() > 0.2F) {
                    return "claimed-fill ledger survived a completed return: " + restarted.vesselFill();
                }
                ArsenalGraft.LOGGER.info("[riftLifecycleShot] return cycle closed and altar restartable");
                return null;
            });
        }
        if (ticks == 920) prepareCapture(mc);
        if (ticks == 930) {
            grab(mc, "rift_lifecycle_restarted");
            ArsenalGraft.LOGGER.info("[riftLifecycleShot] all lifecycle checks passed");
            AutoShotSupport.complete(mc, "riftLifecycleShot", "持久化往返、跨维度挂起、真实方块归还与合法站位重启");
            done = true;
            mc.execute(mc::stop);
        }

        if (ticks > 1100) {
            fail(mc, "timed out");
        }
    }

    /**
     * 进世界。
     *
     * <p>存档已存在且 gradle 传了 {@code --quickPlaySingleplayer} 时,原版自己会进——
     * 这时必须干等,不能也去 openWorld,否则两边抢存档锁,双双失败后静默退回标题界面。
     * 只有存档压根不存在时才自己造一个:所有实机流程都以 {@code run/saves/devworld} 为前提,
     * 而新检出的 {@code run/} 是空的,让流程自举比要求人先手动开一次世界更可靠。
     */
    private static void openWorld(Minecraft mc) {
        if (!mc.isGameLoadFinished()) {
            return;
        }
        menuTicks++;
        if (menuTicks > MENU_TIMEOUT_TICKS) {
            fail(mc, "never entered a world within " + MENU_TIMEOUT_TICKS + " client ticks");
            return;
        }
        if (worldOpenRequested) {
            confirmExperimentalPrompt(mc);
            return;
        }
        if (menuTicks < 20 || mc.getOverlay() != null) {
            return;
        }
        boolean exists = mc.getLevelSource().levelExists(WORLD);
        if (!exists) {
            createWorld(mc);
            return;
        }
        if (QUICK_PLAY_ACTIVE) {
            // 原版 quickPlay 正在加载,交给它。
            return;
        }
        worldOpenRequested = true;
        ArsenalGraft.LOGGER.info("[riftLifecycleShot] opening world '{}'", WORLD);
        mc.createWorldOpenFlows().openWorld(WORLD, () -> {
            // 这个回调是"打不开/退出"路径。静默退回标题界面会让失败看起来像超时,必须留痕。
            ArsenalGraft.LOGGER.error("[riftLifecycleShot] openWorld('{}') bounced back to the menu", WORLD);
            mc.setScreen(new TitleScreen());
        });
    }

    /**
     * 存档不存在就现造一个。所有实机流程都以 {@code run/saves/devworld} 为前提,
     * 而新检出的 {@code run/} 是空的——让流程自举比要求人先手动开一次世界更可靠。
     *
     * <p>创造模式 + 和平难度 + 开命令:验收要的是可预测的场景,不是野生怪物。
     */
    private static void createWorld(Minecraft mc) {
        worldOpenRequested = true;
        ArsenalGraft.LOGGER.info("[riftLifecycleShot] save '{}' missing, creating it", WORLD);
        AutoShotSupport.createFreshWorld(mc, WORLD);
    }

    /**
     * 按掉挡在进世界前面的确认框。
     *
     * <p>dev 环境重开自建存档会弹 {@code BackupConfirmScreen}(世界上次是在别的版本/实验设置下
     * 打开的),不按掉就永远停在标题界面——这不是超时,是没人点那个按钮。
     */
    private static void confirmExperimentalPrompt(Minecraft mc) {
        if (mc.screen == null) {
            return;
        }
        if (menuTicks % 200 == 0) {
            ArsenalGraft.LOGGER.info("[riftLifecycleShot] waiting on screen={}",
                    mc.screen.getClass().getSimpleName());
        }
        if (AutoShotSupport.confirmProceedButton(mc)) {
            ArsenalGraft.LOGGER.info("[riftLifecycleShot] pressed proceed on {}",
                    mc.screen.getClass().getSimpleName());
        }
    }

    /**
     * 把一段服务端断言丢到集成服务器线程串行执行。返回 null 表示通过,返回字符串表示失败原因。
     * 客户端线程直接读运行时条目会撞上半更新状态,这是上一轮验收踩过的坑。
     */
    private static void runOnServer(Minecraft mc, Function<ServerPlayer, String> check) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            fail(mc, "no integrated server");
            return;
        }
        pending = AutoShotSupport.runOnServer(mc, check);
    }

    private static String sb(int dx, int dz, String block) {
        return String.format("setblock %d %d %d arsenalgraft:%s", AX + dx, AY, AZ + dz, block);
    }

    private static void send(Minecraft mc, String command) {
        AutoShotSupport.sendCommand(mc, command);
    }

    private static void fail(Minecraft mc, String reason) {
        AutoShotSupport.fail(mc, "riftLifecycleShot", reason, () -> {
            done = true;
            mc.execute(mc::stop);
        });
    }

    /**
     * 截图清场。必须比 {@link #grab} 早若干 tick——{@code Screenshot.grab} 读的是上一帧
     * 已经渲染好的缓冲,同一帧里关聊天/教程根本来不及生效,证据里照样带着刷屏。
     *
     * <p>项目约定:残留界面、聊天刷屏或教程浮层不能悄悄变成"验收证据"。
     */
    private static void prepareCapture(Minecraft mc) {
        mc.setScreen(null);
        mc.gui.getChat().clearMessages(true);
        mc.options.tutorialStep = TutorialSteps.NONE;
        mc.getTutorial().setStep(TutorialSteps.NONE);
        // 抬到据点上方俯视,才拍得到祭坛和一圈外设,而不是坑壁。
        send(mc, String.format("tp @s %d %d %d 0 55", AX, AY + 7, AZ - 7));
    }

    private static void grab(Minecraft mc, String name) {
        AutoShotSupport.grab(mc, "riftLifecycleShot", name);
    }
}
