package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * One-shot screenshot flow for the arsenal terminal + HUD layout work: grants a few
 * modifications, screenshots the HUD, then walks every player-facing terminal tab and screenshots
 * each. Activated through {@code runClientTerminalGui}; exits the client when done.
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class TerminalGuiAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.terminalShot");
    private static final String WORLD = System.getProperty("arsenalgraft.quickPlaySingleplayer", "devworld");
    private static final boolean QUICK_PLAY_ACTIVE = !WORLD.isBlank();
    private static int ticks = -1;
    private static int startupTicks = 0;
    private static int menuTicks = 0;
    private static int step = 0;
    private static boolean done = false;
    private static boolean hudFramePrepared = false;
    private static boolean optionsCaptured = false;
    private static boolean worldOpenRequested = false;
    private static boolean selectedSynced = false;
    private static boolean selectedOverview = false;
    private static TutorialSteps originalTutorialStep = TutorialSteps.MOVEMENT;

    private TerminalGuiAutoShot() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        startupTicks++;
        if (mc.player == null || mc.level == null) {
            if (startupTicks > 2400) {
                fail(mc, "timed out waiting for a loaded singleplayer world");
            }
            bootstrapWorld(mc);
            return;
        }
        ticks++;
        if (!optionsCaptured) {
            originalTutorialStep = mc.options.tutorialStep;
            mc.options.tutorialStep = TutorialSteps.NONE;
            mc.getTutorial().setStep(TutorialSteps.NONE);
            optionsCaptured = true;
        }

        if (ticks == 20 && mc.player.connection != null) {
            mc.player.connection.sendCommand("arsenal clear " + mc.player.getGameProfile().getName());
        }
        // 每 5 tick 一条命令(同 tick 多条会被丢弃)
        String player = mc.player.getGameProfile().getName();
        if (ticks == 25) send(mc, "arsenal grant " + player + " arsenalgraft:mechanical_arm");
        if (ticks == 30) send(mc, "arsenal grant " + player + " arsenalgraft:shield_arm");
        if (ticks == 35) send(mc, "arsenal grant " + player + " arsenalgraft:void_aspect");
        if (ticks == 40) send(mc, "arsenal grant " + player + " arsenalgraft:kinetic_reservoir");
        if (ticks == 45) send(mc, "arsenal grant " + player + " arsenalgraft:cooling_module");
        if (ticks == 50) send(mc, "arsenal grant " + player + " arsenalgraft:regeneration_module");
        if (ticks == 55) send(mc, "arsenal grant " + player + " arsenalgraft:variable_neural_stack");
        if (ticks == 60) send(mc, "give " + player + " arsenalgraft:magic_golem_adapter 1");
        if (ticks == 65) send(mc, "give " + player + " arsenalgraft:mechanical_automaton_adapter 1");
        if (ticks == 70) send(mc, "give " + player + " arsenalgraft:flesh_golem_adapter 1");

        switch (step) {
            case 0 -> {
                if (ticks < 100) {
                    return;
                }
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                if (data.getInstalledCount() < 7) {
                    if (ticks > 600) {
                        fail(mc, "expected 7 synchronized modifications, found " + data.getInstalledCount());
                    }
                    return;
                }
                if (!hudFramePrepared) {
                    clearTransientUi(mc);
                    hudFramePrepared = true;
                    return;
                }
                grab(mc, "terminal_hud");
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.OVERVIEW);
                step = 1;
                selectedSynced = false;
                selectedOverview = false;
            }
            case 1 -> {
                if (!selectedOverview) {
                    if (ticks < 110) {
                        return;
                    }
                    if (selectFirstOverviewRow(mc)) {
                        clearTransientUi(mc);
                        selectedOverview = true;
                    } else if (ticks > 400) {
                        fail(mc, "could not select an overview row");
                    }
                    return;
                }
                captureTab(mc, 150, "terminal_overview", ArsenalTerminalScreen.Tab.WORKSHOP);
            }
            case 2 -> captureTab(mc, 190, "terminal_workshop", ArsenalTerminalScreen.Tab.HOSTS);
            case 3 -> captureTab(mc, 230, "terminal_hosts", ArsenalTerminalScreen.Tab.SKILLS);
            case 4 -> captureTab(mc, 270, "terminal_skills", ArsenalTerminalScreen.Tab.RIFT);
            case 5 -> {
                if (ticks < 200) {
                    return;
                }
                requireTerminal(mc, "terminal_rift");
                clearTransientUi(mc);
                grab(mc, "terminal_rift");
                done = true;
                restoreOptions(mc);
                mc.execute(mc::stop);
            }
            default -> fail(mc, "invalid screenshot step " + step);
        }
        if (ticks > 1200 && !done) {
            fail(mc, "timed out while walking terminal tabs at step " + step);
        }
    }

    private static void captureTab(Minecraft mc, int targetTick, String screenshot,
                                   ArsenalTerminalScreen.Tab nextTab) {
        if (ticks < targetTick) {
            return;
        }
        requireTerminal(mc, screenshot);
        clearTransientUi(mc);
        grab(mc, screenshot);
        ArsenalTerminalScreen.open(nextTab);
        step++;
    }

    /** 在概览左列表里点击第一条是改造的行(跳过区域标题),让右侧详情/信号链有内容。 */
    private static boolean selectFirstOverviewRow(Minecraft mc) {
        if (!(mc.screen instanceof ArsenalTerminalScreen terminal)) {
            return false;
        }
        var panel = terminal.activePanel();
        if (!(panel instanceof com.arsenalgraft.client.gui.panel.OverviewPanel overview)) {
            return false;
        }
        // OverviewPanel 不暴露坐标给外部,这里按终端布局常量推断列表 Y:
        // topPos = (height - TERMINAL_H)/2; contentY = topPos + TAB_BAR_Y_OFFSET + TAB_H + CONTENT_TOP_GAP;
        int topPos = (mc.screen.height - com.arsenalgraft.client.gui.panel.RiftPanelLayout.TERMINAL_H) / 2;
        int contentY = topPos + com.arsenalgraft.client.gui.panel.RiftPanelLayout.TAB_BAR_Y_OFFSET
                + com.arsenalgraft.client.gui.ArsenalScreenStyle.TAB_H
                + com.arsenalgraft.client.gui.panel.RiftPanelLayout.CONTENT_TOP_GAP;
        int listX = terminal.leftPos() + com.arsenalgraft.client.gui.panel.RiftPanelLayout.TERMINAL_INSET;
        int listY = contentY + 16;
        int entryY = listY + 2;
        // 遍历前 40 行,找非区域标题:区域标题的 y 落在 header 行(改造行点击后详情会显示)。
        for (int row = 0; row < 40; row++) {
            int ry = entryY + row * com.arsenalgraft.client.gui.panel.OverviewPanel.ENTRY_H;
            // 区域标题在 rows 里也是同高度,但点击页会用 rect 判定;这里直接用 mouseClicked 试探。
            if (overview.mouseClicked(listX + 8, ry + 6, 0)) {
                return true;
            }
        }
        return false;
    }

    private static void requireTerminal(Minecraft mc, String screenshot) {
        if (!(mc.screen instanceof ArsenalTerminalScreen)) {
            throw new IllegalStateException("[terminalShot] refusing " + screenshot
                    + ": arsenal terminal is not open");
        }
    }

    /** 进入世界前的自举:存档缺失就自建;已有存档但被确认框挡着就按掉。 */
    private static void bootstrapWorld(Minecraft mc) {
        if (!mc.isGameLoadFinished()) {
            return;
        }
        menuTicks++;
        if (menuTicks > 1200) {
            fail(mc, "never entered a world within 1200 menu ticks");
            return;
        }
        if (worldOpenRequested) {
            if (mc.screen != null && AutoShotSupport.confirmProceedButton(mc)) {
                ArsenalGraft.LOGGER.info("[terminalShot] pressed proceed on {}",
                        mc.screen.getClass().getSimpleName());
            }
            return;
        }
        String world = WORLD.isBlank() ? "devworld" : WORLD;
        boolean exists = mc.getLevelSource().levelExists(world);
        if (!exists) {
            worldOpenRequested = true;
            ArsenalGraft.LOGGER.info("[terminalShot] save '{}' missing, creating it", world);
            AutoShotSupport.createFreshWorld(mc, world);
            return;
        }
        if (QUICK_PLAY_ACTIVE) {
            // 原版 quickPlay 正在加载,交给它;但确认框/回弹会把它卡住,超时后自己接管。
            if (mc.screen != null && AutoShotSupport.confirmProceedButton(mc)) {
                ArsenalGraft.LOGGER.info("[terminalShot] pressed proceed on {}",
                        mc.screen.getClass().getSimpleName());
            }
            if (menuTicks < 300) {
                return;
            }
            ArsenalGraft.LOGGER.info("[terminalShot] quickPlay did not enter '{}', taking over", world);
        }
        worldOpenRequested = true;
        ArsenalGraft.LOGGER.info("[terminalShot] opening world '{}'", world);
        mc.createWorldOpenFlows().openWorld(world, () -> {
            ArsenalGraft.LOGGER.error("[terminalShot] openWorld('{}') bounced back to the menu", world);
            mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
        });
    }

    private static void fail(Minecraft mc, String reason) {
        ArsenalGraft.LOGGER.warn("[terminalShot] aborting validation: {}", reason);
        done = true;
        restoreOptions(mc);
        mc.execute(mc::stop);
    }

    private static void clearTransientUi(Minecraft mc) {
        mc.gui.getChat().clearMessages(true);
        mc.getToasts().clear();
    }

    private static void restoreOptions(Minecraft mc) {
        if (!optionsCaptured) {
            return;
        }
        mc.options.tutorialStep = originalTutorialStep;
        mc.getTutorial().setStep(originalTutorialStep);
        optionsCaptured = false;
    }

    private static void send(Minecraft mc, String command) {
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[terminalShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[terminalShot] grabbed {}", name);
    }
}
