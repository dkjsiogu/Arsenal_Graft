package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ModificationComponentScreen;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConfigGuiAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.configAutoShot");
    private static final ResourceLocation TARGET =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "heterograft_combat");
    private static int ticks = -1;
    private static int screenTicks = 0;
    private static boolean requestedOpen = false;
    private static boolean done = false;

    private ConfigGuiAutoShot() {}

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
        if (ticks == 10 && mc.player.connection != null && findTarget(mc) == null) {
            mc.player.connection.sendCommand("arsenal grant "
                    + mc.player.getGameProfile().getName() + " " + TARGET);
        }

        InstalledModification modification = findTarget(mc);
        if (!requestedOpen && ticks > 35 && modification != null) {
            PacketDistributor.sendToServer(new OpenModificationConfigPacket(modification.getId()));
            requestedOpen = true;
        }

        if (mc.screen instanceof ModificationComponentScreen) {
            screenTicks++;
        } else {
            screenTicks = 0;
        }

        if (requestedOpen && screenTicks > 140 && mc.screen instanceof ModificationComponentScreen) {
            grab(mc, "config_gui");
            done = true;
            mc.execute(mc::stop);
        }

        if (ticks > 320) {
            ArsenalGraft.LOGGER.warn("[configAutoShot] timed out waiting for config GUI");
            done = true;
            mc.execute(mc::stop);
        }
    }

    private static InstalledModification findTarget(Minecraft mc) {
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (TARGET.equals(mod.getTemplateId())) {
                return mod;
            }
        }
        return null;
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[configAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[configAutoShot] grabbed {}", name);
    }
}
