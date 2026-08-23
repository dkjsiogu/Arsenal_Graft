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
 * 以太相时间缓滞实机截图验收：
 * 自动安装 aether_phase_engine + aether_phase_time_field，
 * 在玩家面前生成一只僵尸和一组掉落物，等待时间场生效后截图。
 * 启用：`-Darsenalgraft.aetherPhaseAutoShot=true`。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class AetherPhaseAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.aetherPhaseAutoShot");
    private static final String ENGINE = "arsenalgraft:aether_phase_engine";
    private static final String FIELD = "arsenalgraft:aether_phase_time_field";
    private static int ticks = -1;
    private static boolean granted = false;
    private static boolean summoned = false;
    private static boolean done = false;

    private AetherPhaseAutoShot() {}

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
        if (!granted && ticks == 20) {
            mc.player.connection.sendCommand("arsenal grant "
                    + mc.player.getGameProfile().getName() + " " + ENGINE);
            mc.player.connection.sendCommand("arsenal grant "
                    + mc.player.getGameProfile().getName() + " " + FIELD);
            granted = true;
            ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] granted engine + field");
        }
        if (granted && !summoned && ticks == 60) {
            // 在玩家面前 4 格生成僵尸,并丢一组金锭作为掉落物(时间场内应凝滞)。
            mc.player.connection.sendCommand("summon minecraft:zombie ~ ~ ~ "
                    + "{NoAI:1b,Invulnerable:1b}");
            mc.player.connection.sendCommand("summon minecraft:item ~ ~1 ~ "
                    + "{Item:{id:\"minecraft:gold_ingot\",Count:16b}}");
            summoned = true;
            ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] summoned test entities");
        }
        if (granted && ticks == 160) {
            grab(mc, "aether_phase_field_front");
        }
        if (granted && ticks == 220) {
            mc.player.setYRot(90);
            grab(mc, "aether_phase_field_side");
        }
        if (granted && ticks == 280) {
            mc.player.setYRot(0);
            mc.player.setXRot(-20);
            grab(mc, "aether_phase_field_near");
            done = true;
            mc.execute(mc::stop);
        }
        if (ticks > 500) {
            ArsenalGraft.LOGGER.warn("[aetherPhaseAutoShot] timed out");
            done = true;
            mc.execute(mc::stop);
        }
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] grabbed {}", name);
    }
}
