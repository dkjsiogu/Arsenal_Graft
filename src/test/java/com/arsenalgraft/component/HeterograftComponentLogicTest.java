package com.arsenalgraft.component;

import com.arsenalgraft.api.ArmConfig;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HeterograftComponent 槽位逻辑与 NBT 往返测试。
 *
 * 构造组件会触及 ItemStack.EMPTY,故需先做一次尽力 Bootstrap(见 {@link McBootstrap})。
 * 全部使用空物品,序列化不触发 ItemStack 编解码,provider 传 null 安全。
 * 非空物品的恢复见 ComponentItemRoundTripTest。
 */
class HeterograftComponentLogicTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void slotsCalculatedFromConfigsWhenLarger() {
        // configs 跨到 slot 5,但请求 slots=2 → 取较大者 6
        List<ArmConfig> configs = List.of(
                new ArmConfig(0, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(5, GripType.CASTING_FOCUS, SlotFilter.ANY)
        );
        HeterograftComponent c = new HeterograftComponent(2, configs);
        assertEquals(6, c.getTotalSlots(), "totalSlots 应取请求值与配置最大槽位的较大者");
    }

    @Test
    void requestedSlotsHonoredAndMissingFilled() {
        List<ArmConfig> configs = List.of(
                new ArmConfig(0, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON)
        );
        HeterograftComponent c = new HeterograftComponent(8, configs);
        assertEquals(8, c.getTotalSlots());
        // fillMissingArmConfigs 应补齐到 8 条
        assertEquals(8, c.getArmConfigs().size(), "缺失的槽位应被补齐为默认配置");
    }

    @Test
    void sparseSlotMappingByIndexNotPosition() {
        // 乱序 + 稀疏:slot 2 在前、slot 0 在后,中间缺 1
        List<ArmConfig> configs = List.of(
                new ArmConfig(2, GripType.PHANTOM_GRIP, SlotFilter.ANY),
                new ArmConfig(0, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON)
        );
        HeterograftComponent c = new HeterograftComponent(configs);
        assertEquals(3, c.getTotalSlots());  // max slot 2 + 1

        // 按 slotIndex 查找,而非列表下标
        assertEquals(GripType.PHANTOM_GRIP, c.getArmGripType(2));
        assertEquals(GripType.WEAPON_ACTIVE, c.getArmGripType(0));

        // 修改 slot 2 不应错位影响 slot 0
        c.setArmGripType(2, GripType.CASTING_FOCUS);
        assertEquals(GripType.CASTING_FOCUS, c.getArmGripType(2));
        assertEquals(GripType.WEAPON_ACTIVE, c.getArmGripType(0));
    }

    @Test
    void getItemOutOfBoundsReturnsEmpty() {
        HeterograftComponent c = new HeterograftComponent(4);
        assertTrue(c.getItem(-1).isEmpty());
        assertTrue(c.getItem(4).isEmpty());
        assertTrue(c.getItem(99).isEmpty());
    }

    @Test
    void emptyComponentNbtRoundTripPreservesConfig() {
        HeterograftComponent original = HeterograftComponent.createSixArms();
        CompoundTag tag = original.serializeNBT(null);  // 空物品 → provider 未被使用

        HeterograftComponent restored = new HeterograftComponent();  // 默认 4 臂
        restored.deserializeNBT(null, tag);

        assertEquals(6, restored.getTotalSlots());
        List<ArmConfig> orig = original.getArmConfigs();
        List<ArmConfig> back = restored.getArmConfigs();
        assertEquals(orig.size(), back.size());
        for (int i = 0; i < orig.size(); i++) {
            assertEquals(orig.get(i).gripType(), back.get(i).gripType(), "slot " + i + " gripType");
            assertEquals(orig.get(i).itemFilter(), back.get(i).itemFilter(), "slot " + i + " filter");
        }
    }

    @Test
    void missingArmConfigsUsesConstructorDefaults() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", true);
        tag.putInt("TotalSlots", 4);

        HeterograftComponent restored = new HeterograftComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(GripType.WEAPON_ACTIVE, restored.getArmGripType(0));
        assertEquals(GripType.WEAPON_ACTIVE, restored.getArmGripType(1));
        assertEquals(GripType.PHANTOM_GRIP, restored.getArmGripType(2));
        assertEquals(GripType.PHANTOM_GRIP, restored.getArmGripType(3));
    }

    @Test
    void armConfigSaveLoadRoundTrip() {
        ArmConfig original = new ArmConfig(3, GripType.CASTING_FOCUS, SlotFilter.TOOL);
        ArmConfig restored = ArmConfig.load(original.save());
        assertEquals(original, restored);  // record 自动 equals
    }
}
