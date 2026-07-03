package com.arsenalgraft.client.rift;

/** 记录宿主部署、接战和受损状态的真实客户端渲染覆盖。 */
public final class RiftHostTacticalVisualValidation {
    private static final RiftHostTacticalVisualValidation GLOBAL = new RiftHostTacticalVisualValidation();

    private Frame frame;

    public static void recordGlobal(int deployedHosts, int engagedHosts, int damagedHosts,
                                    int maintenanceHosts, int features, long gameTime) {
        GLOBAL.record(deployedHosts, engagedHosts, damagedHosts, maintenanceHosts, features, gameTime);
    }

    public static boolean hasFreshGlobal(int minDeployedHosts, int minEngagedHosts, int minDamagedHosts,
                                         int minMaintenanceHosts, int minFeatures,
                                         long gameTime, int maxAgeTicks) {
        return GLOBAL.hasFresh(minDeployedHosts, minEngagedHosts, minDamagedHosts, minMaintenanceHosts,
                minFeatures, gameTime, maxAgeTicks);
    }

    public static void requireFreshGlobal(int minDeployedHosts, int minEngagedHosts, int minDamagedHosts,
                                          int minMaintenanceHosts, int minFeatures,
                                          long gameTime, int maxAgeTicks) {
        if (!hasFreshGlobal(minDeployedHosts, minEngagedHosts, minDamagedHosts, minMaintenanceHosts,
                minFeatures, gameTime, maxAgeTicks)) {
            throw new IllegalStateException("[riftHostTacticalVisual] missing "
                    + GLOBAL.describeFresh(minDeployedHosts, minEngagedHosts, minDamagedHosts,
                    minMaintenanceHosts, minFeatures, gameTime, maxAgeTicks));
        }
    }

    public static String globalSummary(long gameTime) {
        return GLOBAL.summary(gameTime);
    }

    public void record(int deployedHosts, int engagedHosts, int damagedHosts,
                       int maintenanceHosts, int features, long gameTime) {
        if (deployedHosts <= 0 || features <= 0) {
            return;
        }
        if (frame != null && frame.gameTime() == gameTime) {
            frame = new Frame(
                    frame.deployedHosts() + deployedHosts,
                    frame.engagedHosts() + Math.max(0, engagedHosts),
                    frame.damagedHosts() + Math.max(0, damagedHosts),
                    frame.maintenanceHosts() + Math.max(0, maintenanceHosts),
                    frame.features() + features,
                    gameTime);
            return;
        }
        frame = new Frame(deployedHosts, Math.max(0, engagedHosts), Math.max(0, damagedHosts),
                Math.max(0, maintenanceHosts), features, gameTime);
    }

    public void reset() {
        frame = null;
    }

    public boolean hasFresh(int minDeployedHosts, int minEngagedHosts, int minDamagedHosts,
                            int minMaintenanceHosts, int minFeatures, long gameTime, int maxAgeTicks) {
        return frame != null
                && frame.deployedHosts() >= minDeployedHosts
                && frame.engagedHosts() >= minEngagedHosts
                && frame.damagedHosts() >= minDamagedHosts
                && frame.maintenanceHosts() >= minMaintenanceHosts
                && frame.features() >= minFeatures
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public String describeFresh(int minDeployedHosts, int minEngagedHosts, int minDamagedHosts,
                                int minMaintenanceHosts, int minFeatures,
                                long gameTime, int maxAgeTicks) {
        if (frame == null) {
            return "missing minDeployed=" + minDeployedHosts
                    + " minEngaged=" + minEngagedHosts
                    + " minDamaged=" + minDamagedHosts
                    + " minMaintenance=" + minMaintenanceHosts
                    + " minFeatures=" + minFeatures;
        }
        return "deployed=" + frame.deployedHosts()
                + " minDeployed=" + minDeployedHosts
                + " engaged=" + frame.engagedHosts()
                + " minEngaged=" + minEngagedHosts
                + " damaged=" + frame.damagedHosts()
                + " minDamaged=" + minDamagedHosts
                + " maintenance=" + frame.maintenanceHosts()
                + " minMaintenance=" + minMaintenanceHosts
                + " features=" + frame.features()
                + " minFeatures=" + minFeatures
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public String summary(long gameTime) {
        if (frame == null) {
            return "missing";
        }
        return "deployed=" + frame.deployedHosts()
                + " engaged=" + frame.engagedHosts()
                + " damaged=" + frame.damagedHosts()
                + " maintenance=" + frame.maintenanceHosts()
                + " features=" + frame.features()
                + " age=" + age(frame, gameTime);
    }

    private static long age(Frame frame, long gameTime) {
        return Math.max(0L, gameTime - frame.gameTime());
    }

    private record Frame(int deployedHosts, int engagedHosts, int damagedHosts,
                         int maintenanceHosts, int features, long gameTime) {
    }
}
