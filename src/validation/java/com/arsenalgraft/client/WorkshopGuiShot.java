package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 工坊 GUI 重写的实机截图验收:躯体左 / 库右 / 引导贴右外侧。
 * 启用：`-Darsenalgraft.workshopGuiShot=true`。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class WorkshopGuiShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.workshopGuiShot");
    private static int ticks = -1;
    private static boolean done = false;

    private WorkshopGuiShot() {}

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
        if (ticks == 20) {
            String p = mc.player.getGameProfile().getName();
            mc.player.connection.sendCommand("gamerule sendCommandFeedback false");
            // 装几件不同槽位的改造,让躯体图上能看到"哪儿满了哪儿空着"。
            for (String id : new String[]{
                    "arsenalgraft:reinforced_arm", "arsenalgraft:neural_interface",
                    "arsenalgraft:ironhide_plating", "arsenalgraft:aether_phase_engine",
                    "arsenalgraft:thermal_boiler_core"}) {
                mc.player.connection.sendCommand("arsenal grant " + p + " " + id);
            }
        }
        if (ticks == 60) {
            mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.WORKSHOP));
            ArsenalGraft.LOGGER.info("[workshopGuiShot] opened workshop tab");
        }
        if (ticks == 90) {
            grab(mc, "workshop_gui");
            done = true;
            mc.execute(mc::stop);
        }
        if (ticks > 300) {
            done = true;
            mc.execute(mc::stop);
        }
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[workshopGuiShot] {}", msg.getString()));
    }
}
