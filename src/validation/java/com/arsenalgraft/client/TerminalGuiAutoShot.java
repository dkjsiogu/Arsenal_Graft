package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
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
    private static boolean selectedOverview = false;
    private static boolean selectedWorkshop = false;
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
            AutoShotSupport.configureGuiScale(mc);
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
        if (ticks == 35) send(mc, "arsenal grant " + player + " arsenalgraft:ironhide_plating");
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
                checkRetiredSystems(mc, data);
                net.minecraft.client.KeyMapping.click(ArsenalKeyBindings.OPEN_MODIFICATIONS.getKey());
                step = 1;
                selectedOverview = false;
                selectedWorkshop = false;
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
            case 2 -> {
                if (!selectedWorkshop) {
                    if (ticks < 170) {
                        return;
                    }
                    if (selectFirstWorkshopRow(mc)) {
                        clearTransientUi(mc);
                        selectedWorkshop = true;
                    } else if (ticks > 600) {
                        fail(mc, "could not select a workshop row");
                    }
                    return;
                }
                captureTab(mc, 210, "terminal_workshop", ArsenalTerminalScreen.Tab.HOSTS);
            }
            case 3 -> {
                if (ticks == 215) {
                    grab(mc, "terminal_hosts_empty");
                    previewHosts(mc);
                }
                captureTab(mc, 230, "terminal_hosts", ArsenalTerminalScreen.Tab.RIFT);
            }
            case 4 -> {
                if (ticks < 300) {
                    return;
                }
                requireTerminal(mc, "terminal_rift");
                clearTransientUi(mc);
                grab(mc, "terminal_rift");
                step = 5;
            }
            case 5 -> {
                if (ticks < 310) return;
                ArsenalTerminalScreen terminal = (ArsenalTerminalScreen) mc.screen;
                AutoShotSupport.check("terminalShot", "rift_panel", terminal.activePanel()
                        instanceof com.arsenalgraft.client.gui.panel.RiftPanel, "截图前确认当前页确实为镇守");
                terminal.mouseScrolled(terminal.leftPos() + 40, terminal.footerY() - 60, 0, -20);
                step = 6;
            }
            case 6 -> {
                if (ticks < 330) return;
                grab(mc, "terminal_rift_blueprint_scrolled");
                selectTab(mc, ArsenalTerminalScreen.Tab.OVERVIEW);
                step = 7;
            }
            case 7 -> {
                if (ticks < 340) return;
                if (!selectFirstOverviewRow(mc)) { fail(mc, "概览滚动前无法选择条目"); return; }
                step = 8;
            }
            case 8 -> {
                if (ticks < 355) return;
                ArsenalTerminalScreen terminal = (ArsenalTerminalScreen) mc.screen;
                AutoShotSupport.check("terminalShot", "overview_scroll_input",
                        terminal.mouseScrolled(terminal.leftPos() + 310, terminal.footerY() - 65, 0, -30),
                        "选择后等待实际详情布局完成，再发送真实滚轮输入");
                step = 9;
            }
            case 9 -> {
                if (ticks < 365) return;
                grab(mc, "terminal_overview_detail_scrolled");
                AutoShotSupport.complete(mc, "terminalShot", "终端四页、实际快捷键和标签点击、退场系统检查、HUD、镇守与概览滚动；美术质量另行检查截图");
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
        selectTab(mc, nextTab);
        step++;
    }

    /** 只喂客户端面板两条示例宿主,用来目检有数据时的排版;不向服务端发任何装拆。 */
    private static void previewHosts(Minecraft mc) {
        if (mc.screen instanceof ArsenalTerminalScreen terminal
                && terminal.activePanel() instanceof com.arsenalgraft.client.gui.panel.HostsPanel panel) {
            panel.accept(new com.arsenalgraft.network.SyncHostConfigPacket(java.util.List.of(
                    new com.arsenalgraft.network.SyncHostConfigPacket.HostRow(-1, "",
                            com.arsenalgraft.body.BodyHostType.MECHANICAL_AUTOMATON, java.util.List.of(
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "reinforced_arm"),
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "ironhide_plating"))),
                    new com.arsenalgraft.network.SyncHostConfigPacket.HostRow(-2, "二号守城傀儡",
                            com.arsenalgraft.body.BodyHostType.FLESH_GOLEM, java.util.List.of()))));
        }
    }

    private static void selectTab(Minecraft mc, ArsenalTerminalScreen.Tab tab) {
        requireTerminal(mc, "switch_" + tab.name());
        ArsenalTerminalScreen terminal = (ArsenalTerminalScreen) mc.screen;
        int width = RiftPanelLayout.tabWidth(ArsenalTerminalScreen.Tab.values().length);
        int x = RiftPanelLayout.contentX(terminal.leftPos()) + tab.ordinal() * width + width / 2;
        int y = (terminal.height - RiftPanelLayout.TERMINAL_H) / 2
                + RiftPanelLayout.TAB_BAR_Y_OFFSET + ArsenalScreenStyle.TAB_H / 2;
        AutoShotSupport.check("terminalShot", "click_" + tab.name().toLowerCase(java.util.Locale.ROOT),
                terminal.mouseClicked(x, y, 0), "通过实际标签点击切换页面");
    }

    private static void checkRetiredSystems(Minecraft mc, PlayerModificationData data) {
        AutoShotSupport.check("terminalShot", "no_active_skill_bindings",
                java.util.Arrays.stream(mc.options.keyMappings)
                        .noneMatch(key -> key.getName().startsWith("key.arsenalgraft.activate_skill_")),
                "注册的按键中没有旧技能槽");
        AutoShotSupport.check("terminalShot", "no_active_skill_components",
                data.getAllModifications().stream().noneMatch(mod -> mod.getComponents().containsKey("skill")),
                "服务端同步的盾臂和再生模块不再携带主动技能");
        for (String id : java.util.List.of("arcane_warframe", "heterograft_six_arms",
                "hex_core_neural_link", "neural_interface")) {
            var summary = ClientModificationCatalog.get(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, id));
            AutoShotSupport.check("terminalShot", "independent_" + id,
                    summary != null && summary.hasRequiredMods(), "改造库同步后无外部核心门槛");
        }
    }

    /** 让概览/工坊选中第一项,确保截图右侧有详情。 */
    private static boolean selectFirstOverviewRow(Minecraft mc) {
        if (!(mc.screen instanceof ArsenalTerminalScreen terminal)) {
            return false;
        }
        if (terminal.activePanel() instanceof com.arsenalgraft.client.gui.panel.OverviewPanel overview) {
            overview.selectFirstInstalledForValidation();
            return true;
        }
        return false;
    }

    /** 在工坊左列表里点击第一条模板行,让右侧详情/信号链/协同预览有内容。 */
    private static boolean selectFirstWorkshopRow(Minecraft mc) {
        if (!(mc.screen instanceof ArsenalTerminalScreen terminal)) {
            return false;
        }
        if (terminal.activePanel() instanceof com.arsenalgraft.client.gui.panel.WorkshopPanel workshop) {
            workshop.selectFirstTemplateForValidation();
            return true;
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
        AutoShotSupport.check("terminalShot", "failure", false, reason);
        AutoShotSupport.complete(mc, "terminalShot", reason);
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
