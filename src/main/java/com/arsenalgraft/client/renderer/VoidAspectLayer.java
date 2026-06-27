package com.arsenalgraft.client.renderer;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.client.VoidAspectTargetingState;
import com.arsenalgraft.data.VoidAspectColorLoader;
import com.arsenalgraft.integration.spell.IronsSpellsCompat;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class VoidAspectLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final int RENDER_TARGET_CACHE_TICKS = 2;
    private static final Map<Integer, CachedRenderTarget> RENDER_TARGET_CACHE = new HashMap<>();

    public VoidAspectLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    public static void invalidateCache() {
        RENDER_TARGET_CACHE.clear();
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible()) {
            return;
        }
        VoidAspectRenderTarget target = find(player);
        if (target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        int bookCount = target.books().size();
        float windPitch = MechanicalArmInertia.pitch(player.getId(), partialTicks);
        float windYaw = MechanicalArmInertia.yaw(player.getId(), partialTicks);
        Vector3f hub = backHubAnchor(ageInTicks, windPitch, windYaw);
        Vector3f wrist = castingWristAnchor(getParentModel());
        VoidAspectColorLoader.Color selectedColor = null;
        for (int i = 0; i < bookCount; i++) {
            BookTarget book = target.books().get(i);
            Vector3f anchor = bookAnchor(i, bookCount, ageInTicks, windPitch, windYaw);
            Vector3f beamStart = new Vector3f(anchor).add(0.0f, 0.12f, -0.035f);
            Vector3f bookControl = bookToHubControl(i, bookCount, beamStart, hub);
            float channelAge = ageInTicks + i * 13.0f;
            float channelAlpha = book.selected() ? 1.0f : 0.56f;
            VoidAspectBeamRenderer.render(poseStack, buffer, beamStart, bookControl, hub, book.color(),
                    channelAlpha, channelAge, book.selected() ? 0.028f : 0.016f);
            VoidAspectBeamRenderer.renderMoteChain(poseStack, buffer, beamStart, bookControl, hub, book.color(),
                    book.selected() ? 1.0f : 0.62f, ageInTicks + i * 17.0f,
                    book.selected() ? 0.044f : 0.024f);
            VoidAspectBeamRenderer.renderGlyph(poseStack, buffer, beamStart, book.color(),
                    book.selected() ? 0.96f : 0.56f, book.selected() ? 0.070f : 0.046f,
                    ageInTicks, i * 0.72f);
            if (book.selected()) {
                selectedColor = book.color();
                Vector3f handControl = hubToWristControl(hub, wrist);
                VoidAspectBeamRenderer.render(poseStack, buffer, hub, handControl, wrist, book.color(),
                        1.0f, ageInTicks + i * 13.0f + 5.0f, 0.030f);
                VoidAspectBeamRenderer.renderMoteChain(poseStack, buffer, hub, handControl, wrist, book.color(),
                        1.0f, ageInTicks + i * 17.0f, 0.050f);
            }
        }
        if (selectedColor != null) {
            VoidAspectBeamRenderer.renderNode(poseStack, buffer, hub, selectedColor, 1.0f, 0.080f, ageInTicks);
            VoidAspectBeamRenderer.renderNode(poseStack, buffer, wrist, selectedColor, 1.0f, 0.064f,
                    ageInTicks + 7.0f);
            VoidAspectBeamRenderer.renderGlyph(poseStack, buffer, hub, selectedColor, 1.0f, 0.108f,
                    ageInTicks, 0.25f);
            VoidAspectBeamRenderer.renderGlyph(poseStack, buffer, wrist, selectedColor, 0.92f, 0.078f,
                    ageInTicks + 5.0f, 0.55f);
        }
        for (int i = 0; i < bookCount; i++) {
            BookTarget book = target.books().get(i);
            Vector3f anchor = bookAnchor(i, bookCount, ageInTicks, windPitch, windYaw);
            Vec3 targetPos = VoidAspectTargetingState.targetFor(player.getId(), book.slot());
            TargetLook targetLook = targetLook(player, partialTicks, anchor, targetPos);
            poseStack.pushPose();
            poseStack.translate(anchor.x, anchor.y, anchor.z);
            VoidAspectBookRenderer.renderBackHoverBook(poseStack, buffer, packedLight, book.stack(),
                    ageInTicks + i * 9.0f, book.selected() ? 0.55f : 0.46f,
                    bookYaw(i, bookCount), lookYaw(anchor, wrist), targetLook.yawDegrees(),
                    targetLook.pitchDegrees(), targetLook.strength(), windPitch, windYaw, book.selected());
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    public static void renderFirstPersonHand(PoseStack poseStack, MultiBufferSource buffer,
                                             AbstractClientPlayer player, float ageInTicks) {
        VoidAspectRenderTarget target = find(player);
        if (target == null) {
            return;
        }

        poseStack.pushPose();
        VoidAspectBeamRenderer.render(poseStack, buffer,
                new Vector3f(0.24f, -0.18f, -0.34f),
                new Vector3f(0.60f, -0.56f, -0.42f),
                target.books().getFirst().color(), 0.62f, ageInTicks, 0.022f);
        poseStack.popPose();
    }

    @Nullable
    private static VoidAspectRenderTarget find(AbstractClientPlayer player) {
        long gameTime = player.level().getGameTime();
        CachedRenderTarget cached = RENDER_TARGET_CACHE.get(player.getId());
        if (cached != null && gameTime - cached.gameTime() <= RENDER_TARGET_CACHE_TICKS) {
            return cached.target();
        }
        VoidAspectRenderTarget target = buildRenderTarget(player);
        RENDER_TARGET_CACHE.put(player.getId(), new CachedRenderTarget(gameTime, target));
        return target;
    }

    @Nullable
    private static VoidAspectRenderTarget buildRenderTarget(AbstractClientPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification modification : data.getAllModifications()) {
            if (!modification.isActive()) {
                continue;
            }
            if (modification.getComponent(VoidAspectComponent.TYPE) instanceof VoidAspectComponent aspect
                    && aspect.isActive()) {
                if (!(modification.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory)) {
                    continue;
                }
                List<BookTarget> books = books(inventory, aspect);
                if (!books.isEmpty()) {
                    return new VoidAspectRenderTarget(modification, aspect, books);
                }
            }
        }
        return null;
    }

    private static List<BookTarget> books(InventoryComponent inventory, VoidAspectComponent aspect) {
        List<BookTarget> books = new ArrayList<>();
        int selected = Math.max(0, aspect.getActiveBookIndex());
        for (int i = 0; i < inventory.getSlotCount(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !SpellBridge.isSpellFocus(stack)) {
                continue;
            }
            List<IronsSpellsCompat.SpellEntry> spells = SpellBridge.getActiveSpells(stack);
            int spellIndex = aspect.getSpellIndexForSlot(i);
            IronsSpellsCompat.SpellEntry spell = spells.isEmpty() ? null
                    : spells.get(Math.min(spellIndex, spells.size() - 1));
            VoidAspectColorLoader.Color color = spell == null
                    ? VoidAspectColorLoader.colorFor(null, null)
                    : VoidAspectColorLoader.colorFor(spell.schoolId(), spell.spellId());
            books.add(new BookTarget(i, stack.copy(), color, books.size() == selected));
        }
        if (!books.isEmpty() && books.stream().noneMatch(BookTarget::selected)) {
            int clamped = Math.min(selected, books.size() - 1);
            BookTarget book = books.get(clamped);
            books.set(clamped, new BookTarget(book.slot(), book.stack(), book.color(), true));
        }
        return books;
    }

    private static Vector3f bookAnchor(int index, int count, float ageInTicks, float windPitch, float windYaw) {
        if (count <= 1) {
            return MechanicalArmKinematics.workToVanillaBodyModel(windBookPosition(
                    new Vector3f(-0.22f, 0.90f, 0.52f), index, ageInTicks, windPitch, windYaw));
        }
        float center = (count - 1) * 0.5f;
        float spread = 0.66f;
        float x = -0.22f + (index - center) * spread;
        float y = 0.90f + (Math.abs(index - center) > 0.25f ? -0.02f : 0.04f);
        float z = 0.52f + Math.abs(index - center) * 0.05f;
        return MechanicalArmKinematics.workToVanillaBodyModel(windBookPosition(
                new Vector3f(x, y, z), index, ageInTicks, windPitch, windYaw));
    }

    private static Vector3f windBookPosition(Vector3f base, int index, float ageInTicks,
                                             float windPitch, float windYaw) {
        float phase = ageInTicks * 0.055f + index * 2.17f;
        float slow = ageInTicks * 0.019f + index * 1.31f;
        return base.add(
                (float) Math.sin(phase) * 0.045f - windYaw * 0.10f,
                (float) Math.sin(slow) * 0.050f + (float) Math.cos(phase * 0.7f) * 0.018f,
                (float) Math.cos(phase) * 0.030f + windPitch * 0.12f
        );
    }

    private static Vector3f backHubAnchor(float ageInTicks, float windPitch, float windYaw) {
        Vector3f base = new Vector3f(0.03f, 0.24f, 0.56f);
        base.add(
                (float) Math.sin(ageInTicks * 0.045f) * 0.018f - windYaw * 0.04f,
                (float) Math.cos(ageInTicks * 0.037f) * 0.015f,
                windPitch * 0.045f
        );
        return MechanicalArmKinematics.workToVanillaBodyModel(base);
    }

    private static Vector3f castingWristAnchor() {
        return MechanicalArmKinematics.workToVanillaBodyModel(new Vector3f(0.64f, -0.64f, 0.42f));
    }

    private static Vector3f castingWristAnchor(PlayerModel<?> model) {
        ModelPart arm = model.rightArm;
        Vector3f hand = new Vector3f(-0.35f / 16.0f, 12.3f / 16.0f, -1.2f / 16.0f);
        hand.rotateZ(arm.zRot);
        hand.rotateY(arm.yRot);
        hand.rotateX(arm.xRot);
        hand.add(arm.x / 16.0f, arm.y / 16.0f, arm.z / 16.0f);
        hand.add(-0.018f, -0.010f, -0.010f);
        return hand;
    }

    private static Vector3f bookToHubControl(int index, int count, Vector3f start, Vector3f end) {
        float visibleSide = sideForBook(index, count);
        Vector3f arc = MechanicalArmKinematics.workToVanillaBodyModel(
                new Vector3f(visibleSide * 0.12f, 0.22f, 0.18f));
        return new Vector3f(start).lerp(end, 0.48f).add(arc);
    }

    private static Vector3f hubToWristControl(Vector3f start, Vector3f end) {
        Vector3f arc = MechanicalArmKinematics.workToVanillaBodyModel(new Vector3f(0.28f, -0.08f, 0.24f));
        return new Vector3f(start).lerp(end, 0.56f).add(arc);
    }

    private static float sideForBook(int index, int count) {
        if (count <= 1) {
            return 1.0f;
        }
        return index - (count - 1) * 0.5f < -0.25f ? -1.0f : 1.0f;
    }

    private static float bookYaw(int index, int count) {
        if (count <= 1) {
            return 0.0f;
        }
        float center = (count - 1) * 0.5f;
        return (index - center) * 12.0f;
    }

    private static float lookYaw(Vector3f anchor, Vector3f wrist) {
        Vector3f delta = new Vector3f(wrist).sub(anchor);
        return (float) Math.toDegrees(Math.atan2(delta.x, delta.z));
    }

    private static TargetLook targetLook(AbstractClientPlayer player, float partialTicks,
                                         Vector3f anchor, @Nullable Vec3 targetPos) {
        if (targetPos == null) {
            return TargetLook.NONE;
        }
        Vec3 playerPos = player.getPosition(partialTicks);
        double dx = targetPos.x - playerPos.x;
        double dy = targetPos.y - (playerPos.y + 1.15);
        double dz = targetPos.z - playerPos.z;
        float bodyYaw = lerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        double yawRad = Math.toRadians(bodyYaw);
        double localX = dx * Math.cos(yawRad) - dz * Math.sin(yawRad);
        double localZ = dx * Math.sin(yawRad) + dz * Math.cos(yawRad);
        Vector3f localTarget = MechanicalArmKinematics.workToVanillaBodyModel(
                new Vector3f((float) localX, (float) dy, (float) localZ));
        Vector3f delta = localTarget.sub(anchor);
        double distance = Math.max(0.001, Math.sqrt(delta.x * delta.x + delta.z * delta.z));
        float yaw = (float) Math.toDegrees(Math.atan2(delta.x, delta.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-delta.y, distance));
        return new TargetLook(yaw, pitch, 1.0f);
    }

    private static float lerp(float partialTicks, float previous, float current) {
        return previous + (current - previous) * partialTicks;
    }

    private record VoidAspectRenderTarget(InstalledModification modification,
                                          VoidAspectComponent aspect,
                                          List<BookTarget> books) {}

    private record CachedRenderTarget(long gameTime, @Nullable VoidAspectRenderTarget target) {}

    private record BookTarget(int slot, ItemStack stack, VoidAspectColorLoader.Color color, boolean selected) {}

    private record TargetLook(float yawDegrees, float pitchDegrees, float strength) {
        private static final TargetLook NONE = new TargetLook(0.0f, 0.0f, 0.0f);
    }
}
