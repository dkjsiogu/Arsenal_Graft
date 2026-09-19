package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.realm.RealmPortalBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.concurrent.CompletableFuture;

/** 独立维度、真实门穿越、关闭重访、床位重生及世界内重登的隔离实机。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmLifecycleAutoShot {
    static final String PREFIX = "realmLifecycleShot", WORLD = "realm-lifecycle";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmLifecycleShot");
    private static boolean requested, done, reopening;
    private static int ticks, phase, next, began;
    private static CompletableFuture<String> pending;

    private RealmLifecycleAutoShot() {}

    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (ENABLED && RealmPortalBridge.available()) RealmPortalVisualProbe.rendered(event);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000 || ticks - began > 3600) throw new IllegalStateException("维度验证超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (RealmPortalBridge.available() && RealmPortalVisualProbe.dismissIntro(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false;
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) { mc.player.respawn(); return; }
            steer(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 10; return; }
                if ("RESTART".equals(result)) {
                    phase++; began = ticks; reopening = true; next = ticks + 40;
                    mc.level.disconnect(); mc.disconnect(new TitleScreen()); return;
                }
                if (result != null) throw new IllegalStateException(result);
                phase++; began = ticks; next = ticks + 40;
            }
            if (ticks < next) return;
            if (phase == 0) {
                mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                mc.options.pauseOnLostFocus = false; AutoShotSupport.configureGuiScale(mc); mc.options.broadcastOptions();
            }
            if (phase == 3) {
                ConquestSurvivalPilot.look(mc, RealmLifecycleScenario.fromOrigin);
                boolean visible = !RealmPortalBridge.available() || RealmPortalVisualProbe.ready(RealmLifecycleScenario.homeKey);
                if (!visible && ticks - began < 1200) return;
                AutoShotSupport.check(PREFIX, "client_gate", visible, RealmPortalBridge.available()
                        ? "门后标记区段实际绘制：" + RealmPortalVisualProbe.detail() : "普通维度访问基线，本轮未安装透视门");
                AutoShotSupport.grab(mc, PREFIX, RealmPortalBridge.available() ? "realm_live_portal" : "realm_departure");
            } else if (phase == 5) {
                if (!mc.level.dimension().equals(RealmLifecycleScenario.homeKey)) return;
                ConquestSurvivalPilot.look(mc, RealmLifecycleScenario.homeOrigin.add(2, -1, -6));
                AutoShotSupport.grab(mc, PREFIX, "realm_inside_home");
            } else if (phase == 8 && RealmPortalBridge.available()) {
                if (!RealmPortalVisualProbe.released(RealmLifecycleScenario.homeKey)) return;
                AutoShotSupport.check(PREFIX, "client_released", true, "休眠后客户端世界、地形渲染器及维度登记均已移除");
            } else if (phase == 13) {
                if (!mc.level.dimension().equals(RealmLifecycleScenario.homeKey)) return;
                AutoShotSupport.grab(mc, PREFIX, "realm_bed_respawn");
            } else if (phase == 15) {
                AutoShotSupport.grab(mc, PREFIX, "realm_login_restored");
                AutoShotSupport.complete(mc, PREFIX, "隔离场地夹具：独立种子与生成器、异步入口、时间天气、真实容器与实体保存、存储关闭、"
                        + "休眠重访、真实死亡后的床位恢复、世界内退出重登；"
                        + (RealmPortalBridge.available() ? "Immersive Portals 实时画面与真实双向步行穿越" : "普通传送基线，未验证透视门")
                        + "；造界费用、玩家入口、替代献祭和第三方生态另行验收");
                done = true; mc.stop(); return;
            }
            pending = AutoShotSupport.runOnServer(mc, player -> RealmLifecycleScenario.step(player, phase));
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void steer(Minecraft mc) {
        if (phase == 4 && RealmPortalBridge.available() && mc.level.dimension().equals(Level.OVERWORLD)) {
            if (mc.screen != null) mc.setScreen(null);
            mc.mouseHandler.grabMouse();
            ConquestSurvivalPilot.move(mc, new Vec3(RealmLifecycleScenario.fromOrigin.x, 110, 0));
        } else if (phase == 6 && RealmPortalBridge.available() && mc.level.dimension().equals(RealmLifecycleScenario.homeKey)) {
            if (mc.screen != null) mc.setScreen(null);
            mc.mouseHandler.grabMouse();
            ConquestSurvivalPilot.move(mc, new Vec3(0, 80, 8));
        } else ConquestPlayerPilot.release(mc);
    }

    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc);
        AutoShotSupport.grab(mc, PREFIX, "realm_failure_context");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
