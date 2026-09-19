package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static com.arsenalgraft.client.GeneticScenario.*;

/** 正常攻击、双击跳跃、移动与进食输入完成基因身体的实机闭环。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class GeneticAutoShot {
    static final String PREFIX = "geneticShot", WORLD = "genetic-ascension";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.geneticShot");
    private enum Step {
        SETUP, FUND, INSTALLING, INSTALLED, READY, PUNCH, PUNCHED, SWORD, SWORD_HIT, SPRINT, SPRINT_HIT, SHOCKED,
        INJURE, INJURED_HEAL, RECOVERY_WINDOW, RESTED_HEAL, UPGRADE_FUND, UPGRADING, UPGRADED,
        UPGRADED_READY, UPGRADED_ATTACK, UPGRADED_HIT, FIRST_TAKEOFF, AIRBORNE, ACCELERATE, ACCELERATED, TURN, TURNED,
        HOVER, HOVERED, COLLISION_SETUP, COLLIDE, COLLIDED, COLLISION_PHOTO, WALL_SETUP, WALL_FLIGHT, WALL_HIT,
        CEILING_FLIGHT, CEILING_HIT, LANDING_START, LANDED, FATIGUE_TAKEOFF, FATIGUE, FATIGUED,
        HUNGER, HUNGRY, EAT, ATE, RECOVER, DISABLE, DISABLED, STOW, STOWED, EQUIP, EQUIPPED, ENABLE,
        DEATH_TAKEOFF, KILL, DEAD, RESPAWN, RESPAWNED, SAVE_TAKEOFF, SAVE_ACCELERATE, SAVE_READY, SAVE, REOPENED, FINISH,
        JUMP_FIRST, JUMP_RELEASE, JUMP_SECOND, JUMP_END, RISE
    }
    private static Step step = Step.SETUP, following, afterJump;
    private static boolean requested, done, reopening, rising;
    private static int ticks, began, next, install, upgrade, restoredFrames;
    private static CompletableFuture<String> pending;

    private GeneticAutoShot() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void attackObserved(AttackEntityEvent event) {
        if (!ENABLED || !(event.getEntity() instanceof ServerPlayer player)) return;
        var gene = com.arsenalgraft.body.genetic.GeneticRuntime.component(player, com.arsenalgraft.component.impl.GeneticComponent.Kind.MUSCLE);
        ArsenalGraft.LOGGER.info("[geneticShot] attack step={} strength={} item={} food={} geneReady={} target={}",
                step, player.getAttackStrengthScale(0.5f), player.getMainHandItem(), player.getFoodData().getFoodLevel(),
                gene != null && gene.ready(player.getFoodData().getFoodLevel()), event.getTarget().getUUID());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void damage(LivingIncomingDamageEvent event) {
        if (ENABLED && !event.getEntity().level().isClientSide && event.getEntity().getUUID().equals(targetId)
                && event.getSource().is(ArsenalDamageTypes.FLESH)) HITS.add(event.getAmount());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void playerTick(PlayerTickEvent.Post event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer player) GeneticFlightScenario.sample(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer player) GeneticFlightScenario.logout(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer player) GeneticFlightScenario.login(player);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 26000 || ticks - began > 2600) throw new IllegalStateException("基因验收超时，阶段 " + step);
            if (mc.level == null || mc.player == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false; mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "基因世界重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            GeneticFlightScenario.sampleClient(mc.player);
            if (!mc.player.isAlive() && step != Step.KILL && step != Step.DEAD && step != Step.RESPAWN && step != Step.RESPAWNED)
                throw new IllegalStateException("基因靶场意外死亡，阶段 " + step);
            if (step == Step.FATIGUE) {
                mc.player.setYRot((ticks % 120) * 3); mc.player.setXRot(0);
                mc.options.keyShift.setDown(false); mc.options.keyJump.setDown(false);
                mc.options.keyUp.setDown(true); mc.options.keySprint.setDown(true);
            }
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 2; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 2);
            }
            if (ticks < next) return;
            switch (step) {
                case SETUP -> {
                    mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; AutoShotSupport.configureGuiScale(mc); mc.options.broadcastOptions();
                    server(mc, GeneticScenario::setup, Step.FUND);
                }
                case FUND -> server(mc, player -> fund(player, INSTALL[install], 1), Step.INSTALLING);
                case INSTALLING -> { PacketDistributor.sendToServer(ModificationActionPacket.install(id(INSTALL[install]))); go(Step.INSTALLED, 10); }
                case INSTALLED -> server(mc, player -> {
                    String result = paid(player, INSTALL[install], 1); if (result == null) install++; return result;
                }, install < INSTALL.length - 1 ? Step.FUND : Step.READY);
                case READY -> server(mc, GeneticScenario::ready, Step.PUNCH);
                case PUNCH -> { if (attack(mc, 3)) go(Step.PUNCHED, 3); }
                case PUNCHED -> { shot(mc, "genetic_punch"); server(mc, GeneticScenario::punch, Step.SWORD); }
                case SWORD -> { if (attack(mc, 0)) go(Step.SWORD_HIT, 3); }
                case SWORD_HIT -> { shot(mc, "genetic_sword"); server(mc, GeneticScenario::sword, Step.SPRINT); }
                case SPRINT -> {
                    if (mc.player.getAttackStrengthScale(0.5f) < 0.99f) return;
                    mc.mouseHandler.grabMouse(); aim(mc); mc.options.keyUp.setDown(true); mc.options.keySprint.setDown(true);
                    go(Step.SPRINT_HIT, 3);
                }
                case SPRINT_HIT -> { if (attack(mc, 0)) { release(mc); go(Step.SHOCKED, 3); } }
                case SHOCKED -> { shot(mc, "genetic_shockwave"); server(mc, GeneticScenario::shockwave, Step.INJURE); }
                case INJURE -> server(mc, GeneticScenario::injure, Step.INJURED_HEAL);
                case INJURED_HEAL -> server(mc, GeneticScenario::injuredRecovery, Step.RECOVERY_WINDOW);
                case RECOVERY_WINDOW -> server(mc, GeneticScenario::recoveryWindow, Step.RESTED_HEAL);
                case RESTED_HEAL -> server(mc, GeneticScenario::restedRecovery, Step.UPGRADE_FUND);
                case UPGRADE_FUND -> {
                    if (upgrade == 0) shot(mc, "genetic_reconstruction");
                    server(mc, player -> fund(player, UPGRADE[upgrade], 2), Step.UPGRADING);
                }
                case UPGRADING -> { PacketDistributor.sendToServer(ModificationActionPacket.upgrade(MODS.get(UPGRADE[upgrade]).toString())); go(Step.UPGRADED, 10); }
                case UPGRADED -> server(mc, player -> {
                    String result = paid(player, UPGRADE[upgrade], 2); if (result == null) upgrade++; return result;
                }, upgrade < UPGRADE.length - 1 ? Step.UPGRADE_FUND : Step.UPGRADED_READY);
                case UPGRADED_READY -> {
                    mc.player.getInventory().selected = 3;
                    server(mc, GeneticScenario::prepareUpgradedStrike, Step.UPGRADED_ATTACK);
                }
                case UPGRADED_ATTACK -> { if (attack(mc, 3)) go(Step.UPGRADED_HIT, 3); }
                case UPGRADED_HIT -> server(mc, GeneticScenario::upgradedStrike, Step.FIRST_TAKEOFF);
                case FIRST_TAKEOFF -> jump(mc, Step.AIRBORNE, true);
                case AIRBORNE -> server(mc, GeneticFlightScenario::airborne, Step.ACCELERATE);
                case ACCELERATE -> {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); thrust(mc, 0, -8); go(Step.ACCELERATED, 28);
                }
                case ACCELERATED -> { shot(mc, "genetic_flight_third"); server(mc, GeneticFlightScenario::accelerated, Step.TURN); }
                case TURN -> { thrust(mc, -90, 0); go(Step.TURNED, 12); }
                case TURNED -> { shot(mc, "genetic_turning"); server(mc, GeneticFlightScenario::turned, Step.HOVER); }
                case HOVER -> { brake(mc); mc.options.setCameraType(CameraType.FIRST_PERSON); go(Step.HOVERED, 24); }
                case HOVERED -> {
                    shot(mc, "genetic_hover");
                    server(mc, GeneticFlightScenario::hovered, Step.COLLISION_SETUP);
                }
                case COLLISION_SETUP -> server(mc, GeneticFlightScenario::collisionSetup, Step.COLLIDE);
                case COLLIDE -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); thrust(mc, -90, 0); go(Step.COLLIDED, 2); }
                case COLLIDED -> server(mc, GeneticFlightScenario::collided, Step.COLLISION_PHOTO);
                case COLLISION_PHOTO -> { brake(mc); shot(mc, "genetic_collision"); go(Step.WALL_SETUP, 4); }
                case WALL_SETUP -> { mc.options.setCameraType(CameraType.FIRST_PERSON); server(mc, GeneticFlightScenario::wallSetup, Step.WALL_FLIGHT); }
                case WALL_FLIGHT -> { thrust(mc, -90, 0); go(Step.WALL_HIT, 40); }
                case WALL_HIT -> { brake(mc); shot(mc, "genetic_wall"); server(mc, GeneticFlightScenario::wallStopped, Step.CEILING_FLIGHT); }
                case CEILING_FLIGHT -> { release(mc); mc.options.keyJump.setDown(true); go(Step.CEILING_HIT, 36); }
                case CEILING_HIT -> { brake(mc); shot(mc, "genetic_low_ceiling"); server(mc, GeneticFlightScenario::ceilingStopped, Step.LANDING_START); }
                case LANDING_START -> {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.player.setYRot(-90); mc.player.setXRot(25);
                    jump(mc, Step.LANDED, false);
                }
                case LANDED -> { release(mc); server(mc, GeneticFlightScenario::landed, Step.FATIGUE_TAKEOFF); }
                case FATIGUE_TAKEOFF -> { shot(mc, "genetic_landing"); jump(mc, Step.FATIGUE, true); }
                case FATIGUE -> server(mc, GeneticFlightScenario::fatigued, Step.FATIGUED);
                case FATIGUED -> { release(mc); shot(mc, "genetic_fatigued"); mc.options.setCameraType(CameraType.FIRST_PERSON); go(Step.HUNGER, 5); }
                case HUNGER -> server(mc, GeneticFlightScenario::hunger, Step.HUNGRY);
                case HUNGRY -> server(mc, GeneticFlightScenario::hungryStopped, Step.EAT);
                case EAT -> { shot(mc, "genetic_hungry"); mc.player.getInventory().selected = 1; mc.options.keyUse.setDown(true); go(Step.ATE, 38); }
                case ATE -> { mc.options.keyUse.setDown(false); server(mc, GeneticFlightScenario::ate, Step.RECOVER); }
                case RECOVER -> server(mc, GeneticFlightScenario::recovered, Step.DISABLE);
                case DISABLE -> { shot(mc, "genetic_recovered"); toggle(); go(Step.DISABLED, 10); }
                case DISABLED -> server(mc, GeneticFlightScenario::disabled, Step.STOW);
                case STOW -> { PacketDistributor.sendToServer(ModificationActionPacket.uninstall(MODS.get(INERTIA).toString())); go(Step.STOWED, 10); }
                case STOWED -> server(mc, GeneticFlightScenario::stowed, Step.EQUIP);
                case EQUIP -> { PacketDistributor.sendToServer(ModificationActionPacket.equip(MODS.get(INERTIA).toString())); go(Step.EQUIPPED, 10); }
                case EQUIPPED -> server(mc, GeneticFlightScenario::equipped, Step.ENABLE);
                case ENABLE -> { toggle(); go(Step.DEATH_TAKEOFF, 14); }
                case DEATH_TAKEOFF -> jump(mc, Step.KILL, true);
                case KILL -> { release(mc); server(mc, GeneticFlightScenario::kill, Step.DEAD); }
                case DEAD -> server(mc, GeneticFlightScenario::dead, Step.RESPAWN);
                case RESPAWN -> { mc.player.respawn(); go(Step.RESPAWNED, 20); }
                case RESPAWNED -> server(mc, GeneticFlightScenario::respawned, Step.SAVE_TAKEOFF);
                case SAVE_TAKEOFF -> jump(mc, Step.SAVE_ACCELERATE, true);
                case SAVE_ACCELERATE -> { thrust(mc, 90, 0); go(Step.SAVE_READY, 18); }
                case SAVE_READY -> server(mc, GeneticFlightScenario::save, Step.SAVE);
                case SAVE -> {
                    release(mc); shot(mc, "genetic_before_save"); go(Step.REOPENED, 20);
                    reopening = true; mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case REOPENED -> server(mc, GeneticFlightScenario::reopened, Step.FINISH);
                case FINISH -> {
                    if (mc.screen != null) { restoredFrames = 0; return; }
                    if (++restoredFrames < 20) return;
                    shot(mc, "genetic_restored"); release(mc);
                    AutoShotSupport.complete(mc, PREFIX, "隔离生存靶场：三件基因正式制造与升级、空手／持械／疾跑重击、友军和墙体、受击及脱战恢复，"
                            + "真实双击飞行、有限加速／转弯／急停、飞行撞击／墙体／低顶／落地、自然飞行疲劳与实际进食恢复，"
                            + "停用／卸载／重装、外部权限保留、死亡重生及空中退出重开。材料、靶和平台是显式夹具，不替代自然成长、镇守和远端观察。");
                    done = true; mc.stop();
                }
                case JUMP_FIRST -> { mc.options.keyJump.setDown(true); go(Step.JUMP_RELEASE, 2); }
                case JUMP_RELEASE -> { mc.options.keyJump.setDown(false); go(Step.JUMP_SECOND, 2); }
                case JUMP_SECOND -> { mc.options.keyJump.setDown(true); go(Step.JUMP_END, 2); }
                case JUMP_END -> { mc.options.keyJump.setDown(rising); go(rising ? Step.RISE : afterJump, rising ? 14 : 4); }
                case RISE -> { brake(mc); go(afterJump, 8); }
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static boolean attack(Minecraft mc, int slot) {
        if (mc.player.getInventory().selected != slot) { mc.player.getInventory().selected = slot; return false; }
        Entity target = target(mc); if (target == null || !mc.player.canInteractWithEntity(target, 0) || mc.player.getAttackStrengthScale(0.5f) < 0.99f) return false;
        mc.mouseHandler.grabMouse(); aim(mc); mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static Entity target(Minecraft mc) { for (Entity entity : mc.level.entitiesForRendering()) if (entity.getUUID().equals(targetId)) return entity; return null; }
    private static void aim(Minecraft mc) { Entity target = target(mc); if (target != null) ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter()); }
    private static void jump(Minecraft mc, Step after, boolean rise) { release(mc); mc.mouseHandler.grabMouse(); afterJump = after; rising = rise; go(Step.JUMP_FIRST, 3); }
    private static void thrust(Minecraft mc, float yaw, float pitch) { release(mc); mc.mouseHandler.grabMouse(); mc.player.setYRot(yaw); mc.player.setXRot(pitch); mc.options.keyUp.setDown(true); mc.options.keySprint.setDown(true); }
    private static void brake(Minecraft mc) { release(mc); mc.options.keyShift.setDown(true); mc.options.keyJump.setDown(true); }
    private static void release(Minecraft mc) { ConquestPlayerPilot.release(mc); mc.options.keyUse.setDown(false); mc.options.keyShift.setDown(false); }
    private static void toggle() { PacketDistributor.sendToServer(ModificationActionPacket.toggle(MODS.get(INERTIA).toString())); }
    private static void shot(Minecraft mc, String name) { mc.gui.getChat().clearMessages(false); AutoShotSupport.grab(mc, PREFIX, name); }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, Step after) { following = after; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(Step value, int delay) { step = value; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String reason) { done = true; release(mc); shot(mc, "genetic_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop); }
}
