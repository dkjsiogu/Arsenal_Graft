package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCoreAcceptanceChecklistTest {
    private static final String CORE_ASSET = "assets/arsenalgraft/rift_core/cores/default.json";
    private static final String ACCEPTANCE_ASSET = "tools/rift-art-acceptance/default.json";

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void defaultChecklistDefinesRepeatableValidationEnvironment() {
        JsonObject spec = loadJson(ACCEPTANCE_ASSET);
        JsonObject commands = spec.getAsJsonObject("commands");
        JsonObject gates = spec.getAsJsonObject("globalGates");

        assertCommandContains(commands, "compile", "compileJava");
        assertCommandContains(commands, "test", "test --rerun-tasks");
        assertCommandContains(commands, "build", "build");
        assertCommandContains(commands, "renderMagicParts", "mode=magic-parts");
        assertCommandContains(commands, "renderMagicParts", "outDir=build/model-preview/magic-parts");
        assertCommandContains(commands, "renderMagicOrthographic", "mode=magic-orthographic");
        assertCommandContains(commands, "renderMagicOrthographic", "outDir=build/model-preview/magic-orthographic");
        assertCommandContains(commands, "runClient", "-Darsenalgraft.useRunMods=true");
        assertCommandContains(commands, "runClient", "-Darsenalgraft.riftAutoShot=true");
        assertCommandContains(commands, "runClient", "-Darsenalgraft.quickPlaySingleplayer=devworld");
        assertCommandContains(commands, "runClientMechanicalCoreVisual",
                "runClientMechanicalCoreVisual");
        assertFalse(commands.get("runClientMechanicalCoreVisual").getAsString()
                        .contains("riftAutoShot=true"),
                "mechanical core visual command must not use the full rift auto-shot flow");
        assertCommandContains(commands, "runClientMagicCoreVisual",
                "runClientMagicCoreVisual");
        assertCommandContains(commands, "runClientMagicCoreVisual",
                "-Darsenalgraft.artAudit=true");
        assertCommandContains(commands, "runClientMagicCoreVisual",
                "magic-hollow-rune-vessel-activated-orthographic-v3.png");
        assertFalse(commands.get("runClientMagicCoreVisual").getAsString()
                        .contains("riftAutoShot=true"),
                "magic core visual command must not use the full rift auto-shot flow");

        assertEquals(RiftCoreModelValidation.MIN_PARTS_PER_CORE,
                gates.get("minPartsPerSide").getAsInt());
        assertEquals("effect fidelity, not fixed dimensions", gates.get("sizePolicy").getAsString());
        assertEquals(RiftCoreModelValidation.MIN_VESSEL_VISIBILITY,
                gates.get("minVesselVisibility").getAsFloat(), 0.001F);
        assertEquals(RiftCoreModelValidation.MIN_CONNECTION_PORTS,
                gates.get("minConnectionPorts").getAsInt());
        assertEquals(RiftCoreModelValidation.MAX_MONOLITH_RISK,
                gates.get("maxMonolithRisk").getAsFloat(), 0.001F);
        assertEquals(RiftCoreModelValidation.MIN_GROUPS_PER_CORE,
                gates.get("minGroupsPerSide").getAsInt());
        assertEquals(RiftCoreModelValidation.MIN_MATERIALS_PER_CORE,
                gates.get("minMaterialsPerSide").getAsInt());
        assertEquals(RiftCoreModelValidation.MIN_TEXTURES_PER_CORE,
                gates.get("minTexturesPerSide").getAsInt());
        assertEquals(RiftCoreModelValidation.MIN_FINE_DETAIL_RATIO,
                gates.get("minFineDetailRatio").getAsFloat(), 0.001F);
        assertEquals(RiftCoreModelValidation.MIN_ROTATED_DETAIL_RATIO,
                gates.get("minRotatedDetailRatio").getAsFloat(), 0.001F);
        assertEquals(RiftCoreModelValidation.MAX_FULL_BRIGHT_RATIO,
                gates.get("maxFullBrightRatio").getAsFloat(), 0.001F);
        assertEquals(2, gates.get("detailCameraSettleTicks").getAsInt());
        assertEquals(4, gates.get("requiredCoreDetailScreenshots").getAsInt());
    }

    @Test
    void normalRuntimeKeepsArtAuditOptionalAndConfigured() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String build = Files.readString(project.resolve("build.gradle"), StandardCharsets.UTF_8);
        String autoShot = Files.readString(project.resolve(
                "src/validation/java/com/arsenalgraft/client/RiftAcceptanceAutoShot.java"), StandardCharsets.UTF_8);

        assertTrue(build.contains("systemProperty 'arsenalgraft.artAudit'"),
                "runClient should expose art audit as an explicit system property");
        assertTrue(build.contains("System.getProperty('arsenalgraft.artAudit', 'false')"),
                "normal runClient/build should leave art audit disabled by default");
        assertTrue(autoShot.contains("private static boolean artAuditEnabled()"),
                "concept comparison should have a single explicit art audit gate");
        assertTrue(autoShot.contains("Boolean.getBoolean(\"arsenalgraft.artAudit\")"),
                "runtime screenshot tooling should only enter art audit by explicit property");
        assertTrue(autoShot.contains("skipped concept comparison; enable -Darsenalgraft.artAudit=true"),
                "normal visual screenshots should not fail when art audit inputs are absent");
        assertTrue(autoShot.contains("configuredArtAuditFile"),
                "concept sources should be configured through art-audit properties");
        assertTrue(autoShot.contains("arsenalgraft.mechanicalCoreConceptThreeView"));
        assertTrue(autoShot.contains("arsenalgraft.magicCoreConceptThreeView"));
        assertFalse(autoShot.contains("docs/concepts/mechanical-core"),
                "runtime screenshot tooling must not hardcode mechanical concept docs");
        assertFalse(autoShot.contains("docs/concepts/magic-core"),
                "runtime screenshot tooling must not hardcode magic concept docs");
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void gradleDefinesDedicatedMechanicalCoreVisualRunTask() throws Exception {
        Path buildFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("build.gradle");
        String build = Files.readString(buildFile, StandardCharsets.UTF_8);

        assertTrue(build.contains("mechanicalCoreVisualValidation"),
                "build.gradle should route dedicated mechanical visual runs");
        assertTrue(build.contains("tasks.register('runClientMechanicalCoreVisual')"),
                "build.gradle should expose a dedicated mechanical visual task");
        assertTrue(build.contains("dependsOn tasks.named('runClient')"),
                "mechanical visual task should run the real client");
        assertTrue(build.contains("focusedCoreVisualValidation ? 'devworld' : ''"),
                "focused core visual tasks should default to the visual validation world");
        assertTrue(build.contains("focusedCoreVisualValidation ? 'false' : 'true'"),
                "focused core visual tasks should exclude unrelated Ars Nouveau runtime by default");
        assertTrue(build.contains("systemProperty 'arsenalgraft.projectDir'"),
                "mechanical visual task should expose the project root for concept comparison output");
        assertTrue(build.contains("Mechanical and magic core visual validation are mutually exclusive"),
                "focused core visual tasks should reject mixed mechanical and magic runs");
        assertTrue(build.contains("tasks.named('runClient').configure")
                        && build.contains("dependsOn tasks.named('disableRunClientConfigWatcher')"),
                "real client visual validation should disable NeoForge config watching before runClient");
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void dedicatedMechanicalCoreVisualFlowRejectsStaleScreenshots() throws Exception {
        Path autoShotFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/validation/java/com/arsenalgraft/client/RiftAcceptanceAutoShot.java");
        Path actionPacketFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/network/RiftRitualActionPacket.java");
        String autoShot = Files.readString(autoShotFile, StandardCharsets.UTF_8);
        String actionPacket = Files.readString(actionPacketFile, StandardCharsets.UTF_8);

        assertTrue(autoShot.contains("clearMechanicalCoreVisualOutputs(mc)"),
                "mechanical visual flow should clear prior screenshot evidence before capture");
        assertTrue(autoShot.contains("cannot delete stale screenshot"),
                "mechanical visual flow should fail instead of reusing undeletable stale screenshots");
        assertTrue(autoShot.contains("rift_mechanical_core_front.png"));
        assertTrue(autoShot.contains("rift_mechanical_core_side.png"));
        assertTrue(autoShot.contains("rift_mechanical_core_top.png"));
        assertTrue(autoShot.contains("rift_mechanical_core_three_view.png"));
        assertTrue(autoShot.contains("artAuditEnabled()"),
                "concept comparison should be optional art audit behavior");
        assertTrue(autoShot.contains("arsenalgraft.mechanicalCoreConceptThreeView"),
                "mechanical concept source should be configured, not read from docs by convention");
        assertFalse(autoShot.contains("docs/concepts/mechanical-core"),
                "runtime screenshot tooling must not hardcode docs concept paths");
        assertTrue(autoShot.contains("[mechanicalCoreVisualShot] visual coverage ready for three-view capture"),
                "mechanical visual flow should capture screenshots after visual coverage, not fixed size gates");
        assertTrue(autoShot.contains("prepareWorldScreenshot(mc, \"mechanicalCoreVisualShot\""),
                "mechanical visual flow must delay screenshots if a menu is open");
        assertTrue(autoShot.contains("refusing world screenshot"),
                "world screenshots must fail instead of accepting a screen overlay");
        assertTrue(actionPacket.contains("Boolean.getBoolean(\"arsenalgraft.mechanicalCoreVisualShot\")"),
                "mechanical scene preparation must be available to the dedicated visual flow");
        assertTrue(actionPacket.contains("level.setDayTime(6000L)"),
                "mechanical visual comparison scene must lock daylight for repeatable three-view evidence");
        assertTrue(actionPacket.contains("level.setWeatherParameters(0, 0, false, false)"),
                "mechanical visual comparison scene must lock clear weather");
        assertTrue(actionPacket.contains("[mechanicalCoreVisualShot]")
                        && actionPacket.contains("prepared fixed daylight clear-weather scene"),
                "mechanical visual flow should log the fixed comparison environment");
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void dedicatedMagicCoreVisualFlowRejectsStaleScreenshots() throws Exception {
        Path autoShotFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/validation/java/com/arsenalgraft/client/RiftAcceptanceAutoShot.java");
        Path actionPacketFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/network/RiftRitualActionPacket.java");
        String autoShot = Files.readString(autoShotFile, StandardCharsets.UTF_8);
        String actionPacket = Files.readString(actionPacketFile, StandardCharsets.UTF_8);
        String compactPacket = actionPacket.replace("\r", "").replaceAll("\\s+", "");

        assertTrue(autoShot.contains("clearMagicCoreVisualOutputs(mc)"),
                "magic visual flow should clear prior screenshot evidence before capture");
        assertTrue(autoShot.contains("[magicCoreVisualShot] cannot delete stale screenshot"),
                "magic visual flow should fail instead of reusing undeletable stale screenshots");
        assertTrue(autoShot.contains("rift_magic_core_front.png"));
        assertTrue(autoShot.contains("rift_magic_core_side.png"));
        assertTrue(autoShot.contains("rift_magic_core_top.png"));
        assertTrue(autoShot.contains("rift_magic_core_three_view.png"));
        assertTrue(autoShot.contains("artAuditEnabled()"),
                "concept comparison should be optional art audit behavior");
        assertTrue(autoShot.contains("arsenalgraft.magicCoreConceptThreeView"),
                "magic concept source should be configured, not read from docs by convention");
        assertFalse(autoShot.contains("docs/concepts/magic-core"),
                "runtime screenshot tooling must not hardcode docs concept paths");
        assertTrue(autoShot.contains("buildCoreThreeViewSheet(front, side, top)"),
                "three-view sheet composition should use side-neutral helper names");
        assertTrue(autoShot.contains("focused core visual shots must not run the full rift auto-shot flow"),
                "focused magic/mechanical three-view flows must not mix with the full rift auto-shot sequence");
        assertFalse(autoShot.contains("buildMechanicalCoreThreeViewSheet"),
                "magic visual flow should not depend on mechanically named sheet builders");
        assertFalse(autoShot.contains("buildMechanicalCoreConceptComparison"),
                "magic visual flow should not depend on mechanically named comparison builders");
        assertTrue(autoShot.contains("Action.PREPARE_MAGIC_CORE_VISUAL_SCENE"),
                "magic visual flow must request a magic-specific scene, not the mechanical scene action");
        assertFalse(methodBody(autoShot, "runMagicCoreVisualShot", "clearMechanicalCoreVisualOutputs")
                        .contains("PREPARE_MECHANICAL_SCENE"),
                "magic visual flow must not call PREPARE_MECHANICAL_SCENE");
        assertTrue(autoShot.contains("[magicCoreVisualShot] magic visual scene ready for image inspection capture"),
                "magic visual flow should log its own ready gate before screenshot capture");
        assertTrue(autoShot.contains("[magicCoreVisualShot] captured magic core front/side/top comparison set"),
                "magic visual flow should log the completed three-view comparison set");
        assertTrue(autoShot.contains("prepareWorldScreenshot(mc, \"magicCoreVisualShot\""),
                "magic visual flow must delay screenshots if a menu is open");
        assertTrue(autoShot.contains("prepareWorldScreenshot(mc, \"modularResourcePreview\""),
                "modular visual flow must delay screenshots if a menu is open");
        assertTrue(autoShot.contains("grabCuboidDiagnosticCloseView"),
                "cuboid diagnostic flow should include a close-up screenshot for near-camera culling");
        assertTrue(autoShot.contains("target=culled_cube"),
                "cuboid diagnostic close-up should target the default culled solid cube");
        assertTrue(actionPacket.contains("Boolean.getBoolean(\"arsenalgraft.magicCoreVisualShot\")"),
                "magic visual flow must be able to prepare the real client comparison scene");
        assertTrue(actionPacket.contains("PREPARE_MAGIC_CORE_VISUAL_SCENE"),
                "network action list should expose a magic-specific visual preparation action");
        assertTrue(actionPacket.contains("prepareMagicCoreVisualScene"),
                "server scene setup should have a magic-specific entry point");
        assertTrue(actionPacket.contains("magic visual rift"),
                "magic visual scene setup should not log a mechanical scene");
        assertTrue(actionPacket.contains("[magicCoreVisualShot]"),
                "magic visual flow should log the fixed comparison environment");
        assertTrue(actionPacket.contains("new SyncRiftDebugPreviewPacket(modularPreview, level.dimension(), origin)"),
                "modular resource preview must be scoped to its isolated target altar and dimension");
        assertTrue(actionPacket.contains("new SyncRiftDebugPreviewPacket(\"\", level.dimension(), BlockPos.ZERO)"),
                "normal visual scenes must clear temporary modular preview state");
        assertTrue(compactPacket.contains("Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),12,28,24);"),
                "magic visual scene should keep local floor radius but clear the full camera sightline");
        assertTrue(compactPacket.contains("Blocks.DEEPSLATE_TILES.defaultBlockState(),7,7,10);"),
                "mechanical visual scene should keep its original compact clearing volume");
        assertTrue(actionPacket.contains("boundedClearHeight"),
                "visual scene clearing should stay bounded by world height");
    }

    @Test
    void magicRendererUsesModularSkeletonInsteadOfLegacyMagicStack() throws Exception {
        Path rendererFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/rift/RiftMechanicalAltarRenderer.java");
        Path libraryFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/rift/RiftCorePartLibrary.java");
        Path primitiveFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/rift/RiftMagicCorePrimitiveRenderer.java");
        Path vesselFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/rift/RiftMagicCoreVesselRenderer.java");
        Path renderTypesFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/rift/RiftVfxRenderTypes.java");
        String renderer = Files.readString(rendererFile, StandardCharsets.UTF_8);
        String library = Files.readString(libraryFile, StandardCharsets.UTF_8);
        String primitive = Files.readString(primitiveFile, StandardCharsets.UTF_8);
        String vessel = Files.readString(vesselFile, StandardCharsets.UTF_8);
        String renderTypes = Files.readString(renderTypesFile, StandardCharsets.UTF_8);
        String starRenderType = renderTypes.substring(
                renderTypes.indexOf("static final RenderType VORTEX_STAR_GLOW"),
                renderTypes.indexOf("private RiftVfxRenderTypes"));
        String renderBody = methodBody(renderer, "public void render(",
                "@Override\n    public boolean shouldRenderOffScreen");

        assertTrue(library.contains("MAGIC_CORE_MODULAR_SKELETON = \"magic_core_modular_skeleton\""),
                "magic whole-core render path should target the signed-off modular skeleton");
        assertTrue(renderBody.contains("RiftCorePartLibrary.renderMagicModularCore"),
                "magic render path should draw the modular skeleton resource");
        assertTrue(library.contains("RiftMagicCorePrimitiveRenderer.render"),
                "magic modular skeleton should add high-order ring/energy primitives beyond cuboids");
        assertTrue(primitive.contains("EnergyVfxPrimitives.coloredVertex")
                        && primitive.contains("EnergyVfxPrimitives.cameraFacingBeam"),
                "magic primitive layer should reuse shared triangle-safe energy vertex helpers");
        assertFalse(primitive.contains("EnergyVfxPrimitives.quad")
                        || primitive.contains("EnergyVfxPrimitives.spark")
                        || primitive.contains("EnergyVfxPrimitives.segmentXZ"),
                "magic primitive layer uses TRIANGLES RenderTypes and must not emit quad-topology helpers");
        assertTrue(primitive.contains("RiftMagicCoreVesselRenderer.renderOcclusion")
                        && primitive.contains("RiftMagicCoreVesselRenderer.renderTranslucent"),
                "magic vessel must keep distinct dark-shell and depth-tested luminous passes");
        assertTrue(renderer.contains("RiftMagicVortexRenderer.render")
                        && renderer.contains("RiftMagicCorePrimitiveRenderer.renderCreationStar"),
                "creation star must render after the dark vortex so the hollow chamber cannot erase it");
        assertTrue(primitive.contains("buffer.getBuffer(RiftVfxRenderTypes.VORTEX_STAR_GLOW)")
                        && primitive.contains("drawCreationStar(star, matrix, time)")
                        && primitive.contains("drawCreationStarHalo(halo, matrix, time)"),
                "creation star body must use a late depth-tested pass while only its low-alpha halo bypasses depth");
        assertFalse(primitive.contains("drawCreationStar(overlay, matrix, time)"),
                "the full creation star must never return to the no-depth overlay pass");
        assertTrue(starRenderType.contains("LEQUAL_DEPTH_TEST")
                        && !starRenderType.contains("NO_DEPTH_TEST"),
                "the dedicated creation-star batch must retain real depth testing");
        assertTrue(vessel.contains("int alpha = shadow ? 58 : 94")
                        && vessel.contains("float width = shadow ? 0.045F : 0.030F"),
                "vessel aperture locks must retain the reduced shadow accumulation contract");
        assertTrue(renderBody.contains("RiftCorePartLibrary.magicModularCoreMetrics"),
                "magic scale validation should record modular skeleton metrics");
        assertTrue(renderBody.contains("RiftDebugPreviewState.modularResourcePreview(dimension, altar.getBlockPos())"),
                "debug modular previews must be scoped to the selected altar dimension and position");
        assertFalse(renderBody.contains("System.getProperty(\"arsenalgraft.modularResourcePreview\")"),
                "runtime rendering must not let the preview system property replace every magic core");
        assertFalse(renderBody.contains("renderMagicCoreDynamics("),
                "modular magic path must not stack legacy direction-2 dynamic vessel work");
        assertFalse(renderBody.contains("renderMagicContinuousRuneVessel("),
                "modular magic path must not stack legacy continuous hollow vessel work");
        assertFalse(renderer.contains("private static void drawSegment"),
                "rift renderer must not keep private lightning segment emitters beside EnergyVfxPrimitives");
        assertFalse(renderer.contains("consumer.addVertex(matrix"),
                "rift renderer must route low-level lightning vertices through shared primitives");
    }

    @Test
    void magicCoreKeepsNarrowOuterDiscAndOrderedPageDepthTracks() {
        float outerDiscWidth = RiftMagicCorePrimitiveRenderer.OUTER_DISC_OUTER_RADIUS
                - RiftMagicCorePrimitiveRenderer.OUTER_DISC_INNER_RADIUS;

        assertTrue(outerDiscWidth > 0.0F && outerDiscWidth <= 0.30F,
                "outer ritual glow must stay a narrow rail instead of returning to a solid purple disc");
        assertTrue(RiftMagicCorePrimitiveRenderer.PAGE_ORBIT_MIDDLE_RADIUS
                        - RiftMagicCorePrimitiveRenderer.PAGE_ORBIT_NEAR_RADIUS >= 0.60F,
                "near and middle page tracks need visible radial separation");
        assertTrue(RiftMagicCorePrimitiveRenderer.PAGE_ORBIT_FAR_RADIUS
                        - RiftMagicCorePrimitiveRenderer.PAGE_ORBIT_MIDDLE_RADIUS >= 0.60F,
                "middle and far page tracks need visible radial separation");
        assertTrue(RiftMagicCorePrimitiveRenderer.CREATION_STAR_BASE_RADIUS >= 1.0F,
                "creation star must remain large enough to lead the hollow vessel silhouette");
        assertEquals(3, RiftMagicCorePrimitiveRenderer.UPPER_CROWN_TIER_COUNT,
                "upper crown must retain three solid dark tiers behind its restrained glow");
    }

    @Test
    void magicVortexCameraBeamsUseSharedEnergyPrimitive() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String vortex = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/client/rift/RiftMagicVortexRenderer.java"), StandardCharsets.UTF_8);
        String shared = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/client/renderer/EnergyVfxPrimitives.java"), StandardCharsets.UTF_8);
        String beamBody = methodBody(vortex, "drawCameraFacingBeam", "renderRing");

        assertTrue(shared.contains("cameraFacingBeam"),
                "camera-facing energy beams should live in shared rendering primitives");
        assertTrue(shared.contains("coloredVertex("),
                "raw untextured colored vertices should live in shared rendering primitives");
        assertEquals(1, occurrences(shared, "consumer.addVertex(matrix"),
                "shared energy primitive should funnel raw colored vertices through one entry point");
        assertTrue(vortex.contains("EnergyVfxPrimitives.cameraFacingBeam"),
                "rift magic vortex beams should delegate to the shared primitive");
        assertTrue(vortex.contains("EnergyVfxPrimitives.coloredVertex"),
                "rift magic vortex bare vertices should delegate to the shared primitive");
        assertTrue(beamBody.contains("EnergyVfxPrimitives.cameraFacingBeam"));
        assertFalse(vortex.contains("private static void drawBeamQuad"),
                "rift magic vortex must not keep a private beam quad emitter beside EnergyVfxPrimitives");
        assertFalse(vortex.contains("private static void vertex("),
                "rift magic vortex must not keep a private raw vertex emitter beside EnergyVfxPrimitives");
        assertFalse(vortex.contains("consumer.addVertex(matrix"),
                "rift magic vortex must route low-level colored vertices through shared primitives");
    }

    @Test
    void cuboidRenderersShareOneMeshEmitterAndKeepCullFastPath() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String rift = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/client/rift/RiftCuboidRenderer.java"), StandardCharsets.UTF_8);
        String arm = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/client/renderer/MechanicalArmCuboidRenderer.java"),
                StandardCharsets.UTF_8);
        String shared = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/client/renderer/CuboidMeshEmitter.java"), StandardCharsets.UTF_8);

        assertTrue(rift.contains("CuboidMeshEmitter.cube"),
                "rift cuboids must use the shared winding-correct mesh emitter");
        assertTrue(arm.contains("CuboidMeshEmitter.cube"),
                "mechanical arm cuboids must use the shared winding-correct mesh emitter");
        assertFalse(rift.contains("private void addQuad"),
                "rift renderer must not keep a divergent cuboid face emitter");
        assertFalse(arm.contains("private void addQuad"),
                "mechanical arm renderer must not keep a divergent cuboid face emitter");
        assertTrue(rift.contains("RenderType.entitySolid(texture)")
                        && rift.contains("RenderType.entityCutout(texture)"),
                "opaque vanilla/custom rift cuboids should keep the solid fast path while rune overlays use cutout");
        assertTrue(rift.contains("isRiftOverlayTexture")
                        && rift.contains("textures/rift_core/pylon_glowing_rune.png")
                        && rift.contains("textures/rift_core/ring_segment_runes.png")
                        && rift.contains("textures/rift_core/dynamic_state_layer.png"),
                "rift renderer must classify overlay cutouts by concrete transparent textures, not by the whole rift_core directory");
        assertTrue(arm.contains("RenderType.entitySolid(METAL_TEXTURE)"),
                "mechanical arm cuboids should stay on the culled solid fast path");
        assertTrue(shared.contains("0, 1, 0") && shared.contains("0, -1, 0")
                        && shared.contains("1, 0, 0") && shared.contains("-1, 0, 0"),
                "shared emitter should explicitly submit all six face normals");
    }

    @Test
    void riftRendererUsesExpandedBoundingBoxWithoutOffscreenBypass() throws Exception {
        Path rendererFile = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/rift/RiftMechanicalAltarRenderer.java");
        String renderer = Files.readString(rendererFile, StandardCharsets.UTF_8);
        String offscreen = methodBody(renderer,
                "public boolean shouldRenderOffScreen",
                "public int getViewDistance");

        assertTrue(offscreen.contains("return false;"),
                "expanded render bounding box should handle close-up culling without forcing off-screen render");
        assertTrue(renderer.contains("return 256;"),
                "large ritual cores should keep an explicit view distance");
        assertTrue(renderer.contains(
                        "AABB.ofSize(Vec3.atCenterOf(blockEntity.getBlockPos()), 48.0D, 24.0D, 48.0D)"),
                "rift altar renderer should expose the full procedural model bounds to frustum culling");
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void magicConceptDirectoryLocksCurrentTargetAndRejectsMechanicalEvidence() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String current = Files.readString(project.resolve("docs/concepts/magic-core/CURRENT.md"),
                StandardCharsets.UTF_8);
        String index = Files.readString(project.resolve("docs/concepts/magic-core/00-index.md"),
                StandardCharsets.UTF_8);
        String workflow = Files.readString(project.resolve("docs/concepts/rift-visual-implementation-workflow.md"),
                StandardCharsets.UTF_8);

        assertTrue(current.contains("唯一短入口"),
                "magic CURRENT.md should be the single short entry point");
        assertTrue(current.contains("| 目标侧 | `magic` |"));
        assertTrue(current.contains("| 专用实机流程 | `runClientMagicCoreVisual` |"));
        assertTrue(current.contains("| 禁止流程 | `runClientMechanicalCoreVisual` |"));
        assertTrue(current.contains("方向③模块化"),
                "magic CURRENT.md should lock direction 3 modular");
        assertTrue(current.contains("本地证据"),
                "magic CURRENT.md should state local evidence status");
        assertTrue(current.contains("runClientMagicCoreVisual --stacktrace"));
        assertTrue(current.contains("06-history/whole-fix-rounds.md"),
                "magic CURRENT.md should reference archived direction 2 rounds");
        assertTrue(current.contains("机器还原度评分"),
                "magic CURRENT.md should use machine fidelity scoring, not human sign-off");

        assertTrue(index.contains("不再新增同职责入口文件"),
                "magic directory map should prevent another competing entry document");
        assertTrue(index.contains("`current/` 是唯一实现真源"));
        assertTrue(index.contains("禁止运行 `runClientMechanicalCoreVisual`"));
        assertTrue(index.contains("本地证据"),
                "magic 00-index.md should state local evidence status");
        assertTrue(index.contains("06-history/whole-fix-rounds.md"),
                "magic 00-index.md should reference archived direction 2 rounds");

        assertTrue(workflow.contains("用户说做什么，就只做什么"));
        assertTrue(workflow.contains("magic 方法体不能调用 `PREPARE_MECHANICAL_SCENE`"));
        assertTrue(workflow.contains("专用三视图流程不能和通用 `riftAutoShot` 混跑"));
        assertTrue(workflow.contains("机器还原度评分"),
                "magic workflow should use machine fidelity scoring, not human sign-off");
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void everyVisualSideHasAssetBackedArtDirection() {
        JsonObject sides = loadJson(ACCEPTANCE_ASSET).getAsJsonObject("sides");
        Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores = loadDefaultCores();

        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            JsonObject art = sides.getAsJsonObject(key(side));
            assertNotNull(art, "missing art direction for " + side);
            assertFalse(art.get("identity").getAsString().isBlank(), side + " identity");
            assertFalse(art.get("phase").getAsString().isBlank(), side + " phase");

            Set<String> assetGroups = new HashSet<>();
            for (RiftCorePartTemplate.Part part : cores.get(side).parts()) {
                assetGroups.add(part.group());
            }
            for (String requiredGroup : strings(art.getAsJsonArray("requiredAssetGroups"))) {
                assertTrue(assetGroups.contains(requiredGroup),
                        side + " missing required asset group " + requiredGroup);
            }
            assertTrue(art.getAsJsonArray("requiredScreenshots").size() >= 2,
                    side + " screenshot coverage");
            assertTrue(art.getAsJsonArray("readability").size() >= 4,
                    side + " readability rules");
            assertTrue(art.getAsJsonArray("failureModes").size() >= 4,
                    side + " failure modes");
            if (side == RiftRitualRoute.VisualSide.MECHANICAL) {
                assertTrue(strings(art.getAsJsonArray("logAnchors")).stream()
                                .anyMatch(anchor -> anchor.contains(
                                        "[mechanicalCoreVisualShot] visual coverage ready for three-view capture")),
                        side + " dedicated three-view visual log anchor");
            } else {
                assertTrue(strings(art.getAsJsonArray("logAnchors")).stream()
                                .anyMatch(anchor -> anchor.contains("[riftCoreScale] validated side=" + side.name())),
                        side + " core scale log anchor");
            }
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void mechanicalChecklistRequiresHorizontalRiftCoreInsteadOfOldPressureStation() {
        JsonObject spec = loadJson(ACCEPTANCE_ASSET);
        JsonObject art = spec.getAsJsonObject("sides").getAsJsonObject("mechanical");
        Set<String> requiredGroups = strings(art.getAsJsonArray("requiredAssetGroups"));
        String positiveText = positiveAcceptanceText(spec, art).toLowerCase(java.util.Locale.ROOT);

        assertTrue(requiredGroups.contains("rift chamber void slit"));
        assertTrue(requiredGroups.contains("rift chamber serrated clamp teeth"));
        assertTrue(requiredGroups.contains("segmented main clamp arms"));
        assertTrue(requiredGroups.contains("world anchor talons and cracked ground"));
        assertTrue(requiredGroups.contains("extraction conduit throats"));
        assertTrue(requiredGroups.contains("pressure governor bridge"));
        assertTrue(requiredGroups.contains("interaction service face"));

        assertTrue(positiveText.contains("horizontal rift"));
        assertTrue(positiveText.contains("black"));
        assertTrue(positiveText.contains("clamp"));
        assertTrue(positiveText.contains("world anchor"));
        assertTrue(positiveText.contains("governor"));
        assertTrue(positiveText.contains("interaction service face"));

        assertFalse(positiveText.contains("industrial pressure station"));
        assertFalse(positiveText.contains("central pressure vessel cage"));
        assertFalse(positiveText.contains("visible pressure fill"));
        assertFalse(positiveText.contains("pressure gauge"));
        assertFalse(positiveText.contains("valves"));
        assertFalse(positiveText.contains("side ports"));
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void magicChecklistRequiresHollowVesselPartsStatesAndStrictFailureModes() {
        JsonObject spec = loadJson(ACCEPTANCE_ASSET);
        JsonObject art = spec.getAsJsonObject("sides").getAsJsonObject("magic");
        Set<String> requiredGroups = strings(art.getAsJsonArray("requiredAssetGroups"));
        Set<String> requiredScreenshots = strings(art.getAsJsonArray("requiredScreenshots"));
        JsonObject visualRuns = art.getAsJsonObject("visualRuns");
        Set<String> dedicatedScreenshots = strings(visualRuns.getAsJsonObject("dedicatedThreeView")
                .getAsJsonArray("requiredScreenshots"));
        Set<String> fullFlowScreenshots = strings(visualRuns.getAsJsonObject("fullStateFlow")
                .getAsJsonArray("requiredScreenshots"));
        String positiveText = sideAcceptanceText(spec, art).toLowerCase(java.util.Locale.ROOT);
        String negativeText = strings(art.getAsJsonArray("failureModes")).toString()
                .toLowerCase(java.util.Locale.ROOT);

        assertTrue(requiredGroups.contains("broken ritual floor"));
        assertTrue(requiredGroups.contains("outer broken circle"));
        assertTrue(requiredGroups.contains("inner counter circle"));
        assertTrue(requiredGroups.contains("eight rune pylons"));
        assertTrue(requiredGroups.contains("central hollow rune vessel"));
        assertTrue(requiredGroups.contains("central hollow rune vessel shadow ribs"));
        assertTrue(requiredGroups.contains("hollow vessel circular keystone ring"));
        assertTrue(requiredGroups.contains("hollow vessel rough stone arch"));
        assertTrue(requiredGroups.contains("hollow vessel rune stone facets"));
        assertTrue(requiredGroups.contains("dominant circular hollow rune halo"));
        assertTrue(requiredGroups.contains("creation star core anchor"));
        assertTrue(requiredGroups.contains("floating torn pages"));
        assertTrue(requiredGroups.contains("upper sigil crown"));
        assertTrue(requiredGroups.contains("etched glyph ladders"));
        assertTrue(requiredGroups.contains("orbiting talisman shards"));
        assertTrue(requiredGroups.contains("floor fracture rune inlays"));
        assertTrue(requiredGroups.contains("vessel inner punctuation marks"));
        assertTrue(requiredGroups.contains("interaction dais"));

        assertTrue(requiredScreenshots.contains("rift_magic_core_running.png"));
        assertTrue(requiredScreenshots.contains("rift_magic_core_front.png"));
        assertTrue(requiredScreenshots.contains("rift_magic_core_side.png"));
        assertTrue(requiredScreenshots.contains("rift_magic_core_top.png"));
        assertTrue(requiredScreenshots.contains("rift_magic_core_three_view.png"));
        assertTrue(requiredScreenshots.contains("rift_magic_core_concept_comparison.png"));
        assertTrue(requiredScreenshots.contains("rift_core_style_sheet.png"));
        assertTrue(requiredScreenshots.contains("rift_core_empty.png"));
        assertTrue(requiredScreenshots.contains("rift_core_filling.png"));
        assertTrue(requiredScreenshots.contains("rift_core_full.png"));
        assertTrue(requiredScreenshots.contains("rift_core_under_attack.png"));
        assertTrue(requiredScreenshots.contains("rift_returning_ritual.png"));
        assertEquals("runClientMagicCoreVisual",
                visualRuns.getAsJsonObject("dedicatedThreeView").get("commandRef").getAsString());
        assertEquals(Set.of(
                        "rift_magic_core_front.png",
                        "rift_magic_core_side.png",
                        "rift_magic_core_top.png",
                        "rift_magic_core_pylon_close.png",
                        "rift_magic_core_pylon_base_close.png",
                        "rift_magic_core_center_close.png",
                        "rift_magic_core_three_view.png",
                        "rift_magic_core_concept_comparison.png"),
                dedicatedScreenshots,
                "dedicated magic visual run must describe exactly the screenshots it produces");
        assertEquals("runClient",
                visualRuns.getAsJsonObject("fullStateFlow").get("commandRef").getAsString());
        assertTrue(fullFlowScreenshots.contains("rift_magic_core_running.png")
                        && fullFlowScreenshots.contains("rift_returning_ritual.png"),
                "full state-flow evidence must remain separate from the dedicated three-view run");

        assertTrue(positiveText.contains("hollow rune vessel"));
        assertTrue(positiveText.contains("rough broken obsidian arch"));
        assertTrue(positiveText.contains("rune stone facets"));
        assertTrue(positiveText.contains("circular hollow rune halo"));
        assertTrue(positiveText.contains("creation star core"));
        assertTrue(positiveText.contains("glyph ladder"));
        assertTrue(positiveText.contains("counter"));
        assertTrue(positiveText.contains("floating torn pages"));
        assertTrue(positiveText.contains("interaction dais"));
        assertTrue(positiveText.contains("capacity"));
        assertTrue(positiveText.contains("under attack"));
        assertTrue(positiveText.contains("returning"));

        assertTrue(negativeText.contains("purple"));
        assertTrue(negativeText.contains("flat floor decal"));
        assertTrue(negativeText.contains("solid pillar"));
        assertTrue(negativeText.contains("beacon tower"));
        assertTrue(negativeText.contains("mob cage"));
        assertTrue(negativeText.contains("real text"));
        assertTrue(negativeText.contains("overexpose"));
        assertTrue(negativeText.contains("scale"));
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void screenshotPlanCoversScaleStyleSideStatesAndStabilization() {
        JsonArray screenshots = loadJson(ACCEPTANCE_ASSET).getAsJsonArray("screenshots");
        Set<String> names = new HashSet<>();
        Map<String, JsonObject> byName = new HashMap<>();
        for (JsonObject screenshot : objects(screenshots)) {
            String name = screenshot.get("name").getAsString();
            names.add(name);
            byName.put(name, screenshot);
        }

        assertTrue(names.contains("rift_core_visual_presence.png"));
        assertTrue(names.contains("rift_mechanical_core_front.png"));
        assertTrue(names.contains("rift_mechanical_core_side.png"));
        assertTrue(names.contains("rift_mechanical_core_top.png"));
        assertTrue(names.contains("rift_mechanical_core_three_view.png"));
        assertTrue(names.contains("rift_mechanical_core_concept_comparison.png"));
        assertTrue(names.contains("rift_magic_core_front.png"));
        assertTrue(names.contains("rift_magic_core_side.png"));
        assertTrue(names.contains("rift_magic_core_top.png"));
        assertTrue(names.contains("rift_magic_core_three_view.png"));
        assertTrue(names.contains("rift_magic_core_concept_comparison.png"));
        assertTrue(names.contains("rift_core_style_sheet.png"));
        assertTrue(names.contains("rift_mechanical_core_priming.png"));
        assertTrue(names.contains("rift_magic_core_running.png"));
        assertTrue(names.contains("rift_core_empty.png"));
        assertTrue(names.contains("rift_core_filling.png"));
        assertTrue(names.contains("rift_core_full.png"));
        assertTrue(names.contains("rift_core_under_attack.png"));
        assertTrue(names.contains("rift_returning_ritual.png"));
        assertTrue(names.contains("rift_bio_core_running.png"));
        assertTrue(names.contains("rift_hybrid_core_critical.png"));
        assertTrue(names.contains("rift_hybrid_stabilized.png"));
        assertTrue(screenshots.size() >= 15);
        assertCameraContains(byName, "rift_mechanical_core_front.png", "front view");
        assertCameraContains(byName, "rift_mechanical_core_side.png", "side view");
        assertCameraContains(byName, "rift_mechanical_core_top.png", "top view");
        assertCameraContains(byName, "rift_mechanical_core_three_view.png", "front, side and top");
        assertCameraContains(byName, "rift_mechanical_core_concept_comparison.png",
                "concept orthographic sheet");
        assertCameraContains(byName, "rift_magic_core_front.png", "front view");
        assertCameraContains(byName, "rift_magic_core_side.png", "side view");
        assertCameraContains(byName, "rift_magic_core_top.png", "top view");
        assertCameraContains(byName, "rift_magic_core_three_view.png", "front, side and top");
        assertCameraContains(byName, "rift_magic_core_concept_comparison.png",
                "magic concept orthographic sheet");
        assertCameraContains(byName, "rift_core_visual_presence.png", "wide visual presence");
        assertCameraContains(byName, "rift_core_style_sheet.png", "independent core detail");
        assertCameraContains(byName, "rift_mechanical_core_priming.png", "detail view");
        assertCameraContains(byName, "rift_magic_core_running.png", "detail view");
        assertCameraContains(byName, "rift_core_filling.png", "capacity");
        assertCameraContains(byName, "rift_core_full.png", "full capacity");
        assertCameraContains(byName, "rift_core_under_attack.png", "under-attack");
        assertCameraContains(byName, "rift_returning_ritual.png", "returning");
        assertCameraContains(byName, "rift_bio_core_running.png", "detail view");
        assertCameraContains(byName, "rift_hybrid_core_critical.png", "detail view");
        assertCameraContains(byName, "rift_hybrid_stabilized.png", "detail view");
    }

    private static void assertCommandContains(JsonObject commands, String key, String expected) {
        assertTrue(commands.get(key).getAsString().contains(expected),
                key + " command should contain " + expected);
    }

    private static Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> loadDefaultCores() {
        return RiftCorePartTemplate.parse(loadJson(CORE_ASSET));
    }

    private static JsonObject loadJson(String path) {
        try (var stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            if (stream != null) {
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    return JsonParser.parseReader(reader).getAsJsonObject();
                }
            }
            Path file = Path.of(System.getProperty("arsenalgraft.projectDir", ".")).resolve(path);
            if (!Files.isRegularFile(file)) {
                throw new IllegalStateException("missing resource " + path);
            }
            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (Exception exception) {
            throw new IllegalStateException("failed to load resource " + path, exception);
        }
    }

    private static Set<String> strings(JsonArray array) {
        Set<String> values = new HashSet<>();
        array.forEach(element -> values.add(element.getAsString()));
        return values;
    }

    private static Set<String> strings(JsonArray array, String member) {
        Set<String> values = new HashSet<>();
        array.forEach(element -> values.add(element.getAsJsonObject().get(member).getAsString()));
        return values;
    }

    private static String positiveAcceptanceText(JsonObject spec, JsonObject art) {
        StringBuilder text = new StringBuilder(512);
        text.append(art.get("identity").getAsString()).append('\n');
        strings(art.getAsJsonArray("requiredAssetGroups")).forEach(value -> text.append(value).append('\n'));
        strings(art.getAsJsonArray("readability")).forEach(value -> text.append(value).append('\n'));
        for (JsonObject screenshot : objects(spec.getAsJsonArray("screenshots"))) {
            if (screenshot.get("name").getAsString().contains("mechanical")
                    || screenshot.get("name").getAsString().equals("rift_core_visual_presence.png")
                    || screenshot.get("name").getAsString().equals("rift_core_style_sheet.png")) {
                strings(screenshot.getAsJsonArray("mustShow")).forEach(value -> text.append(value).append('\n'));
            }
        }
        return text.toString();
    }

    private static String sideAcceptanceText(JsonObject spec, JsonObject art) {
        Set<String> screenshotNames = strings(art.getAsJsonArray("requiredScreenshots"));
        StringBuilder text = new StringBuilder(1024);
        text.append(art.get("identity").getAsString()).append('\n');
        strings(art.getAsJsonArray("requiredAssetGroups")).forEach(value -> text.append(value).append('\n'));
        strings(art.getAsJsonArray("readability")).forEach(value -> text.append(value).append('\n'));
        for (JsonObject screenshot : objects(spec.getAsJsonArray("screenshots"))) {
            if (screenshotNames.contains(screenshot.get("name").getAsString())) {
                text.append(screenshot.get("purpose").getAsString()).append('\n');
                strings(screenshot.getAsJsonArray("mustShow")).forEach(value -> text.append(value).append('\n'));
            }
        }
        return text.toString();
    }

    private static Set<JsonObject> objects(JsonArray array) {
        Set<JsonObject> values = new HashSet<>();
        array.forEach(element -> values.add(element.getAsJsonObject()));
        return values;
    }

    private static String methodBody(String source, String methodName, String nextMethodName) {
        source = source.replace("\r\n", "\n").replace("\r", "\n");
        int start = source.indexOf("private static void " + methodName);
        if (start < 0) {
            start = source.indexOf(methodName);
        }
        int end = source.indexOf("private static void " + nextMethodName, start);
        if (end < 0) {
            end = source.indexOf(nextMethodName, start);
        }
        assertTrue(start >= 0, "missing method " + methodName);
        assertTrue(end > start, "missing method boundary after " + methodName);
        return source.substring(start, end);
    }

    private static int occurrences(String source, String value) {
        int count = 0;
        int index = 0;
        while ((index = source.indexOf(value, index)) >= 0) {
            count++;
            index += value.length();
        }
        return count;
    }

    private static void assertCameraContains(Map<String, JsonObject> screenshots,
                                             String name, String expected) {
        JsonObject screenshot = screenshots.get(name);
        assertNotNull(screenshot, "missing screenshot " + name);
        assertTrue(screenshot.get("camera").getAsString().contains(expected),
                name + " camera should contain " + expected);
    }

    private static String key(RiftRitualRoute.VisualSide side) {
        return switch (side) {
            case MECHANICAL -> "mechanical";
            case MAGIC -> "magic";
            case BIO -> "bio";
            case HYBRID -> "hybrid";
        };
    }
}
