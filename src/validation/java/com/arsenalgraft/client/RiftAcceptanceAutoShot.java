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
import com.arsenalgraft.rift.RiftDebugPreviewState;
import com.arsenalgraft.rift.RiftRitualBlockExtraction;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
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
    private static final boolean RIFT_AUTOSHOT_ENABLED = Boolean.getBoolean("arsenalgraft.riftAutoShot");
    private static final boolean MECHANICAL_CORE_VISUAL_ENABLED =
            Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot");
    private static final boolean MAGIC_CORE_VISUAL_ENABLED =
            Boolean.getBoolean("arsenalgraft.magicCoreVisualShot");
    private static final String MODULAR_RESOURCE_PREVIEW =
            System.getProperty("arsenalgraft.modularResourcePreview", "");
    private static final boolean MODULAR_PREVIEW_ENABLED = !MODULAR_RESOURCE_PREVIEW.isBlank();
    private static final boolean ENABLED = RIFT_AUTOSHOT_ENABLED
            || MECHANICAL_CORE_VISUAL_ENABLED
            || MAGIC_CORE_VISUAL_ENABLED
            || MODULAR_PREVIEW_ENABLED;

    /**
     * 验收录制是否启用。事实源在 {@link com.arsenalgraft.client.rift.RiftVisualValidationSwitch},
     * 渲染器直接读那一份;这里保留同名入口,保证脚手架自身与渲染器判定完全一致。
     */
    public static boolean validationRecordingEnabled() {
        return com.arsenalgraft.client.rift.RiftVisualValidationSwitch.recordingEnabled();
    }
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
    private static boolean altarScaleGrabbed = false;
    private static int altarDetailReadyTick = -1;
    private static boolean altarGrabbed = false;
    private static boolean vesselEmptyGrabbed = false;
    private static boolean vesselFillingGrabbed = false;
    private static boolean vesselFullGrabbed = false;
    private static boolean extractionNearGrabbed = false;
    private static boolean extractionMediumGrabbed = false;
    private static boolean magicStarted = false;
    private static int magicDetailReadyTick = -1;
    private static boolean magicRunningGrabbed = false;
    private static boolean magicFillingGrabbed = false;
    private static boolean magicFullRequested = false;
    private static int magicFullReadyTick = -1;
    private static boolean magicFullGrabbed = false;
    private static boolean magicAttackPulseRequested = false;
    private static int magicUnderAttackReadyTick = -1;
    private static boolean magicUnderAttackGrabbed = false;
    private static boolean bioStarted = false;
    private static int bioDetailReadyTick = -1;
    private static boolean bioRunningGrabbed = false;
    private static boolean hybridStarted = false;
    private static boolean hybridCritical = false;
    private static int hybridDetailReadyTick = -1;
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
    private static int interruptedReadyTick = -1;
    private static boolean returningRequested = false;
    private static int returningHudReadyTick = -1;
    private static boolean returningGrabbed = false;
    private static boolean mechanicalRestarted = false;
    private static boolean backlashPrepared = false;
    private static int backlashPreparedTick = -1;
    // 各瞬态场景的 latch:等待窗口从"请求发出/前置完成"的实际帧起算,而不是绝对帧号——
    // 绝对帧号在流程变长或软件渲染高帧率下会把异步同步(服务端生成/相位翻转)的窗口压成零。
    private static int backlashModifierGrabbedTick = -1;
    private static int altarUnderAttackGrabbedTick = -1;
    private static int backlashMaintainRequestedTick = -1;
    private static int magicBacklashCriticalTick = -1;
    private static int bioBacklashCriticalTick = -1;
    private static int netherBacklashPreparedTick = -1;
    private static int hostScenePreparedTick = -1;
    private static int hostsGrabbedTick = -1;
    private static int neuralRelayGrabbedTick = -1;
    private static int vesselFullGrabbedTick = -1;
    private static int vesselClaimRequestedTick = -1;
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
    private static int mechanicalVisualStage = 0;
    private static int mechanicalVisualReadyTick = -1;
    private static boolean mechanicalVisualOutputsCleared = false;
    private static int magicVisualStage = 0;
    private static int magicVisualReadyTick = -1;
    private static boolean magicVisualOutputsCleared = false;
    private static int modularVisualStage = 0;
    private static int modularVisualReadyTick = -1;
    private static boolean modularOutputsCleared = false;
    private static boolean done = false;
    private static OptionSnapshot optionSnapshot = null;
    private static int waitingForWorldTicks = 0;
    private static boolean requestedWorldOpen = false;
    private static BlockPos cachedAltar = null;
    private static String lastCapturedScene = "none";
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
                openOrCreateAutoShotWorld(mc);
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

        if (MECHANICAL_CORE_VISUAL_ENABLED && MAGIC_CORE_VISUAL_ENABLED) {
            throw new IllegalStateException(
                    "[riftCoreVisualShot] mechanical and magic visual shots are mutually exclusive");
        }
        if (MODULAR_PREVIEW_ENABLED && (MECHANICAL_CORE_VISUAL_ENABLED || MAGIC_CORE_VISUAL_ENABLED)) {
            throw new IllegalStateException(
                    "[riftCoreVisualShot] modular resource preview is mutually exclusive with mechanical/magic visual shots");
        }
        if (RIFT_AUTOSHOT_ENABLED && (MECHANICAL_CORE_VISUAL_ENABLED || MAGIC_CORE_VISUAL_ENABLED || MODULAR_PREVIEW_ENABLED)) {
            throw new IllegalStateException(
                    "[riftCoreVisualShot] focused core visual shots must not run the full rift auto-shot flow");
        }
        if (ticks == 5 && mc.player.connection != null) {
            mc.options.hideGui = true;
            mc.options.gamma().set(1.0);
            mc.player.setYRot(0.0F);
            mc.player.setXRot(18.0F);
        }
        if (MECHANICAL_CORE_VISUAL_ENABLED) {
            runMechanicalCoreVisualShot(mc);
            return;
        }
        if (MAGIC_CORE_VISUAL_ENABLED) {
            runMagicCoreVisualShot(mc);
            return;
        }
        if (MODULAR_PREVIEW_ENABLED) {
            runModularResourcePreviewShot(mc);
            return;
        }
        if (!scenePrepared && ticks > 12) {
            sendRiftCommand(mc, "arsenal rift prepare mechanical");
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
        if (!altarScaleGrabbed && started && ticks > 78) {
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 14, 112)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.MECHANICAL,
                    RiftRitualPhase.PRIMING, 112)) {
                return;
            }
            clearScreen(mc);
            aimAtCoreScene(mc);
            grabWorld(mc, "rift_core_visual_presence");
            altarScaleGrabbed = true;
            altarDetailReadyTick = ticks;
        }
        if (!altarGrabbed && altarScaleGrabbed && started && ticks > altarDetailReadyTick + 2
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.PRIMING) {
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 14, 126)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.MECHANICAL,
                    RiftRitualPhase.PRIMING, 126)) {
                return;
            }
            if (altarDetailReadyTick >= 0 && ticks <= altarDetailReadyTick + 4) {
                clearScreen(mc);
                aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.MECHANICAL);
                return;
            }
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.MECHANICAL,
                    "rift_mechanical_priming", "rift_mechanical_core_priming");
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
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 13, 295)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.MAGIC,
                    RiftRitualPhase.RUNNING, 295)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 4, 295)) {
                return;
            }
            if (magicDetailReadyTick < 0) {
                clearScreen(mc);
                aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.MAGIC);
                magicDetailReadyTick = ticks;
                return;
            }
            if (ticks <= magicDetailReadyTick + 2) {
                return;
            }
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.MAGIC,
                    "rift_magic_running", "rift_magic_core_running");
            magicRunningGrabbed = true;
        }
        if (!magicFillingGrabbed && magicRunningGrabbed
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.vesselFill() < 0.30F && ticks <= 340) {
                return;
            }
            if (visual.vesselFill() < 0.30F) {
                throw new IllegalStateException("[riftMagicCore] filling screenshot missing capacity evidence fill="
                        + visual.vesselFill());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 13, 340)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 4, 340)) {
                return;
            }
            ArsenalGraft.LOGGER.info("[riftMagicCore] screenshot filling fill={} extraction={} phaseTicks={}",
                    String.format("%.2f", visual.vesselFill()),
                    String.format("%.2f", visual.extractionRate()),
                    visual.phaseTicks());
            clearScreen(mc);
            aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.MAGIC);
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.MAGIC,
                    "rift_magic_core_filling", "rift_core_filling");
            magicFillingGrabbed = true;
        }
        if (!magicFullRequested && magicFillingGrabbed
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            sendRiftCommand(mc, "arsenal rift phase critical");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested magic full-state critical snapshot");
            magicFullRequested = true;
            magicFullReadyTick = ticks;
            clearScreen(mc);
            aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.MAGIC);
        }
        if (!magicFullGrabbed && magicFullRequested
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            int timeoutTick = Math.max(330, magicFullReadyTick + 70);
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.vesselFill() < 0.90F && ticks <= timeoutTick) {
                return;
            }
            if (visual.vesselFill() < 0.90F) {
                throw new IllegalStateException("[riftMagicCore] full screenshot missing full capacity evidence fill="
                        + visual.vesselFill());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.CRITICAL, 13, timeoutTick)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.MAGIC,
                    RiftRitualPhase.CRITICAL, timeoutTick)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.CRITICAL, 5, timeoutTick)) {
                return;
            }
            if (magicFullReadyTick >= 0 && ticks <= magicFullReadyTick + 2) {
                return;
            }
            ArsenalGraft.LOGGER.info("[riftMagicCore] screenshot full fill={} extraction={} threat={}",
                    String.format("%.2f", visual.vesselFill()),
                    String.format("%.2f", visual.extractionRate()),
                    visual.backlashThreat());
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.MAGIC,
                    "rift_magic_core_full", "rift_core_full");
            magicFullGrabbed = true;
        }
        if (!magicAttackPulseRequested && magicFullGrabbed
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            sendRiftCommand(mc, "arsenal rift force-backlash");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested magic under-attack validation pulse");
            magicAttackPulseRequested = true;
            magicUnderAttackReadyTick = ticks;
            clearScreen(mc);
            aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.MAGIC);
        }
        if (!magicUnderAttackGrabbed && magicAttackPulseRequested
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            int timeoutTick = Math.max(350, magicUnderAttackReadyTick + 70);
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.altarHitTicks() <= 0 && ticks <= timeoutTick) {
                return;
            }
            if (visual.altarHitTicks() <= 0) {
                throw new IllegalStateException("[riftMagicCore] under-attack screenshot missing hit pulse");
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                    RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.CRITICAL, 10, timeoutTick)) {
                return;
            }
            if (magicUnderAttackReadyTick >= 0 && ticks <= magicUnderAttackReadyTick + 2) {
                return;
            }
            ArsenalGraft.LOGGER.info("[riftMagicCore] screenshot underAttack hitTicks={} integrity={} threat={}",
                    visual.altarHitTicks(),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat());
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.MAGIC,
                    "rift_magic_core_under_attack", "rift_core_under_attack");
            magicUnderAttackGrabbed = true;
        }
        if (!bioStarted && magicUnderAttackGrabbed && ticks > 270) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_SURVIVAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested bio rift ritual");
            bioStarted = true;
            bioDetailReadyTick = ticks;
            clearScreen(mc);
            aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.BIO);
        }
        if (!bioRunningGrabbed && bioStarted && ticks > 340
                && ClientRiftRitualState.current().route() == RiftRitualRoute.SURVIVAL
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            int timeoutTick = Math.max(380, bioDetailReadyTick + 130);
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.RUNNING, 12, timeoutTick)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.BIO,
                    RiftRitualPhase.RUNNING, timeoutTick)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.RUNNING, 4, timeoutTick)) {
                return;
            }
            if (ticks <= bioDetailReadyTick + 2) {
                return;
            }
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.BIO,
                    "rift_bio_running", "rift_bio_core_running");
            bioRunningGrabbed = true;
        }
        if (!hybridStarted && bioRunningGrabbed && ticks > 355) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_HYBRID));
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested hybrid rift ritual");
            hybridStarted = true;
            hybridDetailReadyTick = ticks;
            clearScreen(mc);
            aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.HYBRID);
        }
        if (!hybridCritical && hybridStarted && ticks > 430
                && ClientRiftRitualState.current().route() == RiftRitualRoute.HYBRID
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            sendRiftCommand(mc, "arsenal rift phase critical");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested hybrid critical rift phase");
            hybridCritical = true;
        }
        if (!hybridCriticalGrabbed && hybridCritical && ticks > 455
                && ClientRiftRitualState.current().route() == RiftRitualRoute.HYBRID
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            int timeoutTick = Math.max(492, hybridDetailReadyTick + 150);
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 18, timeoutTick)
                    || !awaitCoreScale(mc, RiftRitualRoute.VisualSide.HYBRID,
                    RiftRitualPhase.CRITICAL, timeoutTick)
                    || !awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL, 5, timeoutTick)) {
                return;
            }
            if (ticks <= hybridDetailReadyTick + 2) {
                return;
            }
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.HYBRID,
                    "rift_hybrid_critical", "rift_hybrid_core_critical");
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
            sendRiftCommand(mc, "arsenal rift prepare hybrid_stabilizer");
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
            aimAtCoreDetailScene(mc, RiftRitualRoute.VisualSide.HYBRID);
            mc.options.hideGui = true;
            hybridStabilizedReadyTick = ticks;
            hybridStabilizeLastTick = ticks;
        }
        if (!hybridStabilizedGrabbed && hybridStabilizedReadyTick >= 0
                && ticks > hybridStabilizedReadyTick + 4) {
            grabCoreDetail(mc, RiftRitualRoute.VisualSide.HYBRID, "rift_hybrid_stabilized");
            hybridStabilizedGrabbed = true;
            hybridStabilizeLastTick = ticks;
        }
        if (!hybridCriticalRestored && hybridStabilizedGrabbed && ticks > hybridStabilizeLastTick + 14) {
            sendRiftCommand(mc, "arsenal rift phase critical");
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
            // INTERRUPTED 是瞬时相位:相位同步到客户端后才开始计时,给渲染器留出产出
            // EXTRACTION_INTERRUPTED 覆盖的帧窗口。绝对帧号死线在流程变长后会把等待窗口
            // 压成零(请求下一帧即超时崩溃),RETURNING 段的 readyTick latch 是同款先例。
            if (interruptedReadyTick < 0) {
                interruptedReadyTick = ticks;
            }
            int interruptedDeadline = Math.max(552, interruptedReadyTick + 42);
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (visual.extractionRate() > 0.05F || visual.altarIntegrity() > 0.24F
                    || visual.vesselFill() < 0.30F) {
                if (ticks <= interruptedDeadline) {
                    return;
                }
                throw new IllegalStateException("[riftInterrupt] interrupted shutdown state too weak extraction="
                        + visual.extractionRate() + " integrity=" + visual.altarIntegrity()
                        + " vessel=" + visual.vesselFill());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_INTERRUPTED,
                    RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.INTERRUPTED, 10, interruptedDeadline)) {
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
        if (!mechanicalRestarted && returningGrabbed && ticks > 570
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.INACTIVE) {
            AutoShotSupport.check("riftAutoShot", "return_completed_before_restart", true,
                    "服务端归还账本已清空并同步 INACTIVE 后才重开");
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
            ArsenalGraft.LOGGER.info("[riftAutoShot] restored mechanical rift ritual for backlash validation");
            mechanicalRestarted = true;
        }
        if (!critical && mechanicalRestarted && ticks > 650
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MECHANICAL
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            sendRiftCommand(mc, "arsenal rift phase critical");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested critical rift phase");
            critical = true;
        }
        if (!backlashPrepared && critical && ticks > 670
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            sendRiftCommand(mc, "arsenal rift prepare backlash");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested overworld backlash scene");
            backlashPrepared = true;
            backlashPreparedTick = ticks;
        }
        if (backlashPrepared && !backlashOverworldGrabbed && ticks > backlashPreparedTick + 10) {
            // 从请求发出起算等待窗口:服务端生成怪 + 实体同步回客户端要若干 tick,固定帧号窗口
            // 在流程变长/软件渲染高帧率下会被压成零(请求后立刻超时崩溃)。
            int backlashDeadline = Math.max(715, backlashPreparedTick + 60);
            int mobs = nearbyMobTypeCount(mc, EntityType.ZOMBIE, EntityType.SKELETON);
            if (mobs < 4 && ticks <= backlashDeadline) {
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
            if (!awaitBacklashModifierCoverage(mc, RiftRitualRoute.VisualSide.MECHANICAL,
                    Math.max(716, backlashPreparedTick + 80))) {
                return;
            }
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            grabWorld(mc, "rift_backlash_mechanical_modifier");
            backlashModifierGrabbed = true;
            backlashModifierGrabbedTick = ticks;
        }
        if (backlashModifierGrabbed && !altarUnderAttackGrabbed && ticks > backlashModifierGrabbedTick + 4
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int underAttackDeadline = Math.max(730, backlashModifierGrabbedTick + 30);
            if (visual.altarHitTicks() <= 0 && ticks <= underAttackDeadline) {
                return;
            }
            if (visual.altarHitTicks() <= 0) {
                throw new IllegalStateException("[riftBacklash] altar attack screenshot missing server hit pulse");
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 10, underAttackDeadline)) {
                return;
            }
            ArsenalGraft.LOGGER.info(
                    "[riftBacklash] altar under attack hitTicks={} integrity={} threat={}",
                    visual.altarHitTicks(),
                    String.format("%.2f", visual.altarIntegrity()),
                    visual.backlashThreat());
            clearScreen(mc);
            aimAtScene(mc, 22.0F);
            grabWorld(mc, "rift_altar_under_attack", "rift_mechanical_core_under_attack");
            altarUnderAttackGrabbed = true;
            altarUnderAttackGrabbedTick = ticks;
        }
        if (!backlashInterruptedGrabbed && altarUnderAttackGrabbed
                && ticks > altarUnderAttackGrabbedTick + 4
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.INTERRUPTED) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int backlashInterruptDeadline = Math.max(752, altarUnderAttackGrabbedTick + 45);
            if (visual.altarHitTicks() <= 0 || visual.extractionRate() > 0.05F
                    || visual.altarIntegrity() > 0.24F || visual.backlashThreat() < 15) {
                if (ticks <= backlashInterruptDeadline) {
                    return;
                }
                throw new IllegalStateException("[riftBacklash] interrupted screenshot missing collapse evidence hitTicks="
                        + visual.altarHitTicks() + " extraction=" + visual.extractionRate()
                        + " integrity=" + visual.altarIntegrity() + " threat=" + visual.backlashThreat());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.EXTRACTION_INTERRUPTED,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.INTERRUPTED, 10,
                    backlashInterruptDeadline)) {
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
            backlashMaintainRequestedTick = ticks;
        }
        if (!maintainedReconnectGrabbed && backlashMaintainRequested
                && ticks > backlashMaintainRequestedTick + 10
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.RUNNING) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int maintainDeadline = Math.max(782, backlashMaintainRequestedTick + 50);
            if (visual.maintenanceTicks() <= 0 || visual.extractionRate() < 0.35F
                    || visual.altarIntegrity() < 0.70F || visual.backlashThreat() > 8) {
                if (ticks <= maintainDeadline) {
                    return;
                }
                throw new IllegalStateException("[riftMaintain] reconnect screenshot missing maintenance recovery evidence maintenanceTicks="
                        + visual.maintenanceTicks() + " extraction=" + visual.extractionRate()
                        + " integrity=" + visual.altarIntegrity() + " threat=" + visual.backlashThreat());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 10, maintainDeadline)) {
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
            sendRiftCommand(mc, "arsenal rift phase critical");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested magic backlash critical phase");
            magicBacklashCritical = true;
            magicBacklashCriticalTick = ticks;
        }
        if (!magicBacklashGrabbed && magicBacklashCritical && ticks > magicBacklashCriticalTick + 8
                && ClientRiftRitualState.current().route() == RiftRitualRoute.MAGIC
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            if (!awaitBacklashModifierCoverage(mc, RiftRitualRoute.VisualSide.MAGIC,
                    Math.max(790, magicBacklashCriticalTick + 48))) {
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
            sendRiftCommand(mc, "arsenal rift phase critical");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested bio backlash critical phase");
            bioBacklashCritical = true;
            bioBacklashCriticalTick = ticks;
        }
        if (!bioBacklashGrabbed && bioBacklashCritical && ticks > bioBacklashCriticalTick + 8
                && ClientRiftRitualState.current().route() == RiftRitualRoute.SURVIVAL
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            if (!awaitBacklashModifierCoverage(mc, RiftRitualRoute.VisualSide.BIO,
                    Math.max(830, bioBacklashCriticalTick + 48))) {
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
            sendRiftCommand(mc, "arsenal rift phase critical");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested final mechanical critical phase");
            finalCritical = true;
        }
        if (!netherBacklashPrepared && finalCritical && ticks > 840
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            sendRiftCommand(mc, "arsenal rift prepare nether_backlash");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested nether backlash scene");
            netherBacklashPrepared = true;
            netherBacklashPreparedTick = ticks;
        }
        if (!netherBacklashGrabbed && netherBacklashPrepared
                && ticks > netherBacklashPreparedTick + 10
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            int netherDeadline = Math.max(890, netherBacklashPreparedTick + 60);
            int netherMobs = nearbyMobTypeCount(mc, EntityType.ZOMBIFIED_PIGLIN,
                    EntityType.WITHER_SKELETON, EntityType.BLAZE);
            int blazes = nearbyMobTypeCount(mc, EntityType.BLAZE);
            if ((netherMobs < 4 || blazes < 1) && ticks <= netherDeadline) {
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
            sendRiftCommand(mc, "arsenal rift prepare host_relay");
            ArsenalGraft.LOGGER.info("[riftAutoShot] requested host relay scene");
            hostScenePrepared = true;
            hostScenePreparedTick = ticks;
        }
        if (!hostsGrabbed && hostScenePrepared && ticks > hostScenePreparedTick + 10
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int hostsDeadline = Math.max(930, hostScenePreparedTick + 55);
            int actualHosts = nearbyHostCount(mc);
            if ((visual.deployedHosts() != EXPECTED_RIFT_HOSTS || actualHosts != EXPECTED_RIFT_HOSTS)
                    && ticks <= hostsDeadline) {
                return;
            }
            if (visual.deployedHosts() != EXPECTED_RIFT_HOSTS || actualHosts != EXPECTED_RIFT_HOSTS) {
                throw new IllegalStateException("[riftHosts] expected exactly 3 synced/visible hosts but synced="
                        + visual.deployedHosts() + " actual=" + actualHosts);
            }
            clearScreen(mc);
            aimAtScene(mc, 14.0F);
            if (!awaitHostTacticalVisualCoverage(mc, 3, 2, 1, 0,
                    MIN_HOST_TACTICAL_FEATURES, hostsDeadline)) {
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
            hostsGrabbedTick = ticks;
        }
        if (!neuralRelayGrabbed && hostsGrabbed && ticks > hostsGrabbedTick + 4
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            clearScreen(mc);
            aimAtScene(mc, 12.0F);
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int relayDeadline = Math.max(950, hostsGrabbedTick + 38);
            int relayPulses = recentRelayPulseCount(mc);
            if (relayPulses <= 0 && ticks <= relayDeadline) {
                return;
            }
            if (relayPulses <= 0) {
                throw new IllegalStateException("[riftHosts] expected a recent neural relay pulse before screenshot");
            }
            if (!awaitHostRelayVisualCoverage(mc, 1, MIN_HOST_RELAY_FEATURES, relayDeadline)) {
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
            neuralRelayGrabbedTick = ticks;
        }
        if (!vesselFullGrabbed && neuralRelayGrabbed && ticks > neuralRelayGrabbedTick + 4
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            int vesselDeadline = Math.max(966, neuralRelayGrabbedTick + 36);
            if (visual.vesselFill() < 0.88F && ticks <= vesselDeadline) {
                return;
            }
            if (visual.vesselFill() < 0.88F) {
                throw new IllegalStateException("[riftVessel] expected full vessel before screenshot fill="
                        + visual.vesselFill());
            }
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 3, vesselDeadline)) {
                return;
            }
            clearScreen(mc);
            aimAtScene(mc);
            grabWorld(mc, "rift_vessel_full", "rift_mechanical_core_full");
            mc.options.hideGui = true;
            vesselFullGrabbed = true;
            vesselFullGrabbedTick = ticks;
        }
        if (hudReadyTick < 0 && vesselFullGrabbed && ticks > vesselFullGrabbedTick + 4
                && ClientRiftRitualState.current().phase() == RiftRitualPhase.CRITICAL) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            if (!RiftHudLayoutValidation.warningStateReady(visual)
                    && ticks <= Math.max(970, vesselFullGrabbedTick + 34)) {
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
            sendRiftCommand(mc, "arsenal rift claim-vessel");
            ArsenalGraft.LOGGER.info("[riftVesselClaim] requested autoshot vessel claim");
            vesselClaimRequested = true;
            vesselClaimRequestedTick = ticks;
        }
        if (!vesselOpenedGrabbed && vesselClaimRequested && ticks > vesselClaimRequestedTick + 4
                && ClientRiftRitualState.current().vesselExposure() > 0.10F) {
            RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
            ArsenalGraft.LOGGER.info(
                    "[riftVesselClaim] screenshot phase={} vessel={} exposure={} threat={}",
                    visual.phase(),
                    String.format("%.2f", visual.vesselFill()),
                    String.format("%.2f", visual.vesselExposure()),
                    visual.backlashThreat());
            if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.VESSEL,
                    RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 4,
                    Math.max(985, vesselClaimRequestedTick + 40))) {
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
        if (ticks > 2600) {
            AutoShotSupport.fail(mc, "riftAutoShot", "完整裂隙流程超时，last=" + lastCapturedScene
                    + ", route=" + ClientRiftRitualState.current().route()
                    + ", phase=" + ClientRiftRitualState.current().phase(), () -> close(mc));
        }
    }

    private static void runMechanicalCoreVisualShot(Minecraft mc) {
        if (!mechanicalVisualOutputsCleared) {
            clearMechanicalCoreVisualOutputs(mc);
            mechanicalVisualOutputsCleared = true;
        }
        if (!scenePrepared && ticks > 12) {
            sendRiftCommand(mc, "arsenal rift prepare mechanical");
            ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] requested mechanical rift scene");
            scenePrepared = true;
        }
        if (!started && scenePrepared && ticks > 36) {
            if (!awaitStrongholdStructure(220)) {
                return;
            }
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
            ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] requested mechanical rift ritual");
            started = true;
        }
        if (!started || ClientRiftRitualState.current().phase() != RiftRitualPhase.RUNNING
                || ClientRiftRitualState.visual(mc.level.getGameTime(), 0.0F).phaseTicks() < 45) {
            return;
        }
        if (!awaitVisualCoverage(mc, RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 14, 140)) {
            return;
        }
        if (mechanicalVisualReadyTick < 0) {
            clearScreen(mc);
            mc.options.hideGui = true;
            aimAtMechanicalCoreView(mc, MechanicalCoreView.FRONT);
            mechanicalVisualReadyTick = ticks;
            ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] visual coverage ready for three-view capture");
            return;
        }
        switch (mechanicalVisualStage) {
            case 0 -> grabMechanicalCoreView(mc, MechanicalCoreView.FRONT,
                    "rift_mechanical_core_front");
            case 1 -> grabMechanicalCoreView(mc, MechanicalCoreView.SIDE,
                    "rift_mechanical_core_side");
            case 2 -> grabMechanicalCoreView(mc, MechanicalCoreView.TOP,
                    "rift_mechanical_core_top");
            case 3 -> {
                aimAtMechanicalCoreView(mc, MechanicalCoreView.FRONT);
                if (ticks > mechanicalVisualReadyTick + 160) {
                    grabMechanicalCoreView(mc, MechanicalCoreView.FRONT, "rift_mechanical_core_running_late");
                }
            }
            case 4 -> {
                mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().setDayTime(18000));
                mechanicalVisualStage++; mechanicalVisualReadyTick = ticks;
            }
            case 5 -> {
                aimAtMechanicalCoreView(mc, MechanicalCoreView.FRONT);
                if (ticks > mechanicalVisualReadyTick + 30 && mc.level.getDayTime() % 24000 >= 13000) {
                    grabMechanicalCoreView(mc, MechanicalCoreView.FRONT, "rift_mechanical_core_front_night");
                }
            }
            case 6 -> grabMechanicalCoreView(mc, MechanicalCoreView.SIDE, "rift_mechanical_core_side_night");
            case 7 -> {
                mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().setDayTime(6000));
                mechanicalVisualStage++; mechanicalVisualReadyTick = ticks;
            }
            case 8 -> {
                aimAtMechanicalCoreView(mc, MechanicalCoreView.FAR);
                if (ticks > mechanicalVisualReadyTick + 30 && mc.level.getDayTime() % 24000 < 12000) {
                    grabMechanicalCoreView(mc, MechanicalCoreView.FAR, "rift_mechanical_core_far_48");
                }
            }
            case 9 -> grabMechanicalCoreView(mc, MechanicalCoreView.NEAR, "rift_mechanical_core_near_8");
            default -> {
                if (!createMechanicalCoreThreeViewSheet(mc)) {
                    if (ticks <= mechanicalVisualReadyTick + 80) {
                        return;
                    }
                    throw new IllegalStateException(
                            "[mechanicalCoreVisualShot] mechanical core three-view screenshots were not ready");
                }
                ArsenalGraft.LOGGER.info(
                        "[mechanicalCoreVisualShot] captured mechanical core front/side/top comparison set");
                finish(mc);
            }
        }
    }

    private static void runMagicCoreVisualShot(Minecraft mc) {
        if (!magicVisualOutputsCleared) {
            clearMagicCoreVisualOutputs(mc);
            magicVisualOutputsCleared = true;
        }
        if (!scenePrepared && ticks > 12) {
            sendRiftCommand(mc, "arsenal rift prepare magic");
            ArsenalGraft.LOGGER.info("[magicCoreVisualShot] requested magic visual rift scene");
            scenePrepared = true;
        }
        if (!started && scenePrepared && ticks > 36) {
            if (!awaitStrongholdStructure(220)) {
                return;
            }
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MAGIC));
            ArsenalGraft.LOGGER.info("[magicCoreVisualShot] requested magic rift ritual");
            started = true;
        }
        if (!started || ClientRiftRitualState.current().phase() != RiftRitualPhase.RUNNING) {
            return;
        }
        if (magicVisualReadyTick < 0) {
            clearScreen(mc);
            mc.options.hideGui = true;
            aimAtMagicCoreView(mc, MagicCoreView.FRONT);
            magicVisualReadyTick = ticks;
            ArsenalGraft.LOGGER.info("[magicCoreVisualShot] magic visual scene ready for image inspection capture");
            return;
        }
        switch (magicVisualStage) {
            case 0 -> grabMagicCoreView(mc, MagicCoreView.FRONT,
                    "rift_magic_core_front");
            case 1 -> grabMagicCoreView(mc, MagicCoreView.SIDE,
                    "rift_magic_core_side");
            case 2 -> grabMagicCoreView(mc, MagicCoreView.TOP,
                    "rift_magic_core_top");
            case 3 -> grabMagicCoreFocusView(mc, MagicCoreFocusView.PYLON_CLOSE,
                    "rift_magic_core_pylon_close");
            case 4 -> grabMagicCoreFocusView(mc, MagicCoreFocusView.PYLON_BASE,
                    "rift_magic_core_pylon_base_close");
            case 5 -> grabMagicCoreFocusView(mc, MagicCoreFocusView.CENTER_CLOSE,
                    "rift_magic_core_center_close");
            case 6 -> {
                aimAtMagicCoreView(mc, MagicCoreView.FRONT);
                if (ticks > magicVisualReadyTick + 100) {
                    grabMagicCoreView(mc, MagicCoreView.FRONT, "rift_magic_core_running_late");
                }
            }
            case 7 -> {
                sendRiftCommand(mc, "time set midnight");
                magicVisualStage++; magicVisualReadyTick = ticks;
            }
            case 8 -> {
                if (ticks > magicVisualReadyTick + 20) {
                    grabMagicCoreView(mc, MagicCoreView.FRONT, "rift_magic_core_front_night");
                }
            }
            default -> {
                if (!createMagicCoreThreeViewSheet(mc)) {
                    if (ticks <= magicVisualReadyTick + 80) {
                        return;
                    }
                    throw new IllegalStateException(
                            "[magicCoreVisualShot] magic core three-view screenshots were not ready");
                }
                ArsenalGraft.LOGGER.info(
                        "[magicCoreVisualShot] captured magic core front/side/top comparison set");
                finish(mc);
            }
        }
    }

    private static void runModularResourcePreviewShot(Minecraft mc) {
        if (!modularOutputsCleared) {
            clearModularResourceOutputs(mc);
            modularOutputsCleared = true;
        }
        if (!scenePrepared && ticks > 12) {
            sendRiftCommand(mc, "arsenal rift prepare magic");
            ArsenalGraft.LOGGER.info("[modularResourcePreview] requested visual rift scene for modular resource {}",
                    MODULAR_RESOURCE_PREVIEW);
            scenePrepared = true;
        }
        if (!started && scenePrepared && ticks > 36) {
            if (findAltar(mc.level, mc.player.blockPosition()) == null) {
                if (ticks <= 220) {
                    return;
                }
                throw new IllegalStateException("[modularResourcePreview] isolated target altar was not ready");
            }
            if (mc.player == null) {
                return;
            }
            started = true;
            ArsenalGraft.LOGGER.info("[modularResourcePreview] isolated target ready for modular resource {}",
                    MODULAR_RESOURCE_PREVIEW);
        }
        if (!started) {
            return;
        }
        if (modularVisualReadyTick < 0) {
            clearScreen(mc);
            mc.options.hideGui = true;
            aimAtModularResourceView(mc, MagicCoreView.FRONT);
            modularVisualReadyTick = ticks;
            ArsenalGraft.LOGGER.info("[modularResourcePreview] ready for modular three-view capture");
            return;
        }
        String prefix = "modular_" + MODULAR_RESOURCE_PREVIEW;
        switch (modularVisualStage) {
            case 0 -> grabModularView(mc, MagicCoreView.FRONT, prefix + "_front");
            case 1 -> grabModularView(mc, MagicCoreView.SIDE, prefix + "_side");
            case 2 -> grabModularView(mc, MagicCoreView.TOP, prefix + "_top");
            case 3 -> {
                if (cuboidDiagnosticPreview()) {
                    grabCuboidDiagnosticCloseView(mc, prefix + "_close");
                } else {
                    modularVisualStage++;
                }
            }
            default -> {
                if (!createModularThreeViewSheet(mc, prefix)) {
                    if (ticks <= modularVisualReadyTick + 80) {
                        return;
                    }
                    throw new IllegalStateException(
                            "[modularResourcePreview] modular three-view screenshots were not ready");
                }
                ArsenalGraft.LOGGER.info(
                        "[modularResourcePreview] captured modular resource {} front/side/top comparison set",
                        MODULAR_RESOURCE_PREVIEW);
                finish(mc);
            }
        }
    }

    private static void grabModularView(Minecraft mc, MagicCoreView view, String name) {
        aimAtModularResourceView(mc, view);
        if (ticks <= modularVisualReadyTick + 4) {
            return;
        }
        if (!prepareWorldScreenshot(mc, "modularResourcePreview", name)) {
            modularVisualReadyTick = ticks;
            return;
        }
        ArsenalGraft.LOGGER.info("[modularResourcePreview] screenshot view={} fov={} targetY={}",
                view.name().toLowerCase(java.util.Locale.ROOT), modularResourceFov(view),
                String.format("%.2f", modularResourceTargetY(view)));
        grabWorld(mc, name);
        modularVisualStage++;
        modularVisualReadyTick = ticks;
    }

    private static void grabCuboidDiagnosticCloseView(Minecraft mc, String name) {
        aimAtCuboidDiagnosticCloseView(mc);
        if (ticks <= modularVisualReadyTick + 4) {
            return;
        }
        if (!prepareWorldScreenshot(mc, "modularResourcePreview", name)) {
            modularVisualReadyTick = ticks;
            return;
        }
        ArsenalGraft.LOGGER.info("[modularResourcePreview] screenshot view=close fov=46 target=culled_cube");
        grabWorld(mc, name);
        modularVisualStage++;
        modularVisualReadyTick = ticks;
    }

    private static void clearModularResourceOutputs(Minecraft mc) {
        File dir = new File(mc.gameDirectory, "screenshots");
        String[] names = {
                "modular_" + MODULAR_RESOURCE_PREVIEW + "_front.png",
                "modular_" + MODULAR_RESOURCE_PREVIEW + "_side.png",
                "modular_" + MODULAR_RESOURCE_PREVIEW + "_top.png",
                "modular_" + MODULAR_RESOURCE_PREVIEW + "_close.png",
                "modular_" + MODULAR_RESOURCE_PREVIEW + "_three_view.png",
                "modular_" + MODULAR_RESOURCE_PREVIEW + "_concept_comparison.png"
        };
        int deleted = 0;
        for (String name : names) {
            File file = new File(dir, name);
            if (!file.isFile()) {
                continue;
            }
            if (!file.delete()) {
                throw new IllegalStateException(
                        "[modularResourcePreview] cannot delete stale screenshot " + file.getAbsolutePath());
            }
            deleted++;
        }
        ArsenalGraft.LOGGER.info("[modularResourcePreview] cleared {} stale modular screenshots", deleted);
    }

    private static boolean createModularThreeViewSheet(Minecraft mc, String prefix) {
        File dir = new File(mc.gameDirectory, "screenshots");
        File front = new File(dir, prefix + "_front.png");
        File side = new File(dir, prefix + "_side.png");
        File top = new File(dir, prefix + "_top.png");
        if (!front.isFile() || !side.isFile() || !top.isFile()) {
            return false;
        }
        try {
            java.awt.image.BufferedImage frontImg = ImageIO.read(front);
            java.awt.image.BufferedImage sideImg = ImageIO.read(side);
            java.awt.image.BufferedImage topImg = ImageIO.read(top);
            if (frontImg == null || sideImg == null || topImg == null) {
                return false;
            }
            java.awt.image.BufferedImage sheet = buildCoreThreeViewSheet(frontImg, sideImg, topImg);
            File out = new File(dir, prefix + "_three_view.png");
            ImageIO.write(sheet, "png", out);
            ArsenalGraft.LOGGER.info("[modularResourcePreview] generated {}", out.getName());
            return true;
        } catch (Exception ex) {
            throw new IllegalStateException("[modularResourcePreview] failed to build three-view sheet", ex);
        }
    }

    private static void clearMechanicalCoreVisualOutputs(Minecraft mc) {
        File dir = new File(mc.gameDirectory, "screenshots");
        String[] names = {
                "rift_mechanical_core_front.png",
                "rift_mechanical_core_side.png",
                "rift_mechanical_core_top.png",
                "rift_mechanical_core_three_view.png",
                "rift_mechanical_core_concept_comparison.png"
        };
        int deleted = 0;
        for (String name : names) {
            File file = new File(dir, name);
            if (!file.isFile()) {
                continue;
            }
            if (!file.delete()) {
                throw new IllegalStateException(
                        "[mechanicalCoreVisualShot] cannot delete stale screenshot " + file.getAbsolutePath());
            }
            deleted++;
        }
        ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] cleared {} stale mechanical visual screenshots",
                deleted);
    }

    private static void clearMagicCoreVisualOutputs(Minecraft mc) {
        File dir = new File(mc.gameDirectory, "screenshots");
        String[] names = {
                "rift_magic_core_front.png",
                "rift_magic_core_side.png",
                "rift_magic_core_top.png",
                "rift_magic_core_pylon_close.png",
                "rift_magic_core_pylon_base_close.png",
                "rift_magic_core_center_close.png",
                "rift_magic_core_three_view.png",
                "rift_magic_core_concept_comparison.png"
        };
        int deleted = 0;
        for (String name : names) {
            File file = new File(dir, name);
            if (!file.isFile()) {
                continue;
            }
            if (!file.delete()) {
                throw new IllegalStateException(
                        "[magicCoreVisualShot] cannot delete stale screenshot " + file.getAbsolutePath());
            }
            deleted++;
        }
        ArsenalGraft.LOGGER.info("[magicCoreVisualShot] cleared {} stale magic visual screenshots", deleted);
    }

    private static void grabMechanicalCoreView(Minecraft mc, MechanicalCoreView view, String name) {
        aimAtMechanicalCoreView(mc, view);
        if (ticks <= mechanicalVisualReadyTick + 4) {
            return;
        }
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(mc.player.getEyePosition()) > 0.25) {
            return;
        }
        if (!prepareWorldScreenshot(mc, "mechanicalCoreVisualShot", name)) {
            mechanicalVisualReadyTick = ticks;
            return;
        }
        ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] screenshot view={} fov={} targetY={}",
                view.name().toLowerCase(java.util.Locale.ROOT), view.fov,
                String.format("%.2f", view.targetY));
        AutoShotSupport.check("mechanicalCoreVisualShot", name + "_frame", true,
                "相机=" + mc.gameRenderer.getMainCamera().getPosition() + " dayTime=" + mc.level.getDayTime());
        grabWorld(mc, name);
        mechanicalVisualStage++;
        mechanicalVisualReadyTick = ticks;
    }

    private static void grabMagicCoreView(Minecraft mc, MagicCoreView view, String name) {
        aimAtMagicCoreView(mc, view);
        if (ticks <= magicVisualReadyTick + 4) {
            return;
        }
        if (!prepareWorldScreenshot(mc, "magicCoreVisualShot", name)) {
            magicVisualReadyTick = ticks;
            return;
        }
        ArsenalGraft.LOGGER.info("[magicCoreVisualShot] screenshot view={} fov={} targetY={}",
                view.name().toLowerCase(java.util.Locale.ROOT), view.fov,
                String.format("%.2f", view.targetY));
        grabWorld(mc, name);
        magicVisualStage++;
        magicVisualReadyTick = ticks;
    }

    private static void grabMagicCoreFocusView(Minecraft mc, MagicCoreFocusView view, String name) {
        aimAtMagicCoreFocusView(mc, view);
        if (ticks <= magicVisualReadyTick + 4) {
            return;
        }
        if (!prepareWorldScreenshot(mc, "magicCoreVisualShot", name)) {
            magicVisualReadyTick = ticks;
            return;
        }
        ArsenalGraft.LOGGER.info("[magicCoreVisualShot] focused screenshot view={} fov={} target=({}, {}, {})",
                view.name().toLowerCase(java.util.Locale.ROOT), view.fov,
                String.format("%.2f", view.targetX),
                String.format("%.2f", view.targetY),
                String.format("%.2f", view.targetZ));
        grabWorld(mc, name);
        magicVisualStage++;
        magicVisualReadyTick = ticks;
    }

    private static void clearScreen(Minecraft mc) {
        if (mc.screen != null) {
            mc.setScreen(null);
        }
    }

    private static boolean prepareWorldScreenshot(Minecraft mc, String context, String name) {
        mc.options.hideGui = true;
        if (mc.screen == null) {
            return true;
        }
        String screenName = mc.screen.getClass().getSimpleName();
        mc.setScreen(null);
        ArsenalGraft.LOGGER.warn("[{}] delayed screenshot {} while closing screen {}",
                context, name, screenName);
        return false;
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

    private static void aimAtCoreDetailScene(Minecraft mc, RiftRitualRoute.VisualSide side) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, -10.0F);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, -10.0F);
            return;
        }
        mc.options.fov().set(detailFov(side));
        Vec3 eye = mc.player.getEyePosition();
        Vec3 target = Vec3.atCenterOf(altar).add(0.0D, detailTargetY(side), 0.0D);
        aimFromEye(mc, eye, target);
    }

    private static void aimFromEye(Minecraft mc, Vec3 eye, Vec3 target) {
        if (mc.player == null) {
            return;
        }
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void aimAtMechanicalCoreView(Minecraft mc, MechanicalCoreView view) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        mc.options.fov().set(view.fov);
        Vec3 center = Vec3.atCenterOf(altar);
        Vec3 target = center.add(0.0D, view.targetY, 0.0D);
        Vec3 eye = switch (view) {
            case FRONT -> center.add(0.0D, 4.20D, -22.0D);
            case SIDE -> center.add(-22.0D, 4.20D, 0.0D);
            case TOP -> center.add(0.0D, 23.0D, -0.05D);
            case FAR -> center.add(0.0D, 5.0D, -48.0D);
            case NEAR -> center.add(0.0D, 3.0D, -8.0D);
        };
        Vec3 feet = eye.subtract(0.0D, mc.player.getEyeHeight(), 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.moveTo(feet.x, feet.y, feet.z, yaw, pitch);
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void aimAtMagicCoreView(Minecraft mc, MagicCoreView view) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        mc.options.fov().set(view.fov);
        Vec3 center = Vec3.atCenterOf(altar);
        Vec3 target = center.add(0.0D, view.targetY, 0.0D);
        Vec3 eye = switch (view) {
            case FRONT -> center.add(8.42D, 8.10D, -20.33D);
            case SIDE -> center.add(-20.33D, 8.10D, -8.42D);
            case TOP -> center.add(0.0D, 22.0D, -0.18D);
        };
        Vec3 feet = eye.subtract(0.0D, mc.player.getEyeHeight(), 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.moveTo(feet.x, feet.y, feet.z, yaw, pitch);
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void aimAtMagicCoreFocusView(Minecraft mc, MagicCoreFocusView view) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        mc.options.fov().set(view.fov);
        Vec3 center = Vec3.atCenterOf(altar);
        Vec3 target = center.add(view.targetX, view.targetY, view.targetZ);
        Vec3 eye = center.add(view.eyeX, view.eyeY, view.eyeZ);
        Vec3 feet = eye.subtract(0.0D, mc.player.getEyeHeight(), 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.moveTo(feet.x, feet.y, feet.z, yaw, pitch);
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void aimAtModularResourceView(Minecraft mc, MagicCoreView view) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, view.fallbackPitch);
            return;
        }
        mc.options.fov().set(modularResourceFov(view));
        Vec3 center = Vec3.atCenterOf(altar);
        double targetZ = modularResourceTargetZ(view);
        Vec3 target = center.add(0.0D, modularResourceTargetY(view), targetZ);
        double frontDistance = modularResourceDistance(view);
        double eyeY = modularResourceEyeY(view);
        Vec3 eye = switch (view) {
            case FRONT -> center.add(0.0D, eyeY, targetZ - frontDistance);
            case SIDE -> center.add(-frontDistance, eyeY, targetZ);
            case TOP -> center.add(0.0D, eyeY, targetZ - frontDistance);
        };
        Vec3 feet = eye.subtract(0.0D, mc.player.getEyeHeight(), 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.moveTo(feet.x, feet.y, feet.z, yaw, pitch);
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void aimAtCuboidDiagnosticCloseView(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            aimAtScene(mc, -8.0F);
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            aimAtScene(mc, -8.0F);
            return;
        }
        mc.options.fov().set(46);
        Vec3 center = Vec3.atCenterOf(altar);
        Vec3 target = center.add(-4.10D, 0.95D, 0.0D);
        Vec3 eye = center.add(-4.10D, 2.05D, -2.05D);
        Vec3 feet = eye.subtract(0.0D, mc.player.getEyeHeight(), 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        mc.player.moveTo(feet.x, feet.y, feet.z, yaw, pitch);
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static int modularResourceFov(MagicCoreView view) {
        if (cuboidDiagnosticPreview()) {
            return switch (view) {
                case FRONT, SIDE -> 48;
                case TOP -> 52;
            };
        }
        if ("layered_stone_base".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("pylon_body_module".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 34;
                case TOP -> 30;
            };
        }
        if ("pylon_crystal_lamp".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("rune_slot_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("glowing_rune_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("pendant_bead".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("floating_page".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("ring_segment".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("vessel_arch".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("glowing_facet".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("dynamic_state_layer".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("modular_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 32;
                case TOP -> 30;
            };
        }
        if ("single_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 34;
                case TOP -> 32;
            };
        }
        if ("modular_rune_pylon_body_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 36;
                case TOP -> 30;
            };
        }
        if ("modular_rune_pylon_base_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 34;
                case TOP -> 30;
            };
        }
        if ("magic_core_center_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("magic_core_throat_occlusion_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("magic_core_inner_cage_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 38;
                case TOP -> 36;
            };
        }
        if ("magic_core_bridge_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 34;
                case TOP -> 34;
            };
        }
        if ("magic_core_bridge_fracture_plate_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 32;
            };
        }
        if ("magic_core_upper_crown_bay_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 30;
                case TOP -> 30;
            };
        }
        if ("magic_core_upper_crown_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 32;
                case TOP -> 32;
            };
        }
        if ("magic_core_outer_ward_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 34;
                case TOP -> 32;
            };
        }
        if ("magic_core_lower_skirt_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 34;
                case TOP -> 34;
            };
        }
        if ("magic_core_lower_gravity_cradle_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 32;
                case TOP -> 30;
            };
        }
        if ("magic_core_interaction_dais_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 32;
                case TOP -> 30;
            };
        }
        if ("eight_rune_pylon_ring".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 40;
                case TOP -> 40;
            };
        }
        if ("magic_core_modular_skeleton".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 42;
                case TOP -> 38;
            };
        }
        return view.fov;
    }

    private static double modularResourceTargetY(MagicCoreView view) {
        if (cuboidDiagnosticPreview()) {
            return switch (view) {
                case FRONT, SIDE -> 1.05D;
                case TOP -> 1.05D;
            };
        }
        if ("layered_stone_base".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.25D;
                case TOP -> 0.70D;
            };
        }
        if ("pylon_body_module".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.90D;
                case TOP -> 1.80D;
            };
        }
        if ("pylon_crystal_lamp".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.78D;
                case TOP -> 0.74D;
            };
        }
        if ("rune_slot_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.45D;
                case TOP -> 1.45D;
            };
        }
        if ("glowing_rune_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.45D;
                case TOP -> 1.45D;
            };
        }
        if ("pendant_bead".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.42D;
                case TOP -> 0.42D;
            };
        }
        if ("floating_page".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.08D;
                case TOP -> 1.08D;
            };
        }
        if ("ring_segment".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.48D;
                case TOP -> 0.48D;
            };
        }
        if ("vessel_arch".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.62D;
                case TOP -> 1.62D;
            };
        }
        if ("glowing_facet".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.86D;
                case TOP -> 0.86D;
            };
        }
        if ("dynamic_state_layer".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.34D;
                case TOP -> 1.34D;
            };
        }
        if ("modular_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.00D;
                case TOP -> 3.35D;
            };
        }
        if ("single_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.90D;
                case TOP -> 2.90D;
            };
        }
        if ("modular_rune_pylon_body_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.55D;
                case TOP -> 1.80D;
            };
        }
        if ("modular_rune_pylon_base_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.92D;
                case TOP -> 1.02D;
            };
        }
        if ("magic_core_center_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.92D;
                case TOP -> 3.80D;
            };
        }
        if ("magic_core_throat_occlusion_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.08D;
                case TOP -> 3.28D;
            };
        }
        if ("magic_core_inner_cage_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.60D;
                case TOP -> 2.72D;
            };
        }
        if ("magic_core_bridge_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.95D;
                case TOP -> 1.85D;
            };
        }
        if ("magic_core_bridge_fracture_plate_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.65D;
                case TOP -> 2.88D;
            };
        }
        if ("magic_core_upper_crown_bay_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.28D;
                case TOP -> 1.22D;
            };
        }
        if ("magic_core_upper_crown_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.55D;
                case TOP -> 1.35D;
            };
        }
        if ("magic_core_outer_ward_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.62D;
                case TOP -> 1.55D;
            };
        }
        if ("magic_core_lower_skirt_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.12D;
                case TOP -> 1.22D;
            };
        }
        if ("magic_core_lower_gravity_cradle_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.92D;
                case TOP -> 0.96D;
            };
        }
        if ("magic_core_interaction_dais_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 0.56D;
                case TOP -> 0.62D;
            };
        }
        if ("eight_rune_pylon_ring".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.55D;
                case TOP -> 2.90D;
            };
        }
        if ("magic_core_modular_skeleton".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.10D;
                case TOP -> 3.30D;
            };
        }
        return view.targetY;
    }

    private static double modularResourceTargetZ(MagicCoreView view) {
        if ("magic_core_upper_crown_bay_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE, TOP -> 0.0D;
            };
        }
        if ("magic_core_upper_crown_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.45D;
                case TOP -> 0.0D;
            };
        }
        if ("magic_core_bridge_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE, TOP -> 0.0D;
            };
        }
        if ("magic_core_inner_cage_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE, TOP -> 2.80D;
            };
        }
        if ("magic_core_outer_ward_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE, TOP -> 0.0D;
            };
        }
        if ("magic_core_throat_occlusion_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE, TOP -> 2.92D;
            };
        }
        return 0.0D;
    }

    private static double modularResourceEyeY(MagicCoreView view) {
        if (cuboidDiagnosticPreview()) {
            return switch (view) {
                case FRONT, SIDE -> 2.90D;
                case TOP -> 18.0D;
            };
        }
        if ("layered_stone_base".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.35D;
                case TOP -> 10.5D;
            };
        }
        if ("pylon_body_module".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.15D;
                case TOP -> 15.0D;
            };
        }
        if ("pylon_crystal_lamp".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.45D;
                case TOP -> 5.2D;
            };
        }
        if ("rune_slot_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.35D;
                case TOP -> 7.0D;
            };
        }
        if ("glowing_rune_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.35D;
                case TOP -> 7.0D;
            };
        }
        if ("pendant_bead".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.25D;
                case TOP -> 3.8D;
            };
        }
        if ("floating_page".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.05D;
                case TOP -> 5.2D;
            };
        }
        if ("ring_segment".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.55D;
                case TOP -> 4.4D;
            };
        }
        if ("vessel_arch".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.75D;
                case TOP -> 6.2D;
            };
        }
        if ("glowing_facet".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.72D;
                case TOP -> 4.4D;
            };
        }
        if ("dynamic_state_layer".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.25D;
                case TOP -> 5.6D;
            };
        }
        if ("modular_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.35D;
                case TOP -> 16.0D;
            };
        }
        if ("single_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.20D;
                case TOP -> 13.0D;
            };
        }
        if ("modular_rune_pylon_body_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.85D;
                case TOP -> 15.0D;
            };
        }
        if ("modular_rune_pylon_base_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.85D;
                case TOP -> 7.2D;
            };
        }
        if ("magic_core_center_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.25D;
                case TOP -> 18.0D;
            };
        }
        if ("magic_core_throat_occlusion_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.34D;
                case TOP -> 15.0D;
            };
        }
        if ("magic_core_inner_cage_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.20D;
                case TOP -> 21.0D;
            };
        }
        if ("magic_core_bridge_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.25D;
                case TOP -> 11.5D;
            };
        }
        if ("magic_core_bridge_fracture_plate_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.5D;
                case TOP -> 18.0D;
            };
        }
        if ("magic_core_upper_crown_bay_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.92D;
                case TOP -> 3.9D;
            };
        }
        if ("magic_core_upper_crown_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.15D;
                case TOP -> 12.0D;
            };
        }
        if ("magic_core_outer_ward_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.45D;
                case TOP -> 7.6D;
            };
        }
        if ("magic_core_lower_skirt_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.55D;
                case TOP -> 30.0D;
            };
        }
        if ("magic_core_lower_gravity_cradle_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.15D;
                case TOP -> 7.8D;
            };
        }
        if ("magic_core_interaction_dais_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.85D;
                case TOP -> 7.4D;
            };
        }
        if ("eight_rune_pylon_ring".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 5.70D;
                case TOP -> 48.0D;
            };
        }
        if ("magic_core_modular_skeleton".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 7.20D;
                case TOP -> 37.0D;
            };
        }
        return switch (view) {
            case FRONT, SIDE -> 4.75D;
            case TOP -> 23.0D;
        };
    }

    private static double modularResourceDistance(MagicCoreView view) {
        if (cuboidDiagnosticPreview()) {
            return switch (view) {
                case FRONT -> 18.0D;
                case SIDE -> 19.0D;
                case TOP -> 0.02D;
            };
        }
        if ("layered_stone_base".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 5.8D;
                case TOP -> 0.02D;
            };
        }
        if ("pylon_body_module".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 9.5D;
                case TOP -> 0.02D;
            };
        }
        if ("pylon_crystal_lamp".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.85D;
                case TOP -> 0.02D;
            };
        }
        if ("rune_slot_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.2D;
                case TOP -> 0.02D;
            };
        }
        if ("glowing_rune_texture".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.2D;
                case TOP -> 0.02D;
            };
        }
        if ("pendant_bead".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 1.85D;
                case TOP -> 0.02D;
            };
        }
        if ("floating_page".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.4D;
                case TOP -> 0.02D;
            };
        }
        if ("ring_segment".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.2D;
                case TOP -> 0.02D;
            };
        }
        if ("vessel_arch".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 5.2D;
                case TOP -> 0.02D;
            };
        }
        if ("glowing_facet".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 2.25D;
                case TOP -> 0.02D;
            };
        }
        if ("dynamic_state_layer".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 3.1D;
                case TOP -> 0.02D;
            };
        }
        if ("modular_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 14.5D;
                case TOP -> 0.02D;
            };
        }
        if ("single_rune_pylon".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 9.4D;
                case TOP -> 0.02D;
            };
        }
        if ("modular_rune_pylon_body_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 11.5D;
                case TOP -> 0.02D;
            };
        }
        if ("modular_rune_pylon_base_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 6.6D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_center_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 9.4D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_throat_occlusion_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 7.2D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_inner_cage_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 10.2D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_bridge_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 5.6D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_bridge_fracture_plate_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.2D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_upper_crown_bay_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT -> 2.9D;
                case SIDE -> 2.8D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_upper_crown_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT -> 9.0D;
                case SIDE -> 7.2D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_outer_ward_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 5.5D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_lower_skirt_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 11.5D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_lower_gravity_cradle_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 4.6D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_interaction_dais_focus".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 5.4D;
                case TOP -> 0.02D;
            };
        }
        if ("eight_rune_pylon_ring".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 24.0D;
                case TOP -> 0.02D;
            };
        }
        if ("magic_core_modular_skeleton".equals(MODULAR_RESOURCE_PREVIEW)) {
            return switch (view) {
                case FRONT, SIDE -> 24.0D;
                case TOP -> 4.0D;
            };
        }
        return switch (view) {
            case FRONT -> 12.0D;
            case SIDE -> 14.0D;
            case TOP -> 0.02D;
        };
    }

    private static boolean cuboidDiagnosticPreview() {
        return "cuboid_solid_diagnostic_strip".equals(MODULAR_RESOURCE_PREVIEW);
    }

    private static int detailFov(RiftRitualRoute.VisualSide side) {
        return switch (side) {
            case MECHANICAL -> 38;
            case MAGIC -> 42;
            case BIO -> 50;
            case HYBRID -> 48;
        };
    }

    private static double detailTargetY(RiftRitualRoute.VisualSide side) {
        return switch (side) {
            case MECHANICAL -> 3.15D;
            case MAGIC -> 4.32D;
            case BIO -> 4.35D;
            case HYBRID -> 4.65D;
        };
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
        if (mc.screen != null) {
            throw new IllegalStateException("[riftAutoShot] refusing world screenshot " + name
                    + " while screen is open: " + mc.screen.getClass().getSimpleName());
        }
        mc.options.hideGui = true;
        grab(mc, name, aliases);
    }

    private static void grabCoreDetail(Minecraft mc, RiftRitualRoute.VisualSide side,
                                       String name, String... aliases) {
        ArsenalGraft.LOGGER.info("[riftCoreDetail] screenshot side={} fov={} targetY={}",
                side, detailFov(side), String.format("%.2f", detailTargetY(side)));
        grabWorld(mc, name, aliases);
    }

    private static void grab(Minecraft mc, String name, String... aliases) {
        lastCapturedScene = name;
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

    /**
     * 验收/调试动作改走命令(权限 2 + RiftDebugScenes 的验收开关),不再经 C2S 网络包。
     * 这类动作能清区块/刷怪/改难度/传玩家,留在网络路径上等于把世界编辑工具暴露给任意客户端。
     */
    private static void sendRiftCommand(Minecraft mc, String command) {
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(command);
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

    private static boolean createMechanicalCoreThreeViewSheet(Minecraft mc) {
        File dir = new File(mc.gameDirectory, "screenshots");
        File frontFile = new File(dir, "rift_mechanical_core_front.png");
        File sideFile = new File(dir, "rift_mechanical_core_side.png");
        File topFile = new File(dir, "rift_mechanical_core_top.png");
        if (!frontFile.isFile() || !sideFile.isFile() || !topFile.isFile()) {
            return false;
        }
        try {
            BufferedImage front = ImageIO.read(frontFile);
            BufferedImage side = ImageIO.read(sideFile);
            BufferedImage top = ImageIO.read(topFile);
            if (front == null || side == null || top == null) {
                return false;
            }
            BufferedImage sheet = buildCoreThreeViewSheet(front, side, top);
            ImageIO.write(sheet, "png", new File(dir, "rift_mechanical_core_three_view.png"));
            ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] generated rift_mechanical_core_three_view.png");
            return createMechanicalCoreConceptComparison(mc, sheet);
        } catch (IOException exception) {
            return false;
        }
    }

    private static boolean createMagicCoreThreeViewSheet(Minecraft mc) {
        File dir = new File(mc.gameDirectory, "screenshots");
        File frontFile = new File(dir, "rift_magic_core_front.png");
        File sideFile = new File(dir, "rift_magic_core_side.png");
        File topFile = new File(dir, "rift_magic_core_top.png");
        if (!frontFile.isFile() || !sideFile.isFile() || !topFile.isFile()) {
            return false;
        }
        try {
            BufferedImage front = ImageIO.read(frontFile);
            BufferedImage side = ImageIO.read(sideFile);
            BufferedImage top = ImageIO.read(topFile);
            if (front == null || side == null || top == null) {
                return false;
            }
            BufferedImage sheet = buildCoreThreeViewSheet(front, side, top);
            ImageIO.write(sheet, "png", new File(dir, "rift_magic_core_three_view.png"));
            ArsenalGraft.LOGGER.info("[magicCoreVisualShot] generated rift_magic_core_three_view.png");
            return createMagicCoreConceptComparison(mc, sheet);
        } catch (IOException exception) {
            return false;
        }
    }

    private static boolean createMechanicalCoreConceptComparison(Minecraft mc, BufferedImage realThreeView) {
        if (!artAuditEnabled()) {
            ArsenalGraft.LOGGER.info("[mechanicalCoreVisualShot] skipped concept comparison; enable -Darsenalgraft.artAudit=true for optional art audit");
            return true;
        }
        File conceptFile = configuredArtAuditFile(mc, "arsenalgraft.mechanicalCoreConceptThreeView",
                "mechanicalCoreVisualShot");
        if (conceptFile == null) {
            return false;
        }
        if (!conceptFile.isFile()) {
            ArsenalGraft.LOGGER.warn("[mechanicalCoreVisualShot] missing concept three-view source {}",
                    conceptFile.getAbsolutePath());
            return false;
        }
        try {
            BufferedImage concept = ImageIO.read(conceptFile);
            if (concept == null) {
                return false;
            }
            BufferedImage comparison = buildCoreConceptComparison(concept, realThreeView);
            File out = new File(mc.gameDirectory, "screenshots/rift_mechanical_core_concept_comparison.png");
            ImageIO.write(comparison, "png", out);
            ArsenalGraft.LOGGER.info(
                    "[mechanicalCoreVisualShot] generated rift_mechanical_core_concept_comparison.png");
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    private static boolean createMagicCoreConceptComparison(Minecraft mc, BufferedImage realThreeView) {
        if (!artAuditEnabled()) {
            ArsenalGraft.LOGGER.info("[magicCoreVisualShot] skipped concept comparison; enable -Darsenalgraft.artAudit=true for optional art audit");
            return true;
        }
        File conceptFile = configuredArtAuditFile(mc, "arsenalgraft.magicCoreConceptThreeView",
                "magicCoreVisualShot");
        if (conceptFile == null) {
            return false;
        }
        if (!conceptFile.isFile()) {
            ArsenalGraft.LOGGER.warn("[magicCoreVisualShot] missing concept three-view source {}",
                    conceptFile.getAbsolutePath());
            return false;
        }
        try {
            BufferedImage concept = ImageIO.read(conceptFile);
            if (concept == null) {
                return false;
            }
            BufferedImage comparison = buildCoreConceptComparison(concept, realThreeView);
            File out = new File(mc.gameDirectory, "screenshots/rift_magic_core_concept_comparison.png");
            ImageIO.write(comparison, "png", out);
            ArsenalGraft.LOGGER.info("[magicCoreVisualShot] generated rift_magic_core_concept_comparison.png");
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    private static boolean artAuditEnabled() {
        return Boolean.getBoolean("arsenalgraft.artAudit");
    }

    private static File configuredArtAuditFile(Minecraft mc, String property, String context) {
        String configured = System.getProperty(property, "").trim();
        if (configured.isBlank()) {
            ArsenalGraft.LOGGER.warn("[{}] art audit enabled but {} is not configured", context, property);
            return null;
        }
        File file = new File(configured);
        if (file.isAbsolute()) {
            return file;
        }
        String projectDir = System.getProperty("arsenalgraft.projectDir", "");
        File root = projectDir.isBlank() ? new File(mc.gameDirectory, "..") : new File(projectDir);
        return new File(root, configured);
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

    private static BufferedImage buildCoreThreeViewSheet(BufferedImage front, BufferedImage side,
                                                        BufferedImage top) {
        int tileW = 560;
        int tileH = 360;
        int labelH = 30;
        int gap = 8;
        BufferedImage sheet = new BufferedImage(tileW * 3 + gap * 2, tileH + labelH,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = sheet.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setColor(java.awt.Color.BLACK);
        graphics.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        drawLabeledCoreTile(graphics, front, "FRONT", 0, 0, tileW, tileH, labelH);
        drawLabeledCoreTile(graphics, side, "SIDE", tileW + gap, 0, tileW, tileH, labelH);
        drawLabeledCoreTile(graphics, top, "TOP", (tileW + gap) * 2, 0, tileW, tileH, labelH);
        graphics.dispose();
        return sheet;
    }

    private static BufferedImage buildCoreConceptComparison(BufferedImage concept,
                                                           BufferedImage realThreeView) {
        int width = realThreeView.getWidth();
        int conceptH = 520;
        int labelH = 30;
        int gap = 8;
        BufferedImage sheet = new BufferedImage(width, labelH + conceptH + gap + labelH + realThreeView.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = sheet.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setColor(java.awt.Color.BLACK);
        graphics.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        drawLabeledCoreTile(graphics, concept, "CONCEPT THREE-VIEW",
                0, 0, width, conceptH, labelH);
        drawLabeledCoreTile(graphics, realThreeView, "REAL CLIENT THREE-VIEW",
                0, labelH + conceptH + gap, width, realThreeView.getHeight(), labelH);
        graphics.dispose();
        return sheet;
    }

    private static void drawLabeledCoreTile(Graphics2D graphics, BufferedImage image, String label,
                                            int x, int y, int w, int h, int labelH) {
        drawCoreTile(graphics, image, x, y + labelH, w, h);
        graphics.setColor(java.awt.Color.WHITE);
        graphics.drawString(label, x + 12, y + 20);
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
        // 统一终端:5 个常驻标签;文字适配按实际宽度校验。
        int tabW = RiftPanelLayout.tabWidth(5);
        addFit(mc, fits, "tab_overview", tabW, Component.translatable("gui.arsenalgraft.tab_overview"));
        addFit(mc, fits, "tab_workshop", tabW, Component.translatable("gui.arsenalgraft.tab_workshop"));
        addFit(mc, fits, "tab_hosts", tabW, Component.translatable("gui.arsenalgraft.tab_hosts"));
        addFit(mc, fits, "tab_skills", tabW, Component.translatable("gui.arsenalgraft.tab_skills"));
        addFit(mc, fits, "tab_rift", tabW, Component.translatable("gui.arsenalgraft.tab_rift"));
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
                ArsenalScreenStyle.percent(visual.altarIntegrity())));
        addFit(mc, fits, "extraction", rightW, Component.translatable("gui.arsenalgraft.rift_extraction",
                ArsenalScreenStyle.percent(visual.extractionRate())));
        addFit(mc, fits, "vessel", rightW, Component.translatable("gui.arsenalgraft.rift_vessel",
                ArsenalScreenStyle.percent(visual.vesselFill())));
        addFit(mc, fits, "depletion", rightW, Component.translatable("gui.arsenalgraft.rift_depletion",
                Component.translatable(visual.depletionBand().translationKey()),
                ArsenalScreenStyle.percent(visual.dimensionDepletion())));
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
                            i + 1, name, ArsenalScreenStyle.percent(host.healthRatio()), mode));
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
                mc.options.fov().get(), mc.options.cloudStatus().get());
        mc.options.cloudStatus().set(CloudStatus.OFF);
    }

    private static void finish(Minecraft mc) {
        String prefix = MECHANICAL_CORE_VISUAL_ENABLED ? "mechanicalCoreVisualShot"
                : MAGIC_CORE_VISUAL_ENABLED ? "magicCoreVisualShot"
                : MODULAR_PREVIEW_ENABLED ? "modularResourcePreview" : "riftAutoShot";
        AutoShotSupport.complete(mc, prefix, "脚本阶段完成；绘制调用覆盖不代表美术质量通过");
        close(mc);
    }

    private static void close(Minecraft mc) {
        done = true;
        if (optionSnapshot != null) {
            mc.options.hideGui = optionSnapshot.hideGui();
            mc.options.gamma().set(optionSnapshot.gamma());
            mc.options.fov().set(optionSnapshot.fov());
            mc.options.cloudStatus().set(optionSnapshot.cloudStatus());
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
        if (MODULAR_PREVIEW_ENABLED) {
            BlockPos previewAltar = RiftDebugPreviewState.previewAltarPos(level.dimension());
            if (previewAltar != null
                    && level.getBlockState(previewAltar).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                cachedAltar = previewAltar;
                return previewAltar;
            }
        }
        BlockPos expected = center.offset(AUTOSHOT_ALTAR_X_OFFSET, 0, AUTOSHOT_ALTAR_Z_OFFSET);
        if (level.getBlockState(expected).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            cachedAltar = expected;
            return expected;
        }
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

    private static void openOrCreateAutoShotWorld(Minecraft mc) {
        File levelDat = new File(new File(new File(mc.gameDirectory, "saves"), WORLD_NAME), "level.dat");
        if (levelDat.isFile()) {
            ArsenalGraft.LOGGER.info("[riftAutoShot] opening singleplayer world {}", WORLD_NAME);
            mc.createWorldOpenFlows().openWorld(WORLD_NAME, () -> {
                ArsenalGraft.LOGGER.warn("[riftAutoShot] failed to open world {}; creating fresh validation world",
                        WORLD_NAME);
                createFreshAutoShotWorld(mc);
            });
            return;
        }
        ArsenalGraft.LOGGER.warn("[riftAutoShot] validation world {} has no level.dat; creating fresh world",
                WORLD_NAME);
        createFreshAutoShotWorld(mc);
    }

    private static void createFreshAutoShotWorld(Minecraft mc) {
        LevelSettings settings = new LevelSettings(
                WORLD_NAME,
                GameType.CREATIVE,
                false,
                Difficulty.PEACEFUL,
                true,
                new GameRules(),
                WorldDataConfiguration.DEFAULT);
        WorldOptions options = new WorldOptions(20260707L, true, false);
        mc.createWorldOpenFlows().createFreshLevel(
                WORLD_NAME,
                settings,
                options,
                WorldPresets::createNormalWorldDimensions,
                null);
    }

    private record OptionSnapshot(boolean hideGui, double gamma, int fov, CloudStatus cloudStatus) {
    }

    private record RiftRitualStateSnapshot(RiftRitualRoute route, RiftRitualPhase phase,
                                           float extractionRate, float altarIntegrity, float vesselFill,
                                           float vesselExposure, float governorStability, int deployedHosts) {
    }

    private enum MechanicalCoreView {
        FRONT(50, 3.50D, -5.0F),
        SIDE(50, 3.50D, -5.0F),
        TOP(50, 3.75D, 86.0F),
        FAR(60, 3.50D, -2.0F),
        NEAR(75, 3.00D, 0.0F);

        private final int fov;
        private final double targetY;
        private final float fallbackPitch;

        MechanicalCoreView(int fov, double targetY, float fallbackPitch) {
            this.fov = fov;
            this.targetY = targetY;
            this.fallbackPitch = fallbackPitch;
        }
    }

    private enum MagicCoreView {
        FRONT(38, 4.60D, -8.0F),
        SIDE(38, 4.60D, -8.0F),
        TOP(58, 3.80D, 88.0F);

        private final int fov;
        private final double targetY;
        private final float fallbackPitch;

        MagicCoreView(int fov, double targetY, float fallbackPitch) {
            this.fov = fov;
            this.targetY = targetY;
            this.fallbackPitch = fallbackPitch;
        }
    }

    private enum MagicCoreFocusView {
        PYLON_CLOSE(31, -3.08D, 3.52D, -7.38D, -5.45D, 4.05D, -13.20D, -4.0F),
        PYLON_BASE(42, -3.08D, 0.86D, -7.38D, -6.20D, 1.95D, -15.20D, 2.0F),
        CENTER_CLOSE(34, 0.0D, 4.10D, 0.0D, 5.66D, 6.45D, -13.66D, -4.0F);

        private final int fov;
        private final double targetX;
        private final double targetY;
        private final double targetZ;
        private final double eyeX;
        private final double eyeY;
        private final double eyeZ;
        private final float fallbackPitch;

        MagicCoreFocusView(int fov, double targetX, double targetY, double targetZ,
                           double eyeX, double eyeY, double eyeZ, float fallbackPitch) {
            this.fov = fov;
            this.targetX = targetX;
            this.targetY = targetY;
            this.targetZ = targetZ;
            this.eyeX = eyeX;
            this.eyeY = eyeY;
            this.eyeZ = eyeZ;
            this.fallbackPitch = fallbackPitch;
        }
    }
}
