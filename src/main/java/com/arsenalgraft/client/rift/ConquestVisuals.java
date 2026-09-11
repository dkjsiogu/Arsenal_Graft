package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.panel.RiftPanel;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** 真实巨构上的选址、物流、前线和世界裂痕；体积与碰撞仍由世界构件提供。 */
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
                || selected.getString("Status").equals("BLOCKED") || selected.getString("Status").equals("CHECKING"))) {
            CoreLayout layout = CoreRecord.loadLayout(selected.getCompound("Requested"));
            var lines = buffers.getBuffer(RenderType.lines());
            boolean blocked = selected.getString("Status").equals("BLOCKED");
            outline(pose, lines, layout.bounds(), blocked ? 0xff5f55 : 0x69d9bd);
            int half = layout.width() / 2;
            for (int x = -half; x < half; x += 16) for (int z = -half; z < half; z += 16) {
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(layout.center().offset(x, 0, z)),
                        Vec3.atLowerCornerOf(layout.center().offset(x + 16, 0, z + 16))).inflate(0, 0.04, 0), 0x426f69);
            }
        }
        CompoundTag battle = snapshot.getCompound("Battle");
        if (!selected.isEmpty() && !battle.isEmpty() && !battle.getBoolean("Done")) {
            var layout = CoreRecord.loadLayout(selected.getCompound("Layout"));
            var lines = buffers.getBuffer(RenderType.lines());
            for (int front : battle.getIntArray("Fronts")) {
                BlockPos node = layout.node(front);
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(node.offset(-5, 0, -5)), Vec3.atLowerCornerOf(node.offset(6, 0, 6))).inflate(0, 0.1, 0), 0xffb44a);
                outline(pose, lines, new AABB(Vec3.atLowerCornerOf(node.offset(-1, 0, -1)), Vec3.atLowerCornerOf(node.offset(2, 8, 2))), 0xffb44a);
            }
        }
        buffers.endBatch(RenderType.lines());
        float time = mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Tag entry : snapshot.getList("NearbyCores", Tag.TAG_COMPOUND)) {
            CompoundTag core = (CompoundTag) entry;
            CoreLayout layout = CoreRecord.loadLayout(core.getCompound("Layout"));
            if (layout.center().distSqr(mc.player.blockPosition()) > 256 * 256) continue;
            contents(mc, pose, layout, time);
            flow(pose.last().pose(), buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW), camera, layout, time);
        }
        var dimension = RiftPanel.currentDimension(snapshot);
        if (dimension != null && dimension.stage() > 0) {
            fractures(pose.last().pose(), buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW), camera,
                    mc.player.position(), dimension.stage(), mc.level.dimension().equals(net.minecraft.world.level.Level.NETHER));
        }
        pose.popPose();
        buffers.endBatch(RiftVfxRenderTypes.VORTEX_GLOW);
    }

    private static void outline(PoseStack pose, VertexConsumer lines, AABB box, int color) {
        LevelRenderer.renderLineBox(pose, lines, box, (color >> 16 & 255) / 255f,
                (color >> 8 & 255) / 255f, (color & 255) / 255f, 0.8f);
    }

    private static void contents(Minecraft mc, PoseStack pose, CoreLayout layout, float time) {
        var material = mc.level.dimension().equals(net.minecraft.world.level.Level.NETHER) ? Blocks.NETHERRACK
                : mc.level.dimension().equals(net.minecraft.world.level.Level.END) ? Blocks.END_STONE : Blocks.GRASS_BLOCK;
        var mineral = mc.level.dimension().equals(net.minecraft.world.level.Level.NETHER) ? Blocks.NETHER_QUARTZ_ORE
                : mc.level.dimension().equals(net.minecraft.world.level.Level.END) ? Blocks.OBSIDIAN : Blocks.IRON_ORE;
        var buffers = mc.renderBuffers().bufferSource();
        int fragments = 6 + layout.stage() * 2;
        for (int i = 0; i < fragments; i++) {
            double angle = i * Math.PI * 2 / fragments + time * (layout.route() == RiftRitualRoute.MAGIC ? 0.0018 : 0.0005);
            double radius = layout.bodyWidth() * (0.12 + (i % 3) * 0.035);
            double y = layout.height() * (layout.route() == RiftRitualRoute.MAGIC ? 0.5 : 0.38)
                    + Math.sin(time * 0.025 + i) * (layout.route() == RiftRitualRoute.FLESH ? 0.4 : 1);
            pose.pushPose();
            pose.translate(layout.center().getX() + Math.cos(angle) * radius, layout.center().getY() + y,
                    layout.center().getZ() + Math.sin(angle) * radius);
            if (layout.route() == RiftRitualRoute.MAGIC) pose.mulPose(Axis.YP.rotationDegrees(time * 0.2f + i * 30));
            float scale = 1.3f + layout.stage() * 0.24f;
            if (layout.route() == RiftRitualRoute.FLESH) scale *= 1 + 0.04f * (float) Math.sin(time * 0.09);
            pose.scale(scale, scale, scale);
            pose.translate(-0.5, -0.5, -0.5);
            mc.getBlockRenderer().renderSingleBlock((i % 3 == 0 ? mineral : material).defaultBlockState(),
                    pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    private static void flow(Matrix4f matrix, VertexConsumer vertices, Vec3 camera, CoreLayout layout, float time) {
        int color = switch (layout.route()) { case FLESH -> 0xe84764; case MECHANICAL -> 0xffbd62; case MAGIC -> 0xb9a2ff; };
        Vec3 center = Vec3.atCenterOf(layout.center()).add(0, layout.height() * 0.4, 0);
        for (int side = 1; side <= 4; side++) {
            Vec3 source = layout.arrival(side).add(0, 1.5, 0);
            for (int pulse = 0; pulse < 3; pulse++) {
                double progress = (time / 120 + pulse / 3.0) % 1;
                Vec3 from = source.lerp(center, progress);
                Vec3 to = source.lerp(center, Math.min(1, progress + 0.055));
                beam(matrix, vertices, camera, from, to, 0.10f + layout.stage() * 0.018f, color, 155);
            }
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
        var dimension = RiftPanel.currentDimension(ClientConquestState.snapshot());
        if (dimension == null || dimension.stage() == 0) return;
        long now = mc.level.getGameTime();
        if (now - lastSound < 500 || now < lastSound) { if (now < lastSound) lastSound = now; return; }
        lastSound = now;
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY() + 12, mc.player.getZ(),
                SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 0.08f + dimension.stage() * 0.02f, 0.7f, false);
    }

    public static void hud(GuiGraphics g, Minecraft mc) {
        if (mc.screen != null || mc.options.hideGui) return;
        CompoundTag snapshot = ClientConquestState.snapshot();
        CompoundTag core = snapshot.getCompound("Core"), battle = snapshot.getCompound("Battle");
        boolean fighting = !battle.isEmpty() && !battle.getBoolean("Done");
        boolean preview = !core.isEmpty() && (core.getString("Status").equals("PREVIEW") || core.getString("Status").equals("BLOCKED"));
        if (!fighting && !preview) return;
        int width = 186, x = Math.max(4, mc.getWindow().getGuiScaledWidth() - width - 8);
        int y = Math.max(4, mc.getWindow().getGuiScaledHeight() - 167);
        ArsenalScreenStyle.drawInset(g, x, y, width, fighting ? 59 : 39);
        if (fighting) {
            int integrity = battle.getInt("Integrity");
            g.drawString(mc.font, "核心 " + integrity + "/100 · S" + battle.getInt("Stage"), x + 6, y + 6, 0xffcf80, false);
            ArsenalScreenStyle.drawProgressBar(g, x + 6, y + 18, width - 12, 4, integrity / 100f, integrity < 30 ? 0xff6655 : 0x65d3bc);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(battle.getString("Result"), width - 12), x + 6, y + 28, 0xffffff, false);
            g.drawString(mc.font, "剩余 " + Math.max(0, (battle.getInt("Limit") - battle.getInt("Elapsed")) / 20) + " 秒 · 节点通行 2 秒",
                    x + 6, y + 43, 0xaec4cb, false);
        } else {
            var layout = CoreRecord.loadLayout(core.getCompound("Requested"));
            g.drawString(mc.font, "选址 " + layout.width() + "×" + layout.width() + "×" + layout.height(), x + 6, y + 6, 0x65d3bc, false);
            g.drawString(mc.font, "J 打开终端 · 抬高、旋转或确认", x + 6, y + 23, 0xaec4cb, false);
        }
    }
}
