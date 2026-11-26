package com.arsenalgraft.client.rift;

/** 记录宿主神经链路闪现的真实客户端渲染覆盖。 */
public final class RiftHostRelayVisualValidation {
    private static final RiftHostRelayVisualValidation GLOBAL = new RiftHostRelayVisualValidation();

    private Frame frame;

    public static void recordGlobal(int pulses, int features, long gameTime) {
        GLOBAL.record(pulses, features, gameTime);
    }

    public static boolean hasFreshGlobal(int minPulses, int minFeatures,
                                         long gameTime, int maxAgeTicks) {
        return GLOBAL.hasFresh(minPulses, minFeatures, gameTime, maxAgeTicks);
    }

    public static void requireFreshGlobal(int minPulses, int minFeatures,
                                          long gameTime, int maxAgeTicks) {
        if (!hasFreshGlobal(minPulses, minFeatures, gameTime, maxAgeTicks)) {
            throw new IllegalStateException("[riftHostRelayVisual] missing "
                    + GLOBAL.describeFresh(minPulses, minFeatures, gameTime, maxAgeTicks));
        }
    }

    public static String globalSummary(long gameTime) {
        return GLOBAL.summary(gameTime);
    }

    public void record(int pulses, int features, long gameTime) {
        if (pulses <= 0 || features <= 0) {
            return;
        }
        if (frame != null && frame.gameTime() == gameTime) {
            frame = new Frame(frame.pulses() + pulses, frame.features() + features, gameTime);
            return;
        }
        frame = new Frame(pulses, features, gameTime);
    }

    public void reset() {
        frame = null;
    }

    public boolean hasFresh(int minPulses, int minFeatures, long gameTime, int maxAgeTicks) {
        return frame != null
                && frame.pulses() >= minPulses
                && frame.features() >= minFeatures
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public String describeFresh(int minPulses, int minFeatures, long gameTime, int maxAgeTicks) {
        if (frame == null) {
            return "missing minPulses=" + minPulses + " minFeatures=" + minFeatures;
        }
        return "pulses=" + frame.pulses()
                + " minPulses=" + minPulses
                + " features=" + frame.features()
                + " minFeatures=" + minFeatures
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public String summary(long gameTime) {
        if (frame == null) {
            return "missing";
        }
        return "pulses=" + frame.pulses()
                + " features=" + frame.features()
                + " age=" + age(frame, gameTime);
    }

    private static long age(Frame frame, long gameTime) {
        return Math.max(0L, gameTime - frame.gameTime());
    }

    private record Frame(int pulses, int features, long gameTime) {
    }
}
