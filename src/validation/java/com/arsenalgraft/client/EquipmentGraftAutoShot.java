package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.EquipmentGraftScreen;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.menu.EquipmentGraftMenu;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** 从正式工坊按钮到保存重开的装备闭环，含真实攻击与三路起步防御。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class EquipmentGraftAutoShot {
    static final String PREFIX = "equipmentGraftShot", WORLD = "equipment-graft";
    static final Map<UUID, double[]> SHOTS = new ConcurrentHashMap<>();
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.equipmentGraftShot");
    private static boolean requested, done, reopening;
    private static int ticks, phase, began, next, item, route, pendingNext, shotAt = -1, defenseShot = -1;
    private static CompletableFuture<String> pending;

    private EquipmentGraftAutoShot() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void incoming(LivingIncomingDamageEvent event) { observe(event, 0); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void resolved(LivingIncomingDamageEvent event) { observe(event, 1); }

    private static void observe(LivingIncomingDamageEvent event, int position) {
        if (!ENABLED || !(event.getSource().getDirectEntity() instanceof AbstractArrow arrow)
                || !event.getEntity().getUUID().equals(EquipmentGraftScenario.targetId) || arrow.getWeaponItem() == null) return;
        var imprint = EquipmentGraft.read(arrow.getWeaponItem());
        if (imprint != null) SHOTS.computeIfAbsent(imprint.id(), ignored -> new double[2])[position] = event.getAmount();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 18000 || ticks - began > 1600) throw new IllegalStateException("装备验收超时，阶段 " + phase + " 载体 " + item);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false;
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "装备世界重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("装备验收玩家意外死亡");
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 10; return; }
                if (result != null) throw new IllegalStateException(result);
                go(pendingNext);
                if (phase == 30) next = ticks + 2;
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
                    mc.options.pauseOnLostFocus = false; AutoShotSupport.configureGuiScale(mc); mc.options.broadcastOptions();
                    server(mc, EquipmentGraftScenario::setup, 1);
                }
                case 1, 32 -> { mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.WORKSHOP)); go(phase + 1); }
                case 2, 33 -> { if (click(mc, "装备嫁接")) go(phase + 1); }
                case 3, 34 -> {
                    if (!(mc.screen instanceof EquipmentGraftScreen) || !(mc.player.containerMenu instanceof EquipmentGraftMenu menu)) return;
                    if (menu.equipment().is(EquipmentGraftScenario.ITEMS[item])) { go(phase + 1); return; }
                    for (int slot = 1; slot < menu.slots.size(); slot++) if (menu.getSlot(slot).getItem().is(EquipmentGraftScenario.ITEMS[item])) {
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
                        next = ticks + 15; return;
                    }
                }
                case 4 -> {
                    if (click(mc, net.minecraft.network.chat.Component.translatable(
                            EquipmentGraft.routeNameKey(EquipmentGraftScenario.ROUTES[item])).getString()))
                        server(mc, player -> EquipmentGraftScenario.remember(player, item, false, item != 0), 5);
                }
                case 5 -> {
                    AutoShotSupport.grab(mc, PREFIX, "equipment_quote_" + item);
                    if (click(mc, "确认付款改造")) go(6);
                }
                case 6 -> server(mc, player -> EquipmentGraftScenario.paid(player, item), item == 0 ? 7 : 16);
                case 7 -> { mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, EquipmentGraftScenario.originalButton); go(8); }
                case 8 -> server(mc, player -> EquipmentGraftScenario.refused(player, 3), 9);
                case 9 -> {
                    EquipmentGraftScenario.require("insufficient_ui", !button(mc, "确认付款改造").active, "下一阶材料不足时付款按钮不可用");
                    AutoShotSupport.grab(mc, PREFIX, "equipment_insufficient");
                    var menu = (EquipmentGraftMenu) mc.player.containerMenu;
                    mc.gameMode.handleInventoryButtonClick(menu.containerId, EquipmentGraftMenu.buttonId(
                            EquipmentGraft.quote(menu.equipment(), EquipmentGraftScenario.ROUTES[0], false)));
                    go(10);
                }
                case 10 -> server(mc, player -> {
                    String result = EquipmentGraftScenario.refused(player, 2);
                    return result == null ? EquipmentGraftScenario.remember(player, 0, false, true) : result;
                }, 11);
                case 11 -> { if (click(mc, "确认付款改造")) go(12); }
                case 12 -> server(mc, player -> {
                    String result = EquipmentGraftScenario.paid(player, 0);
                    return result == null ? EquipmentGraftScenario.remember(player, 0, true, true) : result;
                }, 13);
                case 13 -> { if (click(mc, "切换维修报价")) go(14); }
                case 14 -> {
                    AutoShotSupport.grab(mc, PREFIX, "equipment_repair_quote");
                    if (click(mc, "确认付款维修")) go(15);
                }
                case 15 -> server(mc, player -> EquipmentGraftScenario.paid(player, 0), 16);
                case 16 -> { if (click(mc, "关闭并取回")) go(17); }
                case 17 -> server(mc, player -> {
                    String result = EquipmentGraftScenario.returned(player, item);
                    if (result == null) item++;
                    return result;
                }, item < 3 ? 1 : 18);
                case 18 -> {
                    if (!mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()) {
                        ConquestSurvivalPilot.select(mc, Items.IRON_SWORD); go(19); return;
                    }
                    inventoryMove(mc, Items.IRON_CHESTPLATE);
                }
                case 19 -> server(mc, EquipmentGraftScenario::combatReady, 20);
                case 20 -> {
                    var target = target(mc);
                    if (target == null || mc.player.getAttackStrengthScale(0.5F) < 0.99F) return;
                    mc.mouseHandler.grabMouse(); ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter());
                    mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND); go(21);
                }
                case 21 -> server(mc, EquipmentGraftScenario::meleeAndArmor, 22);
                case 22 -> shoot(mc, Items.BOW, 23);
                case 23 -> server(mc, player -> EquipmentGraftScenario.projectile(player, 2), 24);
                case 24 -> shoot(mc, Items.TRIDENT, 25);
                case 25 -> server(mc, player -> EquipmentGraftScenario.projectile(player, 3), 26);
                case 26 -> {
                    if (mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()) { go(27); return; }
                    mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, 6, 0, ClickType.QUICK_MOVE, mc.player);
                    next = ticks + 15;
                }
                case 27 -> server(mc, player -> EarlyDefenseScenario.prepare(player, route), 28);
                case 28 -> {
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                    PacketDistributor.sendToServer(ModificationActionPacket.install(EarlyDefenseScenario.id(route))); go(29);
                }
                case 29 -> server(mc, player -> EarlyDefenseScenario.installedAndHit(player, route), 30);
                case 30 -> {
                    if (defenseShot != route) {
                        defenseShot = route;
                        AutoShotSupport.grab(mc, PREFIX, "early_defense_" + route);
                    }
                    server(mc, player -> {
                        String result = EarlyDefenseScenario.expired(player, route);
                        if (result == null) route++;
                        return result;
                    }, route < 2 ? 27 : 31);
                }
                case 31 -> {
                    mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                    server(mc, player -> { item = 0; return EquipmentGraftScenario.rememberSave(player); }, 32);
                }
                case 35 -> {
                    AutoShotSupport.grab(mc, PREFIX, "equipment_logout_occupied");
                    go(36); reopening = true;
                    mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case 36 -> server(mc, EquipmentGraftScenario::reopened, 37);
                case 37 -> {
                    AutoShotSupport.grab(mc, PREFIX, "equipment_restored");
                    AutoShotSupport.complete(mc, PREFIX, "隔离生存靶场：正式工坊按钮、真实容器物品和仓库／背包付款、四件载体、三路线、"
                            + "升级／维修／拒绝旧报价／缺料、真实近战／箭矢／忠诚三叉戟、护甲磨损与三路起步防御、占用菜单退出及保存重开。"
                            + "物资与靶场为显式夹具，不代表自然采集或第三方自定义投射物兼容。");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知装备阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void shoot(Minecraft mc, Item item, int following) {
        var target = target(mc);
        if (target == null) return;
        mc.mouseHandler.grabMouse(); ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter());
        if (shotAt < 0) {
            if (!ConquestSurvivalPilot.select(mc, item)) return;
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND); mc.options.keyUse.setDown(true);
            shotAt = ticks; return;
        }
        if (ticks - shotAt < 32) return;
        mc.options.keyUse.setDown(false); mc.gameMode.releaseUsingItem(mc.player);
        ConquestSurvivalPilot.select(mc, Items.IRON_SWORD);
        shotAt = -1; go(following);
    }

    private static void inventoryMove(Minecraft mc, Item item) {
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(item)) {
            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, i < 9 ? i + 36 : i, 0, ClickType.QUICK_MOVE, mc.player);
            next = ticks + 15; return;
        }
    }

    private static net.minecraft.world.entity.Entity target(Minecraft mc) {
        for (var entity : mc.level.entitiesForRendering())
            if (entity.getUUID().equals(EquipmentGraftScenario.targetId)) return entity;
        return null;
    }

    private static Button button(Minecraft mc, String text) {
        if (mc.screen != null) for (var child : mc.screen.children()) if (child instanceof Button button
                && button.getMessage().getString().replace("● ", "").equals(text)) return button;
        throw new IllegalStateException("当前界面缺少按钮：" + text);
    }

    private static boolean click(Minecraft mc, String text) {
        Button button = button(mc, text);
        if (!button.active) return false;
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        mc.screen.mouseClicked(x, y, 0);
        if (mc.screen != null) mc.screen.mouseReleased(x, y, 0);
        return true;
    }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int following) {
        pendingNext = following; pending = AutoShotSupport.runOnServer(mc, action);
    }

    private static void go(int value) { phase = value; began = ticks; next = ticks + 30; }

    private static void fail(Minecraft mc, String reason) {
        done = true; mc.options.keyUse.setDown(false); ConquestPlayerPilot.release(mc);
        AutoShotSupport.grab(mc, PREFIX, "equipment_failure_context");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
