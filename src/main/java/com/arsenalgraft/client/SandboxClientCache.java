package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.network.RealmSandboxPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 客户端持有的界域沙盘快照；按维度取用，供界门渲染读取。 */
public final class SandboxClientCache {
    /** {@code dormant}＝界域休眠时从存档直读的最后一份快照（世界没有被唤醒）；
     * {@code sky}＝被画的那个世界此刻的天空（时刻／雨／雷），门里那片天照它画。 */
    public record Snapshot(int step, int size, int originX, int originZ, List<BlockState> palette,
                           com.arsenalgraft.realm.RealmSurvey.Grid grid,
                           List<com.arsenalgraft.realm.RealmMarker> markers,
                           com.arsenalgraft.network.RealmSandboxPacket.Sky sky, boolean dormant) {}

    private static final Map<ResourceLocation, Snapshot> SNAPSHOTS = new ConcurrentHashMap<>();

    private SandboxClientCache() {}

    static void accept(RealmSandboxPacket packet) {
        List<BlockState> palette = new ArrayList<>(packet.palette().length);
        for (int id : packet.palette()) {
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(id);
            palette.add(state == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : state);
        }
        var grid = com.arsenalgraft.realm.RealmSurvey.createGrid(packet.step(), packet.size(),
                packet.originX(), packet.originZ());
        for (int i = 0; i < packet.cells().length; i++) grid.putAt(i, packet.cells()[i]);
        List<com.arsenalgraft.realm.RealmMarker> markers = com.arsenalgraft.realm.RealmMarker.decode(packet.markers());
        SNAPSHOTS.put(packet.dimension(), new Snapshot(packet.step(), packet.size(), packet.originX(),
                packet.originZ(), List.copyOf(palette), grid, markers, packet.sky(), packet.dormant()));
        ArsenalGraft.LOGGER.info("[realm] 收到沙盘快照 {}：{} 格已勘测，材质 {} 种，{} 枚光点，门里天色 时刻 {}／雨 {}／雷 {}{}",
                packet.dimension(), grid.surveyed(), palette.size(), markers.size(), packet.sky().timeOfDay(),
                String.format("%.2f", packet.sky().rain()), String.format("%.2f", packet.sky().thunder()),
                packet.dormant() ? "（休眠直读）" : "");
    }

    public static Snapshot get(ResourceLocation dimension) { return SNAPSHOTS.get(dimension); }

    /** 当前缓存的维度份数：多扇门显示同一个界域时只应有一份（实机共享缓存断言用）。 */
    public static int size() { return SNAPSHOTS.size(); }

    /** 该维度现在显示的是不是「休眠时从存档直读的最后快照」。 */
    public static boolean dormant(ResourceLocation dimension) {
        Snapshot snapshot = SNAPSHOTS.get(dimension);
        return snapshot != null && snapshot.dormant();
    }

    static void clear() { SNAPSHOTS.clear(); }

    /** 客户端当前是否还持有任何界域快照（休眠后必须释放）。 */
    public static boolean isEmpty() { return SNAPSHOTS.isEmpty(); }
}
