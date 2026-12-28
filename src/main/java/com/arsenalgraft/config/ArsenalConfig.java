package com.arsenalgraft.config;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/** NeoForge 三级配置体系：拆分客户端表现、通用数值与服务端世界规则护栏。 */
public final class ArsenalConfig {

    public static final ModConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    public static final ModConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ModConfigSpec SERVER_SPEC;
    public static final Server SERVER;

    static {
        var clientPair = new ModConfigSpec.Builder().configure(Client::new);
        CLIENT_SPEC = clientPair.getRight();
        CLIENT = clientPair.getLeft();

        var commonPair = new ModConfigSpec.Builder().configure(Common::new);
        COMMON_SPEC = commonPair.getRight();
        COMMON = commonPair.getLeft();

        var serverPair = new ModConfigSpec.Builder().configure(Server::new);
        SERVER_SPEC = serverPair.getRight();
        SERVER = serverPair.getLeft();
    }

    private ArsenalConfig() {}

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC);
        container.registerConfig(ModConfig.Type.COMMON, COMMON_SPEC);
        container.registerConfig(ModConfig.Type.SERVER, SERVER_SPEC);
    }

    public static double cameraShakeIntensity() {
        return CLIENT_SPEC.isLoaded() ? CLIENT.cameraShakeIntensity.get() : 1.0D;
    }

    public static boolean timeFieldShaderEnabled() {
        return !CLIENT_SPEC.isLoaded() || CLIENT.timeFieldShaderEnabled.get();
    }

    public static int sandboxMaxRefreshFps() {
        return CLIENT_SPEC.isLoaded() ? CLIENT.sandboxMaxRefreshFps.get() : 30;
    }

    public static double amplifierClassCap() {
        return COMMON_SPEC.isLoaded() ? COMMON.amplifierClassCap.get() : 128.0D;
    }

    public static double amplifierEventCap() {
        return COMMON_SPEC.isLoaded() ? COMMON.amplifierEventCap.get() : 250_000.0D;
    }

    public static double conquestWaveMultiplier() {
        return COMMON_SPEC.isLoaded() ? COMMON.conquestWaveMultiplier.get() : 1.0D;
    }

    public static double conquestPayoutMultiplier() {
        return COMMON_SPEC.isLoaded() ? COMMON.conquestPayoutMultiplier.get() : 1.0D;
    }

    public static boolean cropSlowdownGlobal() {
        return SERVER_SPEC.isLoaded() && SERVER.cropSlowdownGlobal.get();
    }

    public static int cropSlowdownRadiusChunks() {
        return SERVER_SPEC.isLoaded() ? SERVER.cropSlowdownRadiusChunks.get() : 4;
    }

    public static boolean coreSoftEraseMode() {
        return !SERVER_SPEC.isLoaded() || SERVER.coreSoftEraseMode.get();
    }

    public static boolean localAdaptivePressureScaling() {
        return !SERVER_SPEC.isLoaded() || SERVER.localAdaptivePressureScaling.get();
    }

    public static boolean requireSurgicalTableForImplant() {
        return !SERVER_SPEC.isLoaded() || SERVER.requireSurgicalTableForImplant.get();
    }

    public static final class Client {
        public final ModConfigSpec.DoubleValue cameraShakeIntensity;
        public final ModConfigSpec.BooleanValue timeFieldShaderEnabled;
        public final ModConfigSpec.IntValue sandboxMaxRefreshFps;

        Client(ModConfigSpec.Builder builder) {
            builder.push("visuals");
            cameraShakeIntensity = builder.comment("Camera spring shake intensity multiplier (0 disables camera shake).")
                    .defineInRange("cameraShakeIntensity", 1.0D, 0.0D, 2.0D);
            timeFieldShaderEnabled = builder.comment("Enable relativistic time-field view/fog/chromatic shader effects.")
                    .define("timeFieldShaderEnabled", true);
            sandboxMaxRefreshFps = builder.comment("Maximum mesh refresh rate (FPS) for realm sandbox previews.")
                    .defineInRange("sandboxMaxRefreshFps", 30, 5, 120);
            builder.pop();
        }
    }

    public static final class Common {
        public final ModConfigSpec.DoubleValue amplifierClassCap;
        public final ModConfigSpec.DoubleValue amplifierEventCap;
        public final ModConfigSpec.DoubleValue conquestWaveMultiplier;
        public final ModConfigSpec.DoubleValue conquestPayoutMultiplier;

        Common(ModConfigSpec.Builder builder) {
            builder.push("balance");
            amplifierClassCap = builder.comment("Upper convergence cap per category in AmplifierSolver (currently used by governor amplification; global combat damage multiplier pass is retired).")
                    .defineInRange("amplifierClassCap", 128.0D, 2.0D, 512.0D);
            amplifierEventCap = builder.comment("Legacy config kept for compatibility with existing server configs; global event amplification pass is retired since 3.0.129.")
                    .defineInRange("amplifierEventCap", 250_000.0D, 16.0D, 1_000_000.0D);
            conquestWaveMultiplier = builder.comment("Multiplier applied to megastructure defense wave monster health.")
                    .defineInRange("conquestWaveMultiplier", 1.0D, 0.25D, 5.0D);
            conquestPayoutMultiplier = builder.comment("Multiplier applied to megastructure conquest ledger production.")
                    .defineInRange("conquestPayoutMultiplier", 1.0D, 0.25D, 10.0D);
            builder.pop();
        }
    }

    public static final class Server {
        public final ModConfigSpec.BooleanValue cropSlowdownGlobal;
        public final ModConfigSpec.IntValue cropSlowdownRadiusChunks;
        public final ModConfigSpec.BooleanValue coreSoftEraseMode;
        public final ModConfigSpec.BooleanValue localAdaptivePressureScaling;
        public final ModConfigSpec.BooleanValue requireSurgicalTableForImplant;

        Server(ModConfigSpec.Builder builder) {
            builder.push("world_rules");
            cropSlowdownGlobal = builder.comment("When false (default), conquest crop growth slowdown only affects chunks within active megastructure radiation radius.")
                    .define("cropSlowdownGlobal", false);
            cropSlowdownRadiusChunks = builder.comment("Radiation radius in chunks around ready megastructure cores for natural crop growth slowdown.")
                    .defineInRange("cropSlowdownRadiusChunks", 4, 1, 16);
            coreSoftEraseMode = builder.comment("When true (default), megastructure clearing soft-replaces overworld/nether/end blocks with reversible phase bedrock instead of permanent erasure.")
                    .define("coreSoftEraseMode", true);
            localAdaptivePressureScaling = builder.comment("Enable local adaptive monster pressure scaling bound strictly to active megastructure combat chunks.")
                    .define("localAdaptivePressureScaling", true);
            requireSurgicalTableForImplant = builder.comment("When true (default), survival players must stand near a Clinical Surgical Table (or use a Sealed Graft Pod on one) to implant new modifications.")
                    .define("requireSurgicalTableForImplant", true);
            builder.pop();
        }
    }
}
