package com.arsenalgraft.client;

import com.arsenalgraft.body.WillWorldshaper;
import com.arsenalgraft.network.SyncWillWorldPacket;
import com.arsenalgraft.realm.SovereignDecree;

/** 客户端塑世投影开关、选定生态、当前维度主权法令与真实器官能力快照缓存。 */
public final class ClientWillWorldState {
    public enum PreviewMode { BRIDGE, PLATFORM, BIOME }

    private static String dimension = "";
    private static boolean projectionEnabled;
    private static PreviewMode previewMode = PreviewMode.BRIDGE;
    private static int biomeIndex;
    private static SovereignDecree.SkyMode sky = SovereignDecree.SkyMode.NATURAL;
    private static SovereignDecree.GravityMode gravity = SovereignDecree.GravityMode.NORMAL;
    private static boolean sanctuary;
    private static boolean canIssueDecree;
    private static int undoCount;
    private static boolean canProject;
    private static boolean canBridge;
    private static boolean canPlatform;
    private static boolean canBiome;
    private static int biomeSpan = 16;
    private static boolean inHome;
    private static int dimensionStage;

    private ClientWillWorldState() {}

    public static void accept(SyncWillWorldPacket packet) {
        String nextDim = packet.dimension() == null ? "" : packet.dimension();
        boolean dimensionChanged = !dimension.isEmpty() && !dimension.equals(nextDim);
        dimension = nextDim;
        sky = packet.sky();
        gravity = packet.gravity();
        sanctuary = packet.sanctuary();
        canIssueDecree = packet.canIssueDecree();
        undoCount = packet.undoCount();
        canProject = packet.canProject();
        canBridge = packet.canBridge();
        canPlatform = packet.canPlatform();
        canBiome = packet.canBiome();
        biomeSpan = Math.max(16, packet.biomeSpan());
        inHome = packet.inHome();
        dimensionStage = Math.max(0, packet.dimensionStage());
        if (dimensionChanged || !canProject) {
            projectionEnabled = false;
        }
    }

    public static void reset() {
        dimension = "";
        projectionEnabled = false;
        previewMode = PreviewMode.BRIDGE;
        biomeIndex = 0;
        sky = SovereignDecree.SkyMode.NATURAL;
        gravity = SovereignDecree.GravityMode.NORMAL;
        sanctuary = false;
        canIssueDecree = false;
        undoCount = 0;
        canProject = false;
        canBridge = false;
        canPlatform = false;
        canBiome = false;
        biomeSpan = 16;
        inHome = false;
        dimensionStage = 0;
    }

    public static boolean projectionEnabled() { return projectionEnabled; }
    public static PreviewMode previewMode() { return previewMode; }

    public static void toggleProjection() {
        if (!projectionEnabled) {
            projectionEnabled = true;
            previewMode = PreviewMode.BRIDGE;
        } else if (previewMode == PreviewMode.BRIDGE) {
            previewMode = PreviewMode.PLATFORM;
        } else if (previewMode == PreviewMode.PLATFORM) {
            previewMode = PreviewMode.BIOME;
        } else {
            projectionEnabled = false;
        }
    }

    public static void setPreviewMode(PreviewMode mode) {
        if (mode != null) {
            previewMode = mode;
            projectionEnabled = true;
        }
    }

    public static String selectedBiome() {
        return WillWorldshaper.GENESIS_BIOMES.get(biomeIndex % WillWorldshaper.GENESIS_BIOMES.size());
    }

    public static void cycleBiome() {
        biomeIndex = (biomeIndex + 1) % WillWorldshaper.GENESIS_BIOMES.size();
    }

    public static String dimension() { return dimension; }
    public static SovereignDecree.SkyMode sky() { return sky; }
    public static SovereignDecree.GravityMode gravity() { return gravity; }
    public static boolean sanctuary() { return sanctuary; }
    public static boolean canIssueDecree() { return canIssueDecree; }
    public static int undoCount() { return undoCount; }
    public static boolean canProject() { return canProject; }
    public static boolean canBridge() { return canBridge; }
    public static boolean canPlatform() { return canPlatform; }
    public static boolean canBiome() { return canBiome; }
    public static int biomeSpan() { return biomeSpan; }
    public static boolean inHome() { return inHome; }
    public static int dimensionStage() { return dimensionStage; }
}
