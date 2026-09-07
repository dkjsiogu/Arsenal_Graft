package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.chrono.AetherPhaseRenderClock;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.lang.reflect.Field;
import java.util.Map;

/** 只读观察实际渲染事件和已积分的动画时钟，不调用动画入口改变验收对象。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
final class AetherPhasePerceptionProbe {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.aetherPhaseAutoShot");
    private static float fovBefore = 1, fogBefore = 1;
    static double fovRatio = 1, fogRatio = 1;
    static boolean fogCanceled;
    private static int trackedId = -1, frames;
    private static ClockReading previous;
    private static double actual, expected, elapsed;

    private AetherPhasePerceptionProbe() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeFov(ComputeFovModifierEvent event) {
        if (ENABLED) fovBefore = event.getNewFovModifier();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterFov(ComputeFovModifierEvent event) {
        if (ENABLED && fovBefore != 0) fovRatio = event.getNewFovModifier() / fovBefore;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeFog(ViewportEvent.RenderFog event) {
        if (ENABLED) fogBefore = event.getFarPlaneDistance();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void afterFog(ViewportEvent.RenderFog event) {
        if (!ENABLED || fogBefore == 0) return;
        fogRatio = event.getFarPlaneDistance() / fogBefore;
        fogCanceled = event.isCanceled();
    }

    static void begin(int entityId) {
        trackedId = entityId;
        previous = null;
        actual = expected = elapsed = 0;
        frames = 0;
    }

    @SubscribeEvent
    public static void rendered(RenderFrameEvent.Post event) {
        if (!ENABLED || trackedId < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(trackedId);
        if (entity == null) return;
        ClockReading reading = readClock(entity);
        if (reading == null) return;
        if (previous != null) {
            double dt = reading.worldTime() - previous.worldTime();
            if (dt > 0) {
                actual += reading.time() - previous.time();
                expected += dt * AetherPhaseRenderClock.renderScaleFor(entity);
                elapsed += dt;
                frames++;
            }
        }
        previous = reading;
    }

    static boolean clockMatches(boolean subject) {
        double ratio = elapsed > 0 ? actual / elapsed : 0;
        return frames > 20 && elapsed > 100 && Math.abs(actual - expected) < 1 + expected * 0.03
                && (subject ? ratio > 1.3 : ratio > 0 && ratio < 0.8);
    }

    static String describe() {
        return "FOV=" + fovRatio + ", fog=" + fogRatio + ", fogApplied=" + fogCanceled
                + ", frames=" + frames + ", worldTicks=" + elapsed + ", animationTicks=" + actual
                + ", expectedAnimationTicks=" + expected;
    }

    private static ClockReading readClock(Entity entity) {
        try {
            Field clocks = AetherPhaseRenderClock.class.getDeclaredField("CLOCKS");
            clocks.setAccessible(true);
            Object clock = ((Map<?, ?>) clocks.get(null)).get(entity);
            if (clock == null) return null;
            Field time = clock.getClass().getDeclaredField("time");
            Field world = clock.getClass().getDeclaredField("lastWorldTime");
            time.setAccessible(true);
            world.setAccessible(true);
            return new ClockReading(time.getDouble(clock), world.getDouble(clock));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("动画时钟验收接口已变化", error);
        }
    }

    private record ClockReading(double time, double worldTime) {
    }
}
