package com.arsenalgraft.client;

import com.arsenalgraft.body.WillWorldshaper;
import com.arsenalgraft.network.SyncWillWorldPacket;
import com.arsenalgraft.realm.SovereignDecree;

/** 客户端意志塑世投影开关、选定生态与当前维度主权法令状态缓存。 */
public final class ClientWillWorldState {
    public enum PreviewMode { BRIDGE, PLATFORM, BIOME }

    private static boolean projectionEnabled;
    private static PreviewMode previewMode = PreviewMode.BRIDGE;
    private static int biomeIndex;
    private static SovereignDecree.SkyMode sky = SovereignDecree.SkyMode.NATURAL;
    private static SovereignDecree.GravityMode gravity = SovereignDecree.GravityMode.NORMAL;
    private static boolean sanctuary;
    private static boolean canIssueDecree;
    private static int undoCount;

    private ClientWillWorldState() {}

    public static void accept(SyncWillWorldPacket packet) {
        sky = packet.sky();
        gravity = packet.gravity();
        sanctuary = packet.sanctuary();
        canIssueDecree = packet.canIssueDecree();
        undoCount = packet.undoCount();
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

    public static SovereignDecree.SkyMode sky() { return sky; }
    public static SovereignDecree.GravityMode gravity() { return gravity; }
    public static boolean sanctuary() { return sanctuary; }
    public static boolean canIssueDecree() { return canIssueDecree; }
    public static int undoCount() { return undoCount; }
}
