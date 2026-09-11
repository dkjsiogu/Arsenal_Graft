package com.arsenalgraft.client;

import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.CoreBlueprint;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** 固定镜头的三核成长对照、低顶实构件与中心卸载后的外围观察。 */
final class ConquestSpatialAudit {
    static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestSpatialAudit");
    private static final String PREFIX = ConquestSystemsAutoShot.PREFIX;
    private static final int FIRST_EXAMPLE = Integer.getInteger("arsenalgraft.conquestSystemsFirstExample", 0);
    private static final int[] EXAMPLES = !ENABLED ? new int[]{0} : System.getProperty("arsenalgraft.conquestSpatialExamples", "").isBlank()
            ? java.util.stream.IntStream.range(FIRST_EXAMPLE, 12).toArray()
            : Arrays.stream(System.getProperty("arsenalgraft.conquestSpatialExamples").split(",")).mapToInt(Integer::parseInt).toArray();
    private static int ticks, phase, sample, example = EXAMPLES.length == 0 ? -1 : EXAMPLES[0], photo, next, waitBegan, perimeterBegan;
    private static int stableFrames, stableSince;
    private static Set<Long> lastVisible = Set.of();
    private static String frameState = "尚未收到完整帧";
    private static boolean requested, done, centerUnwatched;
    private static CompletableFuture<String> pending;
    private static volatile CoreLayout view;
    private static volatile Vec3 camera, target;
    private static volatile Map<Long, Long> expected = Map.of();
    private static volatile BlockPos floor;

    private ConquestSpatialAudit() {}

    static boolean observing() { return !done; }

    /** 仅观察当前核心范围，场地远离出生区以允许中心正常卸载。 */
    static boolean includes(BlockPos origin) {
        return view != null && view.bounds().intersects(new AABB(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16));
    }

    /** 执行隔离场地与镜头夹具，等待实际上传及正常区块卸载。 */
    static void tick() {
        if (done) return;
        var mc = Minecraft.getInstance(); ticks++;
        try {
            if (EXAMPLES.length == 0 || Arrays.stream(EXAMPLES).anyMatch(value -> value < 0 || value > 11))
                throw new IllegalArgumentException("空间样本必须为 0–11");
            if (ticks > 36000) throw new IllegalStateException("空间补验超时 " + example + "/" + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, "conquest-spatial-audit");
                }
                return;
            }
            if (target != null && (phase == 2 || phase == 4)) ConquestSurvivalPilot.look(mc, target);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 10; return; }
                if (result != null) throw new IllegalStateException(result);
                phase++; waitBegan = ticks; next = ticks + 30;
            }
            if (mc.getOverlay() != null || ticks < next) return;
            if (phase == 0) {
                mc.options.renderDistance().set(18); mc.options.simulationDistance().set(5);
                mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions();
                AutoShotSupport.configureGuiScale(mc);
                pending = AutoShotSupport.runOnServer(mc, ConquestSpatialAudit::build);
            } else if (phase == 1) pending = AutoShotSupport.runOnServer(mc, ConquestSpatialAudit::geometry);
            else if (phase == 2) {
                if ((ticks - waitBegan) % 200 == 0) com.arsenalgraft.ArsenalGraft.LOGGER.info("[{}] 等待镜头 {}: {}", PREFIX, label(), frameState);
                if (ticks - waitBegan > 3600) throw new IllegalStateException("镜头网格未稳定 " + label()
                        + " photo=" + photo + " mesh=" + ConquestMeshProbe.readyForView(mc, expected) + "/" + expected.size()
                        + " visible=" + ConquestMeshProbe.visible(mc, expected.keySet()) + " viewSettled=" + ConquestMeshProbe.viewSettled(mc)
                        + " frame=" + frameState + ConquestMeshProbe.pending(mc, expected));
            } else if (phase == 4) {
                var center = view.center();
                // ClientLevel.hasChunk 恒为 true，必须读取缓存中的实际 FULL 区块且禁止创建占位块。
                boolean clientGone = mc.level.getChunkSource().getChunk(center.getX() >> 4, center.getZ() >> 4,
                        net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null;
                var local = new HashMap<Long, Long>();
                expected.forEach((key, value) -> {
                    var pos = SectionPos.of(key).origin();
                    if ((pos.getX() >> 4) == (floor.getX() >> 4) && (pos.getZ() >> 4) == (floor.getZ() >> 4)) local.put(key, value);
                });
                // 缩小视距会重建 ViewArea；同一柱中远在视野上方的区段不需要编译。
                // 按原版绘制列表选取，未编译但应该显示的区段仍留在检查集合中。
                local.keySet().retainAll(ConquestMeshProbe.drawing(mc, local.keySet()));
                long ready = ConquestMeshProbe.ready(mc, local, Set.of());
                long visible = ConquestMeshProbe.visible(mc, local.keySet());
                if (!clientGone || !centerUnwatched || ready < local.size() || visible == 0 || !mc.player.onGround()
                        || !ConquestMeshProbe.viewSettled(mc)) {
                    if (ticks - perimeterBegan > 2400) throw new IllegalStateException("中心卸载／外围未稳定 " + label()
                            + " clientGone=" + clientGone + " centerUnwatched=" + centerUnwatched + " mesh=" + ready + "/" + local.size()
                            + " visible=" + visible + " grounded=" + mc.player.onGround()
                            + " viewSettled=" + ConquestMeshProbe.viewSettled(mc) + ConquestMeshProbe.pending(mc, local));
                    phase = 3;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        centerUnwatched = !player.serverLevel().getChunkSource().chunkMap
                                .getPlayers(new net.minecraft.world.level.ChunkPos(center), false).contains(player);
                        return null;
                    });
                    return;
                }
                require(!mc.level.getBlockState(floor).getCollisionShape(mc.level, floor).isEmpty(), "外围实际碰撞存在");
                AutoShotSupport.check(PREFIX, "unloaded_center_" + label(), true,
                        "服务端已停止向玩家发送中心区块，客户端中心区块已自然卸载；外围当前绘制的 " + ready + " 个区段已上传，"
                                + visible + " 个在当前绘制列表，生存玩家脚下 " + floor + " 有碰撞且正常站立");
                AutoShotSupport.grab(mc, PREFIX, "spatial_" + label() + "_perimeter");
                nextExample(mc);
            }
        } catch (Throwable error) {
            done = true; AutoShotSupport.grab(mc, PREFIX, "spatial_failure_context");
            AutoShotSupport.fail(mc, PREFIX, error.toString(), mc::stop);
        }
    }

    /** 在完整帧绘制后核对镜头、可见性与上传，避免 tick 时截到前一个视锥的画面。 */
    static void rendered() {
        if (done || phase != 2 || pending != null || ticks < next) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getOverlay() != null) return;
        try {
            long ready = ConquestMeshProbe.readyForView(mc, expected);
            var visible = ConquestMeshProbe.visibleSections(mc, expected.keySet());
            var actualCamera = mc.gameRenderer.getMainCamera();
            Vec3 at = actualCamera.getPosition();
            double alignment = new Vec3(actualCamera.getLookVector()).dot(target.subtract(at).normalize());
            double positionError = mc.player.position().distanceToSqr(camera), eyeError = at.distanceToSqr(mc.player.getEyePosition());
            boolean lightSettled = mc.level.isLightUpdateQueueEmpty(), viewSettled = ConquestMeshProbe.viewSettled(mc);
            frameState = "mesh=" + ready + "/" + expected.size() + " visible=" + visible.size() + " align=" + alignment
                    + " positionError=" + positionError + " eyeError=" + eyeError + " light=" + lightSettled
                    + " view=" + viewSettled + " stable=" + stableFrames + "/" + (ticks - stableSince);
            if (positionError > 1 || eyeError > 0.01
                    || alignment < 0.999 || ready < expected.size() || visible.isEmpty()
                    || !lightSettled || !viewSettled) {
                stableFrames = 0; return;
            }
            if (stableFrames == 0 || !lastVisible.equals(visible)) {
                lastVisible = visible; stableFrames = 1; stableSince = ticks; return;
            }
            if (++stableFrames < 5 || ticks - stableSince < 20) return;
            String shot = new String[]{"192m", "96m", "24m", "top"}[photo];
            AutoShotSupport.check(PREFIX, "camera_" + label() + "_" + shot, true,
                    "镜头 " + at + "，目标 " + target + "，实际距离 " + at.distanceTo(target)
                            + "，朝向吻合 " + alignment + "；全部 " + ready + " 核心区段已上传，当前可见 " + visible.size()
                            + " 区段完成刷新，可见性后台任务结束且绘制列表稳定至少 20 tick / 5 帧");
            AutoShotSupport.grab(mc, PREFIX, "spatial_" + label() + "_" + shot);
            stableFrames = 0; photo++;
            if (photo < 4) {
                phase = 1; pending = AutoShotSupport.runOnServer(mc, player -> { camera(player); return null; });
            } else if (view.stage() == 6) {
                mc.options.renderDistance().set(2); mc.options.broadcastOptions();
                phase = 3; centerUnwatched = false; perimeterBegan = ticks;
                pending = AutoShotSupport.runOnServer(mc, ConquestSpatialAudit::perimeter);
            } else nextExample(mc);
        } catch (Throwable error) {
            done = true; AutoShotSupport.grab(mc, PREFIX, "spatial_failure_context");
            AutoShotSupport.fail(mc, PREFIX, error.toString(), mc::stop);
        }
    }

    private static String label() { return view.route().id() + "_s" + view.stage() + (view.lowCeiling() ? "_low" : ""); }

    private static String build(ServerPlayer player) {
        player.setGameMode(GameType.SPECTATOR);
        player.serverLevel().setDayTime(6000);
        player.serverLevel().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        var seed = new BlockPos(1032 + example * 512, 140, 8);
        player.teleportTo(player.serverLevel(), seed.getX() + 0.5, 145, 8.5, 0, 0);
        player.serverLevel().setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        var route = RiftRitualRoute.values()[example < 9 ? example / 3 : example - 9];
        int stage = example < 9 ? new int[]{1, 3, 6}[example % 3] : 6;
        ConquestRuntime.selectSeed(player, seed); ConquestRuntime.preview(player, route);
        view = new CoreLayout(CoreLayout.align(seed), route, stage, example >= 9, 0);
        ConquestRuntime.core(player).preview(view, seed); ConquestRuntime.build(player);
        photo = 0; return null;
    }

    private static String geometry(ServerPlayer player) {
        var core = ConquestRuntime.core(player);
        if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
        if (!core.ready()) return "WAIT";
        var blocks = CoreBlueprint.create(view).blocks();
        var hashes = new HashMap<Long, Long>();
        for (var entry : blocks.entrySet()) {
            if (entry.getKey().equals(core.seed())) continue;
            require(player.serverLevel().getBlockState(entry.getKey()).is(ArsenalBlocks.corePart(view.route(), entry.getValue())),
                    "实际构件不匹配 " + entry.getKey());
            hashes.computeIfAbsent(SectionPos.asLong(entry.getKey()), key ->
                    ConquestMeshProbe.fingerprint(player.serverLevel(), SectionPos.of(key).origin()));
        }
        expected = Map.copyOf(hashes);
        AutoShotSupport.check(PREFIX, "spatial_geometry_" + label(), true, view.width() + "×" + view.width()
                + "，主体宽 " + view.bodyWidth() + "，高 " + view.height() + "，" + view.chunks() + " 区块；逐块核对 " + blocks.size() + " 构件");
        camera(player); return null;
    }

    private static void camera(ServerPlayer player) {
        target = Vec3.atCenterOf(view.center()).add(0, view.height() * 0.4, 0);
        if (photo == 3) camera = new Vec3(target.x, Math.min(306, view.center().getY() + view.height() + view.width() * 1.4), target.z);
        else camera = target.add(new Vec3(1, 0.35, 1).normalize().scale(new int[]{192, 96, 24}[photo]));
        camera = camera.subtract(0, player.getEyeHeight(), 0);
        player.teleportTo(player.serverLevel(), camera.x, camera.y, camera.z, 0, 0);
    }

    private static String perimeter(ServerPlayer player) {
        var at = view.arrival(2); floor = view.node(2).below();
        camera = at; target = Vec3.atCenterOf(floor.offset(0, 3, -3));
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        require(!player.serverLevel().getBlockState(floor).getCollisionShape(player.serverLevel(), floor).isEmpty(), "外围有真实地板");
        return null;
    }

    private static void nextExample(Minecraft mc) {
        if (++sample < EXAMPLES.length) { example = EXAMPLES[sample]; phase = 0; next = ticks + 20; return; }
        done = true;
        AutoShotSupport.complete(mc, PREFIX, "隔离场地与档位夹具，样本 " + Arrays.toString(EXAMPLES) + "：0–8 为三核心 S1/S3/S6 固定距离及俯视，"
                + "9–11 为三核心 S6 低顶实构件；本次各 S6 检查客户端中心自然卸载后外围绘制与生存碰撞；不代表自然下界选址成功率或最终美术评价");
        mc.stop();
    }

    private static void require(boolean passed, String detail) {
        if (!passed) throw new IllegalStateException(detail);
    }
}
