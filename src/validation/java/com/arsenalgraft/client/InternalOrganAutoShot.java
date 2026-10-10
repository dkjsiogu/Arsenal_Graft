package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.panel.WorkshopPanel;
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
 * 生理内腔批次实机验收：制造／装配／四器官被动生效读数 ＋「同化进基线」的独立断言。
 *
 * <p>同化走玩家真会走的那条路：打开工坊 → 点中已装的内腔器官 → 点「同化」按钮 → C2S 包 →
 * 服务端付款并置标志。读数全部由服务端断言给出（见 {@link InternalOrganScenario}）。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class InternalOrganAutoShot {
    private static final String PREFIX = InternalOrganScenario.PREFIX;
    private static final String WORLD = InternalOrganScenario.WORLD;
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.internalOrganShot");

    private static boolean requested, done;
    private static int ticks, phase, began, next, shot, scrollTries;
    private static CompletableFuture<String> pending;
    private static int pendingNext, pendingDelay = 10;
    private static volatile boolean sampleReserve;
    private static volatile double reservePeak;

    private InternalOrganAutoShot() {}

    /** 血储备是 DECAYING_STATE：逐服务端 tick 锁存峰值，免得读的时候已经被回血吃掉。 */
    @SubscribeEvent
    public static void sampleReserve(ServerTickEvent.Post event) {
        if (!ENABLED || !sampleReserve) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            reservePeak = Math.max(reservePeak, PlayerBodySignalRuntime.network(player)
                    .read(BodySignal.BLOOD_RESERVE).map(BodySignalValue::strength).orElse(0.0D));
        }
    }

    static void resetReserveSample() {
        reservePeak = 0.0D;
        sampleReserve = true;
    }

    static double reservePeak() {
        return reservePeak;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (ticks > 12000) throw new IllegalStateException("生理内腔验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("生理内腔验收玩家意外死亡");
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join();
                pending = null;
                if (result != null) throw new IllegalStateException(result);
                go(pendingNext, pendingDelay);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5);
                    mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false;
                    AutoShotSupport.configureGuiScale(mc);
                    mc.options.broadcastOptions();
                    server(mc, InternalOrganScenario::fixture, 1);
                }
                case 1 -> {
                    install(mc, InternalOrganScenario.BLOOD_PUMP);
                    go(2);
                }
                case 2 -> go(3);
                case 3 -> server(mc, InternalOrganScenario::bloodInstalled, 4);
                case 4 -> {
                    mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.WORKSHOP));
                    go(50, 20);
                }
                case 50 -> {
                    WorkshopPanel panel = panel(mc);
                    int[] dot = panel.slotDotCenterForValidation(SlotType.INTERNAL);
                    if (dot == null) {
                        throw new IllegalStateException("躯体图上没有 INTERNAL 槽位点");
                    }
                    click(mc, dot);
                    go(51, 5);
                }
                case 51 -> {
                    WorkshopPanel panel = panel(mc);
                    int[] cell = panel.installedCellCenterForValidation();
                    if (cell == null) {
                        if (++scrollTries > 16) {
                            throw new IllegalStateException("工坊网格里滚遍全库也没有已装条目可点（客户端已装 "
                                    + clientInstalled(mc) + " 件，库可见 "
                                    + panel.libraryVisibleCountForValidation() + " 件，筛选 "
                                    + panel.librarySlotFilterForValidation() + "）");
                        }
                        panel.scrollLibraryForValidation(-2.0D);
                        go(51, 3);
                        return;
                    }
                    click(mc, cell);
                    go(6, 5);
                }
                case 6 -> {
                    WorkshopPanel panel = panel(mc);
                    AutoShotSupport.check(PREFIX, "assimilate_ui_reachable",
                            panel.assimilateEnabledForValidation(),
                            "工坊里按 INTERNAL 槽位筛库、点中已装的内腔器官后「同化」按钮真的可点"
                                    + "（玩家入口不是死按钮；库可见 " + panel.libraryVisibleCountForValidation() + " 件）");
                    AutoShotSupport.grab(mc, PREFIX, "internal_organs_workshop");
                    if (!panel.assimilateEnabledForValidation()) {
                        throw new IllegalStateException("同化按钮不可点，无法走玩家入口");
                    }
                    click(mc, panel.assimilateCenterForValidation());
                    go(7, 20);
                }
                case 7 -> server(mc, InternalOrganScenario::assimilated, 8);
                case 8 -> {
                    AutoShotSupport.grab(mc, PREFIX, "internal_organs_assimilated");
                    resetReserveSample();
                    server(mc, InternalOrganScenario::bloodInject, 9);
                }
                case 9 -> server(mc, player -> InternalOrganScenario.bloodReserveRead(player, reservePeak), 10);
                case 10 -> go(11, 12);
                case 11 -> server(mc, player -> InternalOrganScenario.bloodHealRead(player, reservePeak), 12);
                case 12 -> {
                    install(mc, InternalOrganScenario.ROOT_WEAVE);
                    go(16, 15);
                }
                case 16 -> server(mc, InternalOrganScenario::freedSlotReusable, 13);
                case 13 -> {
                    install(mc, InternalOrganScenario.IMMUNE_PLATE);
                    go(14);
                }
                case 14 -> {
                    install(mc, InternalOrganScenario.RETURN_COMPASS);
                    go(15);
                }
                case 15 -> {
                    install(mc, InternalOrganScenario.FEAR_ECHO);
                    go(17, 20);
                }
                case 17 -> server(mc, InternalOrganScenario::assemblyChecks, 18);
                case 18 -> server(mc, InternalOrganScenario::dangerLow, 19);
                case 19 -> server(mc, InternalOrganScenario::dangerNearRead, 20);
                case 20 -> server(mc, InternalOrganScenario::dangerFarPrep, 21);
                case 21 -> server(mc, InternalOrganScenario::dangerFarRead, 22);
                case 22 -> server(mc, InternalOrganScenario::immuneWindowActive, 24, 10);
                case 24 -> server(mc, InternalOrganScenario::immuneWindowActiveRead, 25);
                case 25 -> server(mc, InternalOrganScenario::immuneWindowInactive, 27, 10);
                case 27 -> server(mc, InternalOrganScenario::immuneWindowInactiveRead, 28);
                case 28 -> server(mc, InternalOrganScenario::anchorNourish, 30, 25);
                case 30 -> server(mc, InternalOrganScenario::anchorNourishRead, 32, 100);
                case 32 -> server(mc, InternalOrganScenario::anchorReliefRead, 33);
                case 33 -> server(mc, InternalOrganScenario::anchorStone, 35, 25);
                case 35 -> server(mc, InternalOrganScenario::anchorStoneRead, 37, 100);
                case 37 -> server(mc, InternalOrganScenario::anchorReliefStoneRead, 38);
                case 38 -> server(mc, InternalOrganScenario::fearEchoStone, 39);
                case 39 -> go(40, 5);
                case 40 -> server(mc, InternalOrganScenario::fearEchoStoneRead, 41);
                case 41 -> server(mc, InternalOrganScenario::fearEchoRooted, 42);
                case 42 -> go(43, 25);
                case 43 -> server(mc, InternalOrganScenario::fearEchoRootedRead, 44);
                case 44 -> {
                    if (shot == 0) {
                        shot = 1;
                        AutoShotSupport.grab(mc, PREFIX, "internal_organs_rooted");
                    }
                    AutoShotSupport.complete(mc, PREFIX,
                            "隔离生存夹具：五件内腔器官经 C2S 安装链路真实制造（模板材料＋芯片实扣）、"
                                    + "装配占 INTERNAL 槽位；四器官各一条被动生效读数（血储备受击转储并自动回血、"
                                    + "刻痕免疫膜治理最高压力、返途罗盘心近／远危险记忆、地脉根网锚定减压）；"
                                    + "同化进基线走工坊真实按钮：代价实扣、槽位释放、规则仍生效、不可逆、NBT 往返保持；"
                                    + "environment_anchor 的第二条消费者（恐惧回声）以「危险 ± 锚定」的姿态读数锁定。"
                                    + "物资与场地为显式夹具，不代表自然采集；同化代价取保守值，不代表平衡结论。");
                    done = true;
                    mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知生理内腔阶段 " + phase);
            }
        } catch (Throwable failure) {
            fail(mc, failure.toString());
        }
    }

    private static void install(Minecraft mc, String name) {
        PacketDistributor.sendToServer(ModificationActionPacket.install(InternalOrganScenario.id(name)));
    }

    private static void click(Minecraft mc, int[] at) {
        if (mc.screen == null) throw new IllegalStateException("当前没有界面可点");
        mc.screen.mouseClicked(at[0], at[1], 0);
        mc.screen.mouseReleased(at[0], at[1], 0);
    }

    private static WorkshopPanel panel(Minecraft mc) {
        if (mc.screen instanceof ArsenalTerminalScreen terminal
                && terminal.activePanel() instanceof WorkshopPanel panel) {
            return panel;
        }
        throw new IllegalStateException("工坊面板不在前台");
    }

    private static int clientInstalled(Minecraft mc) {
        return mc.player == null ? -1
                : mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().size();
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
        AutoShotSupport.grab(mc, PREFIX, "internal_organs_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }
}
