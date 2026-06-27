package com.arsenalgraft.component;

import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * InventoryComponent 配置与 NBT 恢复测试 —— 仅空物品。
 *
 * 构造组件会触及 ItemStack.EMPTY,故需先做一次尽力 Bootstrap(见 {@link McBootstrap})。
 * 锁定本次新增的"SlotType/SlotFilter 从 NBT 恢复"逻辑。
 */
class InventoryComponentLogicTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void slotTypeAndFilterRestoredFromNbt() {
        InventoryComponent original = new InventoryComponent(3, SlotType.HAND, SlotFilter.WEAPON);
        CompoundTag tag = original.serializeNBT(null);

        InventoryComponent restored = new InventoryComponent();  // 默认 9 / INTERNAL / ANY
        restored.deserializeNBT(null, tag);

        assertEquals(3, restored.getSlotCount());
        assertEquals(SlotType.HAND, restored.getSlotType());
        assertEquals(SlotFilter.WEAPON, restored.getSlotFilter());
    }

    @Test
    void slotCountRestoredFromNbt() {
        InventoryComponent original = new InventoryComponent(16, SlotType.INTERNAL);
        CompoundTag tag = original.serializeNBT(null);

        InventoryComponent restored = new InventoryComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(16, restored.getSlotCount());
    }

    @Test
    void slotCountRestoredFromNbtIsCapped() {
        InventoryComponent original = new InventoryComponent(16, SlotType.INTERNAL);
        CompoundTag tag = original.serializeNBT(null);
        tag.putInt("SlotCount", 1000000);

        InventoryComponent restored = new InventoryComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(InventoryComponent.MAX_SLOT_COUNT, restored.getSlotCount());
    }

    @Test
    void emptyItemAlwaysAccepted() {
        InventoryComponent c = new InventoryComponent(2, SlotType.INTERNAL, SlotFilter.WEAPON);
        // 即便过滤器是 WEAPON,空物品也应放行(用于清空槽位)
        assertTrue(c.setItem(0, ItemStack.EMPTY));
    }

    @Test
    void setItemOutOfBoundsReturnsFalse() {
        InventoryComponent c = new InventoryComponent(2, SlotType.INTERNAL, SlotFilter.ANY);
        assertFalse(c.setItem(-1, ItemStack.EMPTY));
        assertFalse(c.setItem(99, ItemStack.EMPTY));
    }
}
