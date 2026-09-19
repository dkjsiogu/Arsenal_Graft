package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArcaneArtsScreen;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static com.arsenalgraft.client.ArcaneArtsScenario.*;

/** 真实施法键、面板点击、玩家移动和保存重开驱动原生术式及法身验收。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArcaneArtsAutoShot {
    static final String PREFIX = "arcaneArtsShot", WORLD = "arcane-arts";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.arcaneArtsShot");
    private enum Step {
        SETUP, FUND, INSTALLING, INSTALLED, AFTER_INSTALL, SELECT_CAT, CAT_SELECTED, PREPARE_CAT, AIM_CAT, CAST_CAT,
        CAT_STARTED, CAT_WINDUP, CAT_IMPACT, CAT_RESOLVED, NEXT_GRAVITY, GRAVITY_SELECTED,
        PREPARE_GRAVITY, AIM_GRAVITY, CAST_GRAVITY, GRAVITY_STARTED, GRAVITY_FIELD, GRAVITY_RESOLVED,
        UPGRADE_FUND, UPGRADING, UPGRADED, AFTER_UPGRADE, PREVIOUS_CAT, UPGRADED_SELECTED, IDLE_FIXTURE,
        FIRST_SUMMON, SUMMON_READY, SUMMON_INPUT, SUMMON_CHECK, DUPLICATE, RECALL_INPUT, RECALLED, SECOND_SUMMON,
        FOLLOW_MOVE, FOLLOW_STOP, FOLLOWED, GUARD_MENU, GUARD_OPEN, GUARDED, GUARD_MOVE, GUARD_STOP, STAYED,
        FOLLOW_MENU, FOLLOW_OPEN, FOLLOWING, PRIORITY_FIXTURE, PRIORITY, SELECT_COMBAT, COMBAT_FIXTURE, SHARED_CAST,
        SHARED_INPUT, COMBAT_SHOT, FOUGHT, FOCUS_MENU, FOCUS_PHOTO, FOCUS_OPEN, FOCUSED, TARGET_LOST,
        RETURN_MENU, RETURNED, STARVE_SUMMON, STARVE_DRAIN, STARVED, CAGE_SUMMON,
        CAGE_FIXTURE, CAGE_MENU, BLOCKED, LIFECYCLE_SUMMON, DISABLE, DISABLED, STOW, STOWED, EQUIP,
        EQUIPPED, ENABLE, DIMENSION_SUMMON, DIMENSION, DIMENSION_CLEAN, DEATH_SUMMON, KILL, DEAD,
        RESPAWN, RESPAWNED, SAVE_SUMMON, SAVE_READY, SAVE, REOPENED, FINISH,
        MENU_SHIFT, MENU_OPEN, MENU_READY, MENU_CLICK, PHOTO
    }
    private static Step step = Step.SETUP, following, afterMenu, afterSummon, afterPhoto;
    private static String photoName;
    private static boolean requested, done, reopening, upgraded;
    private static int ticks, began, next, install, upgrade, menuSelection, menuCount, restoredFrames;
    private static ArcaneCommandPacket.Action menuCommand;
    private static CompletableFuture<String> pending;

    private ArcaneArtsAutoShot() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void damage(LivingIncomingDamageEvent event) {
        if (ENABLED && !event.getEntity().level().isClientSide && event.getEntity().getUUID().equals(targetId)
                && event.getSource().is(ArsenalDamageTypes.ARCANE)) HITS.add(event.getAmount());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void sample(PlayerTickEvent.Post event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer player) ArcaneArtsScenario.sample(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer player) ArcaneProjectionScenario.logout(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer player) ArcaneProjectionScenario.login(player);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000 || ticks - began > 2200) throw new IllegalStateException("术式验收超时，阶段 " + step);
            if (mc.level == null || mc.player == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false; mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "术式存档重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null || mc.screen instanceof ReceivingLevelScreen) return;
            if (mc.screen == null && (step.ordinal() >= Step.AIM_CAT.ordinal() && step.ordinal() <= Step.CAT_RESOLVED.ordinal()
                    || step.ordinal() >= Step.AIM_GRAVITY.ordinal() && step.ordinal() <= Step.GRAVITY_RESOLVED.ordinal())) aimTarget(mc);
            if (!mc.player.isAlive() && step != Step.KILL && step != Step.DEAD && step != Step.RESPAWN && step != Step.RESPAWNED)
                throw new IllegalStateException("术式靶场意外死亡，阶段 " + step);
            if (ticks % 200 == 0) ArsenalGraft.LOGGER.info("[{}] step={} position={}", PREFIX, step, mc.player.position());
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
                    server(mc, ArcaneArtsScenario::setup, Step.FUND);
                }
                case FUND -> server(mc, player -> fund(player, INSTALL[install], 1), Step.INSTALLING);
                case INSTALLING -> { PacketDistributor.sendToServer(ModificationActionPacket.install(id(INSTALL[install]))); go(Step.INSTALLED, 6); }
                case INSTALLED -> server(mc, player -> paid(player, INSTALL[install], 1), Step.AFTER_INSTALL);
                case AFTER_INSTALL -> go(++install < INSTALL.length ? Step.FUND : Step.SELECT_CAT, 2);
                case SELECT_CAT -> menu(mc, 0, null, Step.CAT_SELECTED);
                case CAT_SELECTED -> server(mc, player -> selected(player, CAT), Step.PREPARE_CAT);
                case PREPARE_CAT -> server(mc, player -> prepareSpell(player, ArcaneSpellEntity.Spell.CATACLYSM), Step.AIM_CAT);
                case AIM_CAT -> { if (aimTarget(mc)) go(Step.CAST_CAT, 8); }
                case CAST_CAT -> { cast(mc); go(Step.CAT_STARTED, 2); }
                case CAT_STARTED -> server(mc, ArcaneArtsScenario::castStarted, Step.CAT_WINDUP);
                case CAT_WINDUP -> { shot(mc, upgraded ? "cataclysm_upgraded_windup" : "cataclysm_windup"); cast(mc); go(Step.CAT_IMPACT, 24); }
                case CAT_IMPACT -> { shot(mc, upgraded ? "cataclysm_upgraded_impact" : "cataclysm_impact"); go(Step.CAT_RESOLVED, 2); }
                case CAT_RESOLVED -> server(mc, ArcaneArtsScenario::resolved, upgraded ? Step.IDLE_FIXTURE : Step.NEXT_GRAVITY);
                case NEXT_GRAVITY -> { KeyMapping.click(ArsenalKeyBindings.VOID_ASPECT_NEXT.getKey()); go(Step.GRAVITY_SELECTED, 5); }
                case GRAVITY_SELECTED -> server(mc, player -> selected(player, GRAVITY), Step.PREPARE_GRAVITY);
                case PREPARE_GRAVITY -> server(mc, player -> prepareSpell(player, ArcaneSpellEntity.Spell.GRAVITY), Step.AIM_GRAVITY);
                case AIM_GRAVITY -> { if (aimTarget(mc)) go(Step.CAST_GRAVITY, 8); }
                case CAST_GRAVITY -> { cast(mc); go(Step.GRAVITY_STARTED, 2); }
                case GRAVITY_STARTED -> server(mc, ArcaneArtsScenario::castStarted, Step.GRAVITY_FIELD);
                case GRAVITY_FIELD -> { shot(mc, "gravity_windup"); cast(mc); go(Step.GRAVITY_RESOLVED, 45); }
                case GRAVITY_RESOLVED -> { shotOnce(mc, "gravity_field"); server(mc, ArcaneArtsScenario::resolved, Step.UPGRADE_FUND); }
                case UPGRADE_FUND -> server(mc, player -> fund(player, UPGRADE[upgrade], 2), Step.UPGRADING);
                case UPGRADING -> { PacketDistributor.sendToServer(ModificationActionPacket.upgrade(MODS.get(UPGRADE[upgrade]).toString())); go(Step.UPGRADED, 6); }
                case UPGRADED -> server(mc, player -> paid(player, UPGRADE[upgrade], 2), Step.AFTER_UPGRADE);
                case AFTER_UPGRADE -> go(++upgrade < UPGRADE.length ? Step.UPGRADE_FUND : Step.PREVIOUS_CAT, 2);
                case PREVIOUS_CAT -> { upgraded = true; KeyMapping.click(ArsenalKeyBindings.VOID_ASPECT_PREVIOUS.getKey()); go(Step.UPGRADED_SELECTED, 5); }
                case UPGRADED_SELECTED -> server(mc, player -> selected(player, CAT), Step.PREPARE_CAT);
                case IDLE_FIXTURE -> server(mc, ArcaneArtsScenario::idleProjectionFixture, Step.FIRST_SUMMON);
                case FIRST_SUMMON -> summon(mc, Step.DUPLICATE);
                case SUMMON_READY -> server(mc, ArcaneProjectionScenario::ready, Step.SUMMON_INPUT);
                case SUMMON_INPUT -> { cast(mc); go(Step.SUMMON_CHECK, 4); }
                case SUMMON_CHECK -> server(mc, ArcaneProjectionScenario::summoned, afterSummon);
                case DUPLICATE -> photo(mc, "projection_summoned", Step.RECALL_INPUT);
                case RECALL_INPUT -> { cast(mc); go(Step.RECALLED, 3); }
                case RECALLED -> server(mc, ArcaneProjectionScenario::recalled, Step.SECOND_SUMMON);
                case SECOND_SUMMON -> summon(mc, Step.FOLLOW_MOVE);
                case FOLLOW_MOVE -> { move(mc, 180); go(Step.FOLLOW_STOP, 50); }
                case FOLLOW_STOP -> { release(mc); go(Step.FOLLOWED, 4); }
                case FOLLOWED -> server(mc, ArcaneProjectionScenario::followed, Step.GUARD_MENU);
                case GUARD_MENU -> photo(mc, "projection_followed", Step.GUARD_OPEN);
                case GUARD_OPEN -> { aimGuard(mc); menu(mc, -1, ArcaneCommandPacket.Action.GUARD, Step.GUARDED); }
                case GUARDED -> server(mc, ArcaneProjectionScenario::guarded, Step.GUARD_MOVE);
                case GUARD_MOVE -> { move(mc, 90); go(Step.GUARD_STOP, 35); }
                case GUARD_STOP -> { release(mc); go(Step.STAYED, 4); }
                case STAYED -> server(mc, ArcaneProjectionScenario::stayed, Step.FOLLOW_MENU);
                case FOLLOW_MENU -> photo(mc, "projection_guard", Step.FOLLOW_OPEN);
                case FOLLOW_OPEN -> menu(mc, -1, ArcaneCommandPacket.Action.FOLLOW, Step.FOLLOWING);
                case FOLLOWING -> server(mc, ArcaneProjectionScenario::following, Step.PRIORITY_FIXTURE);
                case PRIORITY_FIXTURE -> server(mc, ArcaneProjectionScenario::priorityFixture, Step.PRIORITY);
                case PRIORITY -> server(mc, ArcaneProjectionScenario::priority, Step.SELECT_COMBAT);
                case SELECT_COMBAT -> menu(mc, 0, null, Step.COMBAT_FIXTURE);
                case COMBAT_FIXTURE -> server(mc, ArcaneProjectionScenario::combatFixture, Step.SHARED_CAST);
                case SHARED_CAST -> server(mc, ArcaneProjectionScenario::sharedCast, Step.SHARED_INPUT);
                case SHARED_INPUT -> { aimTarget(mc); cast(mc); go(Step.COMBAT_SHOT, 10); }
                case COMBAT_SHOT -> photo(mc, "projection_casting", Step.FOUGHT);
                case FOUGHT -> server(mc, ArcaneProjectionScenario::fought, Step.FOCUS_MENU);
                case FOCUS_MENU -> photo(mc, "projection_under_attack", Step.FOCUS_PHOTO);
                case FOCUS_PHOTO -> server(mc, ArcaneProjectionScenario::focusFixture, Step.FOCUS_OPEN);
                case FOCUS_OPEN -> { aimTarget(mc); menu(mc, -1, ArcaneCommandPacket.Action.FOCUS, Step.FOCUSED); }
                case FOCUSED -> server(mc, ArcaneProjectionScenario::focus, Step.TARGET_LOST);
                case TARGET_LOST -> server(mc, ArcaneProjectionScenario::targetLost, Step.RETURN_MENU);
                case RETURN_MENU -> menu(mc, -1, ArcaneCommandPacket.Action.RETURN, Step.RETURNED);
                case RETURNED -> server(mc, ArcaneProjectionScenario::recalled, Step.STARVE_SUMMON);
                case STARVE_SUMMON -> summon(mc, Step.STARVE_DRAIN);
                case STARVE_DRAIN -> server(mc, ArcaneProjectionScenario::drain, Step.STARVED);
                case STARVED -> server(mc, ArcaneProjectionScenario::starved, Step.CAGE_SUMMON);
                case CAGE_SUMMON -> { shot(mc, "projection_no_energy"); summon(mc, Step.CAGE_FIXTURE); }
                case CAGE_FIXTURE -> server(mc, ArcaneProjectionScenario::cageFixture, Step.CAGE_MENU);
                case CAGE_MENU -> { aimGuard(mc); menu(mc, -1, ArcaneCommandPacket.Action.GUARD, Step.BLOCKED); }
                case BLOCKED -> server(mc, ArcaneProjectionScenario::blocked, Step.LIFECYCLE_SUMMON);
                case LIFECYCLE_SUMMON -> { shot(mc, "projection_no_path"); summon(mc, Step.DISABLE); }
                case DISABLE -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(MODS.get(INC).toString())); go(Step.DISABLED, 5); }
                case DISABLED -> server(mc, ArcaneProjectionScenario::disabled, Step.STOW);
                case STOW -> { PacketDistributor.sendToServer(ModificationActionPacket.uninstall(MODS.get(INC).toString())); go(Step.STOWED, 5); }
                case STOWED -> server(mc, ArcaneProjectionScenario::stowed, Step.EQUIP);
                case EQUIP -> { PacketDistributor.sendToServer(ModificationActionPacket.equip(MODS.get(INC).toString())); go(Step.EQUIPPED, 5); }
                case EQUIPPED -> server(mc, ArcaneProjectionScenario::equipped, Step.ENABLE);
                case ENABLE -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(MODS.get(INC).toString())); go(Step.DIMENSION_SUMMON, 5); }
                case DIMENSION_SUMMON -> summon(mc, Step.DIMENSION);
                case DIMENSION -> server(mc, ArcaneProjectionScenario::dimension, Step.DIMENSION_CLEAN);
                case DIMENSION_CLEAN -> server(mc, ArcaneProjectionScenario::dimensionClean, Step.DEATH_SUMMON);
                case DEATH_SUMMON -> summon(mc, Step.KILL);
                case KILL -> server(mc, ArcaneProjectionScenario::kill, Step.DEAD);
                case DEAD -> server(mc, ArcaneProjectionScenario::dead, Step.RESPAWN);
                case RESPAWN -> { mc.player.respawn(); go(Step.RESPAWNED, 20); }
                case RESPAWNED -> server(mc, ArcaneProjectionScenario::respawned, Step.SAVE_SUMMON);
                case SAVE_SUMMON -> { shot(mc, "arcane_respawned"); summon(mc, Step.SAVE_READY); }
                case SAVE_READY -> server(mc, ArcaneProjectionScenario::save, Step.SAVE);
                case SAVE -> {
                    aimProjection(mc); shot(mc, "arcane_before_save"); release(mc); go(Step.REOPENED, 20);
                    reopening = true; mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case REOPENED -> server(mc, ArcaneProjectionScenario::reopened, Step.FINISH);
                case FINISH -> {
                    if (mc.screen != null) { restoredFrames = 0; return; }
                    if (++restoredFrames < 20) return;
                    shot(mc, "arcane_restored"); release(mc);
                    AutoShotSupport.complete(mc, PREFIX, "隔离生存靶场：四件正式制造、三术式付费升级、Shift+R面板与点击、方括号切换、R施法；"
                            + "天坠前摇与伤害、引力真实牵引／周期命中、墙体与队友保护；唯一法身、真实跟随／守点／集火、镇守目标优先、"
                            + "共享本体魔能和恢复期、敌人真实仇恨与承伤；失去目标、无能／无路、停用／卸载／重装、死亡／换维度及保存重开。"
                            + "材料、平台、靶、魔能容量及关闭回能均为显式夹具，不能替代自然成长、真实联机与总体平衡。");
                    done = true; mc.stop();
                }
                case MENU_SHIFT -> { mc.options.keyShift.setDown(true); go(Step.MENU_OPEN, 3); }
                case MENU_OPEN -> {
                    if (menuCommand == ArcaneCommandPacket.Action.FOCUS) aimTarget(mc);
                    KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey()); go(Step.MENU_READY, 4);
                }
                case MENU_READY -> {
                    check("shift_r_menu_" + menuCount, mc.screen instanceof ArcaneArtsScreen, "正常 Shift+R 打开术式面板");
                    release(mc);
                    if (menuCount == 0) shot(mc, "arcane_menu");
                    if (menuCommand != null && menuCount < 5) shot(mc, "arcane_command_menu_" + menuCommand.name().toLowerCase(java.util.Locale.ROOT));
                    go(Step.MENU_CLICK, 3);
                }
                case MENU_CLICK -> { clickMenu(mc); menuCount++; go(afterMenu, 6); }
                case PHOTO -> { shot(mc, photoName); go(afterPhoto, 2); }
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void menu(Minecraft mc, int selection, ArcaneCommandPacket.Action command, Step after) {
        release(mc); mc.mouseHandler.grabMouse(); menuSelection = selection; menuCommand = command; afterMenu = after; go(Step.MENU_SHIFT, 2);
    }

    private static void clickMenu(Minecraft mc) {
        var screen = mc.screen;
        int w = Math.min(380, screen.width - 24), h = Math.min(278, screen.height - 24);
        int x = (screen.width - w) / 2, y = (screen.height - h) / 2;
        if (menuSelection >= 0) {
            screen.mouseClicked(x + 35, y + 56 + menuSelection * 24, 0);
            screen.mouseClicked(x + w / 2.0, y + h - 22, 0);
        } else {
            int index = commandIndex(menuCommand);
            screen.mouseClicked(x + 25 + (index % 2) * ((w - 30) / 2 + 6), y + h - 76 + (index / 2) * 24, 0);
        }
        check("menu_clicked_" + menuCount, mc.screen == null, "真实点击选择／指令与关闭按钮");
    }

    private static int commandIndex(ArcaneCommandPacket.Action action) {
        return switch (action) { case FOLLOW -> 0; case GUARD -> 1; case FOCUS -> 2; case RETURN -> 3; default -> throw new IllegalArgumentException(); };
    }

    private static void summon(Minecraft mc, Step after) { afterSummon = after; menu(mc, 2, null, Step.SUMMON_READY); }
    private static void photo(Minecraft mc, String name, Step after) { aimProjection(mc); photoName = name; afterPhoto = after; go(Step.PHOTO, 4); }
    private static void cast(Minecraft mc) { release(mc); mc.mouseHandler.grabMouse(); KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey()); }
    private static boolean aimTarget(Minecraft mc) {
        for (var entity : mc.level.entitiesForRendering()) if (entity.getUUID().equals(targetId)) {
            ConquestSurvivalPilot.look(mc, entity.getBoundingBox().getCenter()); return true;
        }
        return false;
    }
    private static void aimProjection(Minecraft mc) {
        for (var entity : mc.level.entitiesForRendering()) if (entity instanceof ArcaneIncarnationEntity projection
                && projection.ownerId().equals(mc.player.getUUID())) {
            ConquestSurvivalPilot.look(mc, projection.getBoundingBox().getCenter()); break;
        }
    }
    private static void aimGuard(Minecraft mc) { ConquestSurvivalPilot.look(mc, ArcaneProjectionScenario.guardAim); }
    private static void move(Minecraft mc, float yaw) { release(mc); mc.mouseHandler.grabMouse(); mc.player.setYRot(yaw); mc.player.setXRot(0); mc.options.keyUp.setDown(true); }
    private static void release(Minecraft mc) { ConquestPlayerPilot.release(mc); mc.options.keyUse.setDown(false); }
    private static final java.util.Set<String> SHOTS = new java.util.HashSet<>();
    private static void shotOnce(Minecraft mc, String name) { if (SHOTS.add(name)) shot(mc, name); }
    private static void shot(Minecraft mc, String name) { mc.gui.getChat().clearMessages(false); AutoShotSupport.grab(mc, PREFIX, name); }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, Step after) { following = after; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(Step value, int delay) { step = value; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String reason) { done = true; release(mc); shot(mc, "arcane_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop); }
}
