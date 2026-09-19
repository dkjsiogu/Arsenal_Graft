package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** 三核六档实构件、成长与迁址，加交付、宿主返还和旧存档迁移的隔离夹具。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestSystemsAutoShot {
    static final String PREFIX = "conquestSystemsShot", WORLD = "conquest-systems";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestSystemsShot");
    private static final boolean MECHANICS_ONLY = Boolean.getBoolean("arsenalgraft.conquestSystemsMechanicsOnly");
    private static final int FIRST_EXAMPLE = MECHANICS_ONLY ? 17 : Integer.getInteger("arsenalgraft.conquestSystemsFirstExample", 0);
    private static int ticks, phase, example = FIRST_EXAMPLE, next, meshWait, stableAt = -1, priorWidth, priorHeight;
    private static boolean requested, done, reopening;
    private static CompletableFuture<String> pending;
    private static volatile CoreLayout view;
    private static volatile List<BlockPos> samples = List.of();
    private static volatile Map<BlockPos, BlockState> clientExpected = Map.of();
    private static volatile Map<Long, Long> sectionFingerprints = Map.of();
    private static volatile Set<Long> emptySections = Set.of();
    private static Map<BlockPos, BlockState> previousBlocks = Map.of();
    private static volatile Vec3 camera;
    private static volatile int cameraHeight;
    private static volatile java.util.UUID modelId;

    private ConquestSystemsAutoShot() {}

    static boolean observingLayouts() { return ConquestSpatialAudit.ENABLED ? ConquestSpatialAudit.observing()
            : !done && phase <= 2; }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        if (ConquestSpatialAudit.ENABLED) { ConquestSpatialAudit.tick(); return; }
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (FIRST_EXAMPLE < 0 || FIRST_EXAMPLE > 17) throw new IllegalArgumentException("巨构起始样本必须为 0–17");
            if (ticks > 72000) throw new IllegalStateException("框架场景超时 " + phase + "/" + example);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false; mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) { requested = true; AutoShotSupport.createFreshWorld(mc, WORLD); }
                return;
            }
            if (phase == 2 && view != null) ConquestSurvivalPilot.look(mc,
                    Vec3.atCenterOf(view.center()).add(0, cameraHeight * 0.4, 0));
            if (phase >= 94 && phase < 100) ConquestCoreModelLifecycle.tick(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 10; return; }
                if ("RESTART".equals(result)) {
                    phase++; reopening = true; next = ticks + 40;
                    mc.level.disconnect(); mc.disconnect(new TitleScreen()); return;
                }
                if (result != null) throw new IllegalStateException(result);
                phase++; next = ticks + 20;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            if (phase == 0) {
                mc.options.renderDistance().set(16); mc.options.simulationDistance().set(5);
                mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
                pending = AutoShotSupport.runOnServer(mc, ConquestSystemsAutoShot::build);
            } else if (phase == 1) pending = AutoShotSupport.runOnServer(mc, ConquestSystemsAutoShot::geometry);
            else if (phase == 2) {
                long mismatches = clientExpected.entrySet().stream().filter(entry ->
                        !mc.level.getBlockState(entry.getKey()).equals(entry.getValue())).count();
                long meshes = ConquestMeshProbe.ready(mc, sectionFingerprints, emptySections);
                var frame = com.arsenalgraft.client.rift.ConquestCoreRenderer.lastFrame(modelId);
                boolean modelReady = frame != null && frame.stage() == view.stage()
                        && mc.level.getGameTime() - frame.gameTime() <= 2;
                double cameraDistance = mc.player.position().distanceToSqr(camera);
                if (cameraDistance > 1 || mismatches > 0 || meshes < samples.size() || !mc.level.isLightUpdateQueueEmpty() || !modelReady) {
                    stableAt = -1;
                    if (++meshWait > 300) throw new IllegalStateException("核心画面未稳定：区段 " + meshes + "/" + samples.size()
                            + "，方块不符 " + mismatches + "，原模型绘制 " + modelReady + "，镜头距离平方 " + cameraDistance
                            + "，示例 " + clientExpected.entrySet().stream().filter(entry ->
                            !mc.level.getBlockState(entry.getKey()).equals(entry.getValue())).limit(3).toList());
                    next = ticks + 10; return;
                }
                if (stableAt < 0) {
                    stableAt = ticks; mc.gui.getChat().clearMessages(false); next = ticks + 20; return;
                }
                if (ticks - stableAt < 20) return;
                require("mesh_" + label(), true, "全部 " + samples.size() + " 个新旧核心区段：道路网格按当前方块指纹上传，纯代理或空区段无旧网格；原模型绘制新鲜");
                mc.gui.getChat().clearMessages(false); AutoShotSupport.grab(mc, PREFIX, label());
                meshWait = 0; stableAt = -1; example++;
                if (example < 18) { phase = 0; next = ticks + 20; }
                else { phase = 94; next = ticks + 20; mc.options.renderDistance().set(6); mc.options.broadcastOptions(); }
            } else if (phase == 100 + ConquestSystemsScenarios.COMPLETE) {
                AutoShotSupport.grab(mc, PREFIX, "systems_complete");
                AutoShotSupport.complete(mc, PREFIX, "明确场地与材料夹具：" + (MECHANICS_ONLY ? "单座末阶巨构"
                        : "三核六档中的样本 " + (FIRST_EXAMPLE + 1) + "–18，实际巨构及完成上传的画面")
                        + "；旧核心等待授权及模型更新、模型下方实际行走、侵占预告保留旧址、迁址清场途中重开、特殊交付、宿主实例死亡返还与重开去重、旧地形迁移；不代表自然选址率或按住确认的玩家输入");
                done = true; mc.stop();
            } else pending = AutoShotSupport.runOnServer(mc, player -> ConquestSystemsScenarios.step(player, phase - 100));
        } catch (Throwable error) { fail(mc, error.toString()); }
    }

    private static String label() { return "core_" + RiftRitualRoute.values()[example / 6].id() + "_s" + (example % 6 + 1); }

    private static String build(ServerPlayer player) {
        player.setGameMode(GameType.SPECTATOR);
        BlockPos seed = new BlockPos(8, 140, 8);
        player.teleportTo(player.serverLevel(), 8.5, 145, 8.5, 0, 0);
        player.serverLevel().setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        var route = RiftRitualRoute.values()[example / 6];
        ConquestRuntime.selectSeed(player, seed); ConquestRuntime.preview(player, route);
        var core = ConquestRuntime.core(player);
        // 仅为比较 18 个布局而指定档位；真实施工仍使用正式预算与状态机。
        core.preview(new CoreLayout(CoreLayout.align(seed), route, example % 6 + 1, false, example % 4), seed);
        ConquestConstructionFixture.build(player); return null;
    }

    private static String geometry(ServerPlayer player) {
        var core = ConquestRuntime.core(player);
        if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
        if (!core.ready()) return "WAIT";
        modelId = core.id();
        var blueprint = CoreBlueprint.create(core.layout());
        for (var entry : blueprint.blocks().entrySet()) if (!entry.getKey().equals(core.seed()))
            require("block", player.serverLevel().getBlockState(entry.getKey()).is(ArsenalBlocks.corePart(core.layout().route(), entry.getValue())),
                    entry.getKey().toShortString());
        var current = new HashMap<BlockPos, BlockState>();
        blueprint.blocks().forEach((pos, part) -> {
            if (!pos.equals(core.seed())) current.put(pos, ArsenalBlocks.corePart(core.layout().route(), part).defaultBlockState());
        });
        var changes = new HashMap<BlockPos, BlockState>();
        previousBlocks.keySet().forEach(pos -> changes.put(pos, Blocks.AIR.defaultBlockState()));
        changes.putAll(current);
        for (var entry : changes.entrySet()) require("block",
                player.serverLevel().getBlockState(entry.getKey()).equals(entry.getValue()), "重塑清理 " + entry.getKey());
        previousBlocks = Map.copyOf(current); clientExpected = Map.copyOf(changes);
        var bySection = new HashMap<Long, BlockPos>();
        for (var pos : changes.keySet()) bySection.putIfAbsent(SectionPos.asLong(pos), pos);
        var fingerprints = new HashMap<Long, Long>();
        var empty = new java.util.HashSet<Long>();
        var rendered = new java.util.HashSet<Long>();
        current.forEach((pos, state) -> {
            if (state.getRenderShape() != net.minecraft.world.level.block.RenderShape.INVISIBLE)
                rendered.add(SectionPos.asLong(pos));
        });
        bySection.forEach((id, pos) -> {
            fingerprints.put(id, ConquestMeshProbe.fingerprint(player.serverLevel(), SectionPos.of(id).origin()));
            if (!rendered.contains(id)) empty.add(id);
        });
        sectionFingerprints = Map.copyOf(fingerprints); emptySections = Set.copyOf(empty);
        for (int i = 0; i < 5; i++) {
            BlockPos node = core.layout().node(i);
            require("node_" + i, player.serverLevel().getBlockState(node).isAir()
                    && player.serverLevel().getBlockState(node.above()).isAir()
                    && !player.serverLevel().getBlockState(node.below()).isAir(), "节点实际净空与地板 " + node);
        }
        samples = List.copyOf(bySection.values()); view = core.layout();
        require("geometry_" + label(), true, view.width() + "×" + view.width() + "，"
                + view.chunks() + " 区块，" + core.placedCount() + " 个实际构件，旋转 " + view.rotation());
        int cameraWidth = Math.max(priorWidth, view.width());
        cameraHeight = Math.max(priorHeight, view.height());
        priorWidth = view.width(); priorHeight = view.height();
        double x = view.center().getX() + cameraWidth * 0.9, z = view.center().getZ() + cameraWidth * 0.9;
        double y = view.center().getY() + cameraHeight * 0.8;
        camera = new Vec3(x, y, z);
        player.teleportTo(player.serverLevel(), x, y, z, 0, 0);
        return null;
    }

    static void require(String name, boolean passed, String detail) {
        // 逐方块只在失败时记日志；每座巨构保留聚合断言，避免几十万条重复记录。
        if (!name.equals("block") || !passed) AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    private static void fail(Minecraft mc, String detail) {
        done = true; AutoShotSupport.grab(mc, PREFIX, "systems_failure_context");
        AutoShotSupport.fail(mc, PREFIX, detail, mc::stop);
    }
}
