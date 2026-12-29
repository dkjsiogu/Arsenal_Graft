package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** 从本地玩家眼睛观察真实背部机械臂，共用第三人称的完整玩家姿态管线。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class FirstPersonMechanicalArmRenderer extends PlayerRenderer {
    private static FirstPersonMechanicalArmRenderer normal;
    private static FirstPersonMechanicalArmRenderer slim;

    private FirstPersonMechanicalArmRenderer(EntityRendererProvider.Context context, boolean slimArms) {
        super(context, slimArms);
        // 只绘制背部装备；身体的动画和变换仍由 PlayerRenderer 原样准备。
        layers.clear();
        addLayer(new MechanicalArmLayer(this, true));
        addLayer(new RangedWeaponLayer(this, true));
    }

    /** 在模型重载时重建两种皮肤对应的姿态模型。 */
    static void reload(EntityRendererProvider.Context context) {
        normal = new FirstPersonMechanicalArmRenderer(context, false);
        slim = new FirstPersonMechanicalArmRenderer(context, true);
    }

    /** 在世界投影及深度下绘制，身后的根部由相机自然裁掉。 */
    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = mc.player;
        if (player == null || mc.level == null || normal == null
                || !mc.options.getCameraType().isFirstPerson() || event.getCamera().isDetached()
                || event.getCamera().getEntity() != player || player.isSpectator()
                || player.isInvisible() || player.isSleeping()) return;
        boolean hasFirstPersonArm = MechanicalArmDebug.enabled()
                || !MechanicalArmLayer.cachedWeaponList(player).isEmpty()
                || com.arsenalgraft.client.RangedWeaponClient.hasWeapon(player);
        if (!hasFirstPersonArm) {
            MechanicalArmAnimationManager.clearAnimation(player.getId());
            return;
        }

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        FirstPersonMechanicalArmRenderer renderer = player.getSkin().model() == PlayerSkin.Model.SLIM ? slim : normal;
        Vec3 position = player.getPosition(partialTick).add(renderer.getRenderOffset(player, partialTick))
                .subtract(event.getCamera().getPosition());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // AFTER_ENTITIES 的 model-view 已由 LevelRenderer 应用，不能再乘一次相机矩阵。
        pose.translate(position.x, position.y, position.z);
        renderer.render(player, Mth.rotLerp(partialTick, player.yRotO, player.getYRot()), partialTick,
                pose, new FirstPersonArmBuffer(mc.renderBuffers().bufferSource()),
                mc.getEntityRenderDispatcher().getPackedLightCoords(player, partialTick));
        pose.popPose();
    }

    @Override
    protected RenderType getRenderType(AbstractClientPlayer player, boolean visible, boolean translucent, boolean glowing) {
        return null;
    }

    @Override
    protected boolean shouldShowName(AbstractClientPlayer player) {
        return false;
    }
}
