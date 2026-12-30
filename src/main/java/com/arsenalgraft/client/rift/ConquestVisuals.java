package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Locale;

/** 真实巨构上的选址、物流、前线、排异晶核锁链与世界裂痕；体积与碰撞仍由世界构件提供。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestVisuals {
    private static long lastSound;
    private ConquestVisuals() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        CompoundTag snapshot = ClientConquestState.snapshot();
        if (!snapshot.getString("Dimension").equals(mc.level.dimension().location().toString())) return;
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        var selected = snapshot.getCompound("Core");
        if (!selected.isEmpty() && (selected.getString("Status").equals("PREVIEW")
                || selected.getString("Status").equals("BLOCKED") || selected.getString("Status").equals("CHECKING")
                || danger(selected))) {
            CoreLayout layout = CoreRecord.loadLayout(selected.getCompound("Requested"));
            var lines = buffers.getBuffer(RenderType.lines());
            boolean blocked = selected.getString("Status").equals("BLOCKED");
            outline(pose, lines, layout.bounds(), blocked || danger(selected) ? 0xff5f55 : 0x69d9bd);
            if (!layout.equals(layout.terminal())) outline(pose, lines, layout.terminal().bounds(), 0xe3a24b);
            int half = layout.width() / 2;
            for (int x = -half; x < half; x += 16) for (int z = -half; z < half; z += 16) {
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(layout.center().offset(x, 0, z)),
                        Vec3.atLowerCornerOf(layout.center().offset(x + 16, 0, z + 16))).inflate(0, 0.04, 0), 0x426f69);
            }
        }
        for (Tag entry : snapshot.getList("NearbyCores", Tag.TAG_COMPOUND)) {
            CompoundTag core = (CompoundTag) entry;
            if (!danger(core)) continue;
            var layout = CoreRecord.loadLayout(core.getCompound("Requested"));
            var lines = buffers.getBuffer(RenderType.lines());
            outline(pose, lines, layout.bounds(), 0xff5f55);
            if (core.getString("Status").equals("CLEARING")) {
                var volume = new com.arsenalgraft.rift.conquest.CoreClearance(layout);
                int index = Math.min(core.getInt("Cleared"), volume.volume() - 1);
                var chunk = new net.minecraft.world.level.ChunkPos(volume.position(index));
                outline(pose, lines, new AABB(chunk.getMinBlockX(), layout.bounds().minY, chunk.getMinBlockZ(),
                        chunk.getMaxBlockX() + 1, layout.bounds().maxY, chunk.getMaxBlockZ() + 1), 0xffbe65);
            }
        }
        CompoundTag battle = snapshot.getCompound("Battle");
        boolean activeBattle = !selected.isEmpty() && !battle.isEmpty() && !battle.getBoolean("Done");
        if (activeBattle) {
            var layout = CoreRecord.loadLayout(selected.getCompound("Layout"));
            var lines = buffers.getBuffer(RenderType.lines());
            int[] jammed = battle.getIntArray("JammedFronts");
            for (int front : battle.getIntArray("Fronts")) {
                boolean isJammed = containsInt(jammed, front);
                int frontColor = isJammed ? 0xff3b4e : 0xffb44a;
                BlockPos node = layout.node(front);
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(node.offset(-5, 0, -5)),
                        Vec3.atLowerCornerOf(node.offset(6, 0, 6))).inflate(0, 0.1, 0), frontColor);
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(node.offset(-1, 0, -1)),
                        Vec3.atLowerCornerOf(node.offset(2, 8, 2))), frontColor);
            }
            int blockerColor = battle.contains("BlockerBeamColor") ? battle.getInt("BlockerBeamColor") : 0xff2e63;
            for (long packed : battle.getLongArray("AnchorPositions")) {
                BlockPos anchorPos = BlockPos.of(packed);
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(anchorPos.offset(-1, 0, -1)),
                        Vec3.atLowerCornerOf(anchorPos.offset(2, 3, 2))).inflate(0.15), blockerColor);
            }
        }
        buffers.endBatch(RenderType.lines());
        float time = mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Tag entry : snapshot.getList("NearbyCores", Tag.TAG_COMPOUND)) {
            CompoundTag core = (CompoundTag) entry;
            if (core.getInt("PlacedCount") == 0) continue;
            CoreLayout layout = CoreRecord.loadLayout(core.getCompound("Layout"));
            if (layout.center().distSqr(mc.player.blockPosition()) > 512 * 512) continue;
            boolean ownBattle = selected.hasUUID("Id") && selected.getUUID("Id").equals(core.getUUID("Id"));
            double inflateXZ = Math.max(layout.bodyWidth() * 1.70, 128.0);
            double inflateY = Math.max(layout.height() * 1.05, 96.0);
            if (event.getFrustum().isVisible(layout.bounds().inflate(inflateXZ, inflateY, inflateXZ))) {
                ConquestCoreRenderer.render(mc, pose, camera, core, layout, ownBattle ? battle : new CompoundTag(), time);
            }
            var vortex = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
            flow(pose.last().pose(), vortex, camera, layout, ownBattle ? battle : new CompoundTag(), time);
            if (ownBattle && activeBattle) {
                renderAnchorLockBeams(pose.last().pose(), vortex, camera, layout, battle, time);
            }
        }
        var dimension = ClientConquestState.currentDimension();
        if (dimension != null && dimension.stage() > 0) {
            fractures(pose.last().pose(), buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW), camera,
                    mc.player.position(), dimension.stage(), mc.level.dimension().equals(net.minecraft.world.level.Level.NETHER));
        }
        pose.popPose();
        buffers.endBatch();
    }

    static String directionKey(int distance, float degrees) {
        if (distance <= 3) return "here";
        if (Math.abs(degrees) <= 25) return "ahead";
        if (Math.abs(degrees) >= 145) return "behind";
        return degrees < 0 ? "left" : "right";
    }

    private static boolean containsInt(int[] arr, int target) {
        for (int v : arr) if (v == target) return true;
        return false;
    }

    private static void outline(PoseStack pose, VertexConsumer lines, AABB box, int color) {
        LevelRenderer.renderLineBox(pose, lines, box, (color >> 16 & 255) / 255f,
                (color >> 8 & 255) / 255f, (color & 255) / 255f, 0.8f);
    }

    private static void flow(Matrix4f matrix, VertexConsumer vertices, Vec3 camera,
                             CoreLayout layout, CompoundTag battle, float time) {
        boolean fighting = !battle.isEmpty() && !battle.getBoolean("Done");
        boolean anchorLocked = fighting && battle.getInt("ActiveAnchors") > 0;
        int[] jammed = fighting ? battle.getIntArray("JammedFronts") : new int[0];
        int baseColor = switch (layout.route()) {
            case FLESH -> 0xe84764;
            case MECHANICAL -> 0xffbd62;
            case MAGIC -> 0xb9a2ff;
        };
        float speedDiv = anchorLocked ? 420f : fighting ? 64f : 120f;
        Vec3 center = Vec3.atCenterOf(layout.center()).add(0, layout.height() * 0.4, 0);
        for (int side = 1; side <= 4; side++) {
            boolean sideJammed = containsInt(jammed, side);
            int color = anchorLocked || sideJammed ? 0xff3b56 : baseColor;
            Vec3 source = layout.arrival(side).add(0, 1.5, 0);
            for (int pulse = 0; pulse < 3; pulse++) {
                double progress = (time / speedDiv + pulse / 3.0) % 1;
                Vec3 from = source.lerp(center, progress);
                Vec3 to = source.lerp(center, Math.min(1, progress + (fighting ? 0.085 : 0.055)));
                beam(matrix, vertices, camera, from, to, 0.10f + layout.stage() * 0.018f, color, fighting ? 195 : 155);
            }
        }
    }

    /** 为场上每一颗存活的【维度排异晶核】绘制直指巨构核心的高亮猩红锁相光束，玩家抬头即可循线定位晶核方位。 */
    private static void renderAnchorLockBeams(Matrix4f matrix, VertexConsumer vertices, Vec3 camera,
                                              CoreLayout layout, CompoundTag battle, float time) {
        Vec3 coreFocus = Vec3.atCenterOf(layout.center()).add(0, Math.max(4.0, layout.height() * 0.36), 0);
        float pulseWidth = 0.22f + 0.05f * (float) Math.sin(time * 0.25f);
        int beamColor = battle.contains("BlockerBeamColor") ? battle.getInt("BlockerBeamColor") : 0xff2452;
        int pillarColor = battle.contains("BlockerPillarColor") ? battle.getInt("BlockerPillarColor") : 0xff7597;
        for (long packed : battle.getLongArray("AnchorPositions")) {
            BlockPos pos = BlockPos.of(packed);
            Vec3 anchorCenter = Vec3.atCenterOf(pos).add(0, 0.85, 0);
            beam(matrix, vertices, camera, anchorCenter, coreFocus, pulseWidth, beamColor, 215);
            beam(matrix, vertices, camera, anchorCenter, anchorCenter.add(0, 14.0, 0), 0.14f, pillarColor, 175);
        }
    }

    private static void fractures(Matrix4f matrix, VertexConsumer vertices, Vec3 camera, Vec3 at, int stage, boolean nether) {
        double baseX = Math.floor(at.x / 128) * 128, baseZ = Math.floor(at.z / 128) * 128;
        double y = nether ? Math.min(118, at.y + 18) : Math.max(210, at.y + 55);
        for (int r = 0; r < stage; r++) {
            Vec3 start = new Vec3(baseX - 50 + r * 29, y + r % 2 * 8, baseZ - 20 + r * 17);
            for (int segment = 0; segment < 5; segment++) {
                Vec3 end = start.add(15, segment % 2 == 0 ? 3 : -4, segment % 2 == 0 ? 8 : -2);
                beam(matrix, vertices, camera, start, end, 0.14f + stage * 0.04f, 0xae8fac, 45 + stage * 8);
                start = end;
            }
        }
    }

    private static void beam(Matrix4f matrix, VertexConsumer vertices, Vec3 camera, Vec3 from, Vec3 to, float width, int color, int alpha) {
        EnergyVfxPrimitives.cameraFacingBeam(matrix, vertices, camera, (float) from.x, (float) from.y, (float) from.z,
                (float) to.x, (float) to.y, (float) to.z, width, color >> 16 & 255, color >> 8 & 255, color & 255, alpha);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) { lastSound = 0; return; }
        ConquestTerrainVisibility.tick(mc);
        var dimension = ClientConquestState.currentDimension();
        if (dimension == null || dimension.stage() == 0) return;
        long now = mc.level.getGameTime();
        if (now - lastSound < 500 || now < lastSound) { if (now < lastSound) lastSound = now; return; }
        lastSound = now;
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY() + 12, mc.player.getZ(),
                SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 0.08f + dimension.stage() * 0.02f, 0.7f, false);
    }

    /** 窄屏下自动收窄巨构状态板宽度，防止侵入屏幕正中准星区域。 */
    public static int hudPanelWidth(int screenWidth) {
        if (screenWidth <= 460) {
            return Math.min(214, Math.max(136, screenWidth / 2 - 26));
        }
        return 214;
    }

    public static void hud(GuiGraphics g, Minecraft mc) {
        if (mc.screen != null || mc.options.hideGui) return;
        CompoundTag snapshot = ClientConquestState.snapshot();
        CompoundTag core = snapshot.getCompound("Core"), battle = snapshot.getCompound("Battle");
        boolean fighting = !battle.isEmpty() && !battle.getBoolean("Done");
        boolean preview = !core.isEmpty() && (core.getString("Status").equals("PREVIEW") || core.getString("Status").equals("BLOCKED"));
        CompoundTag warning = null;
        for (Tag entry : snapshot.getList("NearbyCores", Tag.TAG_COMPOUND)) {
            CompoundTag candidate = (CompoundTag) entry;
            if (danger(candidate) && CoreRecord.loadLayout(candidate.getCompound("Requested")).bounds().inflate(24).contains(mc.player.position())) {
                warning = candidate; break;
            }
        }
        if (!fighting && !preview && warning == null) return;
        int boxH = fighting ? 68 : warning != null ? 59 : 51;
        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int width = hudPanelWidth(screenWidth), x = Math.max(4, screenWidth - width - 8);
        int y = Math.max(4, mc.getWindow().getGuiScaledHeight() - 176);
        if (fighting && battle.contains("OpeningTarget") && mc.player != null) {
            y = Math.max(4, com.arsenalgraft.client.hud.HudLayout.riftY(mc.getWindow().getGuiScaledHeight(),
                    com.arsenalgraft.client.RangedWeaponClient.activeCount(mc.player),
                    com.arsenalgraft.client.GeneticClient.present(mc.player)));
        }
        ArsenalScreenStyle.drawInset(g, x, y, width, boxH);
        if (fighting) {
            int permille = battle.getInt("ExtractionPermille");
            int ratePct = battle.getInt("ExtractionRatePct");
            int anchors = battle.getInt("ActiveAnchors");
            int integrity = battle.getInt("Integrity");
            String pctStr = String.format(Locale.ROOT, "%.1f", permille / 10.0f);

            Component extractTitle = Component.translatable("gui.arsenalgraft.conquest_hud.extraction_title",
                    battle.getInt("Stage"), pctStr);
            Component rateBadge = anchors > 0
                    ? Component.translatable("gui.arsenalgraft.conquest_hud.anchor_clamped", anchors)
                    : Component.translatable("gui.arsenalgraft.conquest_hud.extraction_rate", ratePct);
            int badgeW = mc.font.width(rateBadge);
            String titleText = ClientTextUtil.trimToWidth(mc.font, extractTitle.getString(),
                    Math.max(24, width - 16 - badgeW));
            g.drawString(mc.font, titleText, x + 6, y + 5,
                    anchors > 0 ? 0xff6677 : permille >= 850 ? 0xffcf80 : 0x65d3bc, false);
            g.drawString(mc.font, rateBadge, x + width - 6 - badgeW, y + 5,
                    anchors > 0 ? 0xff4d6d : ratePct >= 100 ? 0x65d3bc : 0xffcf80, false);

            int extractBarColor = anchors > 0 ? 0xff3b56 : permille >= 850 ? 0xffcf80 : 0x65d3bc;
            ArsenalScreenStyle.drawProgressBar(g, x + 6, y + 16, width - 12, 4, permille / 1000f, extractBarColor);

            Component timeLabel = Component.translatable("gui.arsenalgraft.conquest_hud.time_left",
                    Math.max(0, (battle.getInt("Limit") - battle.getInt("Elapsed")) / 20));
            int timeW = mc.font.width(timeLabel);
            String integrityText = mc.font.plainSubstrByWidth(
                    Component.translatable("gui.arsenalgraft.conquest_hud.integrity_short", integrity).getString(),
                    Math.max(24, width - 16 - timeW));
            g.drawString(mc.font, integrityText, x + 6, y + 23, integrity < 35 ? 0xff6655 : 0xd8e2e6, false);
            g.drawString(mc.font, timeLabel, x + width - 6 - timeW, y + 23, 0xaec4cb, false);
            ArsenalScreenStyle.drawProgressBar(g, x + 6, y + 34, width - 12, 3, integrity / 100f,
                    integrity < 30 ? 0xff6655 : 0x5aa897);

            if (battle.contains("OpeningTarget") && mc.player != null) {
                Vec3 to = Vec3.atCenterOf(BlockPos.of(battle.getLong("OpeningTarget"))).subtract(mc.player.position());
                int distance = (int) Math.round(to.length());
                float degrees = net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z))
                        - mc.player.getYRot());
                String direction = directionKey(distance, degrees);
                Component target = Component.translatable(anchors > 0 ? "opening.arsenalgraft.crystal_target"
                        : "opening.arsenalgraft.front_target", Component.translatable("opening.arsenalgraft.dir." + direction), distance);
                String hint = anchors > 0 ? "break_hint" : permille >= 850 ? "finish_hint"
                        : distance > 10 ? "go_hint" : "hold_hint";
                g.drawString(mc.font, mc.font.plainSubstrByWidth(target.getString(), width - 12), x + 6, y + 42,
                        anchors > 0 ? 0xffcf80 : 0x79e7d7, false);
                g.drawString(mc.font, mc.font.plainSubstrByWidth(Component.translatable(
                        "opening.arsenalgraft." + hint).getString(), width - 12), x + 6, y + 54, 0xffffff, false);
                return;
            }
            String statusText = com.arsenalgraft.api.LocalText.decode(battle.getString("Result")).getString();
            int lineY = y + 41;
            for (var row : mc.font.split(Component.literal(statusText), width - 12)) {
                if (lineY + 9 > y + boxH - 2) break;
                g.drawString(mc.font, row, x + 6, lineY, 0xffffff, false);
                lineY += 10;
            }
        } else if (warning != null) {
            var label = warning.getString("Status").equals("WARNING")
                    ? Component.translatable("gui.arsenalgraft.conquest_hud.warn_countdown",
                            Math.max(0, (warning.getLong("WarningUntil") - ClientConquestState.clock() + 19) / 20))
                    : Component.translatable("gui.arsenalgraft.conquest_hud.warn_clearing");
            g.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font, label.getString(), width - 12),
                    x + 6, y + 6, 0xff6655, false);
            g.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font,
                    Component.translatable("gui.arsenalgraft.conquest_hud.warn_evacuate").getString(), width - 12),
                    x + 6, y + 23, 0xffcf80, false);
            g.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font,
                    Component.translatable("gui.arsenalgraft.conquest_hud.warn_no_home").getString(), width - 12),
                    x + 6, y + 40, 0xaec4cb, false);
        } else {
            var layout = CoreRecord.loadLayout(core.getCompound("Requested"));
            g.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font,
                    Component.translatable("gui.arsenalgraft.conquest_hud.preview_size",
                            layout.width(), layout.width(), layout.height()).getString(), width - 12),
                    x + 6, y + 6, 0x65d3bc, false);
            g.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font,
                    Component.translatable("gui.arsenalgraft.conquest_hud.preview_terminal").getString(), width - 12),
                    x + 6, y + 21, 0xffcf80, false);
            g.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font,
                    Component.translatable("gui.arsenalgraft.conquest_hud.preview_hint").getString(), width - 12),
                    x + 6, y + 36, 0xaec4cb, false);
        }
    }

    private static boolean danger(CompoundTag core) {
        return !core.getBoolean("Dismantling") && switch (core.getString("Status")) {
            case "WARNING", "REMOVING", "CLEARING", "BUILDING" -> true;
            default -> false;
        };
    }
}
