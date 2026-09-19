package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.RealmScreen;
import com.arsenalgraft.realm.RealmPortalBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

import static com.arsenalgraft.client.RealmEndScenario.*;

/** 末地研究与付款、透视门、屠龙、外岛、复活读档和原版出口的真实客户端闭环。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmEndAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmEndShot");
    private static boolean requested, reopening, done;
    private static int ticks, began, next;
    private static volatile int phase;
    private static int strikeAttempts;
    private static int selectedPhase = -1, readyPhase = -1, readyAt;
    private static CompletableFuture<String> pending;
    private static final java.util.Map<String, Integer> shots = new java.util.HashMap<>();

    private RealmEndAutoShot() {}

    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (ENABLED && RealmPortalBridge.available()) RealmPortalVisualProbe.rendered(event);
    }

    @SubscribeEvent public static void loaded(net.neoforged.neoforge.event.level.LevelEvent.Load event) {
        if (ENABLED && phase == 57 && event.getLevel() instanceof com.arsenalgraft.realm.RealmServerLevel level
                && level.dimension().equals(endKey)) require("respawn_loaded_from_disk",
                level.getDragonFight().saveData().isRespawning(), "实体加载前，实际磁盘数据已经恢复复活标记");
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        var mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 55000 || ticks - began > 6000) throw new IllegalStateException("末地生态验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc) || RealmPortalVisualProbe.dismissIntro(mc)) return;
                if ((reopening || !requested) && mc.getSingleplayerServer() == null && mc.screen instanceof TitleScreen && ticks >= next) {
                    requested = true; reopening = false; AutoShotSupport.configureGuiScale(mc);
                    mc.createWorldOpenFlows().openWorld("realm-fabrication", () -> fail(mc, "原样家园存档未能打开"));
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("末地生态验收意外死亡");
            steer(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if ("VERIFY_MISSING".equals(result)) { go(78, 10); return; }
                if (result != null) throw new IllegalStateException(result);
                if (phase == 54 && crystalIndex < 4) go(52);
                else go(phase + 1, phase == 17 ? 2 : 15);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.pauseOnLostFocus = false; mc.options.renderDistance().set(6); mc.options.broadcastOptions();
                    run(mc);
                }
                case 1, 28 -> { menu(mc); if (click(mc, "sources")) go(phase + 1); }
                case 2 -> {
                    if (select(mc, row -> row.getString("Source").equals(Level.END.location().toString())) && ready(mc, "research")) {
                        shot(mc, "end_research"); click(mc, "research"); go(3);
                    }
                }
                case 4, 29 -> {
                    if (select(mc, row -> row.getString("Source").equals(Level.END.location().toString())) && ready(mc, "manifest")) {
                        shot(mc, "end_quote_" + (phase == 4 ? "first" : "second")); click(mc, "manifest"); go(phase + 1);
                    }
                }
                case 6, 31 -> { if (click(mc, "worlds")) go(phase + 1); }
                case 7, 32, 40, 67 -> {
                    UUID id = phase == 32 ? secondId : phase == 67 ? netherId : endId;
                    menu(mc);
                    if (!ClientRealmState.get().getString("View").equals("worlds")) { click(mc, "worlds"); return; }
                    if (select(mc, row -> row.hasUUID("Id") && row.getUUID("Id").equals(id)) && click(mc, "open")) {
                        mc.setScreen(null); go(phase + 1);
                    }
                }
                case 9, 34, 42, 69 -> {
                    ConquestSurvivalPilot.look(mc, gateOrigin.add(0, 2, 0));
                    if (RealmPortalBridge.available() && !RealmPortalVisualProbe.ready(gateTo,
                            BlockPos.containing(gateDestination).below(), gateFloor)) return;
                    require("portal_view_" + phase, true, RealmPortalBridge.available() ? RealmPortalVisualProbe.detail() : "普通过渡模式");
                    shot(mc, "end_gate_" + phase); go(phase + 1);
                }
                case 10, 35, 43, 70 -> {
                    if (mc.level.dimension().equals(gateTo) && mc.player.onGround()) {
                        require("walk_through_" + phase, true, "正常移动输入穿过实际界门并抵达目标地面");
                        go(phase == 70 ? 80 : phase + 1, phase == 70 ? 50 : 20);
                    }
                }
                case 13 -> { lookDragon(mc); shot(mc, "end_first_dragon"); go(14); }
                case 15, 56, 62 -> {
                    if (phase == 56) shot(mc, "end_respawn_before_restart");
                    ConquestPlayerPilot.release(mc); reopening = true; go(phase + 1, 30);
                    mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case 17 -> { lookDragon(mc); ConquestSurvivalPilot.select(mc, Items.NETHERITE_SWORD); run(mc); }
                case 18 -> {
                    EnderDragon dragon = dragon(mc);
                    if (dragon == null) return;
                    if (mc.player.getEyePosition().distanceTo(dragon.head.getBoundingBox().getCenter()) > 3.5) {
                        if (++strikeAttempts > 5) throw new IllegalStateException("龙头尚未进入实际近战距离");
                        go(17, 2); return;
                    }
                    mc.gameMode.attack(mc.player, dragon.head); mc.player.swing(InteractionHand.MAIN_HAND);
                    go(19);
                }
                case 21 -> { lookDragon(mc); shot(mc, "end_dragon_dying"); go(22); }
                case 23 -> { ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(podium)); shot(mc, "end_first_victory"); go(24); }
                case 25, 75 -> {
                    if (mc.level.dimension().equals(homeKey)) { ConquestPlayerPilot.release(mc); go(phase + 1); }
                }
                case 37 -> { lookDragon(mc); shot(mc, "end_second_world_dragon"); go(38); }
                case 38, 65 -> { menu(mc); if (click(mc, "escape")) { mc.setScreen(null); go(phase + 1); } }
                case 45 -> { aimGateway(mc, gateway); go(46, 30); }
                case 46, 50 -> {
                    BlockPos target = phase == 46 ? gateway : outerGateway;
                    aimGateway(mc, target); shot(mc, phase == 46 ? "end_outer_gateway" : "end_return_gateway");
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND); go(phase + 1);
                }
                case 48 -> {
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(outerGround));
                    if (RealmPortalBridge.available() && !RealmPortalVisualProbe.landscapeReady(endKey, outerGround)) return;
                    shot(mc, "end_outer_islands"); go(49);
                }
                case 53 -> {
                    ConquestSurvivalPilot.select(mc, Items.END_CRYSTAL);
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(crystalBase).add(0, 0.5, 0));
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(
                            Vec3.atCenterOf(crystalBase).add(0, 0.5, 0), Direction.UP, crystalBase, false));
                    go(54, 5);
                }
                case 58 -> { ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(podium).add(0, 8, 0)); shot(mc, "end_respawn_restored"); go(59); }
                case 60 -> { lookDragon(mc); shot(mc, "end_respawned_dragon"); go(61); }
                case 64 -> { lookDragon(mc); shot(mc, "end_dragon_restored_again"); go(65); }
                case 72 -> {
                    ConquestSurvivalPilot.select(mc, Items.FLINT_AND_STEEL);
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(netherPortal.below()).add(0, 0.5, 0));
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(
                            Vec3.atCenterOf(netherPortal.below()).add(0, 0.5, 0), Direction.UP, netherPortal.below(), false));
                    go(73);
                }
                case 74 -> { ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(netherPortal).add(0, 1, 0)); shot(mc, "end_nether_return_portal"); go(75); }
                case 77 -> {
                    if (!(mc.screen instanceof RealmScreen)) { menu(mc); next = ticks + 30; return; }
                    menu(mc); shot(mc, "end_final_worlds");
                    AutoShotSupport.complete(mc, PREFIX, "正式末地研究和两次独立付款、真实透视步行穿门、龙战保存隔离、客户端普通攻击屠龙、"
                            + "中央出口及实体回程、末影珍珠外岛往返、四水晶复活中重开、再次重开、下界原版框架点燃与返回。"
                            + "观察站位、屠龙攻击属性、工具、材料及恢复快照／缺晶故障注入为明确夹具，不替代自然成长、镇守或有限经济。");
                    done = true; mc.stop();
                }
                case 79 -> { shot(mc, "end_missing_crystals_exit"); go(52); }
                case 80 -> { shot(mc, "end_nether_safe_arrival"); go(71); }
                default -> run(mc);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void run(Minecraft mc) {
        int current = phase; pending = AutoShotSupport.runOnServer(mc, player -> step(player, current));
    }
    private static void steer(Minecraft mc) {
        Vec3 target = null;
        if ((phase == 10 || phase == 35 || phase == 43 || phase == 70) && mc.level.dimension().equals(gateFrom))
            target = gateOrigin.subtract(Vec3.atLowerCornerOf(gateNormal.getNormal()).scale(2));
        if (phase == 25 && mc.level.dimension().equals(endKey)) target = Vec3.atCenterOf(podium.west());
        if (phase == 75 && mc.level.dimension().equals(netherKey)) target = Vec3.atBottomCenterOf(netherPortal);
        if (target != null) {
            if (mc.screen != null) mc.setScreen(null);
            mc.mouseHandler.grabMouse(); ConquestSurvivalPilot.move(mc, target);
        } else ConquestPlayerPilot.release(mc);
        if (phase == 13 || phase == 17 || phase == 18 || phase == 21 || phase == 37 || phase == 60 || phase == 64) lookDragon(mc);
        if (phase == 23) ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(podium));
        if (phase == 50) aimGateway(mc, outerGateway);
        if (phase == 48) ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(outerGround));
        if (phase == 56 || phase == 58 || phase == 79) ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(podium).add(0, 8, 0));
        if (phase == 74) ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(netherPortal).add(0, 1, 0));
    }
    private static EnderDragon dragon(Minecraft mc) {
        for (var entity : mc.level.entitiesForRendering()) if (entity instanceof EnderDragon dragon) return dragon;
        return null;
    }
    private static void lookDragon(Minecraft mc) {
        var dragon = dragon(mc); if (dragon != null) ConquestSurvivalPilot.look(mc, dragon.head.position());
    }
    private static void aimGateway(Minecraft mc, BlockPos gateway) {
        ConquestSurvivalPilot.select(mc, Items.ENDER_PEARL); ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(gateway));
    }
    private static void menu(Minecraft mc) { if (!(mc.screen instanceof RealmScreen)) mc.setScreen(new RealmScreen(null)); }
    private static boolean select(Minecraft mc, Predicate<CompoundTag> predicate) {
        if (!(mc.screen instanceof RealmScreen)) return false;
        var rows = ClientRealmState.get().getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) if (predicate.test(rows.getCompound(i))) {
            if (selectedPhase == phase) return true;
            int left = (mc.screen.width - Math.min(480, mc.screen.width - 16)) / 2;
            int top = (mc.screen.height - Math.min(280, mc.screen.height - 16)) / 2;
            mc.screen.mouseClicked(left + 30, top + 64 + i * 28, 0);
            mc.screen.mouseReleased(left + 30, top + 64 + i * 28, 0); selectedPhase = phase; return false;
        }
        return false;
    }
    private static Button button(Minecraft mc, String key) {
        String label = RealmScreen.text(key).getString();
        if (mc.screen != null) for (var child : mc.screen.children()) if (child instanceof Button button
                && button.visible && button.getMessage().getString().equals(label)) return button;
        throw new IllegalStateException("缺少正式按钮 " + label);
    }
    private static boolean ready(Minecraft mc, String key) {
        if (!button(mc, key).active) { readyPhase = -1; return false; }
        if (readyPhase != phase) { readyPhase = phase; readyAt = ticks + 5; return false; }
        return ticks >= readyAt;
    }
    private static boolean click(Minecraft mc, String key) {
        var button = button(mc, key); if (!button.active) return false;
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        mc.screen.mouseClicked(x, y, 0); if (mc.screen != null) mc.screen.mouseReleased(x, y, 0); return true;
    }
    private static void go(int value) { go(value, 20); }
    private static void go(int value, int delay) {
        phase = value; began = ticks; next = ticks + delay; ArsenalGraft.LOGGER.info("[realmEndShot] phase={}", value);
    }
    private static void shot(Minecraft mc, String name) {
        int number = shots.merge(name, 1, Integer::sum); if (number > 1) name += "_" + number;
        if (mc.screen instanceof RealmScreen) for (var child : mc.screen.children()) if (child instanceof Button button && button.visible)
            require("layout_" + name + "_" + button.getMessage().getString(), button.getX() >= 0 && button.getY() >= 0
                    && button.getX() + button.getWidth() <= mc.screen.width && button.getY() + button.getHeight() <= mc.screen.height
                    && mc.font.width(button.getMessage()) <= button.getWidth() - 6, "实际界面按钮和文字位于可用范围");
        AutoShotSupport.grab(mc, PREFIX, name);
    }
    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "end_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
