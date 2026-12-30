package com.arsenalgraft.network;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientPacketBridge {
    private static final String HANDLER_CLASS = "com.arsenalgraft.client.ClientPayloadHandlers";
    private static final Map<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();
    private static Class<?> handlerClass;

    private ClientPacketBridge() {
    }

    public static void handleSyncModificationData(SyncModificationDataPacket packet) {
        invoke("handleSyncModificationData", SyncModificationDataPacket.class, packet);
    }

    public static void handleConquest(SyncConquestPacket packet) {
        invoke("handleConquest", SyncConquestPacket.class, packet);
    }

    public static void handleRealmDimensions(SyncRealmDimensionsPacket packet) {
        invoke("handleRealmDimensions", SyncRealmDimensionsPacket.class, packet);
    }

    public static void handleRealmSandbox(RealmSandboxPacket packet) {
        invoke("handleRealmSandbox", RealmSandboxPacket.class, packet);
    }
    public static void handleRealmState(RealmStatePacket packet) {
        invoke("handleRealmState", RealmStatePacket.class, packet);
    }

    public static void handleSyncTrackedModificationData(SyncTrackedModificationDataPacket packet) {
        invoke("handleSyncTrackedModificationData", SyncTrackedModificationDataPacket.class, packet);
    }

    public static void handleSyncCatalog(SyncCatalogPacket packet) {
        invoke("handleSyncCatalog", SyncCatalogPacket.class, packet);
    }

    public static void handleWeaponSwing(WeaponSwingPacket packet) {
        invoke("handleWeaponSwing", WeaponSwingPacket.class, packet);
    }

    public static void handleRangedWeapon(RangedWeaponStatePacket packet) {
        invoke("handleRangedWeapon", RangedWeaponStatePacket.class, packet);
    }

    public static void handleGeneticState(GeneticStatePacket packet) {
        invoke("handleGeneticState", GeneticStatePacket.class, packet);
    }

    public static void handleHeldArrow(HeldArrowPacket packet) {
        invoke("handleHeldArrow", HeldArrowPacket.class, packet);
    }

    public static void handleArcaneState(ArcaneStatePacket packet) {
        invoke("handleArcaneState", ArcaneStatePacket.class, packet);
    }

    public static void handleVoidAspectTargets(SyncVoidAspectTargetsPacket packet) {
        invoke("handleVoidAspectTargets", SyncVoidAspectTargetsPacket.class, packet);
    }

    public static void handleOpenRiftConsole(OpenRiftConsolePacket packet) {
        invoke("handleOpenRiftConsole", OpenRiftConsolePacket.class, packet);
    }

    public static void handleSyncHostConfig(SyncHostConfigPacket packet) {
        invoke("handleSyncHostConfig", SyncHostConfigPacket.class, packet);
    }

    public static void handleOpenHostConfig(OpenHostConfigPacket packet) {
        invoke("handleOpenHostConfig", OpenHostConfigPacket.class, packet);
    }

    public static void handleBodySignalEvent(BodySignalEventPacket packet) {
        invoke("handleBodySignalEvent", BodySignalEventPacket.class, packet);
    }

    public static void handleMiningManifest(MiningManifestPacket packet) {
        invoke("handleMiningManifest", MiningManifestPacket.class, packet);
    }

    public static void handleWorldVfx(WorldVfxPacket packet) {
        invoke("handleWorldVfx", WorldVfxPacket.class, packet);
    }

    public static void handleSyncBodyPressure(SyncBodyPressurePacket packet) {
        invoke("handleSyncBodyPressure", SyncBodyPressurePacket.class, packet);
    }

    public static void handleSyncArcaneEnergy(SyncArcaneEnergyPacket packet) {
        invoke("handleSyncArcaneEnergy", SyncArcaneEnergyPacket.class, packet);
    }

    public static void handleSyncAetherPhaseEnergy(SyncAetherPhaseEnergyPacket packet) {
        invoke("handleSyncAetherPhaseEnergy", SyncAetherPhaseEnergyPacket.class, packet);
    }

    public static void handleSyncAetherPhaseField(SyncAetherPhaseFieldPacket packet) {
        invoke("handleSyncAetherPhaseField", SyncAetherPhaseFieldPacket.class, packet);
    }

    public static void handleSyncWillWorld(SyncWillWorldPacket packet) {
        invoke("handleSyncWillWorld", SyncWillWorldPacket.class, packet);
    }

    private static <T> void invoke(String methodName, Class<T> packetType, T packet) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        try {
            resolve(methodName, packetType).invoke(null, packet);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Client network handler failed: " + methodName, cause);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to invoke client network handler: " + methodName, e);
        }
    }

    private static Method resolve(String methodName, Class<?> packetType) throws ReflectiveOperationException {
        String key = methodName + "#" + packetType.getName();
        Method cached = METHOD_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Method resolved = handlerClass().getMethod(methodName, packetType);
        Method existing = METHOD_CACHE.putIfAbsent(key, resolved);
        return existing != null ? existing : resolved;
    }

    private static Class<?> handlerClass() throws ClassNotFoundException {
        Class<?> cached = handlerClass;
        if (cached != null) {
            return cached;
        }
        Class<?> resolved = Class.forName(HANDLER_CLASS);
        handlerClass = resolved;
        return resolved;
    }
}
