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
    private static int ticks = -1;
    private static int startupTicks = 0;
    private static int step = 0;
    private static boolean done = false;
    private static boolean hudFramePrepared = false;
    private static boolean optionsCaptured = false;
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

        switch (step) {
            case 0 -> {
                if (ticks < 100) {
                    return;
                }
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                if (data.getInstalledCount() < 7) {
                    if (ticks > 200) {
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
            }
            case 1 -> captureTab(mc, 120, "terminal_overview", ArsenalTerminalScreen.Tab.CATALOG);
            case 2 -> captureTab(mc, 140, "terminal_catalog", ArsenalTerminalScreen.Tab.HOSTS);
            case 3 -> captureTab(mc, 160, "terminal_hosts", ArsenalTerminalScreen.Tab.SKILLS);
            case 4 -> captureTab(mc, 180, "terminal_skills", ArsenalTerminalScreen.Tab.MECHANICAL);
            case 5 -> captureTab(mc, 200, "terminal_mechanical", ArsenalTerminalScreen.Tab.MAGIC);
            case 6 -> {
                if (ticks < 220) {
                    return;
                }
                requireTerminal(mc, "terminal_magic");
                clearTransientUi(mc);
                grab(mc, "terminal_magic");
                done = true;
                restoreOptions(mc);
                mc.execute(mc::stop);
            }
            default -> fail(mc, "invalid screenshot step " + step);
        }
        if (ticks > 500 && !done) {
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

    private static void requireTerminal(Minecraft mc, String screenshot) {
        if (!(mc.screen instanceof ArsenalTerminalScreen)) {
            throw new IllegalStateException("[terminalShot] refusing " + screenshot
                    + ": arsenal terminal is not open");
        }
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
