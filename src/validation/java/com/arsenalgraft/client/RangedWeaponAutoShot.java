package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.entity.GuidedMissileEntity;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 用真实按键、机械臂菜单和客户端攻击驱动兵器闭环。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RangedWeaponAutoShot {
    static final String PREFIX = "rangedWeaponShot", WORLD = "ranged-weapons";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.rangedWeaponShot");
    private static boolean requested, done, reopening, flightCaptured;
    private static int ticks, phase, began, next, install, following;
    private static CompletableFuture<String> pending;

    private RangedWeaponAutoShot() {}

    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (ENABLED && !event.getLevel().isClientSide && event.getEntity() instanceof GuidedMissileEntity missile)
            RangedWeaponScenario.MISSILES.put(missile.getUUID(), missile);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void damage(LivingIncomingDamageEvent event) {
        if (ENABLED && !event.getEntity().level().isClientSide && event.getEntity().getUUID().equals(RangedWeaponScenario.targetId)
                && event.getSource().is(ArsenalDamageTypes.KINETIC)) RangedWeaponScenario.DAMAGE.add(event.getAmount());
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 22000 || ticks - began > 2600) throw new IllegalStateException("机械武装超时，阶段 " + phase + " 安装 " + install);
            if (mc.level == null || mc.player == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false; mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "机械世界重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("靶场玩家死亡");
            if (mc.options.keyAttack.isDown()) aim(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 2; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 2);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; AutoShotSupport.configureGuiScale(mc); mc.options.broadcastOptions();
                    server(mc, RangedWeaponScenario::setup, 1);
                }
                case 1 -> server(mc, player -> RangedWeaponScenario.fund(player, install), 2);
                case 2 -> { PacketDistributor.sendToServer(ModificationActionPacket.install(RangedWeaponScenario.id(RangedWeaponScenario.INSTALL[install]))); go(3, 12); }
                case 3 -> server(mc, player -> {
                    String result = RangedWeaponScenario.installed(player, install);
                    if (result == null) install++;
                    return result;
                }, install < RangedWeaponScenario.INSTALL.length - 1 ? 1 : 4);
                case 4 -> {
                    PacketDistributor.sendToServer(new OpenModificationConfigPacket(RangedWeaponScenario.MODS.get("mechanical_arm").toString()));
                    go(5, 12);
                }
                case 5 -> {
                    if (!(mc.player.containerMenu instanceof ModificationComponentMenu menu)) return;
                    if (menu.getSlot(0).getItem().is(Items.IRON_SWORD)) {
                        AutoShotSupport.grab(mc, PREFIX, "armament_arm_inventory"); mc.player.closeContainer(); go(6, 15); return;
                    }
                    for (int slot = menu.componentSlots(); slot < menu.slots.size(); slot++) if (menu.getSlot(slot).getItem().is(Items.IRON_SWORD)) {
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player); next = ticks + 10; return;
                    }
                }
                case 6 -> server(mc, RangedWeaponScenario::ready, 7);
                case 7 -> {
                    aim(mc); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    mc.player.getInventory().selected = 3;
                    mc.gui.getChat().clearMessages(false); go(42, 5);
                }
                case 42 -> { AutoShotSupport.grab(mc, PREFIX, "armament_deployed"); fire(mc, true); go(8, 2); }
                case 8 -> server(mc, RangedWeaponScenario::beam, 9);
                case 9 -> { AutoShotSupport.grab(mc, PREFIX, "armament_beam_third"); mc.options.setCameraType(CameraType.FIRST_PERSON); go(10, 2); }
                case 10 -> { AutoShotSupport.grab(mc, PREFIX, "armament_beam_first"); go(11, 1); }
                case 11 -> {
                    var missile = mc.level.getEntitiesOfClass(GuidedMissileEntity.class, mc.player.getBoundingBox().inflate(5)).stream()
                            .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(mc.player))).orElse(null);
                    if (missile == null) return;
                    if (missile.distanceToSqr(mc.player) > 9) throw new IllegalStateException("首次导弹已离开近身拦截距离");
                    RangedWeaponScenario.intercepted = missile.getUUID();
                    ConquestSurvivalPilot.look(mc, missile.getBoundingBox().getCenter());
                    mc.gameMode.attack(mc.player, missile); mc.player.swing(InteractionHand.MAIN_HAND);
                    fire(mc, false); aim(mc); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); go(12, 2);
                }
                case 12 -> {
                    if (!flightCaptured) { AutoShotSupport.grab(mc, PREFIX, "armament_missile_volley"); flightCaptured = true; }
                    server(mc, RangedWeaponScenario::missilesLanded, 13);
                }
                case 13 -> go(14, 24);
                case 14 -> server(mc, player -> { RangedWeaponScenario.quiet(player, "release_stops_fire"); return RangedWeaponScenario.wall(player, true); }, 15);
                case 15 -> { fire(mc, true); go(16, 55); }
                case 16 -> {
                    AutoShotSupport.grab(mc, PREFIX, "armament_wall"); fire(mc, false);
                    server(mc, RangedWeaponScenario::wallBlocked, 17);
                }
                case 17 -> server(mc, RangedWeaponScenario::friend, 18);
                case 18 -> { fire(mc, true); go(19, 45); }
                case 19 -> {
                    AutoShotSupport.grab(mc, PREFIX, "armament_friend"); fire(mc, false);
                    server(mc, RangedWeaponScenario::friendBlocked, 20);
                }
                case 20 -> { toggle("cooling_module"); fire(mc, true); go(21, 10); }
                case 21 -> server(mc, RangedWeaponScenario::overheat, 22);
                case 22 -> { AutoShotSupport.grab(mc, PREFIX, "armament_overheated"); go(23, 15); }
                case 23 -> server(mc, player -> RangedWeaponScenario.quiet(player, "overheat_stops_damage"), 24);
                case 24 -> { fire(mc, false); toggle("cooling_module"); go(25, 12); }
                case 25 -> server(mc, RangedWeaponScenario::cooled, 26);
                case 26 -> { toggle("aether_phase_engine"); toggle("arc_capacitor_bank"); fire(mc, true); go(27, 30); }
                case 27 -> server(mc, RangedWeaponScenario::powerEmpty, 28);
                case 28 -> { AutoShotSupport.grab(mc, PREFIX, "armament_no_power"); go(29, 20); }
                case 29 -> server(mc, player -> RangedWeaponScenario.quiet(player, "no_free_fire"), 30);
                case 30 -> {
                    fire(mc, false); toggle("aether_phase_engine"); toggle("arc_capacitor_bank");
                    server(mc, RangedWeaponScenario::fundUpgrade, 31);
                }
                case 31 -> { PacketDistributor.sendToServer(ModificationActionPacket.upgrade(RangedWeaponScenario.MODS.get("focused_beam_cannon").toString())); go(32, 12); }
                case 32 -> server(mc, RangedWeaponScenario::upgraded, 33);
                case 33 -> { fire(mc, true); go(34, 12); }
                case 34 -> server(mc, RangedWeaponScenario::upgradedHit, 35);
                case 35 -> {
                    mc.player.getInventory().selected = 0;
                    aim(mc);
                    if (!mc.player.canInteractWithEntity(target(mc), 0) || mc.player.getAttackStrengthScale(0.5f) < 0.99f) return;
                    mc.gameMode.attack(mc.player, target(mc)); mc.player.swing(InteractionHand.MAIN_HAND); go(36, 6);
                }
                case 36 -> server(mc, RangedWeaponScenario::armHit, 37);
                case 37 -> { fire(mc, true); go(38, 12); }
                case 38 -> server(mc, RangedWeaponScenario::saveReady, 39);
                case 39 -> {
                    fire(mc, false); AutoShotSupport.grab(mc, PREFIX, "armament_before_save");
                    go(40, 2); reopening = true; mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case 40 -> server(mc, RangedWeaponScenario::reopened, 41);
                case 41 -> {
                    if (mc.screen != null) return;
                    go(43, 20);
                }
                case 43 -> {
                    AutoShotSupport.grab(mc, PREFIX, "armament_restored");
                    AutoShotSupport.complete(mc, PREFIX, "隔离生存靶场：正式制造／升级付款，机械手实物装载和近战，真实攻击键驱动束流与导弹，"
                            + "导弹近身拦截、弹药消耗、飞行命中，墙体／队友遮挡，停火／过热／断能及冷却恢复，实例／弹药／武器磨损／冷却保存重开。"
                            + "材料、固定靶和位置为显式夹具；本轮不替代自然成长和双客户端验收。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知机械阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void fire(Minecraft mc, boolean held) { if (held) { mc.mouseHandler.grabMouse(); aim(mc); } mc.options.keyAttack.setDown(held); }
    private static void aim(Minecraft mc) { Entity target = target(mc); if (target != null) ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter()); }
    private static Entity target(Minecraft mc) { for (var entity : mc.level.entitiesForRendering()) if (entity.getUUID().equals(RangedWeaponScenario.targetId)) return entity; return null; }
    private static void toggle(String template) { PacketDistributor.sendToServer(ModificationActionPacket.toggle(RangedWeaponScenario.MODS.get(template).toString())); }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int nextPhase) { following = nextPhase; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(int value, int delay) { phase = value; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "armament_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
