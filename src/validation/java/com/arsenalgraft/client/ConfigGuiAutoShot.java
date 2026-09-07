package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.gui.ModificationComponentScreen;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 真实配置菜单的放入、取出、双向 shift-click 与关窗同步验收。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConfigGuiAutoShot {
    private static final String PREFIX = "configAutoShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.configAutoShot");
    private static final ResourceLocation TARGET = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "heterograft_combat");
    private static int ticks, step, age, inventorySlot;
    private static boolean done;
    private static UUID installedId;
    private static CompletableFuture<String> pending;

    private ConfigGuiAutoShot() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 1500) { fail(mc, "阶段超时 " + step); return; }
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            AutoShotSupport.confirmProceedButton(mc); return;
        }
        age++;
        mc.getToasts().clear();
        if (pending != null) {
            if (!pending.isDone()) return;
            String error = pending.join(); pending = null;
            if (error != null) { fail(mc, error); return; }
            next(); return;
        }
        try {
            switch (step) {
                case 0 -> {
                    AutoShotSupport.configureGuiScale(mc);
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                    player.setGameMode(GameType.SURVIVAL);
                    player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
                    player.getInventory().clearContent();
                    var modification = ModificationRegistry.grantModification(player, TARGET);
                    require("install", modification != null, "真实模板安装成功");
                    installedId = modification.getSlotId();
                    player.getInventory().setItem(9, new ItemStack(Items.DIAMOND_SWORD));
                    player.inventoryMenu.broadcastChanges();
                    return null;
                    });
                }
                case 1 -> {
                    if (age < 10) return;
                    PacketDistributor.sendToServer(new OpenModificationConfigPacket(installedId.toString())); next();
                }
                case 2 -> {
                    if (!(mc.screen instanceof ModificationComponentScreen) || age < 10) return;
                    var menu = menu(mc);
                    inventorySlot = menu.componentSlots();
                    require("menu_open", menu.modificationId().equals(installedId) && menu.componentSlots() == 4,
                            "真实配置菜单绑定四个持械组件槽");
                    require("source_inventory", menu.getSlot(inventorySlot).getItem().is(Items.DIAMOND_SWORD), "服务端物品已同步到菜单");
                    next();
                }
                case 3 -> { click(mc, inventorySlot, ClickType.PICKUP); next(); }
                case 4 -> {
                    if (age < 6) return;
                    require("pickup_cursor", menu(mc).getCarried().is(Items.DIAMOND_SWORD), "客户端游标拾取武器");
                    click(mc, 0, ClickType.PICKUP); next();
                }
                case 5 -> { if (age >= 8) verify(mc, true, "insert"); }
                case 6 -> {
                    AutoShotSupport.grab(mc, PREFIX, "config_gui_equipped");
                    click(mc, 0, ClickType.PICKUP); next();
                }
                case 7 -> { if (age >= 6) { click(mc, inventorySlot, ClickType.PICKUP); next(); } }
                case 8 -> { if (age >= 8) verify(mc, false, "take_out"); }
                case 9 -> { click(mc, inventorySlot, ClickType.QUICK_MOVE); next(); }
                case 10 -> { if (age >= 8) verify(mc, true, "shift_in"); }
                case 11 -> { click(mc, 0, ClickType.QUICK_MOVE); next(); }
                case 12 -> { if (age >= 8) verify(mc, false, "shift_out"); }
                case 13 -> {
                    AutoShotSupport.grab(mc, PREFIX, "config_gui_shift_returned");
                    mc.player.closeContainer(); next();
                }
                case 14 -> {
                    if (age < 12) return;
                    var modification = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(installedId);
                    var component = (HeterograftComponent) modification.getComponent(HeterograftComponent.TYPE);
                    require("closed_component_sync", component.getItems().stream().allMatch(ItemStack::isEmpty),
                            "关窗后客户端附件与服务端空组件一致");
                    AutoShotSupport.complete(mc, PREFIX, "生存模式真实容器包：放入、取出、双向 shift-click，逐步比较组件／菜单／背包总量，关窗同步");
                    done = true; mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知阶段 " + step);
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static void verify(Minecraft mc, boolean equipped, String action) {
        var client = menu(mc);
        require(action + "_client", client.getSlot(0).getItem().is(Items.DIAMOND_SWORD) == equipped
                        && countMenu(client) == 1 && client.getCarried().isEmpty(),
                "客户端槽位、游标和唯一武器数量一致");
        pending = AutoShotSupport.runOnServer(mc, player -> {
            require(action + "_server_menu", player.containerMenu instanceof ModificationComponentMenu, "仍在真实服务端菜单");
            var server = (ModificationComponentMenu) player.containerMenu;
            var mod = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(installedId);
            var component = (HeterograftComponent) mod.getComponent(HeterograftComponent.TYPE);
            require(action + "_server_state", component.getItem(0).is(Items.DIAMOND_SWORD) == equipped
                            && server.getSlot(0).getItem().is(Items.DIAMOND_SWORD) == equipped
                            && countMenu(server) == 1 && server.getCarried().isEmpty(),
                    "组件真实存储、服务端菜单和背包总数一致，无复制或吞物品");
            return null;
        });
    }

    private static int countMenu(ModificationComponentMenu menu) {
        return menu.slots.stream().map(slot -> slot.getItem()).filter(stack -> stack.is(Items.DIAMOND_SWORD))
                .mapToInt(ItemStack::getCount).sum() + (menu.getCarried().is(Items.DIAMOND_SWORD) ? menu.getCarried().getCount() : 0);
    }
    private static ModificationComponentMenu menu(Minecraft mc) { return (ModificationComponentMenu) mc.player.containerMenu; }
    private static void click(Minecraft mc, int slot, ClickType type) {
        mc.gameMode.handleInventoryMouseClick(menu(mc).containerId, slot, 0, type, mc.player);
    }
    private static void require(String name, boolean pass, String detail) {
        AutoShotSupport.check(PREFIX, name, pass, detail);
        if (!pass) throw new IllegalStateException(name + ": " + detail);
    }
    private static void next() { step++; age = 0; }
    private static void fail(Minecraft mc, String reason) {
        done = true; AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }
}
