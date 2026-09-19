package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.network.RangedWeaponStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

/** 客户端只展示服务端武装状态，光束端点与命中使用同一份几何结果。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RangedWeaponClient {
    private static final Map<Key, Frame> FRAMES = new HashMap<>();
    private static long tick;

    private RangedWeaponClient() {}

    public static void accept(RangedWeaponStatePacket packet) {
        Key key = new Key(packet.dimension(), packet.playerId(), packet.kind());
        Frame old = FRAMES.get(key);
        long lastShot = packet.shot() ? tick : old == null ? -100 : old.lastShot();
        FRAMES.put(key, new Frame(packet, tick, lastShot));
    }

    public static Frame frame(Player player, RangedWeaponComponent.Kind kind) {
        return FRAMES.get(new Key(player.level().dimension().location(), player.getId(), kind));
    }

    public static boolean hasWeapon(Player player) {
        return frame(player, RangedWeaponComponent.Kind.LASER) != null || frame(player, RangedWeaponComponent.Kind.MISSILE) != null;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        tick++;
        if (Minecraft.getInstance().level == null) { FRAMES.clear(); return; }
        FRAMES.values().removeIf(frame -> tick - frame.received() > 12);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var vertices = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        Vec3 camera = event.getCamera().getPosition();
        for (Frame frame : FRAMES.values()) {
            var state = frame.packet();
            if (state.kind() != RangedWeaponComponent.Kind.LASER || !state.dimension().equals(mc.level.dimension().location())
                    || state.state() != RangedWeaponComponent.State.FIRING || tick - frame.lastShot() > 5) continue;
            Vec3 from = state.origin().subtract(camera), to = state.end().subtract(camera);
            EnergyVfxPrimitives.cameraFacingBeam(pose.last().pose(), vertices, Vec3.ZERO,
                    (float) from.x, (float) from.y, (float) from.z, (float) to.x, (float) to.y, (float) to.z,
                    0.24f, 50, 215, 255, 230);
            EnergyVfxPrimitives.cameraFacingBeam(pose.last().pose(), vertices, Vec3.ZERO,
                    (float) from.x, (float) from.y, (float) from.z, (float) to.x, (float) to.y, (float) to.z,
                    0.065f, 220, 250, 255, 255);
        }
        buffers.endBatch(RiftVfxRenderTypes.VORTEX_GLOW);
    }

    public static void hud(GuiGraphics graphics, Minecraft mc) {
        int row = 0;
        for (var kind : RangedWeaponComponent.Kind.values()) {
            Frame frame = frame(mc.player, kind);
            if (frame == null) continue;
            var packet = frame.packet();
            int x = graphics.guiWidth() - 166, y = graphics.guiHeight() - 97 - row++ * 46;
            graphics.fill(x - 4, y - 4, x + 160, y + 39, 0xAA101820);
            String id = kind.name().toLowerCase(java.util.Locale.ROOT);
            Component status = Component.translatable("hud.arsenalgraft.weapon." + packet.state().name().toLowerCase(java.util.Locale.ROOT));
            graphics.drawString(mc.font, Component.translatable("hud.arsenalgraft.weapon." + id), x, y, 0xBCE5ED, false);
            graphics.drawString(mc.font, status, x, y + 11, 0xBCE5ED, false);
            String resource = Math.round(packet.power()) + " / " + (kind == RangedWeaponComponent.Kind.LASER ? "20" : "40");
            Component detail = Component.translatable("hud.arsenalgraft.weapon.supply", resource, Math.round(packet.heat()));
            if (kind == RangedWeaponComponent.Kind.MISSILE) detail = detail.copy().append(" · " + packet.ammunition());
            graphics.drawString(mc.font, detail, x, y + 22, 0xC1C7CE, false);
            graphics.fill(x, y + 34, x + 155, y + 36, 0xFF304047);
            float progress = packet.state() == RangedWeaponComponent.State.OVERHEATED ? Math.min(1, packet.heat() / 80) : packet.charge();
            graphics.fill(x, y + 34, x + Math.round(155 * progress), y + 36,
                    packet.state() == RangedWeaponComponent.State.OVERHEATED ? 0xFFE27842 : 0xFF5BE1F0);
        }
    }

    private record Key(ResourceLocation dimension, int playerId, RangedWeaponComponent.Kind kind) {}
    public record Frame(RangedWeaponStatePacket packet, long received, long lastShot) {}
}
