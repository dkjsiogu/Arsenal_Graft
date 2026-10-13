package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * 地脉钻脊「遁地」实机验收:真实客户端按住前进＋疾跑撞进石墙,看方块是否真的被钻掉。
 *
 * <p>驱动只用玩家真会用的输入(前进／疾跑键),服务端夹具只负责场地、蓄能与安装费;
 * 安装走 C2S 包。断言全部由服务端读数给出(见 {@link DrillSpineScenario})。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class DrillSpineAutoShot {
    private static final String PREFIX = DrillSpineScenario.PREFIX;
    private static final String WORLD = DrillSpineScenario.WORLD;
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.drillSpineShot");
    /** 一次推进窗口的 client tick 数:够从 3.5 格外冲刺撞墙并多钻几格。 */
    private static final int DRIVE_TICKS = 80;

    private static boolean requested, done, injecting;
    private static int ticks, phase, began, next;
    private static CompletableFuture<String> pending;
    private static int pendingNext, pendingDelay = 10;

    private DrillSpineAutoShot() {}

    /** 推进窗口内逐服务端 tick 泵蓄能并采样真实疾跑／碰撞／排异。 */
    @SubscribeEvent
    public static void pump(ServerTickEvent.Post event) {
        if (!ENABLED || !injecting) {
            return;
        }
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            DrillSpineScenario.pump(player);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (ticks > 8000) {
                throw new IllegalStateException("地脉钻脊验收超时,阶段 " + phase);
            }
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) {
                    return;
                }
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) {
                return;
            }
            if (!mc.player.isAlive()) {
                throw new IllegalStateException("地脉钻脊验收玩家意外死亡");
            }
            if (pending != null) {
                if (!pending.isDone()) {
                    return;
                }
                String result = pending.join();
                pending = null;
                if (result != null) {
                    throw new IllegalStateException(result);
                }
                go(pendingNext, pendingDelay);
            }
            if (ticks < next) {
                return;
            }
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5);
                    mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false;
                    AutoShotSupport.configureGuiScale(mc);
                    mc.options.broadcastOptions();
                    server(mc, DrillSpineScenario::fixture, 1);
                }
                case 1 -> {
                    PacketDistributor.sendToServer(
                            ModificationActionPacket.install(DrillSpineScenario.id(DrillSpineScenario.DRILL)));
                    go(2, 10);
                }
                case 2 -> server(mc, DrillSpineScenario::installedCheck, 3);
                case 3 -> {
                    injecting = true;
                    drive(mc);
                    if (ticks - began >= DRIVE_TICKS) {
                        release(mc);
                        injecting = false;
                        go(4, 5);
                    }
                }
                case 4 -> server(mc, DrillSpineScenario::stoneDigRead, 40);
                case 40 -> {
                    mc.player.setYRot(180.0F);
                    mc.player.setXRot(15.0F);
                    AutoShotSupport.grab(mc, PREFIX, "drill_spine_stone_tunnel");
                    go(5, 5);
                }
                case 5 -> server(mc, DrillSpineScenario::moveToOre, 6);
                case 6 -> {
                    injecting = true;
                    drive(mc);
                    if (ticks - began >= DRIVE_TICKS) {
                        release(mc);
                        injecting = false;
                        go(7, 5);
                    }
                }
                case 7 -> server(mc, DrillSpineScenario::oreRefusedRead, 8);
                case 8 -> {
                    AutoShotSupport.grab(mc, PREFIX, "drill_spine_ore_wall");
                    AutoShotSupport.complete(mc, PREFIX,
                            "隔离生存夹具:地脉钻脊经 C2S 安装链路真实装上;真实客户端按住前进＋疾跑冲向石墙,"
                                    + "遁地生效——正前方脚／头两格被钻成空气、左右两格原样、排异真的积起来;"
                                    + "换铁矿墙后同样条件拒钻。"
                                    + "蓄能与场地为显式夹具,不代表自然获取;遁地平衡结论不在本场景范围。"
                                    + DrillSpineScenario.tunnelReading());
                    done = true;
                    mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知地脉钻脊阶段 " + phase);
            }
        } catch (Throwable failure) {
            fail(mc, failure.toString());
        }
    }

    private static void drive(Minecraft mc) {
        mc.player.setYRot(0.0F);
        mc.player.setXRot(0.0F);
        mc.options.keyUp.setDown(true);
        mc.options.keySprint.setDown(true);
    }

    private static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int following) {
        server(mc, action, following, 10);
    }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int following, int delay) {
        pendingNext = following;
        pendingDelay = delay;
        pending = AutoShotSupport.runOnServer(mc, action);
    }

    private static void go(int value) {
        go(value, 10);
    }

    private static void go(int value, int delay) {
        phase = value;
        began = ticks;
        next = ticks + delay;
    }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        AutoShotSupport.grab(mc, PREFIX, "drill_spine_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }
}
