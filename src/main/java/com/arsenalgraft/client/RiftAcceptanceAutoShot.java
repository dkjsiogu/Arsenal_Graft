package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.client.gui.panel.RiftPanelLayoutValidation;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.client.rift.RiftCoreScaleValidation;
import com.arsenalgraft.client.rift.RiftCoreStyleSheetValidation;
import com.arsenalgraft.client.rift.RiftBacklashVisuals;
import com.arsenalgraft.client.rift.RiftEnvironmentVisualValidation;
import com.arsenalgraft.client.rift.RiftExtractionStageVisualValidation;
import com.arsenalgraft.client.rift.RiftHudLayoutValidation;
import com.arsenalgraft.client.rift.RiftHostRelayVisualValidation;
import com.arsenalgraft.client.rift.RiftHostTacticalVisualValidation;
import com.arsenalgraft.client.rift.RiftRitualSoundscape;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import com.arsenalgraft.client.rift.RiftVisualCoverageValidation;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualBlockExtraction;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftAcceptanceAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.riftAutoShot");
    private static final int MIN_BACKLASH_MODIFIER_MOBS = 4;
    private static final int EXPECTED_RIFT_HOSTS = 3;
    private static final int MIN_HOST_TACTICAL_FEATURES = 28;
    private static final int MIN_HOST_RELAY_FEATURES = 12;
    private static final int VISUAL_COVERAGE_MAX_AGE_TICKS = 20;
    private static final int HOST_TACTICAL_MAX_AGE_TICKS = 8;
    private static final int HOST_RELAY_MAX_AGE_TICKS = 8;
    private static final int AUTOSHOT_ALTAR_X_OFFSET = 0;
    private static final int AUTOSHOT_ALTAR_Z_OFFSET = 16;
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
    private static boolean coreStyleSheetCreated = false;
    private static int coreStyleSheetReadyTick = -1;
    private static boolean hybridStabilizerPrepared = false;
    private static boolean hybridStabilizeTerminalOpened = false;
    private static boolean hybridStabilizeClicked = false;
    private static boolean hybridStabilizedGrabbed = false;
    private static boolean hybridCriticalRestored = false;
    private static int hybridStabilizedReadyTick = -1;
    private static int hybridStabilizeLastTick = 0;
    private static int dimensionDepletedHudReadyTick = -1;
    private static boolean dimensionDepletedGrabbed = false;
    private static int pipelineBlockedReadyTick = -1;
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
    private static int hudReadyTick = -1;
    private static boolean vesselClaimRequested = false;
    private static boolean vesselOpenedGrabbed = false;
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
            if (!awaitStrongholdStructure(80)) {
                return;
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.INACTIVE, 3, 80)) {
                return;
            }
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_empty", "rift_core_empty");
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
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 14, 112)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.MECHANICAL,
                    RiftRitualPhase.PRIMING, 112)) {
                return;
            }
            clearScreen(mc);
            aimAtCoreScene(mc);
            grabWorld(mc, "rift_mechanical_priming", "rift_mechanical_core_priming", "rift_core_9x9_scale");
            altarGrabbed = true;
        }
        if (!vesselFillingGrabbed && ticks > 130
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            clearScreen(mc);
            aimAtScene(mc);
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 3, 170)) {
                return;
            }
            grabWorld(mc, "rift_vessel_filling", "rift_core_filling");
            vesselFillingGrabbed = true;
        }
        if (vesselFillingGrabbed && !extractionNearGrabbed && ticks > 142) {
            aimAtExtractionScene(mc);
        }
        if (!extractionNearGrabbed && vesselFillingGrabbed && ticks > 145
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_NEAR,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 6, 180)) {
                return;
            }
            if (!awaitExtractionStageVisualCoverage(mc, RiftRitualRoute.VisualSide.MECHANICAL,
                    RiftRitualPhase.RUNNING, 1, 1, 1, 6, 180)) {
                return;
            }
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftExtraction] screenshot near phase={} phaseTicks={} extraction={} missingNearBlocks={}",
                    visual.phase(),
                    visual.phaseTicks(),
                    String.format("%.2f", visual.extractionRate()),
                    missingNearBlocks(mc)
            );
            clearScreen(mc);
            aimAtExtractionScene(mc);
            grabWorld(mc, "rift_extraction_near_blocks");
            extractionNearGrabbed = true;
        }
        if (extractionNearGrabbed && !extractionMediumGrabbed && ticks > 162) {
            aimAtScene(mc, 9.0F);
        }
        if (!extractionMediumGrabbed && extractionNearGrabbed && ticks > 165
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.extractionRate() < 0.35F || visual.dimensionDepletion() < 0.20F) {
                throw new IllegalStateException("[riftExtraction] medium field not ready extraction="
                        + visual.extractionRate() + " depletion=" + visual.dimensionDepletion());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_MEDIUM,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 4, 205)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftExtraction] screenshot medium phase={} extraction={} depletion={}",
                    visual.phase(),
                    String.format("%.2f", visual.extractionRate()),
                    String.format("%.2f", visual.dimensionDepletion()));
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
            aimAtCoreScene(mc);
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 13, 295)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.MAGIC,
                    RiftRitualPhase.RUNNING, 295)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 4, 295)) {
                return;
            }
            grabWorld(mc, "rift_magic_running", "rift_magic_core_running");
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
            aimAtCoreScene(mc);
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.RUNNING, 12, 380)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.BIO,
                    RiftRitualPhase.RUNNING, 380)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.RUNNING, 4, 380)) {
                return;
            }
            grabWorld(mc, "rift_bio_running", "rift_bio_core_running");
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
            aimAtCoreScene(mc);
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 18, 492)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.HYBRID,
                    RiftRitualPhase.CRITICAL, 492)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 5, 492)) {
                return;
            }
            grabWorld(mc, "rift_hybrid_critical", "rift_hybrid_core_critical");
            hybridCriticalGrabbed = true;
            coreStyleSheetReadyTick = ticks;
        }
        if (!coreStyleSheetCreated && coreStyleSheetReadyTick >= 0
                && ticks > coreStyleSheetReadyTick + 12) {
            if (!createCoreStyleSheet(mc)) {
                if (ticks <= coreStyleSheetReadyTick + 80) {
                    return;
                }
                throw new IllegalStateException("[riftCoreStyle] style sheet source screenshots were not ready");
            }
            coreStyleSheetCreated = true;
        }
        if (!hybridStabilizerPrepared && hybridCriticalGrabbed && coreStyleSheetCreated && ticks > 462) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.PREPARE_HYBRID_STABILIZER));
            ArsenalGraft.LOGGER.info("[riftAutoShot] prepared hybrid Governor stabilizer loadout");
            hybridStabilizerPrepared = true;
            hybridStabilizeLastTick = ticks;
        }
        if (!hybridStabilizeTerminalOpened && hybridStabilizerPrepared && ticks > hybridStabilizeLastTick + 8) {
            mc.options.hideGui = false;
            ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.RIFT);
            ArsenalGraft.LOGGER.info("[riftAutoShot] opened terminal for hybrid stabilizer click");
            hybridStabilizeTerminalOpened = true;
            hybridStabilizeLastTick = ticks;
        }
        if (!hybridStabilizeClicked && hybridStabilizeTerminalOpened
                && ticks > hybridStabilizeLastTick + 14
                && mc.screen instanceof ArsenalTerminalScreen terminal) {
            clickTerminal(mc, terminal, "stabilize",
                    RiftPanelLayout.centerX(RiftPanelLayout.stabilizeX(terminal.rightEdge())),
                    actionCenterY(terminal));
            hybridStabilizeClicked = true;
            hybridStabilizeLastTick = ticks;
        }
        if (hybridStabilizedReadyTick < 0 && hybridStabilizeClicked
                && ticks > hybridStabilizeLastTick + 10
                && ClientRiftRitualState.current().route() == RiftRitualRoute.HYBRID
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.STRAINED
                && ClientRiftRitualState.current().governorStability() > 0.20F) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftStabilize] screenshot phase={} stability={} extraction={} integrity={} threat={}",
                    visual.phase(),
                    String.format("%.2f", visual.governorStability()),
                    String.format("%.2f", visual.extractionRate()),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat());
            clearScreen(mc);
            aimAtScene(mc, 18.0F);
            mc.options.hideGui = true;
            hybridStabilizedReadyTick = ticks;
            hybridStabilizeLastTick = ticks;
        }
        if (!hybridStabilizedGrabbed && hybridStabilizedReadyTick >= 0
                && ticks > hybridStabilizedReadyTick + 4) {
            grabWorld(mc, "rift_hybrid_stabilized");
            hybridStabilizedGrabbed = true;
            hybridStabilizeLastTick = ticks;
        }
        if (!hybridCriticalRestored && hybridStabilizedGrabbed && ticks > hybridStabilizeLastTick + 14) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.SET_CRITICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] restored hybrid critical phase after stabilizer validation");
            hybridCriticalRestored = true;
        }
        if (dimensionDepletedHudReadyTick < 0 && hybridCriticalRestored && ticks > hybridStabilizeLastTick + 20
                && ClientRiftRitualState.current().dimensionDepletion() >= 0.85F) {
            clearScreen(mc);
            aimAtScene(mc, 12.0F);
            mc.options.hideGui = false;
            dimensionDepletedHudReadyTick = ticks;
        }
        if (!dimensionDepletedGrabbed && dimensionDepletedHudReadyTick >= 0
                && ticks > dimensionDepletedHudReadyTick + 2) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.dimensionDepletion() < 0.85F || visual.phase() != RiftRitualPhase.CRITICAL) {
                if (ticks <= dimensionDepletedHudReadyTick + 44) {
                    return;
                }
                throw new IllegalStateException("[riftDepletion] expected barren critical state but phase="
                        + visual.phase() + " depletion=" + visual.dimensionDepletion());
            }
            ArsenalGraft.LOGGER.info(
                    "[riftDepletion] screenshot phase={} depletion={} band={} vessel={} threat={}",
                    visual.phase(),
                    String.format("%.2f", visual.dimensionDepletion()),
                    visual.depletionBand(),
                    String.format("%.2f", visual.vesselFill()),
                    visual.backlashThreat());
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_DEPLETED,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 4,
                    dimensionDepletedHudReadyTick + 44)) {
                return;
            }
            if (!awaitEnvironmentCoverage(mc, RiftRitualRoute.VisualSide.HYBRID,
                    RiftRitualPhase.CRITICAL, 4, 8, 0, 0,
                    dimensionDepletedHudReadyTick + 44)) {
                return;
            }
            grab(mc, "rift_dimension_depleted");
            dimensionDepletedGrabbed = true;
        }
        if (pipelineBlockedReadyTick < 0 && dimensionDepletedGrabbed && ticks > 490
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.vesselFill() < 0.90F || visual.extractionRate() < 0.85F
                    || visual.dimensionDepletion() < 0.82F) {
                if (ticks <= dimensionDepletedHudReadyTick + 70) {
                    return;
                }
                throw new IllegalStateException("[riftPipeline] expected blocked critical pipeline but extraction="
                        + visual.extractionRate() + " vessel=" + visual.vesselFill()
                        + " depletion=" + visual.dimensionDepletion());
            }
            ArsenalGraft.LOGGER.info(
                    "[riftPipeline] screenshot phase={} extraction={} vessel={} depletion={} threat={}",
                    visual.phase(),
                    String.format("%.2f", visual.extractionRate()),
                    String.format("%.2f", visual.vesselFill()),
                    String.format("%.2f", visual.dimensionDepletion()),
                    visual.backlashThreat());
            clearScreen(mc);
            aimAtScene(mc, 20.0F);
            mc.options.hideGui = true;
            pipelineBlockedReadyTick = ticks;
        }
        if (!pipelineBlockedGrabbed && pipelineBlockedReadyTick >= 0 && ticks > pipelineBlockedReadyTick + 4) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.vesselFill() < 0.90F || visual.extractionRate() < 0.85F
                    || visual.dimensionDepletion() < 0.82F) {
                throw new IllegalStateException("[riftPipeline] blocked pipeline faded before screenshot extraction="
                        + visual.extractionRate() + " vessel=" + visual.vesselFill()
                        + " depletion=" + visual.dimensionDepletion());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 7,
                    pipelineBlockedReadyTick + 28)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 5,
                    pipelineBlockedReadyTick + 28)) {
                return;
            }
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
            if (visual.extractionRate() > 0.05F || visual.altarIntegrity() > 0.24F
                    || visual.vesselFill() < 0.30F) {
                if (ticks <= 552) {
                    return;
                }
                throw new IllegalStateException("[riftInterrupt] interrupted shutdown state too weak extraction="
                        + visual.extractionRate() + " integrity=" + visual.altarIntegrity()
                        + " vessel=" + visual.vesselFill());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_INTERRUPTED,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.INTERRUPTED, 10, 552)) {
                return;
            }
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
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_RETURNING,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.RETURNING, 10,
                    returningHudReadyTick + 44)) {
                return;
            }
            if (!awaitEnvironmentCoverage(mc, RiftRitualRoute.VisualSide.HYBRID,
                    RiftRitualPhase.RETURNING, 0, 0, 8, 3,
                    returningHudReadyTick + 44)) {
                return;
            }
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
            int mobs = nearbyMobTypeCount(mc, EntityType.ZOMBIE, EntityType.SKELETON);
            if (mobs < 4 && ticks <= 715) {
                return;
            }
            if (mobs < 4) {
                throw new IllegalStateException("[riftBacklash] expected 4 overworld native attackers but found "
                        + mobs);
            }
            ArsenalGraft.LOGGER.info("[riftBacklash] overworld attackers visible={}", mobs);
            clearScreen(mc);
            aimAtScene(mc, 20.0F);
            grabWorld(mc, "rift_backlash_overworld");
            backlashOverworldGrabbed = true;
        }
        if (backlashOverworldGrabbed && !backlashModifierGrabbed && ticks > 700
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            if (!awaitBacklashModifierCoverage(mc, RiftRitualRoute.VisualSide.MECHANICAL, 716)) {
                return;
            }
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            grabWorld(mc, "rift_backlash_mechanical_modifier");
            backlashModifierGrabbed = true;
        }
        if (backlashModifierGrabbed && !altarUnderAttackGrabbed && ticks > 708
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.altarHitTicks() <= 0 && ticks <= 730) {
                return;
            }
            if (visual.altarHitTicks() <= 0) {
                throw new IllegalStateException("[riftBacklash] altar attack screenshot missing server hit pulse");
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 10, 730)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftBacklash] altar under attack hitTicks={} integrity={} threat={}",
                    visual.altarHitTicks(),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat());
            clearScreen(mc);
            aimAtScene(mc, 22.0F);
            grabWorld(mc, "rift_altar_under_attack", "rift_core_under_attack");
            altarUnderAttackGrabbed = true;
        }
        if (!backlashInterruptedGrabbed && altarUnderAttackGrabbed && ticks > 724
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.INTERRUPTED) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.altarHitTicks() <= 0 || visual.extractionRate() > 0.05F
                    || visual.altarIntegrity() > 0.24F || visual.backlashThreat() < 15) {
                if (ticks <= 752) {
                    return;
                }
                throw new IllegalStateException("[riftBacklash] interrupted screenshot missing collapse evidence hitTicks="
                        + visual.altarHitTicks() + " extraction=" + visual.extractionRate()
                        + " integrity=" + visual.altarIntegrity() + " threat=" + visual.backlashThreat());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_INTERRUPTED,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.INTERRUPTED, 10, 752)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftBacklash] screenshot phase={} hitTicks={} extraction={} integrity={} threat={} vessel={}",
                    visual.phase(),
                    visual.altarHitTicks(),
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
            if (visual.maintenanceTicks() <= 0 || visual.extractionRate() < 0.35F
                    || visual.altarIntegrity() < 0.70F || visual.backlashThreat() > 8) {
                if (ticks <= 782) {
                    return;
                }
                throw new IllegalStateException("[riftMaintain] reconnect screenshot missing maintenance recovery evidence maintenanceTicks="
                        + visual.maintenanceTicks() + " extraction=" + visual.extractionRate()
                        + " integrity=" + visual.altarIntegrity() + " threat=" + visual.backlashThreat());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 10, 782)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftMaintain] screenshot phase={} maintenanceTicks={} extraction={} integrity={} threat={} vessel={}",
                    visual.phase(),
                    visual.maintenanceTicks(),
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
            if (!awaitBacklashModifierCoverage(mc, RiftRitualRoute.VisualSide.MAGIC, 790)) {
                return;
            }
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
            if (!awaitBacklashModifierCoverage(mc, RiftRitualRoute.VisualSide.BIO, 830)) {
                return;
            }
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
            int netherMobs = nearbyMobTypeCount(mc, EntityType.ZOMBIFIED_PIGLIN,
                    EntityType.WITHER_SKELETON, EntityType.BLAZE);
            int blazes = nearbyMobTypeCount(mc, EntityType.BLAZE);
            if ((netherMobs < 4 || blazes < 1) && ticks <= 890) {
                return;
            }
            if (netherMobs < 4 || blazes < 1) {
                throw new IllegalStateException("[riftBacklash] expected nether native attackers including blaze"
                        + " but mobs=" + netherMobs + " blazes=" + blazes);
            }
            ArsenalGraft.LOGGER.info("[riftBacklash] nether attackers visible={} blazes={}",
                    netherMobs, blazes);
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
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int actualHosts = nearbyHostCount(mc);
            if ((visual.deployedHosts() != EXPECTED_RIFT_HOSTS || actualHosts != EXPECTED_RIFT_HOSTS)
                    && ticks <= 930) {
                return;
            }
            if (visual.deployedHosts() != EXPECTED_RIFT_HOSTS || actualHosts != EXPECTED_RIFT_HOSTS) {
                throw new IllegalStateException("[riftHosts] expected exactly 3 synced/visible hosts but synced="
                        + visual.deployedHosts() + " actual=" + actualHosts);
            }
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            if (!awaitHostTacticalVisualCoverage(mc, 3, 2, 1, 0,
                    MIN_HOST_TACTICAL_FEATURES, 930)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftHosts] screenshot hosts synced={} actual={} tacticalVisual={} route={} phase={} threat={}",
                    visual.deployedHosts(),
                    actualHosts,
                    RiftHostTacticalVisualValidation.globalSummary(mc.level.getGameTime()),
                    visual.route(),
                    visual.phase(),
                    visual.backlashThreat());
            grabWorld(mc, "rift_hosts_deployed");
            hostsGrabbed = true;
        }
        if (!neuralRelayGrabbed && hostsGrabbed && ticks > 912
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 12.0F);
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int relayPulses = recentRelayPulseCount(mc);
            if (relayPulses <= 0 && ticks <= 950) {
                return;
            }
            if (relayPulses <= 0) {
                throw new IllegalStateException("[riftHosts] expected a recent neural relay pulse before screenshot");
            }
            if (!awaitHostRelayVisualCoverage(mc, 1, MIN_HOST_RELAY_FEATURES, 950)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftHosts] screenshot relayPulses={} relayVisual={} hosts={} route={} phase={} threat={}",
                    relayPulses,
                    RiftHostRelayVisualValidation.globalSummary(mc.level.getGameTime()),
                    visual.deployedHosts(),
                    visual.route(),
                    visual.phase(),
                    visual.backlashThreat());
            grabWorld(mc, "rift_neural_relay_flash");
            neuralRelayGrabbed = true;
        }
        if (!vesselFullGrabbed && neuralRelayGrabbed && ticks > 930
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.vesselFill() < 0.88F && ticks <= 966) {
                return;
            }
            if (visual.vesselFill() < 0.88F) {
                throw new IllegalStateException("[riftVessel] expected full vessel before screenshot fill="
                        + visual.vesselFill());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 3, 966)) {
                return;
            }
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_full", "rift_core_full");
            mc.options.hideGui = true;
            vesselFullGrabbed = true;
        }
        if (hudReadyTick < 0 && vesselFullGrabbed && ticks > 936
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (!RiftHudLayoutValidation.warningStateReady(visual) && ticks <= 970) {
                return;
            }
            validateRiftHudLayout(mc, visual);
            ArsenalGraft.LOGGER.info(
                    "[riftHudLayout] screenshot phase={} vessel={} integrity={} threat={} depletion={}",
                    visual.phase(),
                    String.format("%.2f", visual.vesselFill()),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat(),
                    String.format("%.2f", visual.dimensionDepletion()));
            clearScreen(mc);
            mc.options.hideGui = false;
            hudReadyTick = ticks;
        }
        if (!hudGrabbed && hudReadyTick >= 0 && ticks > hudReadyTick + 2
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            validateRiftHudLayout(mc, visual);
            grab(mc, "rift_hud_warning");
            hudGrabbed = true;
        }
        if (!vesselClaimRequested && hudGrabbed && ticks > 944
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.CLAIM_AUTOSHOT_VESSEL));
            ArsenalGraft.LOGGER.info("[riftVesselClaim] requested autoshot vessel claim");
            vesselClaimRequested = true;
        }
        if (!vesselOpenedGrabbed && vesselClaimRequested && ticks > 950
                && ClientRiftRitualState.current().vesselExposure() > 0.10F) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftVesselClaim] screenshot phase={} vessel={} exposure={} threat={}",
                    visual.phase(),
                    String.format("%.2f", visual.vesselFill()),
                    String.format("%.2f", visual.vesselExposure()),
                    visual.backlashThreat());
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 4, 985)) {
                return;
            }
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_opened");
            mc.options.hideGui = false;
            vesselOpenedGrabbed = true;
        }
        if (!terminalOpened && hudGrabbed && vesselOpenedGrabbed && ticks > 975) {
            ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.RIFT);
            terminalOpened = true;
        }

        if (!soundscapeLogged && terminalOpened && ticks > 990) {
            RiftRitualSoundscape.requireAutoShotCoverage();
            soundscapeLogged = true;
        }

        if (mc.screen instanceof ArsenalTerminalScreen) {
            screenTicks++;
        } else {
            screenTicks = 0;
        }

        if (terminalOpened && !terminalStatusGrabbed && screenTicks > 35) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int actualHosts = nearbyHostCount(mc);
            if ((visual.deployedHosts() != EXPECTED_RIFT_HOSTS || actualHosts != EXPECTED_RIFT_HOSTS)
                    && screenTicks <= 90) {
                return;
            }
            if (visual.deployedHosts() != EXPECTED_RIFT_HOSTS || actualHosts != EXPECTED_RIFT_HOSTS) {
                throw new IllegalStateException("[riftGui] expected exactly 3 terminal host rows but synced="
                        + visual.deployedHosts() + " visible=" + actualHosts);
            }
            ArsenalGraft.LOGGER.info(
                    "[riftGui] terminal host rows synced={} visible={} route={} phase={} threat={}",
                    visual.deployedHosts(),
                    actualHosts,
                    visual.route(),
                    visual.phase(),
                    visual.backlashThreat());
            if (mc.screen instanceof ArsenalTerminalScreen terminal) {
                validateRiftTerminalLayout(mc, terminal, visual);
            }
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
        if (terminalClosedByGui && ticks > guiClickLastTick + 5) {
            if (mc.screen != null) {
                clearScreen(mc);
            }
            ArsenalGraft.LOGGER.info("[riftGuiClick] confirmed action=close screen={}",
                    mc.screen == null ? "none" : mc.screen.getClass().getSimpleName());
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
        mc.options.fov().set(70);
        mc.player.setYRot(0.0F);
        mc.player.setXRot(pitch);
        mc.player.yRotO = 0.0F;
        mc.player.xRotO = pitch;
    }

    private static void aimAtCoreScene(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, -12.0F);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, -12.0F);
            return;
        }
        mc.options.fov().set(60);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 target = Vec3.atCenterOf(altar).add(0.0D, 4.70D, 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void aimAtExtractionScene(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        mc.options.fov().set(58);
        mc.player.setYRot(0.0F);
        mc.player.setXRot(32.0F);
        mc.player.yRotO = 0.0F;
        mc.player.xRotO = 32.0F;
    }

    private static void grabWorld(Minecraft mc, String name, String... aliases) {
        mc.options.hideGui = true;
        grab(mc, name, aliases);
    }

    private static void grab(Minecraft mc, String name, String... aliases) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[riftAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[riftAutoShot] grabbed {}", name);
        for (String alias : aliases) {
            Screenshot.grab(mc.gameDirectory, alias + ".png", target,
                    msg -> ArsenalGraft.LOGGER.info("[riftAutoShot] {}", msg.getString()));
            ArsenalGraft.LOGGER.info("[riftAutoShot] grabbed {}", alias);
        }
    }

    private static boolean createCoreStyleSheet(Minecraft mc) {
        File dir = new File(mc.gameDirectory, "screenshots");
        File mechanicalFile = new File(dir, "rift_mechanical_core_priming.png");
        File magicFile = new File(dir, "rift_magic_core_running.png");
        File bioFile = new File(dir, "rift_bio_core_running.png");
        File hybridFile = new File(dir, "rift_hybrid_core_critical.png");
        if (!mechanicalFile.isFile() || !magicFile.isFile() || !bioFile.isFile() || !hybridFile.isFile()) {
            return false;
        }
        try {
            BufferedImage mechanical = ImageIO.read(mechanicalFile);
            BufferedImage magic = ImageIO.read(magicFile);
            BufferedImage bio = ImageIO.read(bioFile);
            BufferedImage hybrid = ImageIO.read(hybridFile);
            if (mechanical == null || magic == null || bio == null || hybrid == null) {
                return false;
            }
            RiftCoreStyleSheetValidation.Analysis analysis =
                    RiftCoreStyleSheetValidation.requireDistinctGrayscaleStyles(mechanical, magic, bio, hybrid);
            if (mc.level != null) {
                RiftCoreScaleValidation.requireDistinctGlobalSilhouettes(mc.level.getGameTime(),
                        VISUAL_COVERAGE_MAX_AGE_TICKS * 20);
            }
            BufferedImage sheet = buildCoreStyleSheet(mechanical, magic, bio, hybrid);
            ImageIO.write(sheet, "png", new File(dir, "rift_core_style_sheet.png"));
            ArsenalGraft.LOGGER.info(
                    "[riftCoreStyle] style sheet validated minGray={} minEdge={} weakest={}",
                    String.format("%.2f", analysis.minGrayDistance()),
                    String.format("%.2f", analysis.minEdgeDistance()),
                    analysis.weakestPair());
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    private static BufferedImage buildCoreStyleSheet(BufferedImage mechanical, BufferedImage magic,
                                                    BufferedImage bio, BufferedImage hybrid) {
        int tileW = 720;
        int tileH = 360;
        int gap = 8;
        BufferedImage sheet = new BufferedImage(tileW * 2 + gap, tileH * 2 + gap, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = sheet.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setColor(java.awt.Color.BLACK);
        graphics.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        drawCoreTile(graphics, mechanical, 0, 0, tileW, tileH);
        drawCoreTile(graphics, magic, tileW + gap, 0, tileW, tileH);
        drawCoreTile(graphics, bio, 0, tileH + gap, tileW, tileH);
        drawCoreTile(graphics, hybrid, tileW + gap, tileH + gap, tileW, tileH);
        graphics.dispose();
        return sheet;
    }

    private static void drawCoreTile(Graphics2D graphics, BufferedImage image, int x, int y, int w, int h) {
        double scale = Math.min((double) w / image.getWidth(), (double) h / image.getHeight());
        int drawW = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int drawH = Math.max(1, (int) Math.round(image.getHeight() * scale));
        int drawX = x + (w - drawW) / 2;
        int drawY = y + (h - drawH) / 2;
        graphics.drawImage(image, drawX, drawY, drawX + drawW, drawY + drawH,
                0, 0, image.getWidth(), image.getHeight(), null);
    }

    private static boolean awaitBacklashModifierCoverage(Minecraft mc, RiftRitualRoute.VisualSide side,
                                                         int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftBacklashVisual] cannot validate modifier coverage without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftBacklashVisuals.hasFreshModifierCoverage(side, MIN_BACKLASH_MODIFIER_MOBS, gameTime)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftBacklashVisuals.requireFreshModifierCoverage(side, MIN_BACKLASH_MODIFIER_MOBS, gameTime);
        return true;
    }

    private static boolean awaitVisualCoverage(Minecraft mc, RiftVisualCoverageValidation.Layer layer,
                                               RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                               int minFeatures, int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftVisualCoverage] cannot validate coverage without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftVisualCoverageValidation.hasFreshGlobal(layer, side, phase, minFeatures,
                gameTime, VISUAL_COVERAGE_MAX_AGE_TICKS)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftVisualCoverageValidation.requireFreshGlobal(layer, side, phase, minFeatures,
                gameTime, VISUAL_COVERAGE_MAX_AGE_TICKS);
        ArsenalGraft.LOGGER.info("[riftVisualCoverage] validated layer={} side={} phase={} minFeatures={} summary={}",
                layer, side, phase, minFeatures, RiftVisualCoverageValidation.globalSummary(gameTime));
        return true;
    }

    private static boolean awaitCoreScale(Minecraft mc, RiftRitualRoute.VisualSide side,
                                          RiftRitualPhase phase, int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftCoreScale] cannot validate core scale without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftCoreScaleValidation.hasFreshGlobal(side, phase, gameTime,
                VISUAL_COVERAGE_MAX_AGE_TICKS)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftCoreScaleValidation.requireFreshGlobal(side, phase, gameTime,
                VISUAL_COVERAGE_MAX_AGE_TICKS);
        ArsenalGraft.LOGGER.info("[riftCoreScale] validated side={} phase={}", side, phase);
        return true;
    }

    private static boolean awaitEnvironmentCoverage(Minecraft mc, RiftRitualRoute.VisualSide side,
                                                    RiftRitualPhase phase, int minTintBands,
                                                    int minFarGlints, int minReturningSeeds,
                                                    int minRestorationBands, int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftEnvironmentVisual] cannot validate coverage without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftEnvironmentVisualValidation.hasFreshGlobal(side, phase, minTintBands, minFarGlints,
                minReturningSeeds, minRestorationBands, gameTime, VISUAL_COVERAGE_MAX_AGE_TICKS)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftEnvironmentVisualValidation.requireFreshGlobal(side, phase, minTintBands, minFarGlints,
                minReturningSeeds, minRestorationBands, gameTime, VISUAL_COVERAGE_MAX_AGE_TICKS);
        ArsenalGraft.LOGGER.info(
                "[riftEnvironmentVisual] validated side={} phase={} minTintBands={} minFarGlints={} "
                        + "minReturningSeeds={} minRestorationBands={} summary={}",
                side, phase, minTintBands, minFarGlints, minReturningSeeds, minRestorationBands,
                RiftEnvironmentVisualValidation.globalSummary(gameTime));
        return true;
    }

    private static boolean awaitStrongholdStructure(int timeoutTick) {
        var structure = ClientRiftRitualState.current().structure();
        if (!structure.completeStronghold()) {
            if (ticks <= timeoutTick) {
                return false;
            }
            throw new IllegalStateException("[riftStructure] incomplete stronghold footprint="
                    + structure.footprintBlocks()
                    + " nodes=" + structure.connectedNodes()
                    + " vessel=" + structure.vesselNodes()
                    + " pipe=" + structure.pipelineNodes()
                    + " boundary=" + structure.boundaryNodes()
                    + " host=" + structure.hostDeploymentNodes()
                    + " maintenance=" + structure.maintenanceNodes()
                    + " stabilizer=" + structure.stabilizerNodes());
        }
        ArsenalGraft.LOGGER.info(
                "[riftStructure] validated footprint={} nodes={} vessel={} pipe={} boundary={} host={} maintenance={} stabilizer={}",
                structure.footprintBlocks(),
                structure.connectedNodes(),
                structure.vesselNodes(),
                structure.pipelineNodes(),
                structure.boundaryNodes(),
                structure.hostDeploymentNodes(),
                structure.maintenanceNodes(),
                structure.stabilizerNodes());
        return true;
    }

    private static boolean awaitExtractionStageVisualCoverage(Minecraft mc, RiftRitualRoute.VisualSide side,
                                                              RiftRitualPhase phase, int minMarked,
                                                              int minStripping, int minDepleted,
                                                              int minFlowFeatures, int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftExtractionStageVisual] cannot validate coverage without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftExtractionStageVisualValidation.hasFreshGlobal(side, phase, minMarked, minStripping,
                minDepleted, minFlowFeatures, gameTime, VISUAL_COVERAGE_MAX_AGE_TICKS)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftExtractionStageVisualValidation.requireFreshGlobal(side, phase, minMarked, minStripping,
                minDepleted, minFlowFeatures, gameTime, VISUAL_COVERAGE_MAX_AGE_TICKS);
        ArsenalGraft.LOGGER.info(
                "[riftExtractionStageVisual] validated side={} phase={} minMarked={} minStripping={} "
                        + "minDepleted={} minFlowFeatures={} summary={}",
                side, phase, minMarked, minStripping, minDepleted, minFlowFeatures,
                RiftExtractionStageVisualValidation.globalSummary(gameTime));
        return true;
    }

    private static boolean awaitHostRelayVisualCoverage(Minecraft mc, int minPulses,
                                                        int minFeatures, int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftHostRelayVisual] cannot validate relay coverage without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftHostRelayVisualValidation.hasFreshGlobal(minPulses, minFeatures,
                gameTime, HOST_RELAY_MAX_AGE_TICKS)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftHostRelayVisualValidation.requireFreshGlobal(minPulses, minFeatures,
                gameTime, HOST_RELAY_MAX_AGE_TICKS);
        ArsenalGraft.LOGGER.info("[riftHostRelayVisual] validated minPulses={} minFeatures={} summary={}",
                minPulses, minFeatures, RiftHostRelayVisualValidation.globalSummary(gameTime));
        return true;
    }

    private static boolean awaitHostTacticalVisualCoverage(Minecraft mc, int minDeployedHosts,
                                                           int minEngagedHosts, int minDamagedHosts,
                                                           int minMaintenanceHosts, int minFeatures,
                                                           int timeoutTick) {
        if (mc.level == null) {
            throw new IllegalStateException("[riftHostTacticalVisual] cannot validate host coverage without level");
        }
        long gameTime = mc.level.getGameTime();
        if (!RiftHostTacticalVisualValidation.hasFreshGlobal(minDeployedHosts, minEngagedHosts,
                minDamagedHosts, minMaintenanceHosts, minFeatures, gameTime, HOST_TACTICAL_MAX_AGE_TICKS)) {
            if (ticks <= timeoutTick) {
                return false;
            }
        }
        RiftHostTacticalVisualValidation.requireFreshGlobal(minDeployedHosts, minEngagedHosts,
                minDamagedHosts, minMaintenanceHosts, minFeatures, gameTime, HOST_TACTICAL_MAX_AGE_TICKS);
        ArsenalGraft.LOGGER.info(
                "[riftHostTacticalVisual] validated minDeployed={} minEngaged={} minDamaged={} "
                        + "minMaintenance={} minFeatures={} summary={}",
                minDeployedHosts, minEngagedHosts, minDamagedHosts, minMaintenanceHosts, minFeatures,
                RiftHostTacticalVisualValidation.globalSummary(gameTime));
        return true;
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
                        actionCenterY(terminal));
                guiClickStage++;
                guiClickLastTick = ticks;
            }
            case 9 -> awaitPhase("interrupt", RiftRitualPhase.INTERRUPTED);
            case 10 -> {
                clickTerminal(mc, terminal, "maintain",
                        RiftPanelLayout.centerX(RiftPanelLayout.maintainX(terminal.rightEdge())),
                        actionCenterY(terminal));
                guiClickStage++;
                guiClickLastTick = ticks;
            }
            case 11 -> awaitPhase("maintain", RiftRitualPhase.RUNNING);
            case 12 -> {
                clickTerminal(mc, terminal, "return",
                        RiftPanelLayout.centerX(RiftPanelLayout.returnX(terminal.rightEdge())),
                        actionCenterY(terminal));
                guiClickStage++;
                guiClickLastTick = ticks;
            }
            case 13 -> awaitPhase("return", RiftRitualPhase.RETURNING);
            case 14 -> {
                ArsenalGraft.LOGGER.info(
                        "[riftGuiClick] screenshot clicks route={} phase={} extraction={} integrity={} vessel={} hosts={} governor={}",
                        state.route(),
                        state.phase(),
                        String.format("%.2f", state.extractionRate()),
                        String.format("%.2f", state.altarIntegrity()),
                        String.format("%.2f", state.vesselFill()),
                        state.deployedHosts(),
                        String.format("%.2f", state.governorStability()));
                validateRiftTerminalLayout(mc, terminal, ClientRiftRitualState.visual(mc, 0.0F));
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
                "[riftGuiClick] confirmed action={} route={} phase={} extraction={} integrity={} hosts={} governor={}",
                action,
                state.route(),
                state.phase(),
                String.format("%.2f", state.extractionRate()),
                String.format("%.2f", state.altarIntegrity()),
                state.deployedHosts(),
                String.format("%.2f", state.governorStability()));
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
                "[riftGuiClick] confirmed action={} route={} phase={} extraction={} integrity={} vessel={} hosts={} governor={}",
                action,
                state.route(),
                state.phase(),
                String.format("%.2f", state.extractionRate()),
                String.format("%.2f", state.altarIntegrity()),
                String.format("%.2f", state.vesselFill()),
                state.deployedHosts(),
                String.format("%.2f", state.governorStability()));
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
                "[riftGuiClick] clicked action={} x={} y={} handled={} route={} phase={} hosts={} governor={}",
                action,
                x,
                y,
                handled,
                state.route(),
                state.phase(),
                state.deployedHosts(),
                String.format("%.2f", state.governorStability()));
    }

    private static void validateRiftTerminalLayout(Minecraft mc, ArsenalTerminalScreen terminal,
                                                   RiftRitualVisualState visual) {
        RiftPanelLayoutValidation.requireTerminalGeometry(terminal.leftPos(), terminal.footerY());
        List<RiftPanelLayoutValidation.TextFit> fits = new ArrayList<>();
        int tabW = RiftPanelLayout.tabWidth();
        addFit(mc, fits, "tab_overview", tabW, Component.translatable("gui.arsenalgraft.tab_overview"));
        addFit(mc, fits, "tab_catalog", tabW, Component.translatable("gui.arsenalgraft.tab_catalog"));
        addFit(mc, fits, "tab_hosts", tabW, Component.translatable("gui.arsenalgraft.tab_hosts"));
        addFit(mc, fits, "tab_rift", tabW, Component.translatable("gui.arsenalgraft.tab_rift"));
        addFit(mc, fits, "tab_mechanical", tabW, Component.translatable("gui.arsenalgraft.tab_mechanical"));
        addFit(mc, fits, "tab_magic", tabW, Component.translatable("gui.arsenalgraft.tab_magic"));
        addFit(mc, fits, "start_mechanical", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_start_mechanical"));
        addFit(mc, fits, "start_magic", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_start_magic"));
        addFit(mc, fits, "start_bio", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_start_bio"));
        addFit(mc, fits, "start_hybrid", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_start_hybrid"));
        addFit(mc, fits, "interrupt", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_interrupt"));
        addFit(mc, fits, "stabilize", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_stabilize"));
        addFit(mc, fits, "maintain", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_maintain"));
        addFit(mc, fits, "return", RiftPanelLayout.BUTTON_W,
                Component.translatable("gui.arsenalgraft.rift_return"));
        addFit(mc, fits, "close", RiftPanelLayout.CLOSE_W,
                Component.translatable("gui.arsenalgraft.close"));

        int statusW = RiftPanelLayout.STATUS_COLUMN_W;
        int rightW = RiftPanelLayout.rightColumnW(RiftPanelLayout.contentW());
        int cardTextW = rightW - 14;
        addFit(mc, fits, "status_title", statusW, Component.translatable("gui.arsenalgraft.rift_status"));
        addFit(mc, fits, "dimension", statusW, Component.translatable("gui.arsenalgraft.rift_dimension",
                Component.literal(visual.dimensionKey().toString())));
        addFit(mc, fits, "route", statusW, Component.translatable("gui.arsenalgraft.rift_route",
                Component.translatable("gui.arsenalgraft.rift_route_" + visual.route().id())));
        addFit(mc, fits, "phase", statusW, Component.translatable("gui.arsenalgraft.rift_phase",
                Component.translatable("gui.arsenalgraft.rift_phase_" + visual.phase().id())));
        addFit(mc, fits, "integrity", statusW, Component.translatable("gui.arsenalgraft.rift_integrity",
                percent(visual.altarIntegrity())));
        addFit(mc, fits, "extraction", rightW, Component.translatable("gui.arsenalgraft.rift_extraction",
                percent(visual.extractionRate())));
        addFit(mc, fits, "vessel", rightW, Component.translatable("gui.arsenalgraft.rift_vessel",
                percent(visual.vesselFill())));
        addFit(mc, fits, "depletion", rightW, Component.translatable("gui.arsenalgraft.rift_depletion",
                Component.translatable(visual.depletionBand().translationKey()),
                percent(visual.dimensionDepletion())));
        addFit(mc, fits, "threat", cardTextW, Component.translatable("gui.arsenalgraft.rift_threat",
                visual.backlashThreat()));
        addFit(mc, fits, "hosts", cardTextW, Component.translatable("gui.arsenalgraft.rift_hosts",
                visual.deployedHosts()));
        Component linkState = Component.translatable(visual.deployedHosts() > 0
                ? "gui.arsenalgraft.rift_host_link_active"
                : "gui.arsenalgraft.rift_host_link_inactive");
        addFit(mc, fits, "host_link", cardTextW, Component.translatable("gui.arsenalgraft.rift_host_link",
                linkState));
        List<BodyHostEntity> hosts = nearbyHosts(mc).stream()
                .sorted(Comparator.comparingDouble(host -> host.distanceToSqr(mc.player)))
                .limit(RiftPanelLayout.HOST_ROWS_VISIBLE)
                .toList();
        for (int i = 0; i < hosts.size(); i++) {
            BodyHostEntity host = hosts.get(i);
            Component name = Component.translatable(RiftPanelLayout.hostShortNameKey(
                    host.bodyHostSpec().entityId()));
            Component mode = Component.translatable(host.hasRecentNeuralRelayPulse()
                    ? "gui.arsenalgraft.rift_host_relay_short"
                    : "gui.arsenalgraft.rift_host_autonomous_short");
            addFit(mc, fits, "host_row_" + i, cardTextW,
                    Component.translatable("gui.arsenalgraft.rift_host_row",
                            i + 1, name, percent(hostHealth(host)), mode));
        }
        RiftPanelLayoutValidation.requireTextFits(fits);
        ArsenalGraft.LOGGER.info("[riftGuiLayout] validated fits={} statusW={} rightW={} cardTextW={}",
                fits.size(), statusW, rightW, cardTextW);
    }

    private static void validateRiftHudLayout(Minecraft mc, RiftRitualVisualState visual) {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        RiftHudLayoutValidation.requireWarningState(visual);
        RiftHudLayoutValidation.requireHudGeometry(screenW, screenH);
        List<RiftHudLayoutValidation.TextFit> fits = RiftHudLayoutValidation.currentTextFits(mc.font, visual);
        RiftHudLayoutValidation.requireTextFits(fits);
        ArsenalGraft.LOGGER.info("[riftHudLayout] validated fits={} screen={}x{}",
                fits.size(), screenW, screenH);
    }

    private static void addFit(Minecraft mc, List<RiftPanelLayoutValidation.TextFit> fits,
                               String label, int maxWidth, Component text) {
        fits.add(new RiftPanelLayoutValidation.TextFit(label, mc.font.width(text), maxWidth));
    }

    private static int footerCenterY(ArsenalTerminalScreen terminal) {
        return terminal.footerY() + ArsenalScreenStyle.BUTTON_H / 2;
    }

    private static int actionCenterY(ArsenalTerminalScreen terminal) {
        return RiftPanelLayout.actionY(terminal.footerY()) + ArsenalScreenStyle.BUTTON_H / 2;
    }

    private static RiftRitualStateSnapshot snapshot() {
        var state = ClientRiftRitualState.current();
        return new RiftRitualStateSnapshot(state.route(), state.phase(), state.extractionRate(),
                state.altarIntegrity(), state.vesselFill(), state.vesselExposure(),
                state.governorStability(), state.deployedHosts());
    }

    private static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }

    private static float hostHealth(BodyHostEntity host) {
        float max = host.getMaxHealth();
        return max <= 0.0F ? 0.0F : host.getHealth() / max;
    }

    private static int nearbyHostCount(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            return 0;
        }
        return nearbyHosts(mc).size();
    }

    private static int recentRelayPulseCount(Minecraft mc) {
        int count = 0;
        for (BodyHostEntity host : nearbyHosts(mc)) {
            if (host.hasRecentNeuralRelayPulse()) {
                count++;
            }
        }
        return count;
    }

    private static java.util.List<BodyHostEntity> nearbyHosts(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            return java.util.List.of();
        }
        AABB area = AABB.ofSize(mc.player.position(), 128.0D, 32.0D, 128.0D);
        return mc.level.getEntitiesOfClass(BodyHostEntity.class, area,
                host -> host.isAlive() && !host.isRemoved());
    }

    private static int nearbyMobTypeCount(Minecraft mc, EntityType<?>... types) {
        if (mc.level == null || mc.player == null) {
            return 0;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            return 0;
        }
        AABB area = AABB.ofSize(Vec3.atCenterOf(altar), 32.0D, 16.0D, 32.0D);
        return mc.level.getEntitiesOfClass(Mob.class, area,
                mob -> mob.isAlive() && matchesAnyType(mob, types)).size();
    }

    private static boolean matchesAnyType(Mob mob, EntityType<?>[] types) {
        for (EntityType<?> type : types) {
            if (mob.getType() == type) {
                return true;
            }
        }
        return false;
    }

    private static void useLinkedVessel(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.gameMode == null) {
            throw new IllegalStateException("[riftVesselClaim] cannot use vessel without client player/game mode");
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            throw new IllegalStateException("[riftVesselClaim] cannot find linked altar");
        }
        BlockPos vessel = altar.east(2);
        if (!mc.level.getBlockState(vessel).is(ArsenalBlocks.RIFT_VESSEL.get())) {
            throw new IllegalStateException("[riftVesselClaim] expected rift vessel at " + vessel);
        }
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(vessel), Direction.UP, vessel, false);
        var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        ArsenalGraft.LOGGER.info("[riftVesselClaim] client used vessel pos={} result={}", vessel, result);
        if (!result.consumesAction()) {
            throw new IllegalStateException("[riftVesselClaim] vessel block use was not consumed: " + result);
        }
    }

    private static void captureOptions(Minecraft mc) {
        if (optionSnapshot != null) {
            return;
        }
        optionSnapshot = new OptionSnapshot(mc.options.hideGui, mc.options.gamma().get(),
                mc.options.fov().get());
    }

    private static void finish(Minecraft mc) {
        done = true;
        if (optionSnapshot != null) {
            mc.options.hideGui = optionSnapshot.hideGui();
            mc.options.gamma().set(optionSnapshot.gamma());
            mc.options.fov().set(optionSnapshot.fov());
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
        BlockPos expected = center.offset(AUTOSHOT_ALTAR_X_OFFSET, 0, AUTOSHOT_ALTAR_Z_OFFSET);
        if (level.getBlockState(expected).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            cachedAltar = expected;
            return expected;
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

    private record OptionSnapshot(boolean hideGui, double gamma, int fov) {
    }

    private record RiftRitualStateSnapshot(RiftRitualRoute route, RiftRitualPhase phase,
                                           float extractionRate, float altarIntegrity, float vesselFill,
                                           float vesselExposure, float governorStability, int deployedHosts) {
    }
}
