package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.hud.HudLayout;
import com.arsenalgraft.client.hud.HudSkin;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

    /** 当前持有且已收到状态同步的武器数量；右侧状态栈用它定位。 */
    public static int activeCount(Player player) {
        return activeKinds(player).size();
    }

    /** 按固定顺序返回在场的武器，避免每帧 HashMap 迭代顺序影响面板上下位置。 */
    public static List<RangedWeaponComponent.Kind> activeKinds(Player player) {
        List<RangedWeaponComponent.Kind> kinds = new ArrayList<>(2);
        for (var kind : RangedWeaponComponent.Kind.values()) {
            if (frame(player, kind) != null) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    public static void hud(GuiGraphics graphics, Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        var kinds = activeKinds(mc.player);
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        int x = HudLayout.rightX(screenW);
        int w = HudLayout.RIGHT_W;
        for (int index = 0; index < kinds.size(); index++) {
            var kind = kinds.get(index);
            Frame frame = frame(mc.player, kind);
            if (frame == null) {
                continue;
            }
            var packet = frame.packet();
            int y = HudLayout.railSlotY(screenH, index,
                    HudLayout.RAIL_PANEL_H);
            boolean overheat = packet.state() == RangedWeaponComponent.State.OVERHEATED;
            int accent = kind == RangedWeaponComponent.Kind.LASER
                    ? 0xFF5BE1F0 : 0xFFD8B45A;
            HudSkin.panel(graphics, x, y, w,
                    HudLayout.RAIL_PANEL_H);
            HudSkin.icon(graphics,
                    kind == RangedWeaponComponent.Kind.LASER
                            ? HudSkin.ICON_LASER
                            : HudSkin.ICON_MISSILE,
                    x + 6, y + 7, 16);
            String id = kind.name().toLowerCase(java.util.Locale.ROOT);
            Component title = Component.translatable("hud.arsenalgraft.weapon." + id);
            graphics.drawString(mc.font, title, x + 27, y + 5, accent, false);
            Component status = Component.translatable("hud.arsenalgraft.weapon."
                    + packet.state().name().toLowerCase(java.util.Locale.ROOT));
            graphics.drawString(mc.font,
                    ClientTextUtil.trimToWidth(mc.font, status.getString(), w - 34),
                    x + 27, y + 15, overheat ? 0xFFE27842 : 0xFFB8C4C6, false);
            String resource = Math.round(packet.power()) + " / " + (kind == RangedWeaponComponent.Kind.LASER ? "20" : "40");
            Component detail = Component.translatable("hud.arsenalgraft.weapon.supply", resource, Math.round(packet.heat()));
            if (kind == RangedWeaponComponent.Kind.MISSILE) {
                detail = detail.copy().append(" · " + packet.ammunition());
            }
            graphics.drawString(mc.font,
                    ClientTextUtil.trimToWidth(mc.font, detail.getString(), w - 16),
                    x + 8, y + 26, 0xFF8F9AA0, false);
            float progress = overheat ? Math.min(1.0F, packet.heat() / 80.0F) : packet.charge();
            HudSkin.bar(graphics, x + 6, y + 34, w - 12, 8,
                    progress, overheat ? 0xFFE27842 : accent);
        }
    }

    private record Key(ResourceLocation dimension, int playerId, RangedWeaponComponent.Kind kind) {}
    public record Frame(RangedWeaponStatePacket packet, long received, long lastShot) {}
}
