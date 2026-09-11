package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.concurrent.CompletableFuture;

/** 隔离的新世界夹具：真实事务、九项缺失、两次真实关闭和重开。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestLifecycleAutoShot {
    static final String PREFIX = "conquestLifecycleShot";
    private static final String WORLD = "conquest-lifecycle";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestLifecycleShot");
    private static boolean requested, done, reopening;
    private static int ticks, phase, next, part;
    private static CompletableFuture<String> pending;
    private ConquestLifecycleAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (ticks > 24000) { fail(mc, "超时，阶段 " + phase); return; }
        try {
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null) return;
                if (AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false;
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 10; return; }
                if (result != null) { fail(mc, result); return; }
                phase++; next = ticks + 20;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
                    mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
                    pending = AutoShotSupport.runOnServer(mc, ConquestLifecycleScenarios::prepare);
                }
                case 1 -> pending = AutoShotSupport.runOnServer(mc, ConquestLifecycleScenarios::prepareWoundedReload);
                case 2 -> close(mc);
                case 3 -> pending = AutoShotSupport.runOnServer(mc, ConquestLifecycleScenarios::afterSeedReload);
                case 4 -> pending = AutoShotSupport.runOnServer(mc, player -> ConquestLifecycleScenarios.arm(player, part));
                case 5 -> {
                    pending = AutoShotSupport.runOnServer(mc, player -> ConquestLifecycleScenarios.commit(player, part));
                }
                case 6 -> {
                    pending = AutoShotSupport.runOnServer(mc, player -> ConquestLifecycleScenarios.checkLoss(player, part));
                }
                case 7 -> {
                    if (++part < ConquestLifecycleScenarios.PARTS.size()) { phase = 4; next = ticks + 20; }
                    else { AutoShotSupport.grab(mc, PREFIX, "after_nine_sacrifices"); close(mc); }
                }
                case 8 -> pending = AutoShotSupport.runOnServer(mc, ConquestLifecycleScenarios::afterLossReload);
                case 9 -> {
                    AutoShotSupport.complete(mc, PREFIX, "纯本模组隔离事务夹具：制造／换装、64 位付款、九项实际献祭、加载／旧远端／新生成区块和两次真实存档重开；不是自然生存或双客户端验收");
                    done = true; mc.stop();
                }
                default -> fail(mc, "未知阶段 " + phase);
            }
        } catch (Throwable error) { fail(mc, error.toString()); }
    }

    private static void close(Minecraft mc) {
        phase++; reopening = true; next = ticks + 40;
        mc.level.disconnect(); mc.disconnect(new TitleScreen());
    }
    private static void fail(Minecraft mc, String message) {
        done = true; AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
