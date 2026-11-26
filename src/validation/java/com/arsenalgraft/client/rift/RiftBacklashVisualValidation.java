package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** 记录真实客户端反击生物修饰渲染覆盖。 */
public final class RiftBacklashVisualValidation {
    private static final RiftRitualRoute.VisualSide[] REQUIRED_MODIFIER_SIDES = {
            RiftRitualRoute.VisualSide.MECHANICAL,
            RiftRitualRoute.VisualSide.MAGIC,
            RiftRitualRoute.VisualSide.FLESH
    };

    private final EnumMap<RiftRitualRoute.VisualSide, Frame> frames =
            new EnumMap<>(RiftRitualRoute.VisualSide.class);

    public void record(RiftRitualRoute.VisualSide side, RiftRitualPhase phase, int mobCount, long gameTime) {
        if (side == null || phase == null || mobCount <= 0) {
            return;
        }
        frames.put(side, new Frame(phase, mobCount, gameTime));
    }

    public void reset() {
        frames.clear();
    }

    public int mobCount(RiftRitualRoute.VisualSide side) {
        Frame frame = frames.get(side);
        return frame == null ? 0 : frame.mobCount();
    }

    public boolean hasFreshCoverage(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                    int minMobs, long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        return frame != null
                && frame.phase() == phase
                && frame.mobCount() >= minMobs
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public boolean hasRequiredAutoShotModifierCoverage(long gameTime, int maxAgeTicks, int minMobs) {
        for (RiftRitualRoute.VisualSide side : REQUIRED_MODIFIER_SIDES) {
            if (!hasFreshCoverage(side, RiftRitualPhase.CRITICAL, minMobs, gameTime, maxAgeTicks)) {
                return false;
            }
        }
        return true;
    }

    public String missingRequiredAutoShotModifierCoverage(long gameTime, int maxAgeTicks, int minMobs) {
        StringBuilder missing = new StringBuilder();
        for (RiftRitualRoute.VisualSide side : REQUIRED_MODIFIER_SIDES) {
            if (!hasFreshCoverage(side, RiftRitualPhase.CRITICAL, minMobs, gameTime, maxAgeTicks)) {
                append(missing, describeFreshCoverage(side, RiftRitualPhase.CRITICAL,
                        minMobs, gameTime, maxAgeTicks));
            }
        }
        return missing.isEmpty() ? "none" : missing.toString();
    }

    public String describeFreshCoverage(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                        int minMobs, long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        if (frame == null) {
            return "side=" + side + " missing phase=" + phase + " minMobs=" + minMobs;
        }
        return "side=" + side
                + " expectedPhase=" + phase
                + " actualPhase=" + frame.phase()
                + " mobs=" + frame.mobCount()
                + " minMobs=" + minMobs
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public String summary(long gameTime) {
        StringBuilder summary = new StringBuilder();
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            Frame frame = frames.get(side);
            if (frame == null) {
                append(summary, side + "=missing");
            } else {
                append(summary, side + "=" + frame.phase()
                        + "/" + frame.mobCount()
                        + " age=" + age(frame, gameTime));
            }
        }
        return summary.toString();
    }

    private static long age(Frame frame, long gameTime) {
        return Math.max(0L, gameTime - frame.gameTime());
    }

    private static void append(StringBuilder builder, String value) {
        if (!builder.isEmpty()) {
            builder.append(", ");
        }
        builder.append(value);
    }

    private record Frame(RiftRitualPhase phase, int mobCount, long gameTime) {
    }
}
