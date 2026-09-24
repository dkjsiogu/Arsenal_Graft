package com.arsenalgraft.realm;

import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.RealmGateEntity;
import com.arsenalgraft.network.RealmSandboxPacket;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把门那一侧的取样窗下发给正在看门的业主；窗口以门后落点为中心，首帧要么满窗、要么等（有兜底时限）。
 *
 * <p>同一份取样窗（同一维度、同一版本、同一格窗）只构建一次：多位观看者共用同一份格数据与调色板，
 * 只有光点按人各算一份，缓存命中计入「复用」计数，实机据此断言多人共享。首帧之后窗口固定为整窗，
 * 还没勘测到的格照样下发（客户端画成暗网格），不再为了凑满窗而越缩越小。</p>
 */
final class RealmSandboxView {
    /** 门洞里的沙盘取样窗边长上限（格）：窗口多大，门框里就显示多大一片世界。 */
    private static final int WINDOW = 24;
    /** 首帧取样窗最小半径：还没采完时宁可把窗口缩小，也不把没勘测的格铺在门洞里。 */
    private static final int MIN_HALF = 5;
    /** 回看源世界入口那片的采样步长：1 格 1 样本。 */
    private static final int SOURCE_STEP = 1;

    private static final class Frame {
        private final int step;
        private final int size;
        private final int originX;
        private final int originZ;
        private final int[] palette;
        private final int[] cells;

        private Frame(int step, int size, int originX, int originZ, int[] palette, int[] cells) {
            this.step = step;
            this.size = size;
            this.originX = originX;
            this.originZ = originZ;
            this.palette = palette;
            this.cells = cells;
        }
    }

    private record Key(ResourceLocation dimension, long version, int step, int size, int originX, int originZ) {}

    private static final Map<Key, Frame> FRAMES = new HashMap<>();
    private static int built;
    private static int reused;
    private static int delivered;

    private RealmSandboxView() {}

    static int[] counters() { return new int[]{built, reused, delivered}; }

    /**
     * 下发门那一侧的取样窗；返回这次真正下发的边长，0 表示没发。
     *
     * <p>{@code firstFrame}＝这份会话还没发过帧：整窗没勘测完就不发（除非 {@code overdue}，那时先发居中最好的一块）。
     * 首帧之后窗口固定，未勘测的格作为暗网格下发，门洞不会因为勘测边界而忽大忽小。</p>
     */
    static int send(MinecraftServer server, ServerPlayer player, ServerLevel realm, BlockPos anchor,
                    boolean firstFrame, boolean overdue) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        RealmSurvey.Grid grid = RealmSurveyRuntime.gridFor(store, realm);
        if (grid.surveyed() == 0) return 0;
        ResourceLocation dimension = realm.dimension().location();
        Frame frame = frame(server, store, dimension, grid, anchor, firstFrame, overdue);
        if (frame == null) return 0;
        dispatch(server, player, dimension, frame, markers(server, realm, player, anchor), false);
        return frame.size;
    }

    /**
     * 休眠直读：只读存档里最后一份快照，不取 {@code ServerLevel}、不 prepare、不发票据，
     * 因此看这一眼不会把已经休眠的界域唤醒；客户端画的是「上次看到的全貌」。
     */
    static int sendStored(MinecraftServer server, ServerPlayer player, ResourceLocation dimension) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        RealmSurvey.Grid grid = store.lastKnown(dimension);
        if (grid == null || grid.surveyed() == 0) return 0;
        int centre = (grid.size() - 1) / 2;
        Frame frame = windowAtWorld(store, dimension, grid, grid.worldX(centre), grid.worldZ(centre), WINDOW / 2,
                server.getTickCount());
        if (frame == null) return 0;
        dispatch(server, player, dimension, frame, List.of(), true);
        return frame.size;
    }

    /** 从门内回看源世界入口：落点周围 1 格 1 样本，只读已加载区块（源世界的方块会变，缓存只在本刻内复用）。 */
    static void sendSource(MinecraftServer server, ServerPlayer player, ServerLevel source, BlockPos anchor) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        int half = WINDOW / 2;
        int originX = anchor.getX() - half * SOURCE_STEP, originZ = anchor.getZ() - half * SOURCE_STEP;
        ResourceLocation dimension = source.dimension().location();
        Key key = new Key(dimension, server.getTickCount(), SOURCE_STEP, WINDOW, originX, originZ);
        Frame frame = FRAMES.get(key);
        if (frame == null) {
            int[] cells = new int[WINDOW * WINDOW];
            for (int gz = 0; gz < WINDOW; gz++) for (int gx = 0; gx < WINDOW; gx++)
                cells[gz * WINDOW + gx] = RealmSurveySource.column(source, originX + gx, originZ + gz, store.materials());
            frame = new Frame(SOURCE_STEP, WINDOW, originX, originZ, palette(store), cells);
            FRAMES.put(key, frame);
            built++;
        } else {
            reused++;
        }
        int surveyed = 0;
        for (int cell : frame.cells) if (cell != 0) surveyed++;
        if (surveyed == 0) return;
        dispatch(server, player, dimension, frame, markers(server, source, player, anchor), false);
    }

    /** 实机验收用：把同一份取样窗一次派发给多位观看者（含假玩家替身），返回 {新建, 复用, 投递} 的增量。 */
    static int[] broadcast(ServerLevel level, BlockPos anchor, List<ServerPlayer> viewers) {
        int beforeBuilt = built, beforeReused = reused, beforeDelivered = delivered;
        MinecraftServer server = level.getServer();
        RealmSurveyStore store = RealmSurveyStore.get(server);
        RealmSurvey.Grid grid = RealmSurveyRuntime.gridFor(store, level);
        if (grid.surveyed() == 0) return new int[]{0, 0, 0};
        ResourceLocation dimension = level.dimension().location();
        Frame frame = frame(server, store, dimension, grid, anchor, false, true);
        if (frame != null) for (ServerPlayer viewer : viewers)
            dispatch(server, viewer, dimension, frame, markers(server, level, viewer, anchor), false);
        return new int[]{built - beforeBuilt, reused - beforeReused, delivered - beforeDelivered};
    }

    private static Frame frame(MinecraftServer server, RealmSurveyStore store, ResourceLocation dimension,
                               RealmSurvey.Grid grid, BlockPos anchor, boolean firstFrame, boolean overdue) {
        int step = grid.step(), half = WINDOW / 2;
        int cx = Math.floorDiv(anchor.getX() - grid.originX(), step);
        int cz = Math.floorDiv(anchor.getZ() - grid.originZ(), step);
        if (firstFrame) {
            if (filledAround(grid, cx, cz, half))
                return windowAtCell(store, dimension, grid, cx, cz, half, server.getTickCount());
            if (!overdue) return null;
            int filled = MIN_HALF;
            for (int candidate = half; candidate >= MIN_HALF; candidate--)
                if (filledAround(grid, cx, cz, candidate)) { filled = candidate; break; }
            return windowAtCell(store, dimension, grid, cx, cz, filled, server.getTickCount());
        }
        return windowAtCell(store, dimension, grid, cx, cz, half, surveyVersion(server));
    }

    /** 同维度、同版本、同格窗的取样窗只建一次：看同一扇门的第二个人直接复用。 */
    private static Frame windowAtCell(RealmSurveyStore store, ResourceLocation dimension, RealmSurvey.Grid grid,
                                      int cx, int cz, int half, long version) {
        int side = half * 2;
        int originX = grid.worldX(cx - half), originZ = grid.worldZ(cz - half);
        Key key = new Key(dimension, version, grid.step(), side, originX, originZ);
        Frame cached = FRAMES.get(key);
        if (cached != null) { reused++; return cached; }
        int[] cells = new int[side * side];
        for (int gz = 0; gz < side; gz++) for (int gx = 0; gx < side; gx++)
            cells[gz * side + gx] = grid.cell(cx - half + gx, cz - half + gz);
        int surveyed = 0;
        for (int cell : cells) if (cell != 0) surveyed++;
        if (surveyed == 0) return null;
        Frame frame = new Frame(grid.step(), side, originX, originZ, palette(store), cells);
        FRAMES.put(key, frame);
        built++;
        return frame;
    }

    private static Frame windowAtWorld(RealmSurveyStore store, ResourceLocation dimension, RealmSurvey.Grid grid,
                                       int worldX, int worldZ, int half, long version) {
        return windowAtCell(store, dimension, grid,
                Math.floorDiv(worldX - grid.originX(), grid.step()),
                Math.floorDiv(worldZ - grid.originZ(), grid.step()), half, version);
    }

    private static long surveyVersion(MinecraftServer server) {
        return RealmRuntime.get(server).survey().version();
    }

    private static boolean filledAround(RealmSurvey.Grid grid, int cx, int cz, int half) {
        for (int gz = cz - half; gz < cz + half; gz++)
            for (int gx = cx - half; gx < cx + half; gx++)
                if (grid.cell(gx, gz) == 0) return false;
        return true;
    }

    private static int[] palette(RealmSurveyStore store) {
        int[] palette = new int[store.materials().size()];
        for (int id = 0; id < palette.length; id++)
            palette[id] = Block.BLOCK_STATE_REGISTRY.getId(store.materials().value(id));
        return palette;
    }

    /**
     * 这一帧要显示的光点：自己永远有一枚（本人就在这片世界里时是他的真实位置，否则是他在这一侧的落点＝
     * 界门位置），其他玩家各一枚，重要结构（核心与界门）各一枚；离「自己」2 格以内的结构不重复画。
     */
    private static List<RealmMarker> markers(MinecraftServer server, ServerLevel level, ServerPlayer viewer, BlockPos anchor) {
        List<RealmMarker> markers = new ArrayList<>();
        BlockPos self = viewer.serverLevel() == level ? viewer.blockPosition() : anchor;
        markers.add(RealmMarker.at(self, RealmMarker.Kind.SELF));
        for (ServerPlayer other : level.players()) {
            if (markers.size() >= RealmMarker.MAX_MARKERS) break;
            if (other.getUUID().equals(viewer.getUUID())) continue;
            markers.add(RealmMarker.at(other.blockPosition(), RealmMarker.Kind.PLAYER));
        }
        for (CoreRecord core : ConquestSavedData.get(server).cores()) {
            if (markers.size() >= RealmMarker.MAX_MARKERS) break;
            if (!core.dimension().equals(level.dimension().location()) || near(core.seed(), self)) continue;
            markers.add(RealmMarker.at(core.seed(), RealmMarker.Kind.STRUCTURE));
        }
        for (RealmGateEntity gate : level.getEntities(ArsenalEntityTypes.REALM_GATE.get(), gate -> true)) {
            if (markers.size() >= RealmMarker.MAX_MARKERS) break;
            if (near(gate.blockPosition(), self)) continue;
            markers.add(RealmMarker.at(gate.blockPosition(), RealmMarker.Kind.STRUCTURE));
        }
        return markers;
    }

    private static boolean near(BlockPos one, BlockPos other) { return one.distSqr(other) <= 4; }

    private static void dispatch(MinecraftServer server, ServerPlayer player, ResourceLocation dimension,
                                 Frame frame, List<RealmMarker> markers, boolean dormant) {
        player.connection.send(new RealmSandboxPacket(dimension, frame.step, frame.size,
                frame.originX, frame.originZ, frame.palette, frame.cells, RealmMarker.encode(markers), dormant));
        delivered++;
        com.arsenalgraft.ArsenalGraft.LOGGER.info("[realm] 下发沙盘快照 {}：取样窗 {}×{}、步长 {}，{} 格已勘测，{} 枚光点{}",
                dimension, frame.size, frame.size, frame.step, surveyed(frame), markers.size(), dormant ? "（休眠直读）" : "");
    }

    private static int surveyed(Frame frame) {
        int count = 0;
        for (int cell : frame.cells) if (cell != 0) count++;
        return count;
    }
}
