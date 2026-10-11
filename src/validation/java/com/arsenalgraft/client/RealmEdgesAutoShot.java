package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.RealmScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * 界门沙盘的边界情形验收：多人共享同一份取样窗、开拓后采样变粗且边长封顶、未勘测边界画暗网格、
 * 界域休眠时直读存档快照而不唤醒、硬崩后重启快照仍然一致。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmEdgesAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmEdgesShot");
    private static final String PREFIX = RealmEdgesScenario.PREFIX;
    private static final int VIEW_TICKS = 20;

    private static boolean requested, done, halted;
    /** 模式在开局时定一次：写校验点的动作不能把本轮的「崩溃前」模式翻成「崩溃后」。 */
    private static Boolean verifyMode;
    private static int ticks, phase, next, began;
    private static CompletableFuture<String> pending;


    private RealmEdgesAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000 || ticks - began > 2400) throw new IllegalStateException("边界情形验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    AutoShotSupport.configureGuiScale(mc);
                    if (RealmEdgesScenario.verifying()) {
                        mc.createWorldOpenFlows().openWorld(RealmEdgesScenario.WORLD, () -> fail(mc, "重开返回菜单"));
                    } else {
                        AutoShotSupport.createFreshWorld(mc, RealmEdgesScenario.WORLD);
                    }
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("边界情形验收意外死亡");
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions();
                    verifyMode = RealmEdgesScenario.verifying();
                    if (Boolean.TRUE.equals(verifyMode)) { go(90); return; }
                    server(mc, RealmEdgesScenario::setup, 1);
                }
                case 1 -> server(mc, RealmEdgesScenario::openGate, 2);
                case 2 -> {
                    ResourceLocation target = RealmEdgesScenario.target;
                    if (RealmEdgesScenario.frameEpoch < 1) { server(mc, RealmEdgesScenario::measureFrame, 2); return; }
                    var snapshot = target == null ? null : com.arsenalgraft.client.SandboxClientCache.get(target);
                    if (snapshot == null || snapshot.grid().surveyed() == 0) return;
                    int frameSpan = (snapshot.size() - 1) * snapshot.step();
                    require("edges_window_arrived",
                            RealmEdgesScenario.fullWindow(snapshot.size(), frameSpan,
                                    RealmEdgesScenario.exploredSpan, RealmEdgesScenario.gridStep),
                            "门外第一个沙盘窗到达：门里下发的是整座世界的模型帧 " + snapshot.size() + "×" + snapshot.size()
                                    + "、步长 " + snapshot.step() + "、覆盖 " + frameSpan + " 格跨度（已勘测跨度 "
                                    + RealmEdgesScenario.exploredSpan + " 格、网格步长 " + RealmEdgesScenario.gridStep
                                    + "、边长上限 " + RealmEdgesScenario.FRAME_MAX + "），" + snapshot.grid().surveyed()
                                    + " 格已勘测");
                    ConquestSurvivalPilot.look(mc, RealmEdgesScenario.origin.add(0, 2.0, 0));
                    shot(mc, "realm_edges_gate_open");
                    go(3);
                }
                case 3 -> server(mc, RealmEdgesScenario::recordBaseline, 4);
                case 4 -> server(mc, RealmEdgesScenario::shareFrame, 5);
                case 5 -> go(6);
                case 6 -> server(mc, RealmEdgesScenario::expand, 7);
                case 7 -> server(mc, RealmEdgesScenario::returnAndReopen, 8);
                case 8 -> {
                    ResourceLocation target = RealmEdgesScenario.target;
                    if (RealmEdgesScenario.frameEpoch < 2) { server(mc, RealmEdgesScenario::measureFrame, 8); return; }
                    ConquestSurvivalPilot.look(mc, RealmEdgesScenario.origin.add(0, 2.5, 0));
                    var snapshot = target == null ? null : com.arsenalgraft.client.SandboxClientCache.get(target);
                    int step = RealmEdgesScenario.baseline == null ? -1 : RealmEdgesScenario.baseline[0];
                    boolean coarse = snapshot != null && snapshot.step() > step
                            && RealmEdgesScenario.fullWindow(snapshot.size(), (snapshot.size() - 1) * snapshot.step(),
                                    RealmEdgesScenario.exploredSpan, RealmEdgesScenario.gridStep);
                    if (!coarse) {
                        if (ticks - began < 400) return;
                    }
                    require("edges_coarse_window", coarse,
                            "开拓之后门外收到的还是整窗、但采样更粗：" + (snapshot == null ? "没有快照"
                                    : "步长 " + snapshot.step() + "（基准 " + step + "）、边长 " + snapshot.size()
                                            + "、覆盖 " + (snapshot.size() - 1) * snapshot.step() + " 格跨度（已勘测跨度 "
                                            + RealmEdgesScenario.exploredSpan + " 格、网格步长 "
                                            + RealmEdgesScenario.gridStep + "、边长上限 "
                                            + RealmEdgesScenario.FRAME_MAX + "）"));
                    int dark = RealmSandboxProbe.dark(target);
                    require("edges_dark_grid", dark > 0,
                            "没勘测到的边界画成暗网格而不是缩到更小的窗：" + dark + " 格未勘测（窗仍为 "
                                    + snapshot.size() + "×" + snapshot.size() + "）");
                    go(9);
                }
                case 9 -> {
                    if (ticks - began < VIEW_TICKS) return;
                    shot(mc, "realm_edges_dark_frontier");
                    server(mc, RealmEdgesScenario::checkChunks, 10);
                }
                case 10 -> server(mc, RealmEdgesScenario::sleep, 20);
                case 20 -> {
                    if (mc.screen instanceof RealmScreen) return;
                    mc.setScreen(new RealmScreen(null));
                    go(21);
                }
                case 21 -> {
                    ResourceLocation target = RealmEdgesScenario.target;
                    if (target == null) return;
                    if (!com.arsenalgraft.client.SandboxClientCache.dormant(target)) {
                        if (ticks - began < 200) return;
                        throw new IllegalStateException("休眠界域的缩略图没有到达：世界列表里选中它也没拿到存档快照");
                    }
                    shot(mc, "realm_edges_sleeping_preview");
                    server(mc, RealmEdgesScenario::dormantRead, 22);
                }
                case 22 -> {
                    ResourceLocation target = RealmEdgesScenario.target;
                    var snapshot = com.arsenalgraft.client.SandboxClientCache.get(target);
                    int[] stored = RealmEdgesScenario.stored;
                    require("edges_dormant_preview", com.arsenalgraft.client.SandboxClientCache.dormant(target),
                            "休眠界域的缩略图来自存档直读（包上带休眠标记）：" + RealmSandboxProbe.detail(target));
                    require("edges_dormant_thumbnail", RealmScreen.previewCells() > 0,
                            "世界列表里真的把休眠界域的最后一份快照画成了缩略图：这一帧画了 "
                                    + RealmScreen.previewCells() + " 格");
                    require("edges_dormant_window", snapshot != null && stored != null
                                    && snapshot.grid().surveyed() > 0
                                    && snapshot.step() >= stored[0] && snapshot.step() % stored[0] == 0
                                    && RealmEdgesScenario.fullWindow(snapshot.size(),
                                            (snapshot.size() - 1) * snapshot.step(),
                                            RealmEdgesScenario.exploredSpan, RealmEdgesScenario.gridStep),
                            "休眠缩略图仍是整窗、且用的是存档网格步长的整数倍（合并出来的模型步长）："
                                    + (snapshot == null || stored == null ? "缺失"
                                            : "步长 " + snapshot.step() + "（存档网格步长 " + stored[0]
                                                    + "、休眠前那一帧 " + RealmEdgesScenario.liveFrameStep + "）、边长 "
                                                    + snapshot.size() + "（上限 " + RealmEdgesScenario.FRAME_MAX
                                                    + "、休眠前那一帧 " + RealmEdgesScenario.liveFrameSize + "）、覆盖 "
                                                    + (snapshot.size() - 1) * snapshot.step() + " 格跨度（已勘测跨度 "
                                                    + RealmEdgesScenario.exploredSpan + " 格）、"
                                                    + snapshot.grid().surveyed() + " 格已勘测"));
                    RealmEdgesScenario.clientSamples = samples(snapshot, RealmEdgesScenario.destination);
                    mc.setScreen(null);
                    server(mc, RealmEdgesScenario::dormantNoWake, 30);
                }
                case 90 -> server(mc, RealmEdgesScenario::verifyCrash, 31);
                case 30 -> {
                    if (Boolean.TRUE.equals(verifyMode)) { server(mc, RealmEdgesScenario::verifyCrash, 31); return; }
                    server(mc, RealmEdgesScenario::checkpoint, 31);
                }
                case 31 -> {
                    if (Boolean.TRUE.equals(verifyMode)) {
                        shot(mc, "realm_edges_crash_verified");
                        AutoShotSupport.complete(mc, PREFIX, "边界情形验收：多人共享同一份取样窗（新建 1 份／投递 2 次、"
                                + "内容不变时命中缓存）、开拓后覆盖更广而采样变粗且边长封顶在 " + RealmEdgesScenario.MAX_GRID
                                + " 以内（旧采样格迁移保留）、未勘测边界按暗网格下发而不缩窗、界域休眠时从存档直读最后一份"
                                + "快照且世界始终没被唤醒、硬崩重启后快照与崩溃前逐项一致且自洽可解。");
                        done = true; mc.stop(); return;
                    }
                    AutoShotSupport.complete(mc, PREFIX, "边界情形验收：多人共享同一份取样窗（新建 1 份／投递 2 次、"
                            + "内容不变时命中缓存）、开拓后覆盖更广而采样变粗且边长封顶在 " + RealmEdgesScenario.MAX_GRID
                            + " 以内（旧采样格迁移保留）、未勘测边界按暗网格下发而不缩窗、界域休眠时从存档直读最后一份"
                            + "快照且世界始终没被唤醒；随后写校验点并硬崩（halt 9），重启由同场景的校验模式比对快照。");
                    shot(mc, "realm_edges_crash_point");
                    if (!halted) {
                        halted = true;
                        com.arsenalgraft.ArsenalGraft.LOGGER.info("[{}] 校验点已落盘，现在硬崩（halt 9）：{}",
                                PREFIX, RealmEdgesScenario.checkpointText);
                        RealmEdgesScenario.haltHard();
                    }
                }
                default -> throw new IllegalStateException("未知边界情形阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    /** 从客户端缩略图里抽若干格（含未勘测与已勘测），交给服务端跟存档逐格比对。 */
    private static int[][] samples(com.arsenalgraft.client.SandboxClientCache.Snapshot snapshot,
                                   net.minecraft.world.phys.Vec3 centre) {
        if (snapshot == null) return null;
        int[][] found = new int[5][];
        int at = 0;
        for (int step = 0; step < 5; step++) {
            int wx = (int) centre.x + (step - 2) * 24, wz = (int) centre.z + (step - 2) * 24;
            found[at++] = new int[]{wx, wz, snapshot.grid().cellAt(wx, wz)};
        }
        return found;
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    private static void shot(Minecraft mc, String name) { AutoShotSupport.grab(mc, PREFIX, name); }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int nextPhase) {
        following = nextPhase; pending = AutoShotSupport.runOnServer(mc, action);
    }

    private static int following;

    private static void go(int value) {
        phase = value; began = ticks; next = ticks + 20;
        ArsenalGraft.LOGGER.info("[{}] phase={}", PREFIX, value);
    }

    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "realm_edges_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
