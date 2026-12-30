package com.arsenalgraft.menu;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 持有一件真实装备的工坊；付款、改造与返还均由服务器处理。 */
public final class EquipmentGraftMenu extends AbstractContainerMenu {
    private final SimpleContainer equipment = new SimpleContainer(1);
    private final Player owner;
    private final DataSlot status = DataSlot.standalone();

    public EquipmentGraftMenu(int id, Inventory inventory, FriendlyByteBuf ignored) { this(id, inventory); }

    public EquipmentGraftMenu(int id, Inventory inventory) {
        super(ArsenalGraft.EQUIPMENT_GRAFT_MENU.get(), id);
        owner = inventory.player;
        addDataSlot(status);
        addSlot(new Slot(equipment, 0, 20, 48) {
            @Override public boolean mayPlace(ItemStack stack) { return EquipmentGraft.eligible(stack); }
            @Override public int getMaxStackSize() { return 1; }
        });
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, 184 + col * 18, 112 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 184 + col * 18, 170));
        equipment.addListener(container -> { status.set(0); broadcastChanges(); });
    }

    public ItemStack equipment() { return equipment.getItem(0); }
    public int status() { return status.get(); }

    public void setActionStatus(int code) {
        status.set(code);
        broadcastChanges();
    }

    public void replaceEquipment(ItemStack result, int statusCode) {
        equipment.setItem(0, result);
        status.set(statusCode);
        broadcastChanges();
    }

    public static int buttonId(EquipmentGraft.Quote quote) {
        return (quote.repair() ? 256 : 0) + quote.route().ordinal() * 8 + quote.level();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer server) || player != owner || !stillValid(player)) return false;
        boolean repair = id >= 256;
        int action = repair ? id - 256 : id;
        int route = action / 8;
        if (route < 0 || route >= RiftRitualRoute.values().length) return false;
        ItemStack original = equipment().copy();
        var quote = EquipmentGraft.quote(original, RiftRitualRoute.values()[route], repair);
        if (quote == null || buttonId(quote) != id) { status.set(3); return false; }
        var payment = MaterialPayment.prepare(player, quote.materials(), quote.tier(), quote.chips());
        if (payment == null) { status.set(2); return false; }
        Boolean paid = payment.execute(() -> {
            if (!ItemStack.matches(original, equipment())) return null;
            ItemStack result = EquipmentGraft.apply(original, quote);
            if (result == null) return null;
            equipment.setItem(0, result);
            return true;
        });
        if (paid == null) { status.set(3); return false; }
        status.set(1);
        server.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F,
                quote.route() == RiftRitualRoute.MAGIC ? 1.4F : 0.9F);
        server.serverLevel().sendParticles(switch (quote.route()) {
                    case MAGIC -> ParticleTypes.ENCHANT;
                    case MECHANICAL -> ParticleTypes.ELECTRIC_SPARK;
                    case FLESH -> ParticleTypes.HAPPY_VILLAGER;
                },
                player.getX(), player.getY() + 1, player.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
        ConquestRuntime.sync(server);
        broadcastChanges();
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (!(index == 0 ? moveItemStackTo(stack, 1, slots.size(), true) : moveItemStackTo(stack, 0, 1, false)))
            return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    @Override public boolean stillValid(Player player) { return player == owner && player.isAlive(); }

    /** 在登出存盘前返还菜单与鼠标中的实物，避免原版移除阶段把它们变成掉落物。 */
    public void returnBeforeLogout(ServerPlayer player) {
        if (!player.isAlive()) return;
        ItemStack carried = getCarried();
        setCarried(ItemStack.EMPTY);
        player.getInventory().placeItemBackInInventory(carried, false);
        player.getInventory().placeItemBackInInventory(equipment.removeItemNoUpdate(0), false);
        player.doCloseContainer();
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) clearContainer(player, equipment);
    }
}
