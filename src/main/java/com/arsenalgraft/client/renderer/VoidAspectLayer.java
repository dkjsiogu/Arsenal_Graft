package com.arsenalgraft.client.renderer;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.client.VoidAspectTargetingState;
import com.arsenalgraft.data.VoidAspectColorLoader;
import com.arsenalgraft.integration.spell.IronsSpellsCompat;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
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
    /** 过期驱逐阈值(远超 2t 刷新窗,只为清走退出视野的残留)。 */
    private static final long PRUNE_AFTER_TICKS = 100L;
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
        Vector3f backRelay = backRelayAnchor(bookCount);
        VoidAspectColorLoader.Color relayColor = null;
        long gameTime = player.level().getGameTime();
        for (int i = 0; i < bookCount; i++) {
            BookTarget book = target.books().get(i);
            VoidAspectBookInertia.Motion motion = VoidAspectBookInertia.motion(player.getId(), i, bookCount,
                    partialTicks);
            Vector3f baseAnchor = bookAnchor(i, bookCount, motion);
            Vec3 targetPos = VoidAspectTargetingState.targetFor(player.getId(), book.slot());
            TargetLook rawLook = targetLook(player, partialTicks, baseAnchor, targetPos);
            VoidAspectBookInertia.Aim aim = VoidAspectBookInertia.aim(player.getId(), book.slot(),
                    rawLook.yawDegrees(), rawLook.pitchDegrees(), rawLook.strength(), gameTime, partialTicks);
            TargetLook targetLook = new TargetLook(aim.yawDegrees(), aim.pitchDegrees(), aim.strength());
            VoidAspectCastingPose.Pose castPose = VoidAspectCastingPose.resolve(i, bookCount, baseAnchor,
                    targetLook.strength(), book.selected(), ageInTicks);
            Vector3f anchor = castPose.anchor();
            Vector3f beamStart = new Vector3f(anchor).add(0.0f, 0.12f, -0.035f);
            boolean sel = book.selected();
            float age = ageInTicks + i * 13.0f;
            Vector3f backControl = backControl(beamStart, backRelay, motion.beamSlack());
            VoidAspectBeamRenderer.render(poseStack, buffer, beamStart, backControl, backRelay,
                    book.color(), castPose.beamAlpha(), age, castPose.beamWidth());
            if (castPose.moteAlpha() > 0.0f) {
                if (sel || relayColor == null) {
                    relayColor = book.color();
                }
                VoidAspectBeamRenderer.renderMoteChain(poseStack, buffer, beamStart, backControl, backRelay,
                        book.color(), castPose.moteAlpha(), ageInTicks + i * 17.0f, castPose.moteSize());
            }
            VoidAspectBeamRenderer.renderGlyph(poseStack, buffer, beamStart, book.color(),
                    castPose.glyphAlpha(), castPose.glyphSize(), ageInTicks, i * 0.72f);
        }
        if (relayColor != null) {
            VoidAspectBeamRenderer.renderNode(poseStack, buffer, backRelay, relayColor, 0.76f, 0.060f,
                    ageInTicks);
            VoidAspectBeamRenderer.renderGlyph(poseStack, buffer, backRelay, relayColor, 0.74f, 0.074f,
                    ageInTicks + 5.0f, 0.55f);
        }
        for (int i = 0; i < bookCount; i++) {
            BookTarget book = target.books().get(i);
            VoidAspectBookInertia.Motion motion = VoidAspectBookInertia.motion(player.getId(), i, bookCount,
                    partialTicks);
            Vector3f baseAnchor = bookAnchor(i, bookCount, motion);
            Vec3 targetPos = VoidAspectTargetingState.targetFor(player.getId(), book.slot());
            TargetLook rawLook = targetLook(player, partialTicks, baseAnchor, targetPos);
            VoidAspectBookInertia.Aim aim = VoidAspectBookInertia.aim(player.getId(), book.slot(),
                    rawLook.yawDegrees(), rawLook.pitchDegrees(), rawLook.strength(), gameTime, partialTicks);
            TargetLook targetLook = new TargetLook(aim.yawDegrees(), aim.pitchDegrees(), aim.strength());
            VoidAspectCastingPose.Pose castPose = VoidAspectCastingPose.resolve(i, bookCount, baseAnchor,
                    targetLook.strength(), book.selected(), ageInTicks);
            Vector3f anchor = castPose.anchor();
            poseStack.pushPose();
            poseStack.translate(anchor.x, anchor.y, anchor.z);
            VoidAspectBookRenderer.renderBackHoverBook(poseStack, buffer, packedLight, book.stack(),
                    castPose.bookScale(), bookYaw(i, bookCount), targetLook.yawDegrees(),
                    targetLook.pitchDegrees(), targetLook.strength(), motion, book.selected());
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    @Nullable
    private static VoidAspectRenderTarget find(AbstractClientPlayer player) {
        long gameTime = player.level().getGameTime();
        // 每秒顺手驱逐一次过期条目:玩家退出渲染范围后不再被查,留到断线才清会累积。
        if (gameTime % 20 == 0) {
            RENDER_TARGET_CACHE.entrySet()
                    .removeIf(entry -> gameTime - entry.getValue().gameTime() > PRUNE_AFTER_TICKS);
        }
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
        // 远程玩家读同步快照,自己走 capability,机械臂侧同构(见 MechanicalArmWeaponCache)。
        PlayerModificationData data = RemotePlayerModifications.view(player);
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

    private static Vector3f bookAnchor(int index, int count, VoidAspectBookInertia.Motion motion) {
        if (count <= 1) {
            return MechanicalArmKinematics.workToVanillaBodyModel(
                    new Vector3f(0.0f, 1.02f, 0.90f).add(motion.offset()));
        }
        float center = (count - 1) * 0.5f;
        float lane = index - center;
        float absLane = Math.abs(lane);
        float spread = count >= 3 ? 0.96f : 0.82f;
        float x = lane * spread;
        float y = 1.08f + (absLane < 0.25f ? 0.74f : 0.05f);
        float z = 1.12f + (absLane < 0.25f ? 0.52f : 0.10f);
        return MechanicalArmKinematics.workToVanillaBodyModel(new Vector3f(x, y, z).add(motion.offset()));
    }

    private static Vector3f backRelayAnchor(int bookCount) {
        float extraRows = Math.max(0.0f, (bookCount - 1) * 0.012f);
        return MechanicalArmKinematics.workToVanillaBodyModel(new Vector3f(0.0f, 0.34f + extraRows, 0.23f));
    }

    private static Vector3f backControl(Vector3f start, Vector3f end, float slack) {
        float side = Math.signum(start.x - end.x);
        if (side == 0.0f) {
            side = 1.0f;
        }
        return new Vector3f(start).lerp(end, 0.58f)
                .add(side * (0.035f + slack), -0.045f - slack * 0.45f, 0.055f + slack * 0.65f);
    }

    private static float bookYaw(int index, int count) {
        if (count <= 1) {
            return 0.0f;
        }
        float center = (count - 1) * 0.5f;
        return (index - center) * 17.0f;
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
