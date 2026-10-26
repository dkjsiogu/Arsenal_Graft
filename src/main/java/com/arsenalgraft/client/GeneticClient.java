package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.genetic.GeneticMovement;
import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.hud.HudLayout;
import com.arsenalgraft.client.hud.HudSkin;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.network.GeneticStatePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** 基因身体保持玩家外形，用受控飞行、冲击环与细胞光点表现力量。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class GeneticClient {
    private static final Map<Key, Frame> FRAMES = new HashMap<>();
    private static final ArrayList<Impact> IMPACTS = new ArrayList<>();
    private static long tick;

    private GeneticClient() {}

    public static void accept(GeneticStatePacket packet) {
        Key key = new Key(packet.dimension(), packet.playerId(), packet.kind());
        if (!packet.active()) { FRAMES.remove(key); return; }
        Frame old = FRAMES.get(key);
        boolean moving = packet.action() == GeneticStatePacket.Action.FLIGHT;
        long lastFlight = moving ? tick : old == null ? -100 : old.lastFlight();
        FRAMES.put(key, new Frame(packet, tick, lastFlight));
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(packet.dimension())) return;
        if (packet.action() == GeneticStatePacket.Action.REPAIR) {
            if (mc.player != null && packet.playerId() == mc.player.getId() && mc.options.getCameraType().isFirstPerson()) return;
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4 + tick * 0.15;
                mc.level.addParticle(ParticleTypes.END_ROD, packet.origin().x + Math.cos(angle) * 0.3,
                        packet.origin().y - 0.6 + i * 0.16, packet.origin().z + Math.sin(angle) * 0.3, 0, 0.012, 0);
            }
        } else if (packet.action() != GeneticStatePacket.Action.NONE && !moving) {
            if (IMPACTS.size() >= 32) IMPACTS.removeFirst();
            IMPACTS.add(new Impact(packet, tick));
            mc.level.addParticle(ParticleTypes.EXPLOSION, packet.origin().x, packet.origin().y, packet.origin().z, 0, 0, 0);
        } else if (moving) {
            for (int i = 0; i < 3; i++) mc.level.addParticle(ParticleTypes.CLOUD,
                    packet.origin().x, packet.origin().y + 0.5 + i * 0.25, packet.origin().z, 0, 0, 0);
        }
    }

    public static Frame frame(Player player, GeneticComponent.Kind kind) {
        return FRAMES.get(new Key(player.level().dimension().location(), player.getId(), kind));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        tick++;
        if (Minecraft.getInstance().level == null) { FRAMES.clear(); IMPACTS.clear(); return; }
        FRAMES.values().removeIf(frame -> tick - frame.received() > 15);
        IMPACTS.removeIf(impact -> tick - impact.tick() > 12);
    }

    /** 仅替换本机已获授权的基因飞行，位移仍由原版碰撞和位置包处理。 */
    public static boolean travel(Player player, Vec3 input) {
        Minecraft mc = Minecraft.getInstance();
        if (player != mc.player || !player.getAbilities().flying || !GeneticMovement.controlsFlight(player) || player.isPassenger()) return false;
        var organ = GeneticRuntime.find(player, GeneticComponent.Kind.INERTIA);
        if (organ == null) return false;
        boolean jump = mc.player.input.jumping, brake = mc.player.input.shiftKeyDown;
        Vec3 previous = player.getDeltaMovement().subtract(0, ((jump ? 1 : 0) - (brake ? 1 : 0)) * player.getAbilities().getFlyingSpeed() * 3, 0);
        Vec3 velocity = GeneticMovement.nextVelocity(previous, Vec3.directionFromRotation(0, player.getYRot()),
                player.getLookAngle(), (float) input.x, (float) input.z, player.isSprinting(), brake, jump, organ.getLevel());
        player.setDeltaMovement(velocity);
        player.move(MoverType.SELF, velocity);
        player.setDeltaMovement(player.getDeltaMovement().scale(0.985));
        player.resetFallDistance();
        player.calculateEntityAnimation(false);
        return true;
    }

    public static void flightPose(Player player, PoseStack pose, float partialTick) {
        if (!cruising(player)) return;
        pose.translate(0, 0.9, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-70 - player.getViewXRot(partialTick) * 0.7f));
        pose.translate(0, -0.9, 0);
    }

    public static boolean cruising(Player player) {
        Frame frame = frame(player, GeneticComponent.Kind.INERTIA);
        return frame != null && frame.packet().flying() && tick - frame.lastFlight() <= 8
                && !player.isFallFlying() && !player.isSwimming();
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || IMPACTS.isEmpty()) return;
        var pose = event.getPoseStack().last().pose();
        var buffers = mc.renderBuffers().bufferSource();
        var vertices = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        Vec3 camera = event.getCamera().getPosition();
        for (Impact impact : IMPACTS) {
            var packet = impact.packet();
            if (!packet.dimension().equals(mc.level.dimension().location())) continue;
            float progress = Math.min(1, (tick - impact.tick() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 12f);
            double radius = Math.max(0.15, packet.strength() * progress);
            Vec3 origin = packet.origin().subtract(camera);
            for (int i = 0; i < 32; i++) {
                double a = i * Math.PI / 16, b = (i + 1) * Math.PI / 16;
                EnergyVfxPrimitives.flatSegment(pose, vertices,
                        (float) (origin.x + Math.cos(a) * radius), (float) origin.y, (float) (origin.z + Math.sin(a) * radius),
                        (float) (origin.x + Math.cos(b) * radius), (float) origin.y, (float) (origin.z + Math.sin(b) * radius),
                        EnergyVfxPrimitives.rgb(1, 0.88f, 0.62f), (1 - progress) * 0.8f, 0.05f);
            }
        }
        buffers.endBatch(RiftVfxRenderTypes.VORTEX_GLOW);
    }

    /** 是否已收到任一基因改造的状态；右侧状态栈用它决定是否给基因面板留位。 */
    public static boolean present(Player player) {
        for (var kind : GeneticComponent.Kind.values()) {
            if (frame(player, kind) != null) {
                return true;
            }
        }
        return false;
    }

    public static void hud(GuiGraphics graphics, Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        float debt = 0;
        boolean present = false, fatigued = false, repairing = false, flying = false, recovering = false;
        for (var kind : GeneticComponent.Kind.values()) {
            Frame frame = frame(mc.player, kind);
            if (frame == null) continue;
            present = true;
            var state = frame.packet();
            debt = Math.max(debt, state.debt());
            fatigued |= state.fatigued();
            flying |= state.flying();
            repairing |= kind == GeneticComponent.Kind.RECONSTRUCTION && mc.player.getHealth() < mc.player.getMaxHealth();
            recovering |= state.cooldown() > 0;
        }
        if (!present) return;
        int weapons = RangedWeaponClient.activeCount(mc.player);
        int x = HudLayout.rightX(graphics.guiWidth());
        int w = HudLayout.RIGHT_W;
        int y = HudLayout.geneticY(graphics.guiHeight(), weapons);
        String status = mc.player.getFoodData().getFoodLevel() <= 6 ? "hungry" : fatigued ? "fatigued"
                : flying ? "flying" : repairing ? "repairing" : recovering ? "recovering" : "ready";
        int statusColor = switch (status) {
            case "hungry", "fatigued" -> 0xFFE27842;
            case "flying", "repairing" -> 0xFF5BE1F0;
            default -> 0xFF8FB98C;
        };
        HudSkin.panel(graphics, x, y, w, HudLayout.RAIL_PANEL_H);
        HudSkin.icon(graphics, HudSkin.ICON_GENE, x + 6, y + 7, 16);
        graphics.drawString(mc.font, Component.translatable("hud.arsenalgraft.genetic.body"),
                x + 27, y + 5, 0xFFD99A9A, false);
        graphics.drawString(mc.font,
                ClientTextUtil.trimToWidth(mc.font,
                        Component.translatable("hud.arsenalgraft.genetic." + status).getString(), w - 34),
                x + 27, y + 15, statusColor, false);
        graphics.drawString(mc.font, Component.translatable("hud.arsenalgraft.genetic.debt", Math.round(debt)),
                x + 8, y + 26, 0xFFB8C4C6, false);
        HudSkin.bar(graphics, x + 6, y + 34, w - 12, 8, debt / 100.0F,
                fatigued ? 0xFFD37954 : 0xFFE6C68A);
    }

    private record Key(ResourceLocation dimension, int player, GeneticComponent.Kind kind) {}
    public record Frame(GeneticStatePacket packet, long received, long lastFlight) {}
    private record Impact(GeneticStatePacket packet, long tick) {}
}
