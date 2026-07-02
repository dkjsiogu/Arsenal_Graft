package com.arsenalgraft.component;

import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 非空 ItemStack 的存取 / 过滤 / NBT 往返 —— 需要 Minecraft Bootstrap。
 *
 * 仅使用原版物品,不依赖本 mod 的注册项。accepts 断言只取高置信项
 * (武器有攻击力、ANY 判空),规避 1.20.5+ 物品系统组件化重构带来的不确定性。
 *
 * 纯 JUnit 下 {@code VanillaRegistries.createLookup()} 仍可能触发 Blocks 初始化失败。
 * 可用 -Darsenalgraft.enableMinecraftItemRoundTrip=true 做本地探测，但不能用 @Disabled 静默吞掉。
 */
class ComponentItemRoundTripTest {

    private static HolderLookup.Provider provider;

    @BeforeAll
    static void boot() {
        assumeTrue(Boolean.getBoolean("arsenalgraft.enableMinecraftItemRoundTrip"),
                "非空 ItemStack 往返测试被显式关闭");
        provider = McBootstrap.provider();
    }

    @Test
    void slotFilterAcceptsByItemKind() {
        assertTrue(SlotFilter.WEAPON.accepts(new ItemStack(Items.DIAMOND_SWORD)),
                "钻石剑有攻击力属性,应被 WEAPON 接受");
        assertFalse(SlotFilter.WEAPON.accepts(new ItemStack(Items.DIRT)),
                "泥土不是武器");
        assertTrue(SlotFilter.ANY.accepts(new ItemStack(Items.DIRT)),
                "ANY 接受任意非空物品");
        assertFalse(SlotFilter.ANY.accepts(ItemStack.EMPTY),
                "ANY 拒绝空物品");
        assertFalse(SlotFilter.ARMOR.accepts(new ItemStack(Items.DIRT)),
                "泥土不是护甲");
        assertTrue(SlotFilter.SHIELD.accepts(new ItemStack(Items.SHIELD)),
                "原版盾牌应被 SHIELD 接受");
        assertFalse(SlotFilter.SHIELD.accepts(new ItemStack(Items.DIAMOND_SWORD)),
                "武器不应进入 SHIELD 槽");
    }

    @Test
    void heterograftStoresAndRestoresWeapon() {
        HeterograftComponent c = HeterograftComponent.createCombatArms();  // 4 个武器臂
        assertTrue(c.setItem(0, new ItemStack(Items.DIAMOND_SWORD)));

        CompoundTag tag = c.serializeNBT(provider);
        HeterograftComponent restored = new HeterograftComponent();
        restored.deserializeNBT(provider, tag);

        ItemStack back = restored.getItem(0);
        assertFalse(back.isEmpty());
        assertEquals(Items.DIAMOND_SWORD, back.getItem());
    }

    @Test
    void heterograftRejectsItemFailingFilter() {
        HeterograftComponent c = HeterograftComponent.createCombatArms();  // WEAPON 过滤
        assertFalse(c.setItem(0, new ItemStack(Items.DIRT)), "泥土不应进入 WEAPON 槽");
        assertTrue(c.getItem(0).isEmpty());
    }

    @Test
    void inventoryStoresAndRestoresItem() {
        InventoryComponent c = new InventoryComponent(4, SlotType.INTERNAL, SlotFilter.ANY);
        assertTrue(c.setItem(1, new ItemStack(Items.GOLD_INGOT, 5)));

        CompoundTag tag = c.serializeNBT(provider);
        InventoryComponent restored = new InventoryComponent();
        restored.deserializeNBT(provider, tag);

        ItemStack back = restored.getItem(1);
        assertEquals(Items.GOLD_INGOT, back.getItem());
        assertEquals(5, back.getCount());
    }
}
