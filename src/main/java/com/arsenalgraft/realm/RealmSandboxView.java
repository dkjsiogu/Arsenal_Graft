package com.arsenalgraft.realm;

import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.RealmGateEntity;
import com.arsenalgraft.network.RealmSandboxPacket;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把门那一侧「整座世界的模型」下发给正在看门的业主：全范围快照网格先合并到 {@link #MODEL_MAX} 以内再上线，
 * 一格代表原网格若干格，因此门里画的是这个世界已开拓范围的全貌，而不是门前那一小片。
 *
 * <p>同一份模型帧（同一维度、同一版本）只构建一次：多位观看者共用同一份格数据与调色板，
 * 只有光点按人各算一份，缓存命中计入「复用」计数，实机据此断言多人共享。还没勘测到的格照样下发
 * （客户端画成暗网格），界域休眠时直读存档里的最后一份网格，不唤醒世界。</p>
 */
final class RealmSandboxView {
    /** 门里那份「整座世界的模型」的边长上限（模型格）：全范围网格先合并到这个尺寸再下发。 */
    private static final int MODEL_MAX = 64;
    /** 回看源世界入口那片的取样窗边长（格）：1 格 1 样本。 */
    private static final int SOURCE_WINDOW = 24;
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
     * 实机验收用：按门内那份模型帧的**同一套折算**（已勘测窗＋合并封顶）把一份网格折出来。
     *
     * <p>客户端收到的就是折算过的格数据；判据要跟它逐格比对，直接比原始网格会在「一格代表原网格若干格」
     * 之后必然对不上。折算规则与 {@link #modelFrame} 共用同一份常量，不会各写一套。没有可取的景返回 null。</p>
     */
    static RealmSurvey.Grid storedModelFrame(RealmSurvey.Grid full) {
        RealmSurvey.Grid view = RealmSurvey.exploredWindow(full, 1);
        return view == null ? null : RealmSurvey.merge(view, MODEL_MAX);
    }

    /**
     * 下发门那一侧的模型帧；返回这次真正下发的边长，0 表示没发（这个世界还一格都没勘测到）。
     *
     * <p>{@code firstFrame}／{@code overdue} 是旧「门口小窗」时代的凑窗参数，改用全范围模型后不再参与取景，
     * 只保留形参以免惊动调用方；未勘测的格始终按暗网格下发，门洞不会因为勘测边界而忽大忽小。</p>
     */
    static int send(MinecraftServer server, ServerPlayer player, ServerLevel realm, BlockPos anchor,
                    boolean firstFrame, boolean overdue) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        RealmSurvey.Grid grid = RealmSurveyRuntime.gridFor(store, realm);
        if (grid.surveyed() == 0) return 0;
        ResourceLocation dimension = realm.dimension().location();
        Frame frame = modelFrame(store, dimension, grid, surveyVersion(server));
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
        Frame frame = modelFrame(store, dimension, grid, 0L);
        if (frame == null) return 0;
        dispatch(server, player, dimension, frame, List.of(), true);
        return frame.size;
    }

    /** 从门内回看源世界入口：落点周围 1 格 1 样本，只读已加载区块（源世界的方块会变，缓存只在本刻内复用）。 */
    static void sendSource(MinecraftServer server, ServerPlayer player, ServerLevel source, BlockPos anchor) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        int half = SOURCE_WINDOW / 2;
        int originX = anchor.getX() - half * SOURCE_STEP, originZ = anchor.getZ() - half * SOURCE_STEP;
        ResourceLocation dimension = source.dimension().location();
        Key key = new Key(dimension, server.getTickCount(), SOURCE_STEP, SOURCE_WINDOW, originX, originZ);
        Frame frame = FRAMES.get(key);
        if (frame == null) {
            int[] cells = new int[SOURCE_WINDOW * SOURCE_WINDOW];
            for (int gz = 0; gz < SOURCE_WINDOW; gz++) for (int gx = 0; gx < SOURCE_WINDOW; gx++)
                cells[gz * SOURCE_WINDOW + gx] = RealmSurveySource.column(source, originX + gx, originZ + gz, store.materials());
            frame = new Frame(SOURCE_STEP, SOURCE_WINDOW, originX, originZ, palette(store), cells);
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
        Frame frame = modelFrame(store, dimension, grid, surveyVersion(server));
        if (frame != null) for (ServerPlayer viewer : viewers)
            dispatch(server, viewer, dimension, frame, markers(server, level, viewer, anchor), false);
        return new int[]{built - beforeBuilt, reused - beforeReused, delivered - beforeDelivered};
    }

    /**
     * 整座世界的模型帧：把全范围网格合并到 {@link #MODEL_MAX} 以内再下发，同一维度、同一版本只建一次，
     * 同一扇门的第二位观看者直接复用。合并只读快照，不加载也不生成任何区块。
     */
    private static Frame modelFrame(RealmSurveyStore store, ResourceLocation dimension, RealmSurvey.Grid full, long version) {
        RealmSurvey.Grid view = RealmSurvey.exploredWindow(full, 1);
        if (view == null) return null;
        RealmSurvey.Grid model = RealmSurvey.merge(view, MODEL_MAX);
        int size = model.size();
        Key key = new Key(dimension, version, model.step(), size, model.originX(), model.originZ());
        Frame cached = FRAMES.get(key);
        if (cached != null) {
            reused++;
            return cached;
        }
        int[] cells = new int[size * size];
        boolean any = false;
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int cell = model.cell(gx, gz);
            cells[gz * size + gx] = cell;
            any |= cell != 0;
        }
        if (!any) return null;
        Frame frame = new Frame(model.step(), size, model.originX(), model.originZ(), palette(store), cells);
        FRAMES.put(key, frame);
        built++;
        return frame;
    }

    private static long surveyVersion(MinecraftServer server) {
        return RealmRuntime.get(server).survey().version();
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
        RealmSandboxPacket.Sky sky = skyOf(server, dimension);
        player.connection.send(new RealmSandboxPacket(dimension, frame.step, frame.size,
                frame.originX, frame.originZ, frame.palette, frame.cells, RealmMarker.encode(markers), sky, dormant));
        delivered++;
        com.arsenalgraft.ArsenalGraft.LOGGER.info("[realm] 下发沙盘快照 {}：取样窗 {}×{}、步长 {}，{} 格已勘测，{} 枚光点，"
                        + "门里天色 时刻 {}／雨 {}／雷 {}{}",
                dimension, frame.size, frame.size, frame.step, surveyed(frame), markers.size(), sky.timeOfDay(),
                String.format("%.2f", sky.rain()), String.format("%.2f", sky.thunder()),
                dormant ? "（休眠直读）" : "");
    }

    /**
     * 门里那片天的来源：**被画的那个世界**此刻的时刻与天气（口径见 {@link RealmSandboxPacket.Sky}）。
     *
     * <p>用 {@code getLevel} 查已加载的世界：它不会唤醒休眠的界域，所以休眠直读那一份只会退回白天晴空——
     * 拿不到世界的时候不该编一个假天色。</p>
     */
    private static RealmSandboxPacket.Sky skyOf(MinecraftServer server, ResourceLocation dimension) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null) return RealmSandboxPacket.Sky.DAY;
        return new RealmSandboxPacket.Sky((int) Math.floorMod(level.getDayTime(), 24000L),
                level.getRainLevel(1f), level.getThunderLevel(1f), level.dimensionType().hasCeiling());
    }

    private static int surveyed(Frame frame) {
        int count = 0;
        for (int cell : frame.cells) if (cell != 0) count++;
        return count;
    }
}
