package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualBlockExtraction;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftAcceptanceAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.riftAutoShot");
    private static int ticks = -1;
    private static int screenTicks = 0;
    private static boolean started = false;
    private static boolean critical = false;
    private static boolean scenePrepared = false;
    private static boolean phaseTransitionGrabbed = false;
    private static boolean altarGrabbed = false;
    private static boolean vesselEmptyGrabbed = false;
    private static boolean vesselFillingGrabbed = false;
    private static boolean vesselFullGrabbed = false;
    private static boolean extractionNearGrabbed = false;
    private static boolean extractionMediumGrabbed = false;
    private static boolean magicStarted = false;
    private static boolean magicRunningGrabbed = false;
    private static boolean bioStarted = false;
    private static boolean bioRunningGrabbed = false;
    private static boolean hybridStarted = false;
    private static boolean hybridCritical = false;
    private static boolean hybridCriticalGrabbed = false;
    private static int dimensionDepletedHudReadyTick = -1;
    private static boolean dimensionDepletedGrabbed = false;
    private static boolean pipelineBlockedGrabbed = false;
    private static boolean interruptedRequested = false;
    private static boolean interruptedGrabbed = false;
    private static boolean returningRequested = false;
    private static int returningHudReadyTick = -1;
    private static boolean returningGrabbed = false;
    private static boolean mechanicalRestarted = false;
    private static boolean backlashPrepared = false;
    private static boolean backlashOverworldGrabbed = false;
    private static boolean backlashModifierGrabbed = false;
    private static boolean altarUnderAttackGrabbed = false;
    private static boolean backlashInterruptedGrabbed = false;
    private static boolean backlashMaintainRequested = false;
    private static boolean maintainedReconnectGrabbed = false;
    private static boolean magicBacklashStarted = false;
    private static boolean magicBacklashCritical = false;
    private static boolean magicBacklashGrabbed = false;
    private static boolean bioBacklashStarted = false;
    private static boolean bioBacklashCritical = false;
    private static boolean bioBacklashGrabbed = false;
    private static boolean finalMechanicalRestarted = false;
    private static boolean finalCritical = false;
    private static boolean netherBacklashPrepared = false;
    private static boolean netherBacklashGrabbed = false;
    private static boolean hostScenePrepared = false;
    private static boolean hostsGrabbed = false;
    private static boolean neuralRelayGrabbed = false;
    private static boolean hudGrabbed = false;
    private static boolean terminalOpened = false;
    private static boolean terminalStatusGrabbed = false;
    private static boolean terminalGuiClicksGrabbed = false;
    private static boolean terminalClosedByGui = false;
    private static int guiClickStage = 0;
    private static int guiClickLastTick = 0;
    private static boolean soundscapeLogged = false;
    private static boolean done = false;
    private static OptionSnapshot optionSnapshot = null;
    private static int waitingForWorldTicks = 0;
    private static boolean requestedWorldOpen = false;
    private static BlockPos cachedAltar = null;
    private static final String WORLD_NAME = System.getProperty(
            "arsenalgraft.quickPlaySingleplayer", "devworld").isBlank()
            ? "devworld"
            : System.getProperty("arsenalgraft.quickPlaySingleplayer", "devworld");

    private RiftAcceptanceAutoShot() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            waitingForWorldTicks++;
            if (!requestedWorldOpen && waitingForWorldTicks > 80) {
                requestedWorldOpen = true;
                ArsenalGraft.LOGGER.info("[riftAutoShot] opening singleplayer world {}", WORLD_NAME);
                mc.createWorldOpenFlows().openWorld(WORLD_NAME, () ->
                        ArsenalGraft.LOGGER.warn("[riftAutoShot] failed to open world {}", WORLD_NAME));
            }
            if (waitingForWorldTicks % 200 == 0) {
                ArsenalGraft.LOGGER.warn("[riftAutoShot] waiting for a loaded singleplayer world");
            }
            return;
        }
        if (ticks < 0) {
            ArsenalGraft.LOGGER.info("[riftAutoShot] player joined {}; starting validation",
                    mc.level.dimension().location());
        }
        captureOptions(mc);
        ticks++;

        if (ticks == 5 && mc.player.connection != null) {
            mc.options.hideGui = true;
            mc.options.gamma().set(1.0);
            mc.player.setYRot(0.0F);
            mc.player.setXRot(18.0F);
        }
        if (!scenePrepared && ticks > 12) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.PREPARE_MECHANICAL_SCENE));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested mechanical rift scene");
            scenePrepared = true;
        }
        if (!vesselEmptyGrabbed && scenePrepared && ticks > 35) {
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_empty");
            vesselEmptyGrabbed = true;
        }
        if (!started && ticks > 55) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested mechanical rift ritual");
            started = true;
        }
        if (!phaseTransitionGrabbed && started && ticks > 64
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.PRIMING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.transitioning() && visual.transitionProgress() < 0.95F) {
                ArsenalGraft.LOGGER.info(
                        "[riftTransition] previousPhase={} phase={} previousRoute={} route={} progress={} activity={} extraction={}",
                        visual.previousPhase(),
                        visual.phase(),
                        visual.previousRoute(),
                        visual.route(),
                        String.format("%.2f", visual.transitionProgress()),
                        String.format("%.2f", visual.activityLevel()),
                        String.format("%.2f", visual.extractionRate())
                );
                clearScreen(mc);
                aimAtScene(mc);
                grabWorld(mc, "rift_phase_transition");
                phaseTransitionGrabbed = true;
            }
        }
        if (!altarGrabbed && started && ticks > 78) {
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_mechanical_priming");
            altarGrabbed = true;
        }
        if (!vesselFillingGrabbed && ticks > 130
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_filling");
            vesselFillingGrabbed = true;
        }
        if (vesselFillingGrabbed && !extractionNearGrabbed && ticks > 142) {
            aimAtScene(mc, 32.0F);
        }
        if (!extractionNearGrabbed && vesselFillingGrabbed && ticks > 145
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftExtraction] screenshot near phase={} extraction={} missingNearBlocks={}",
                    visual.phase(),
                    String.format("%.2f", visual.extractionRate()),
                    missingNearBlocks(mc)
            );
            clearScreen(mc);
            aimAtScene(mc, 32.0F);
            grabWorld(mc, "rift_extraction_near_blocks");
            extractionNearGrabbed = true;
        }
        if (extractionNearGrabbed && !extractionMediumGrabbed && ticks > 162) {
            aimAtScene(mc, 9.0F);
        }
        if (!extractionMediumGrabbed && extractionNearGrabbed && ticks > 165
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            clearScreen(mc);
            aimAtScene(mc, 9.0F);
            grabWorld(mc, "rift_extraction_medium_field");
            extractionMediumGrabbed = true;
        }
        if (!magicStarted && extractionMediumGrabbed && ticks > 185) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MAGIC));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested magic rift ritual");
            magicStarted = true;
        }
        if (!magicRunningGrabbed && magicStarted && ticks > 255
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_magic_running");
            magicRunningGrabbed = true;
        }
        if (!bioStarted && magicRunningGrabbed && ticks > 270) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_SURVIVAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested bio rift ritual");
            bioStarted = true;
        }
        if (!bioRunningGrabbed && bioStarted && ticks > 340
                && ClientRiftRitualState.current().route() == RiftRitualRoute.SURVIVAL
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_bio_running");
            bioRunningGrabbed = true;
        }
        if (!hybridStarted && bioRunningGrabbed && ticks > 355) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_HYBRID));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested hybrid rift ritual");
            hybridStarted = true;
        }
        if (!hybridCritical && hybridStarted && ticks > 430
                && ClientRiftRitualState.current().route() == RiftRitualRoute.HYBRID
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.SET_CRITICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested hybrid critical rift phase");
            hybridCritical = true;
        }
        if (!hybridCriticalGrabbed && hybridCritical && ticks > 455
                && ClientRiftRitualState.current().route() == RiftRitualRoute.HYBRID
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_hybrid_critical");
            hybridCriticalGrabbed = true;
        }
        if (dimensionDepletedHudReadyTick < 0 && hybridCriticalGrabbed && ticks > 470
                && ClientRiftRitualState.current().dimensionDepletion() >= 0.85F) {
            clearScreen(mc);
            aimAtScene(mc, 12.0F);
            mc.options.hideGui = false;
            dimensionDepletedHudReadyTick = ticks;
        }
        if (!dimensionDepletedGrabbed && dimensionDepletedHudReadyTick >= 0
                && ticks > dimensionDepletedHudReadyTick + 2) {
            grab(mc, "rift_dimension_depleted");
            dimensionDepletedGrabbed = true;
        }
        if (!pipelineBlockedGrabbed && dimensionDepletedGrabbed && ticks > 490
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 20.0F);
            grabWorld(mc, "rift_pipeline_blocked");
            pipelineBlockedGrabbed = true;
        }
        if (!interruptedRequested && pipelineBlockedGrabbed && ticks > 510) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.INTERRUPT));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested interrupted rift shutdown");
            interruptedRequested = true;
        }
        if (!interruptedGrabbed && interruptedRequested && ticks > 528
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.INTERRUPTED) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftInterrupt] phase={} extraction={} integrity={} threat={} depletion={} vessel={}",
                    visual.phase(),
                    String.format("%.2f", visual.extractionRate()),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat(),
                    String.format("%.2f", visual.dimensionDepletion()),
                    String.format("%.2f", visual.vesselFill())
            );
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_interrupted_shutdown");
            interruptedGrabbed = true;
        }
        if (!returningRequested && interruptedGrabbed && ticks > 548) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.RETURN));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested returning rift ritual");
            returningRequested = true;
        }
        if (returningHudReadyTick < 0 && returningRequested && ticks > 545
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RETURNING) {
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            mc.options.hideGui = false;
            returningHudReadyTick = ticks;
        }
        if (!returningGrabbed && returningHudReadyTick >= 0
                && ticks > returningHudReadyTick + 2
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RETURNING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftExtraction] screenshot returning phase={} depletion={} vessel={} missingNearBlocks={}",
                    visual.phase(),
                    String.format("%.2f", visual.dimensionDepletion()),
                    String.format("%.2f", visual.vesselFill()),
                    missingNearBlocks(mc)
            );
            grab(mc, "rift_returning_ritual");
            returningGrabbed = true;
        }
        if (!mechanicalRestarted && returningGrabbed && ticks > 570) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] restored mechanical rift ritual for backlash validation");
            mechanicalRestarted = true;
        }
        if (!critical && mechanicalRestarted && ticks > 650
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MECHANICAL
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.SET_CRITICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested critical rift phase");
            critical = true;
        }
        if (!backlashPrepared && critical && ticks > 670
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.PREPARE_BACKLASH_SCENE));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested overworld backlash scene");
            backlashPrepared = true;
        }
        if (backlashPrepared && !backlashOverworldGrabbed && ticks > 690) {
            clearScreen(mc);
            aimAtScene(mc, 20.0F);
            grabWorld(mc, "rift_backlash_overworld");
            backlashOverworldGrabbed = true;
        }
        if (backlashOverworldGrabbed && !backlashModifierGrabbed && ticks > 700
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            grabWorld(mc, "rift_backlash_mechanical_modifier");
            backlashModifierGrabbed = true;
        }
        if (backlashModifierGrabbed && !altarUnderAttackGrabbed && ticks > 708
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 22.0F);
            grabWorld(mc, "rift_altar_under_attack");
            altarUnderAttackGrabbed = true;
        }
        if (!backlashInterruptedGrabbed && altarUnderAttackGrabbed && ticks > 724
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.INTERRUPTED) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftBacklash] screenshot phase={} extraction={} integrity={} threat={} vessel={}",
                    visual.phase(),
                    String.format("%.2f", visual.extractionRate()),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat(),
                    String.format("%.2f", visual.vesselFill())
            );
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_backlash_interrupt");
            backlashInterruptedGrabbed = true;
        }
        if (!backlashMaintainRequested && backlashInterruptedGrabbed && ticks > 738) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.MAINTAIN));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested rift maintenance after backlash interruption");
            backlashMaintainRequested = true;
        }
        if (!maintainedReconnectGrabbed && backlashMaintainRequested && ticks > 756
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftMaintain] screenshot phase={} extraction={} integrity={} threat={} vessel={}",
                    visual.phase(),
                    String.format("%.2f", visual.extractionRate()),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat(),
                    String.format("%.2f", visual.vesselFill())
            );
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_maintained_reconnect");
            maintainedReconnectGrabbed = true;
        }
        if (!magicBacklashStarted && maintainedReconnectGrabbed && ticks > 774) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MAGIC));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested magic backlash modifier scene");
            magicBacklashStarted = true;
        }
        if (!magicBacklashCritical && magicBacklashStarted && ticks > 742
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.SET_CRITICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested magic backlash critical phase");
            magicBacklashCritical = true;
        }
        if (!magicBacklashGrabbed && magicBacklashCritical && ticks > 755
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            grabWorld(mc, "rift_backlash_magic_modifier");
            magicBacklashGrabbed = true;
        }
        if (!bioBacklashStarted && magicBacklashGrabbed && ticks > 770) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_SURVIVAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested bio backlash modifier scene");
            bioBacklashStarted = true;
        }
        if (!bioBacklashCritical && bioBacklashStarted && ticks > 782
                && ClientRiftRitualState.current().route() == RiftRitualRoute.SURVIVAL) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.SET_CRITICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested bio backlash critical phase");
            bioBacklashCritical = true;
        }
        if (!bioBacklashGrabbed && bioBacklashCritical && ticks > 795
                && ClientRiftRitualState.current().route() == RiftRitualRoute.SURVIVAL
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            grabWorld(mc, "rift_backlash_bio_modifier");
            bioBacklashGrabbed = true;
        }
        if (!finalMechanicalRestarted && bioBacklashGrabbed && ticks > 810) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] restored mechanical rift ritual for final backlash validation");
            finalMechanicalRestarted = true;
        }
        if (!finalCritical && finalMechanicalRestarted && ticks > 825
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MECHANICAL) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.SET_CRITICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested final mechanical critical phase");
            finalCritical = true;
        }
        if (!netherBacklashPrepared && finalCritical && ticks > 840
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.PREPARE_NETHER_BACKLASH_SCENE));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested nether backlash scene");
            netherBacklashPrepared = true;
        }
        if (!netherBacklashGrabbed && netherBacklashPrepared && ticks > 858
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            grabWorld(mc, "rift_backlash_nether");
            netherBacklashGrabbed = true;
        }
        if (!hostScenePrepared && netherBacklashGrabbed && ticks > 875
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.PREPARE_HOST_RELAY_SCENE));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested host relay scene");
            hostScenePrepared = true;
        }
        if (!hostsGrabbed && hostScenePrepared && ticks > 895
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            grabWorld(mc, "rift_hosts_deployed");
            hostsGrabbed = true;
        }
        if (!neuralRelayGrabbed && hostsGrabbed && ticks > 912
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 12.0F);
            grabWorld(mc, "rift_neural_relay_flash");
            neuralRelayGrabbed = true;
        }
        if (!vesselFullGrabbed && neuralRelayGrabbed && ticks > 930
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_full");
            mc.options.hideGui = false;
            vesselFullGrabbed = true;
        }
        if (!hudGrabbed && vesselFullGrabbed && ticks > 955
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            mc.options.hideGui = false;
            grab(mc, "rift_hud_warning");
            hudGrabbed = true;
        }
        if (!terminalOpened && hudGrabbed && ticks > 975) {
            ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.RIFT);
            terminalOpened = true;
        }

        if (!soundscapeLogged && terminalOpened && ticks > 990) {
            ArsenalGraft.LOGGER.info("[riftAutoShot] soundscape validation window reached; see [riftSound] cues");
            soundscapeLogged = true;
        }

        if (mc.screen instanceof ArsenalTerminalScreen) {
            screenTicks++;
        } else {
            screenTicks = 0;
        }

        if (terminalOpened && !terminalStatusGrabbed && screenTicks > 35) {
            grab(mc, "rift_terminal_status");
            terminalStatusGrabbed = true;
            guiClickLastTick = ticks;
        }
        if (terminalStatusGrabbed && !terminalGuiClicksGrabbed) {
            advanceRiftGuiClickValidation(mc);
        }
        if (terminalGuiClicksGrabbed && !terminalClosedByGui && ticks > guiClickLastTick + 10
                && mc.screen instanceof ArsenalTerminalScreen terminal) {
            clickTerminal(mc, terminal, "close",
                    RiftPanelLayout.centerX(RiftPanelLayout.closeX(terminal.rightEdge()),
                            RiftPanelLayout.CLOSE_W),
                    footerCenterY(terminal));
            terminalClosedByGui = true;
            guiClickLastTick = ticks;
        }
        if (terminalClosedByGui && mc.screen == null && ticks > guiClickLastTick + 5) {
            ArsenalGraft.LOGGER.info("[riftGuiClick] confirmed action=close screen=none");
            finish(mc);
        }
        if (ticks > 1450) {
            ArsenalGraft.LOGGER.warn("[riftAutoShot] timed out waiting for rift validation screens");
            finish(mc);
        }
    }

    private static void clearScreen(Minecraft mc) {
        if (mc.screen != null) {
            mc.setScreen(null);
        }
    }

    private static void aimAtScene(Minecraft mc) {
        aimAtScene(mc, 18.0F);
    }

    private static void aimAtScene(Minecraft mc, float pitch) {
        if (mc.player == null) {
            return;
        }
        mc.player.setYRot(0.0F);
        mc.player.setXRot(pitch);
        mc.player.yRotO = 0.0F;
        mc.player.xRotO = pitch;
    }

    private static void grabWorld(Minecraft mc, String name) {
        mc.options.hideGui = true;
        grab(mc, name);
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[riftAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[riftAutoShot] grabbed {}", name);
    }

    private static void advanceRiftGuiClickValidation(Minecraft mc) {
        if (!(mc.screen instanceof ArsenalTerminalScreen terminal) || ticks <= guiClickLastTick + 8) {
            return;
        }
        RiftRitualStateSnapshot state = snapshot();
        switch (guiClickStage) {
            case 0 -> clickRoute(mc, terminal, "start_magic", 1, RiftRitualRoute.MAGIC);
            case 1 -> awaitRoute("start_magic", RiftRitualRoute.MAGIC);
            case 2 -> clickRoute(mc, terminal, "start_bio", 2, RiftRitualRoute.SURVIVAL);
            case 3 -> awaitRoute("start_bio", RiftRitualRoute.SURVIVAL);
            case 4 -> clickRoute(mc, terminal, "start_hybrid", 3, RiftRitualRoute.HYBRID);
            case 5 -> awaitRoute("start_hybrid", RiftRitualRoute.HYBRID);
            case 6 -> clickRoute(mc, terminal, "start_mechanical", 0, RiftRitualRoute.MECHANICAL);
            case 7 -> awaitRoute("start_mechanical", RiftRitualRoute.MECHANICAL);
            case 8 -> {
                clickTerminal(mc, terminal, "interrupt",
                        RiftPanelLayout.centerX(RiftPanelLayout.interruptX(terminal.rightEdge())),
                        footerCenterY(terminal));
                guiClickStage++;
                guiClickLastTick = ticks;
            }
            case 9 -> awaitPhase("interrupt", RiftRitualPhase.INTERRUPTED);
            case 10 -> {
                clickTerminal(mc, terminal, "maintain",
                        RiftPanelLayout.centerX(RiftPanelLayout.maintainX(terminal.rightEdge())),
                        footerCenterY(terminal));
                guiClickStage++;
                guiClickLastTick = ticks;
            }
            case 11 -> awaitPhase("maintain", RiftRitualPhase.RUNNING);
            case 12 -> {
                clickTerminal(mc, terminal, "return",
                        RiftPanelLayout.centerX(RiftPanelLayout.returnX(terminal.rightEdge())),
                        footerCenterY(terminal));
                guiClickStage++;
                guiClickLastTick = ticks;
            }
            case 13 -> awaitPhase("return", RiftRitualPhase.RETURNING);
            case 14 -> {
                ArsenalGraft.LOGGER.info(
                        "[riftGuiClick] screenshot clicks route={} phase={} extraction={} integrity={} vessel={}",
                        state.route(),
                        state.phase(),
                        String.format("%.2f", state.extractionRate()),
                        String.format("%.2f", state.altarIntegrity()),
                        String.format("%.2f", state.vesselFill()));
                grab(mc, "rift_terminal_gui_clicks");
                terminalGuiClicksGrabbed = true;
                guiClickLastTick = ticks;
            }
            default -> {
            }
        }
    }

    private static void clickRoute(Minecraft mc, ArsenalTerminalScreen terminal, String action,
                                   int routeIndex, RiftRitualRoute expected) {
        clickTerminal(mc, terminal, action,
                RiftPanelLayout.centerX(RiftPanelLayout.routeX(terminal.leftPos(), routeIndex)),
                footerCenterY(terminal));
        ArsenalGraft.LOGGER.info("[riftGuiClick] awaiting action={} expectedRoute={}", action, expected);
        guiClickStage++;
        guiClickLastTick = ticks;
    }

    private static void awaitRoute(String action, RiftRitualRoute expected) {
        RiftRitualStateSnapshot state = snapshot();
        if (state.route() != expected) {
            if (ticks <= guiClickLastTick + 40) {
                return;
            }
            throw new IllegalStateException("[riftGuiClick] action=" + action
                    + " expected route " + expected + " but got " + state.route());
        }
        ArsenalGraft.LOGGER.info(
                "[riftGuiClick] confirmed action={} route={} phase={} extraction={} integrity={}",
                action,
                state.route(),
                state.phase(),
                String.format("%.2f", state.extractionRate()),
                String.format("%.2f", state.altarIntegrity()));
        guiClickStage++;
        guiClickLastTick = ticks;
    }

    private static void awaitPhase(String action, RiftRitualPhase expected) {
        RiftRitualStateSnapshot state = snapshot();
        if (state.phase() != expected) {
            if (ticks <= guiClickLastTick + 40) {
                return;
            }
            throw new IllegalStateException("[riftGuiClick] action=" + action
                    + " expected phase " + expected + " but got " + state.phase());
        }
        ArsenalGraft.LOGGER.info(
                "[riftGuiClick] confirmed action={} route={} phase={} extraction={} integrity={} vessel={}",
                action,
                state.route(),
                state.phase(),
                String.format("%.2f", state.extractionRate()),
                String.format("%.2f", state.altarIntegrity()),
                String.format("%.2f", state.vesselFill()));
        guiClickStage++;
        guiClickLastTick = ticks;
    }

    private static void clickTerminal(Minecraft mc, ArsenalTerminalScreen terminal, String action, int x, int y) {
        boolean handled = terminal.mouseClicked(x, y, 0);
        terminal.mouseReleased(x, y, 0);
        RiftRitualStateSnapshot state = snapshot();
        if (!handled) {
            throw new IllegalStateException("[riftGuiClick] unhandled click action=" + action
                    + " x=" + x + " y=" + y);
        }
        ArsenalGraft.LOGGER.info(
                "[riftGuiClick] clicked action={} x={} y={} handled={} route={} phase={}",
                action,
                x,
                y,
                handled,
                state.route(),
                state.phase());
    }

    private static int footerCenterY(ArsenalTerminalScreen terminal) {
        return terminal.footerY() + ArsenalScreenStyle.BUTTON_H / 2;
    }

    private static RiftRitualStateSnapshot snapshot() {
        var state = ClientRiftRitualState.current();
        return new RiftRitualStateSnapshot(state.route(), state.phase(), state.extractionRate(),
                state.altarIntegrity(), state.vesselFill());
    }

    private static void captureOptions(Minecraft mc) {
        if (optionSnapshot != null) {
            return;
        }
        optionSnapshot = new OptionSnapshot(mc.options.hideGui, mc.options.gamma().get());
    }

    private static void finish(Minecraft mc) {
        done = true;
        if (optionSnapshot != null) {
            mc.options.hideGui = optionSnapshot.hideGui();
            mc.options.gamma().set(optionSnapshot.gamma());
        }
        mc.execute(mc::stop);
    }

    private static int missingNearBlocks(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            return -1;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            return -1;
        }
        int missing = 0;
        for (BlockPos offset : RiftRitualBlockExtraction.NEAR_OFFSETS) {
            if (mc.level.getBlockState(altar.offset(offset)).isAir()) {
                missing++;
            }
        }
        return missing;
    }

    private static BlockPos findAltar(ClientLevel level, BlockPos center) {
        if (cachedAltar != null && level.getBlockState(cachedAltar).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            return cachedAltar;
        }
        for (int y = -3; y <= 3; y++) {
            for (int z = -16; z <= 16; z++) {
                for (int x = -16; x <= 16; x++) {
                    BlockPos candidate = center.offset(x, y, z);
                    if (level.getBlockState(candidate).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                        cachedAltar = candidate;
                        return candidate;
                    }
                }
            }
        }
        cachedAltar = null;
        return null;
    }

    private record OptionSnapshot(boolean hideGui, double gamma) {
    }

    private record RiftRitualStateSnapshot(RiftRitualRoute route, RiftRitualPhase phase,
                                           float extractionRate, float altarIntegrity, float vesselFill) {
    }
}
