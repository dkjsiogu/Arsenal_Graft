package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.RealmScreen;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.entity.RealmGateEntity;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.realm.RealmPortalBridge;
import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.rift.conquest.ConquestDimensions;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.arsenalgraft.client.RealmFabricationScenario.*;

/** J 终端、造界报价、真实门步行、材料研究、建筑与关闭重开的完整玩家入口。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmFabricationAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmFabricationShot");
    private static final String WORLD = "realm-fabrication";
    private static boolean requested, reopening, done;
    private static int ticks, phase, began, next, following;
    private static CompletableFuture<String> pending, churnFuture;
    private static int churnStart;
    private static final Set<UUID> windups = new HashSet<>();

    private RealmFabricationAutoShot() {}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        var mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000 || ticks - began > 2400) throw new IllegalStateException("造界验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false; mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "造界世界重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.configureGuiScale(mc); AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("造界验收意外死亡");
            steer(mc); windup(mc);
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
                    server(mc, RealmFabricationScenario::setup, 1);
                }
                case 1 -> {
                    if (mc.screen != null) mc.setScreen(null);
                    KeyMapping.click(ArsenalKeyBindings.OPEN_MODIFICATIONS.getKey()); go(2);
                }
                case 2 -> {
                    if (!(mc.screen instanceof ArsenalTerminalScreen)) return;
                    require("j_terminal", true, "正常 J 键打开改造终端");
                    int tabWidth = RiftPanelLayout.tabWidth(ArsenalTerminalScreen.Tab.values().length);
                    int x = RiftPanelLayout.contentX((mc.screen.width - RiftPanelLayout.TERMINAL_W) / 2)
                            + ArsenalTerminalScreen.Tab.RIFT.ordinal() * tabWidth + tabWidth / 2;
                    int y = (mc.screen.height - RiftPanelLayout.TERMINAL_H) / 2 + RiftPanelLayout.TAB_BAR_Y_OFFSET + 5;
                    require("rift_tab_clicked", mc.screen.mouseClicked(x, y, 0), "真实终端标签点击区域接受输入");
                    mc.screen.mouseReleased(x, y, 0); go(3);
                }
                case 3 -> { if (clickKey(mc, "entry")) go(4); }
                case 4 -> {
                    if (!(mc.screen instanceof RealmScreen) || ClientRealmState.get().isEmpty()) return;
                    require("home_locked_ui", !buttonKey(mc, "create_home").active, "首次镇守之前家园按钮明确不可用");
                    shot(mc, "realm_locked"); raw(Action.REALM_HOME, null, "", UUID.randomUUID()); go(5);
                }
                case 5 -> server(mc, RealmFabricationScenario::qualify, 6);
                case 6 -> {
                    if (!ClientRealmState.get().getBoolean("Unlocked")) return;
                    require("source_cache_after_graft_sync", !com.arsenalgraft.client.rift.ClientConquestState.sources().isEmpty(),
                            "身体同步后维度来源目录没有被误清空");
                    require("home_unfunded_ui", !buttonKey(mc, "create_home").active, "已有资格但材料不足时按钮不可用");
                    shot(mc, "realm_home_unfunded"); raw(Action.REALM_HOME, null, "", UUID.randomUUID()); go(7);
                }
                case 7 -> server(mc, RealmFabricationScenario::homeFunds, 8);
                case 8 -> {
                    if (!buttonKey(mc, "create_home").active) return;
                    shot(mc, "realm_home_quote"); if (clickKey(mc, "create_home")) go(9);
                }
                case 9 -> server(mc, player -> created(player, RealmRecord.Kind.HOME, Level.OVERWORLD.location()), 10);
                case 10 -> { raw(Action.REALM_HOME, null, "", homeOrder); go(11); }
                case 11 -> server(mc, RealmFabricationScenario::repeatedHome, 12);
                case 12 -> { if (clickKey(mc, "home")) go(13); }
                case 13, 26, 39, 53 -> {
                    if (mc.screen != null) mc.setScreen(null);
                    server(mc, RealmFabricationScenario::gate, phase + 1);
                }
                case 14, 27, 40, 54 -> {
                    ConquestSurvivalPilot.look(mc, origin.add(0, 2, 0));
                    if (!RealmSandboxProbe.ready(to)) return;
                    if (RealmSandboxProbe.coverage(to) < 0.6 && ticks - began < 200) return;
                    require("sandbox_view_" + phase, RealmSandboxProbe.cells(to) > 0, RealmSandboxProbe.detail(to));
                    shot(mc, "realm_gate_" + phase); go(phase == 54 ? 541 : phase + 1);
                }
                case 541 -> {
                    if (churnStart == 0) {
                        churnStart = ticks;
                        churnFuture = AutoShotSupport.runOnServer(mc, RealmFabricationScenario::churn);
                        return;
                    }
                    if (churnFuture != null) {
                        if (!churnFuture.isDone()) return;
                        String failure = churnFuture.join(); churnFuture = null;
                        if (failure != null) throw new IllegalStateException(failure);
                        return;
                    }
                    if (RealmFabricationScenario.churnCellOnClient() != RealmFabricationScenario.churnBeforeValue()) {
                        require("sandbox_fresh_2s", ticks - churnStart <= 40,
                                "门这一侧挖掉界域地表后，客户端沙盘在 " + (ticks - churnStart) + " 刻内更新（上限 40 刻）");
                        go(542);
                        return;
                    }
                    if (ticks - churnStart > 40) throw new IllegalStateException("沙盘新鲜度超时：挖掉方块后 40 刻内客户端沙盘没有变化");
                }
                case 542 -> { shot(mc, "realm_gate_after_churn"); go(55); }
                case 15, 28, 41, 55 -> server(mc, player -> entered(player, true), phase + 1);
                case 16 -> { shot(mc, "realm_first_home"); menu(mc); go(17); }
                case 17 -> { if (clickKey(mc, "close_gate")) go(18); }
                case 18 -> {
                    mc.setScreen(null); ConquestSurvivalPilot.select(mc, Items.GOLD_BLOCK);
                    ConquestSurvivalPilot.look(mc, Vec3.atBottomCenterOf(GOLD)); go(19);
                }
                case 19 -> {
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(
                            Vec3.atBottomCenterOf(GOLD), Direction.UP, GOLD.below(), false));
                    go(191);
                }
                case 191 -> server(mc, RealmFabricationScenario::goldPlaced, 20);
                case 20 -> server(mc, player -> fund(player, ConquestDimensions.get(Level.OVERWORLD.location()).seedCost()), 21);
                case 21 -> { menu(mc); if (clickKey(mc, "sources")) go(22); }
                case 22 -> {
                    if (!select(mc, row -> row.getString("Source").equals(Level.OVERWORLD.location().toString()))) return;
                    shot(mc, "realm_overworld_quote"); if (clickKey(mc, "manifest")) go(23);
                }
                case 23 -> server(mc, player -> created(player, RealmRecord.Kind.MANIFESTATION, Level.OVERWORLD.location()), 24);
                case 24, 37 -> { if (clickKey(mc, "worlds")) go(phase + 1); }
                case 25, 38 -> {
                    UUID selected = phase == 25 ? earthId : netherId;
                    if (select(mc, row -> row.hasUUID("Id") && row.getUUID("Id").equals(selected)) && clickKey(mc, "open")) go(phase + 1);
                }
                case 29 -> {
                    shot(mc, "realm_inside_overworld");
                    require("sandbox_back_snapshot", RealmSandboxProbe.cached(from), "界域一侧收到源世界入口那片的沙盘快照");
                    RealmSandboxProbe.forget();
                    ConquestSurvivalPilot.look(mc, destination.add(0, 2.5, 0));
                    go(291);
                }
                case 291 -> {
                    if (ticks - began < 20) return;
                    if (!RealmSandboxProbe.ready(from) && ticks - began < 80) return;
                    require("sandbox_back_view", RealmSandboxProbe.cells(from) > 0, RealmSandboxProbe.detail(from));
                    shot(mc, "realm_gate_back"); go(30);
                }
                case 30, 43 -> server(mc, player -> entered(player, false), phase + 1);
                case 31 -> server(mc, RealmFabricationScenario::prepareResearch, 32);
                case 32 -> { menu(mc); if (clickKey(mc, "sources")) go(33); }
                case 33 -> {
                    if (!select(mc, row -> row.getString("Source").equals(Level.NETHER.location().toString()))) return;
                    if (clickKey(mc, "research")) go(34);
                }
                case 34 -> server(mc, RealmFabricationScenario::researched, 35);
                case 35 -> server(mc, player -> fund(player, ConquestDimensions.get(Level.NETHER.location()).seedCost()), 36);
                case 36 -> {
                    if (!buttonKey(mc, "manifest").active) return;
                    shot(mc, "realm_nether_quote");
                    if (clickKey(mc, "manifest")) go(361);
                }
                case 361 -> server(mc, player -> created(player, RealmRecord.Kind.MANIFESTATION, Level.NETHER.location()), 37);
                case 42 -> { shot(mc, "realm_inside_nether"); go(43); }
                case 44 -> { menu(mc); go(45); }
                case 45 -> { if (clickKey(mc, "close_gate")) go(46); }
                case 46 -> server(mc, player -> sleeping(player, false), 47);
                case 47 -> {
                    shot(mc, "realm_worlds_sleeping");
                    server(mc, RealmFabricationScenario::beforeRecall, 48);
                }
                case 48 -> { if (clickKey(mc, "escape")) go(49); }
                case 49 -> server(mc, player -> {
                    String result = recalled(player); return result == null ? sleeping(player, true) : result;
                }, 50);
                case 50 -> {
                    shot(mc, "realm_returned_native"); reopening = true; go(51); next = ticks + 40;
                    mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case 51 -> server(mc, RealmFabricationScenario::reopened, 52);
                case 52 -> { mc.setScreen(null); ConquestSurvivalPilot.look(mc, nativeGate); go(520); }
                case 520 -> { menu(mc); go(521); }
                case 521 -> {
                    if (ClientRealmState.get().hasUUID("Home") && clickKey(mc, "home")) go(53);
                }
                case 56 -> server(mc, RealmFabricationScenario::restoredHome, 57);
                case 57 -> {
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(GOLD)); go(571);
                }
                case 571 -> {
                    shot(mc, "realm_restored_home");
                    menu(mc); go(58);
                }
                case 58 -> {
                    shot(mc, "realm_records_restored");
                    require("forming_frame_seen", !windups.isEmpty(), "准备过程中已取得实际改造轮廓画面");
                    AutoShotSupport.complete(mc, PREFIX, "自然地形选址，J终端与正式分页按钮；资格／缺料拒绝、账户付款、订单重发、"
                            + "印记研究、主世界／下界独立幻化、真实双向步行穿门、家园实物建设、门关闭与世界休眠、"
                            + "持续撤返、原生世界地形／进度不变、关闭重开与同身份重访。资格与费用材料是显式夹具；"
                            + "世界编辑、多人权限、有限经济与替代献祭另行验收。门外视图为本模组界域沙盘。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知造界阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void menu(Minecraft mc) { if (!(mc.screen instanceof RealmScreen)) mc.setScreen(new RealmScreen(null)); }
    private static void steer(Minecraft mc) {
        boolean forward = phase == 15 || phase == 28 || phase == 41 || phase == 55;
        boolean reverse = phase == 30 || phase == 43;
        if ((forward || reverse) && mc.level.dimension().equals(forward ? from : to)) {
            if (mc.screen != null) mc.setScreen(null);
            mc.mouseHandler.grabMouse();
            for (var entity : mc.level.entitiesForRendering()) if (entity instanceof RealmGateEntity gate
                    && gate.visibleTo(mc.player.getUUID()) && gate.ready()) {
                mc.gameMode.interact(mc.player, gate, InteractionHand.MAIN_HAND); break;
            }
        } else ConquestPlayerPilot.release(mc);
    }
    private static void windup(Minecraft mc) {
        if (!(phase == 13 || phase == 26 || phase == 39 || phase == 53) || origin == null || gateReady || frame == null) return;
        ConquestSurvivalPilot.look(mc, origin.add(0, 2, 0));
        for (var entity : mc.level.entitiesForRendering()) if (entity instanceof RealmGateEntity gate
                && gate.getUUID().equals(frame) && gate.progress() >= 20 && !gate.ready() && windups.add(frame)) {
            shot(mc, "realm_forming_" + phase); break;
        }
    }
    private static boolean select(Minecraft mc, Predicate<CompoundTag> predicate) {
        if (!(mc.screen instanceof RealmScreen)) return false;
        var rows = ClientRealmState.get().getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) if (predicate.test(rows.getCompound(i))) {
            int left = (mc.screen.width - Math.min(480, mc.screen.width - 16)) / 2;
            int top = (mc.screen.height - Math.min(280, mc.screen.height - 16)) / 2;
            mc.screen.mouseClicked(left + 30, top + 64 + i * 28, 0);
            mc.screen.mouseReleased(left + 30, top + 64 + i * 28, 0); return true;
        }
        return false;
    }
    private static Button buttonKey(Minecraft mc, String key) { return button(mc, RealmScreen.text(key).getString()); }
    private static Button button(Minecraft mc, String label) {
        if (mc.screen != null) for (var child : mc.screen.children()) if (child instanceof Button button
                && button.visible && button.getMessage().getString().equals(label)) return button;
        throw new IllegalStateException("缺少正式按钮 " + label);
    }
    private static boolean clickKey(Minecraft mc, String key) { return click(mc, RealmScreen.text(key).getString()); }
    private static boolean click(Minecraft mc, String label) {
        Button button = button(mc, label);
        if (!button.active) return false;
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        mc.screen.mouseClicked(x, y, 0); if (mc.screen != null) mc.screen.mouseReleased(x, y, 0);
        return true;
    }
    private static void raw(Action action, UUID target, String key, UUID order) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, target == null ? new UUID(0, 0) : target, key, 0, order));
    }
    private static void shot(Minecraft mc, String name) {
        if (mc.screen instanceof RealmScreen) for (var child : mc.screen.children()) if (child instanceof Button button && button.visible)
            require("layout_" + name + "_" + button.getMessage().getString(), button.getX() >= 0 && button.getY() >= 0
                    && button.getX() + button.getWidth() <= mc.screen.width && button.getY() + button.getHeight() <= mc.screen.height
                    && mc.font.width(button.getMessage()) <= button.getWidth() - 6, "按钮及其完整文字位于当前缩放的可用范围");
        AutoShotSupport.grab(mc, PREFIX, name);
    }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int nextPhase) {
        following = nextPhase; pending = AutoShotSupport.runOnServer(mc, action);
    }
    private static void go(int value) { phase = value; began = ticks; next = ticks + 20; ArsenalGraft.LOGGER.info("[realmFabricationShot] phase={}", value); }
    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "realm_fabrication_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
