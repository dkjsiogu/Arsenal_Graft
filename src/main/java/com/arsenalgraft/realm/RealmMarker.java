package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** 沙盘上的一枚光点：它在所画世界里的真实方块坐标＋类别（自己／其他玩家／重要结构）。 */
public record RealmMarker(int x, int y, int z, Kind kind) {
    /** 一枚标记在数据流里占 4 个整数：x、y、z、类别序号。 */
    public static final int STRIDE = 4;
    /** 一次下发最多带的标记数：界域再热闹也不让快照被光点撑大。 */
    public static final int MAX_MARKERS = 24;

    public enum Kind { SELF, PLAYER, STRUCTURE }

    public static RealmMarker at(BlockPos pos, Kind kind) {
        return new RealmMarker(pos.getX(), pos.getY(), pos.getZ(), kind);
    }

    public static int[] encode(List<RealmMarker> markers) {
        int[] data = new int[markers.size() * STRIDE];
        for (int i = 0; i < markers.size(); i++) {
            RealmMarker marker = markers.get(i);
            int at = i * STRIDE;
            data[at] = marker.x();
            data[at + 1] = marker.y();
            data[at + 2] = marker.z();
            data[at + 3] = marker.kind().ordinal();
        }
        return data;
    }

    public static List<RealmMarker> decode(int[] data) {
        if (data.length % STRIDE != 0) throw new IllegalArgumentException("标记数据长度必须是 " + STRIDE + " 的整数倍: " + data.length);
        Kind[] kinds = Kind.values();
        List<RealmMarker> markers = new ArrayList<>(data.length / STRIDE);
        for (int at = 0; at < data.length; at += STRIDE) {
            int ordinal = data[at + 3];
            if (ordinal < 0 || ordinal >= kinds.length) throw new IllegalArgumentException("标记类别超出范围: " + ordinal);
            markers.add(new RealmMarker(data[at], data[at + 1], data[at + 2], kinds[ordinal]));
        }
        return List.copyOf(markers);
    }
}
