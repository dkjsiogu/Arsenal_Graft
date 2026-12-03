package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.client.rift.ConquestCoreRenderer;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;

/** 真实确认输入、未预清理的地形、成长毁灭、玩家死亡和两种施工生命周期。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestInvasionAutoShot {
    static final String PREFIX = "conquestInvasionShot";
    private static final String WORLD = "conquest-invasion";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestInvasionShot");
    private static int ticks, phase, next, stableAt = -1, frames, viewBegan;
    private static boolean requested, reopening, done, warningCaptured;
    private static CompletableFuture<String> pending;

    private ConquestInvasionAutoShot() {}

    static boolean observing() { return ENABLED && !done; }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 36000) throw new IllegalStateException("侵占场景超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false;
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null || mc.screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen) return;
            if (!mc.player.isAlive()) {
                if (!ConquestInvasionScenario.expectDeath) throw new IllegalStateException("非预期玩家死亡，阶段 " + phase);
                mc.player.respawn();
            }
            Vec3 focus = ConquestInvasionScenario.focus;
            if (mc.screen == null && focus != null) ConquestSurvivalPilot.look(mc, focus);
            if (ticks % 200 == 0) ArsenalGraft.LOGGER.info("[{}] phase {} core {} cleared {}", PREFIX, phase,
                    ClientConquestState.snapshot().getCompound("Core").getString("Status"),
                    ClientConquestState.snapshot().getCompound("Core").getInt("Cleared"));
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if ("RESTART".equals(result)) {
                    advance(40); reopening = true; ConquestBuildPilot.release(mc);
                    mc.level.disconnect(); mc.disconnect(new TitleScreen()); return;
                }
                if (result != null) throw new IllegalStateException(result);
                advance(10);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(8); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                    mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
                    server(mc, 0);
                }
                case 1 -> {
                    if (ClientConquestState.snapshot().getCompound("Core").isEmpty()) return;
                    PacketDistributor.sendToServer(ConquestActionPacket.of(Action.BUILD));
                    advance(20);
                }
                case 2 -> server(mc, 1);
                case 3 -> { ConquestBuildPilot.open(mc); advance(20); }
                case 4 -> {
                    AutoShotSupport.grab(mc, PREFIX, "invasion_confirmation");
                    ConquestBuildPilot.press(mc); advance(20);
                }
                case 5 -> { ConquestBuildPilot.release(mc); advance(80); }
                case 6 -> server(mc, 2);
                case 7 -> { ConquestBuildPilot.press(mc); advance(20); }
                case 8 -> { PacketDistributor.sendToServer(ConquestActionPacket.of(Action.ROTATE)); advance(20); }
                case 9 -> server(mc, 3);
                case 10 -> {
                    ConquestBuildPilot.release(mc); mc.setScreen(null);
                    ConquestBuildPilot.open(mc); advance(20);
                }
                case 11 -> { ConquestBuildPilot.press(mc); advance(20); }
                case 12 -> { AutoShotSupport.grab(mc, PREFIX, "invasion_hold_progress"); advance(1); }
                case 13 -> server(mc, 4);
                case 14 -> {
                    ConquestBuildPilot.release(mc); mc.setScreen(null); server(mc, 5);
                }
                case 15 -> {
                    if (!warningCaptured) {
                        if (!warningVisible(mc)) return;
                        AutoShotSupport.grab(mc, PREFIX, "invasion_warning"); warningCaptured = true;
                    }
                    server(mc, 6);
                }
                case 16 -> server(mc, 7);
                case 17 -> server(mc, 8);
                case 18 -> {
                    if (visible(mc)) {
                        ConquestSurfaceProbe.write(mc);
                        AutoShotSupport.grab(mc, PREFIX, "invasion_s1_complete"); advance(10);
                    }
                }
                case 19 -> server(mc, 9);
                case 20 -> server(mc, 10);
                case 21 -> server(mc, 11);
                case 22 -> server(mc, 12);
                case 23 -> server(mc, 13);
                case 24 -> { if (visible(mc)) { AutoShotSupport.grab(mc, PREFIX, "invasion_s3_complete"); advance(10); } }
                case 25 -> server(mc, 14);
                case 26 -> server(mc, 15);
                case 27 -> {
                    if (!visible(mc, false)) return;
                    ConquestInvasionTiming.report();
                    AutoShotSupport.grab(mc, PREFIX, "invasion_dismantled_ruin");
                    AutoShotSupport.complete(mc, PREFIX, "隔离普通地形与明确容器、实体夹具：正式终端按住确认，拒绝直接提交、短按和过期选址；"
                            + "预告保留现场，S1 全体积软替换清场及中途真实重开；S3 在同一授权内成长，实际玩家死亡和掉落消失；"
                            + "边界外方块保留、水流不回灌、客户端方块一致、拆除后地形与三只箱子内容复原。不证明自然获取、第三方领地保护或硬件 FPS。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知侵占阶段 " + phase);
            }
        } catch (Throwable error) { fail(mc, error.toString()); }
    }

    private static void server(Minecraft mc, int step) {
        pending = AutoShotSupport.runOnServer(mc, player -> ConquestInvasionScenario.step(player, step));
    }

    private static void advance(int delay) {
        phase++; next = ticks + delay; stableAt = -1; frames = 0; viewBegan = ticks;
    }

    private static boolean visible(Minecraft mc) throws ReflectiveOperationException {
        return visible(mc, true);
    }

    private static boolean visible(Minecraft mc, boolean built) throws ReflectiveOperationException {
        if (mc.screen != null) mc.setScreen(null);
        var view = ConquestInvasionScenario.view;
        long mismatch = ConquestInvasionScenario.expected.entrySet().stream()
                .filter(entry -> !mc.level.getBlockState(entry.getKey()).equals(entry.getValue())).count();
        long missing = ConquestInvasionScenario.expected.keySet().stream()
                .filter(pos -> !mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)).count();
        var dispatcher = mc.levelRenderer.getSectionRenderDispatcher();
        var drawn = ConquestMeshProbe.drawing(mc, ConquestInvasionScenario.sectionFingerprints.keySet());
        var fingerprints = new java.util.HashMap<Long, Long>();
        drawn.forEach(key -> fingerprints.put(key, ConquestInvasionScenario.sectionFingerprints.get(key)));
        long ready = ConquestMeshProbe.ready(mc, fingerprints, ConquestInvasionScenario.emptySections);
        boolean meshesReady = dispatcher != null && dispatcher.isQueueEmpty() && ready == drawn.size()
                && mc.levelRenderer.countRenderedSections() > 0 && ConquestMeshProbe.viewSettled(mc);
        var frame = ConquestCoreRenderer.lastFrame(ConquestInvasionScenario.coreId);
        boolean modelReady = built ? frame != null && frame.stage() == view.stage()
                && mc.level.getGameTime() - frame.gameTime() <= 2
                : frame == null || mc.level.getGameTime() - frame.gameTime() > 2;
        if (mismatch > 0 || missing > 0 || !meshesReady || !mc.level.isLightUpdateQueueEmpty() || !modelReady) {
            String detail = "客户端差异 " + mismatch + "，未收区块位置 " + missing + "，网格完成 " + meshesReady
                    + " (" + ready + "/" + drawn.size() + ")"
                    + "，光照完成 " + mc.level.isLightUpdateQueueEmpty() + "，模型帧 " + frame;
            if (ticks % 100 == 0) ArsenalGraft.LOGGER.info("[{}] {} first {}", PREFIX, detail,
                    ConquestInvasionScenario.expected.entrySet().stream()
                            .filter(entry -> !mc.level.getBlockState(entry.getKey()).equals(entry.getValue())).limit(3).toList());
            if (ticks - viewBegan > 1200) throw new IllegalStateException("核心画面在 60 秒内未完成：" + detail);
            stableAt = -1; frames = 0; return false;
        }
        if (stableAt < 0) stableAt = ticks;
        if (++frames < 5 || ticks - stableAt < 60) return false;
        check(built ? "client_volume_s" + view.stage() : "client_dismantled_volume", true,
                "当前客户端 " + ConquestInvasionScenario.expected.size()
                        + " 个位置已收到区块且方块一致，光照与网格队列完成，"
                        + (built ? "原模型持续绘制" : "旧模型停止绘制") + "，连续稳定三秒");
        return true;
    }

    private static boolean warningVisible(Minecraft mc) throws ReflectiveOperationException {
        var center = ConquestInvasionScenario.view.center();
        boolean chunksReady = true;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            chunksReady &= mc.level.hasChunk((center.getX() >> 4) + x, (center.getZ() >> 4) + z);
        long mismatch = ConquestInvasionScenario.expected.entrySet().stream()
                .filter(entry -> !mc.level.getBlockState(entry.getKey()).equals(entry.getValue())).count();
        boolean compiled = ConquestMeshProbe.terrainCompiled(mc);
        if (!chunksReady || mismatch > 0 || !compiled) {
            String detail = "区块 " + chunksReady + "，天然方块差异 " + mismatch + "，可见地形网格 " + compiled;
            if (ticks % 100 == 0) ArsenalGraft.LOGGER.info("[{}] warning {}", PREFIX, detail);
            if (ticks - viewBegan > 300) throw new IllegalStateException("撤离预告期间地形画面未就绪：" + detail);
            stableAt = -1; return false;
        }
        if (stableAt < 0) stableAt = ticks;
        return ticks - stableAt >= 20;
    }

    static void check(String name, boolean value, String detail) {
        AutoShotSupport.check(PREFIX, name, value, detail);
        if (!value) throw new IllegalStateException(name + ": " + detail);
    }

    private static void fail(Minecraft mc, String message) {
        done = true; ConquestBuildPilot.release(mc);
        AutoShotSupport.grab(mc, PREFIX, "invasion_failure");
        AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
