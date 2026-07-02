package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualState;
import net.minecraft.client.Minecraft;

/** Client cache for the server-synced rift ritual truth source. */
public final class ClientRiftRitualState {
    private static RiftRitualState current = RiftRitualState.inactive(RiftRitualState.OVERWORLD);
    private static RiftRitualState transitionFrom = current;
    private static long transitionStartGameTime;
    private static int transitionDurationTicks;
    private static long lastSyncGameTime;

    private ClientRiftRitualState() {
    }

    public static void accept(RiftRitualState state) {
        RiftRitualState next = state == null ? RiftRitualState.inactive(RiftRitualState.OVERWORLD) : state;
        Minecraft mc = Minecraft.getInstance();
        long gameTime = mc.level == null ? 0L : mc.level.getGameTime();
        if (shouldStartTransition(current, next, gameTime)) {
            transitionFrom = transitionDurationTicks <= 0 ? current : visual(gameTime, 0.0F).asRitualState();
            transitionStartGameTime = gameTime;
            transitionDurationTicks = RiftRitualVisualState.transitionDurationTicks(transitionFrom, next);
        }
        current = next;
        lastSyncGameTime = gameTime;
    }

    public static RiftRitualState current() {
        return current;
    }

    public static RiftRitualVisualState visual(Minecraft mc, float partialTick) {
        long gameTime = mc.level == null ? lastSyncGameTime : mc.level.getGameTime();
        return visual(gameTime, partialTick);
    }

    public static RiftRitualVisualState visual(long gameTime, float partialTick) {
        float elapsed = (gameTime - transitionStartGameTime) + Math.max(0.0F, partialTick);
        return RiftRitualVisualState.interpolate(transitionFrom, current, elapsed, transitionDurationTicks);
    }

    public static long lastSyncGameTime() {
        return lastSyncGameTime;
    }

    public static void clear() {
        current = RiftRitualState.inactive(RiftRitualState.OVERWORLD);
        transitionFrom = current;
        transitionStartGameTime = 0L;
        transitionDurationTicks = 0;
        lastSyncGameTime = 0L;
    }

    public static boolean shouldRender(Minecraft mc) {
        RiftRitualVisualState visual = visual(mc, 0.0F);
        return mc.level != null
                && visual.visible()
                && current.dimensionKey().equals(mc.level.dimension().location());
    }

    private static boolean shouldStartTransition(RiftRitualState oldTarget, RiftRitualState next, long gameTime) {
        if (!oldTarget.packetSafeDimensionKey().equals(next.packetSafeDimensionKey())) {
            return true;
        }
        if (oldTarget.route() != next.route() || oldTarget.phase() != next.phase()) {
            return true;
        }
        return !isTransitionActive(gameTime)
                && RiftRitualVisualState.transitionDurationTicks(oldTarget, next) > 0;
    }

    private static boolean isTransitionActive(long gameTime) {
        return transitionDurationTicks > 0
                && gameTime - transitionStartGameTime < transitionDurationTicks;
    }
}
