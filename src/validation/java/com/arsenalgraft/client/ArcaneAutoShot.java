package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 大威能实机截图验收：安装虚空之翼/魔能疾走/搬山压缩/搬山还原，
 * 等魔能回满后开启飞行视图，分阶段截取 HUD 魔能行与飞行/疾走画面。
 * 启用：`-Darsenalgraft.arcaneAutoShot=true`。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArcaneAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.arcaneAutoShot");
    private static final String[] TEMPLATES = {
            "arsenalgraft:void_wings",
            "arsenalgraft:arcane_sprint",
            "arsenalgraft:mountain_compress",
            "arsenalgraft:mountain_deploy"
    };
    private static int ticks = -1;
    private static boolean granted = false;
    private static boolean done = false;

    private ArcaneAutoShot() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        ticks++;
        if (!granted && ticks == 10 && mc.player.connection != null) {
            for (String template : TEMPLATES) {
                mc.player.connection.sendCommand("arsenal grant "
                        + mc.player.getGameProfile().getName() + " " + template);
            }
            granted = true;
            ArsenalGraft.LOGGER.info("[arcaneAutoShot] granted arcane energy templates");
        }
        if (granted && ticks > 240) {
            mc.player.getAbilities().mayfly = true;
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
        }
        if (granted && ticks == 300) {
            grab(mc, "arcane_hud");
        }
        if (granted && ticks == 360) {
            mc.player.setYRot(0);
            grab(mc, "arcane_fly_front");
        }
        if (granted && ticks == 420) {
            mc.player.setYRot(180);
            grab(mc, "arcane_fly_back");
        }
        if (granted && ticks == 480) {
            mc.player.getAbilities().flying = false;
            mc.player.setSprinting(true);
            grab(mc, "arcane_sprint");
            done = true;
            mc.execute(mc::stop);
        }
        if (ticks > 800) {
            ArsenalGraft.LOGGER.warn("[arcaneAutoShot] timed out");
            done = true;
            mc.execute(mc::stop);
        }
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[arcaneAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[arcaneAutoShot] grabbed {}", name);
    }
}
