package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.renderer.MechanicalArmDebug;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class MechanicalArmAutoShot {

    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.autoShot");
    private static int ticks = -1;
    private static float forcedPitch = 0.0f;
    private static boolean done = false;
    private static OptionSnapshot optionSnapshot = null;
    private static float originalPitch = 0.0f;

    private MechanicalArmAutoShot() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            if (optionSnapshot != null) {
                abort(mc, "player or level disappeared");
            }
            return;
        }
        try {
            if (mc.screen != null) {
                mc.setScreen(null);
            }
            captureOptions(mc);
            MechanicalArmDebug.setEnabled(true);
            mc.player.setXRot(forcedPitch);
            ticks++;

            switch (ticks) {
                case 5 -> {
                    try {
                        mc.options.hideGui = true;
                        mc.options.gamma().set(1.0);
                        mc.options.fov().set(55);
                        if (mc.player.connection != null) {
                            mc.player.connection.sendCommand("time set noon");
                            mc.player.connection.sendCommand("weather clear");
                        }
                    } catch (Throwable ignored) {
                    }
                }
                case 20 -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); MechanicalArmDebug.setDeploy(1.0f); MechanicalArmDebug.setSwing(0.0f); }
                case 35 -> grab(mc, "arm_back_rest");
                case 45 -> MechanicalArmDebug.setSwing(0.5f);
                case 60 -> grab(mc, "arm_back_contact");
                case 70 -> { mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); MechanicalArmDebug.setSwing(0.0f); }
                case 85 -> grab(mc, "arm_front_rest");
                case 95 -> { mc.options.setCameraType(CameraType.FIRST_PERSON); mc.options.hideGui = false; mc.options.fov().set(70); MechanicalArmDebug.setDeploy(0.0f); MechanicalArmDebug.setSwing(0.0f); }
                case 110 -> grab(mc, "arm_fp_idle");
                case 120 -> { MechanicalArmDebug.setDeploy(1.0f); MechanicalArmDebug.setSwing(0.5f); }
                case 135 -> grab(mc, "arm_fp_attack");
                case 145 -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.options.hideGui = true; mc.options.fov().set(70); MechanicalArmDebug.setDeploy(0.0f); MechanicalArmDebug.setSwing(0.0f); forcedPitch = 82.0f; }
                case 162 -> grab(mc, "arm_top_idle");
                case 168 -> { MechanicalArmDebug.setDeploy(1.0f); MechanicalArmDebug.setSwing(0.0f); }
                case 184 -> grab(mc, "arm_top_deploy");
                case 190 -> MechanicalArmDebug.setSwing(0.5f);
                case 206 -> grab(mc, "arm_top_contact");
                case 212 -> { forcedPitch = -72.0f; MechanicalArmDebug.setDeploy(1.0f); MechanicalArmDebug.setSwing(0.0f); }
                case 228 -> grab(mc, "arm_bottom");
                case 236 -> finish(mc);
                default -> { }
            }
        } catch (RuntimeException e) {
            abort(mc, e.getMessage());
        }
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[autoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[autoShot] grabbed {}", name);
    }

    private static void captureOptions(Minecraft mc) {
        if (optionSnapshot != null) {
            return;
        }
        optionSnapshot = new OptionSnapshot(
                mc.options.hideGui,
                mc.options.gamma().get(),
                mc.options.fov().get(),
                mc.options.getCameraType()
        );
        originalPitch = mc.player.getXRot();
    }

    private static void finish(Minecraft mc) {
        done = true;
        AutoShotSupport.waiveChecks("autoShot", "纯视觉采样场景：只产固定调试姿态截图，本场景不对行为作断言；真实攻击链由 remediationShot 覆盖");
        AutoShotSupport.complete(mc, "autoShot", "固定调试姿态视觉样本；真实攻击由整改行为场景单独验证");
        MechanicalArmDebug.setDeploy(0.0f);
        MechanicalArmDebug.setSwing(0.0f);
        MechanicalArmDebug.setEnabled(false);
        forcedPitch = 0.0f;
        if (optionSnapshot != null) {
            mc.options.hideGui = optionSnapshot.hideGui();
            mc.options.gamma().set(optionSnapshot.gamma());
            mc.options.fov().set(optionSnapshot.fov());
            mc.options.setCameraType(optionSnapshot.cameraType());
        }
        if (mc.player != null) {
            mc.player.setXRot(originalPitch);
        }
        mc.execute(mc::stop);
    }

    private static void abort(Minecraft mc, String reason) {
        ArsenalGraft.LOGGER.warn("[autoShot] aborting validation: {}", reason);
        AutoShotSupport.check("autoShot", "failure", false, reason);
        finish(mc);
    }

    private record OptionSnapshot(boolean hideGui, double gamma, int fov, CameraType cameraType) {}
}
