package com.arsenalgraft.menu;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.network.SyncModificationDataPacket;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class ModificationComponentMenu extends AbstractContainerMenu {

    public static final String COMPONENT_HETEROGRAFT = HeterograftComponent.TYPE;
    public static final String COMPONENT_INVENTORY = InventoryComponent.TYPE;
    public static final String COMPONENT_VOID_ASPECT = VoidAspectComponent.TYPE;
    public static final int SLOT_LEFT = 8;
    public static final int COMPONENT_SLOT_TOP = 34;
    public static final int PLAYER_INVENTORY_GAP = 22;
    private static final int VOID_ASPECT_PLAYER_INVENTORY_TOP = 132;
    private static final int MAX_COMPONENT_SLOT_INFO = 256;

    private final UUID modificationId;
    private final String componentType;
    private final ModificationComponentContainer componentContainer;
    private final int componentSlots;
    private final int componentRows;
    private final int componentColumns;

    public record SlotInfo(SlotFilter filter, @Nullable GripType gripType) {
        public String labelKey() {
            return gripType != null ? gripType.getTranslationKey() : filter.getTranslationKey();
        }
    }

    public record ComponentTarget(String componentType, Component title) {}

    public ModificationComponentMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory,
                buf.readUUID(),
                buf.readUtf(),
                ModificationComponentContainer.client(readSlotInfo(buf)));
    }

    public ModificationComponentMenu(int containerId, Inventory playerInventory,
                                     InstalledModification modification, String componentType) {
        this(containerId, playerInventory, modification.getSlotId(), componentType,
                createServerContainer(playerInventory.player, modification, componentType));
    }

    private ModificationComponentMenu(int containerId, Inventory playerInventory, UUID modificationId,
                                      String componentType, ModificationComponentContainer container) {
        super(ArsenalGraft.MODIFICATION_COMPONENT_MENU.get(), containerId);
        this.modificationId = modificationId;
        this.componentType = componentType;
        this.componentContainer = container;
        this.componentSlots = container.getContainerSize();
        this.componentColumns = Math.max(1, Math.min(9, componentSlots));
        this.componentRows = Math.max(1, (componentSlots + componentColumns - 1) / componentColumns);
        addComponentSlots();
        addPlayerInventorySlots(playerInventory);
    }

    public static Optional<ComponentTarget> findFirstConfigurableComponent(InstalledModification modification) {
        if (modification.getComponent(COMPONENT_HETEROGRAFT) instanceof HeterograftComponent) {
            return Optional.of(new ComponentTarget(COMPONENT_HETEROGRAFT, titleFor(modification, "gui.arsenalgraft.configure_arms")));
        }
        if (modification.getComponent(COMPONENT_VOID_ASPECT) instanceof VoidAspectComponent
                && modification.getComponent(COMPONENT_INVENTORY) instanceof InventoryComponent) {
            return Optional.of(new ComponentTarget(COMPONENT_VOID_ASPECT, titleFor(modification, "gui.arsenalgraft.configure_void_aspect")));
        }
        if (modification.getComponent(COMPONENT_INVENTORY) instanceof InventoryComponent inventory) {
            String titleKey = inventory.getSlotFilter() == SlotFilter.WEAPON
                    ? "gui.arsenalgraft.configure_weapons"
                    : "gui.arsenalgraft.configure_storage";
            return Optional.of(new ComponentTarget(COMPONENT_INVENTORY, titleFor(modification, titleKey)));
        }
        return Optional.empty();
    }

    public static boolean hasConfigurableComponent(InstalledModification modification) {
        return findFirstConfigurableComponent(modification).isPresent();
    }

    public static void writeOpenData(FriendlyByteBuf buf, InstalledModification modification, String componentType) {
        ModificationComponentContainer container = createServerContainer(null, modification, componentType);
        buf.writeUUID(modification.getSlotId());
        buf.writeUtf(componentType);
        writeSlotInfo(buf, container.slotInfo());
    }

    private static Component titleFor(InstalledModification modification, String key) {
        ModificationTemplate template = modification.getTemplate();
        Component name = template != null ? template.getDisplayName() : Component.literal(modification.getTemplateId().toString());
        return Component.translatable(key, name);
    }

    private static ModificationComponentContainer createServerContainer(@Nullable Player player,
                                                                       InstalledModification modification,
                                                                       String componentType) {
        if (COMPONENT_HETEROGRAFT.equals(componentType)
                && modification.getComponent(COMPONENT_HETEROGRAFT) instanceof HeterograftComponent heterograft) {
            return ModificationComponentContainer.of(player, heterograft);
        }
        if (COMPONENT_INVENTORY.equals(componentType)
                && modification.getComponent(COMPONENT_INVENTORY) instanceof InventoryComponent inventory) {
            return ModificationComponentContainer.of(player, inventory);
        }
        if (COMPONENT_VOID_ASPECT.equals(componentType)
                && modification.getComponent(COMPONENT_VOID_ASPECT) instanceof VoidAspectComponent
                && modification.getComponent(COMPONENT_INVENTORY) instanceof InventoryComponent inventory) {
            return ModificationComponentContainer.of(player, inventory);
        }
        return ModificationComponentContainer.client(List.of());
    }

    private static void writeSlotInfo(FriendlyByteBuf buf, List<SlotInfo> info) {
        buf.writeVarInt(info.size());
        for (SlotInfo slot : info) {
            buf.writeUtf(slot.filter().getId());
            buf.writeUtf(slot.gripType() != null ? slot.gripType().getId() : "");
        }
    }

    private static List<SlotInfo> readSlotInfo(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_COMPONENT_SLOT_INFO) {
            throw new DecoderException("Invalid component slot info count: " + count);
        }
        List<SlotInfo> info = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            SlotFilter filter = SlotFilter.fromId(buf.readUtf());
            String gripId = buf.readUtf();
            GripType grip = gripId.isEmpty() ? null : GripType.fromId(gripId);
            info.add(new SlotInfo(filter, grip));
        }
        return info;
    }

    private void addComponentSlots() {
        if (COMPONENT_VOID_ASPECT.equals(componentType)) {
            for (int i = 0; i < componentSlots; i++) {
                int col = i % 3;
                int row = i / 3;
                addSlot(new ModificationComponentSlot(componentContainer, i,
                        24 + col * 56, 58 + row * 24));
            }
            return;
        }
        int startX = SLOT_LEFT + Math.max(0, (9 - componentColumns) * 9);
        for (int i = 0; i < componentSlots; i++) {
            int col = i % componentColumns;
            int row = i / componentColumns;
            addSlot(new ModificationComponentSlot(componentContainer, i,
                    startX + col * 18, COMPONENT_SLOT_TOP + row * 18));
        }
    }

    private void addPlayerInventorySlots(Inventory playerInventory) {
        int inventoryY = playerInventoryTop();
        for (int row = 0; row < 3; ++row) {
            for (int col = 0; col < 9; ++col) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, SLOT_LEFT + col * 18, inventoryY + row * 18));
            }
        }
        for (int col = 0; col < 9; ++col) {
            addSlot(new Slot(playerInventory, col, SLOT_LEFT + col * 18, inventoryY + 58));
        }
    }

    @Override
    @Nonnull
    public ItemStack quickMoveStack(@Nonnull Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack current = slot.getItem();
        ItemStack original = current.copy();
        if (index < componentSlots) {
            if (!moveItemStackTo(current, componentSlots, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(current, 0, componentSlots, false)) {
            return ItemStack.EMPTY;
        }
        if (current.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, current);
        return original;
    }

    @Override
    public boolean stillValid(@Nonnull Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification modification = data.getModification(modificationId);
        return modification != null && modification.getComponent(componentType) != null && componentContainer.stillValid(player);
    }

    @Override
    public void removed(@Nonnull Player player) {
        super.removed(player);
        if (!player.level().isClientSide && player instanceof ServerPlayer serverPlayer) {
            MechanicalArmWeaponCache.invalidate(serverPlayer.getUUID());
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    public List<SlotInfo> componentSlotInfo() {
        return componentContainer.slotInfo();
    }

    public int componentSlots() {
        return componentSlots;
    }

    public int componentRows() {
        return componentRows;
    }

    public int componentColumns() {
        return componentColumns;
    }

    public int playerInventoryTop() {
        if (COMPONENT_VOID_ASPECT.equals(componentType)) {
            return VOID_ASPECT_PLAYER_INVENTORY_TOP;
        }
        return COMPONENT_SLOT_TOP + componentRows * 18 + PLAYER_INVENTORY_GAP;
    }

    public String componentType() {
        return componentType;
    }

    public UUID modificationId() {
        return modificationId;
    }
}
