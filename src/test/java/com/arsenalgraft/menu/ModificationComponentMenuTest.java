package com.arsenalgraft.menu;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配置菜单的组件选择契约。
 *
 * <p>`framework-api.md` 把优先级写成 heterograft &gt; void_aspect 配对仓 &gt; inventory,
 * 客户端只发一个改造 UUID,由服务端决定打开哪个组件。这个顺序此前没有任何断言——
 * 一旦被后来的组件插队,玩家点开机械臂会看到储物格,而这在真机里才看得出来。
 */
class ModificationComponentMenuTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    private static InstalledModification withComponents(String name, Object... components) {
        ModificationTemplate.Builder builder = ModificationTemplate.builder(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", name));
        for (Object component : components) {
            builder.addComponent((com.arsenalgraft.component.IModificationComponent) component);
        }
        return new InstalledModification(builder.build());
    }

    private static String selectedType(InstalledModification modification) {
        Optional<ModificationComponentMenu.ComponentTarget> target =
                ModificationComponentMenu.findFirstConfigurableComponent(modification);
        assertTrue(target.isPresent(), "应当选中一个可配置组件");
        return target.get().componentType();
    }

    @Test
    void heterograftWinsOverEverythingElse() {
        InstalledModification modification = withComponents("arms_and_storage",
                new InventoryComponent(4, SlotType.INTERNAL, SlotFilter.ANY),
                new HeterograftComponent(),
                new VoidAspectComponent());
        assertEquals(HeterograftComponent.TYPE, selectedType(modification));
    }

    @Test
    void voidAspectWinsOverPlainInventoryWhenPaired() {
        InstalledModification modification = withComponents("void_aspect_paired",
                new InventoryComponent(3, SlotType.INTERNAL, SlotFilter.SPELL_BOOK),
                new VoidAspectComponent());
        assertEquals(VoidAspectComponent.TYPE, selectedType(modification));
    }

    /** Void Aspect 没有配对仓时不该被选中——它的槽位来自那个 inventory。 */
    @Test
    void unpairedVoidAspectFallsThrough() {
        InstalledModification modification = withComponents("void_aspect_alone",
                new VoidAspectComponent());
        assertFalse(ModificationComponentMenu.findFirstConfigurableComponent(modification).isPresent());
    }

    @Test
    void plainInventoryIsSelectedWhenNothingElseMatches() {
        InstalledModification modification = withComponents("storage_only",
                new InventoryComponent(6, SlotType.INTERNAL, SlotFilter.ANY));
        assertEquals(InventoryComponent.TYPE, selectedType(modification));
    }

    @Test
    void modificationWithoutConfigurableComponentsOpensNothing() {
        InstalledModification modification = withComponents("inert");
        assertFalse(ModificationComponentMenu.findFirstConfigurableComponent(modification).isPresent());
        assertFalse(ModificationComponentMenu.hasConfigurableComponent(modification));
    }

    @Test
    void hasConfigurableComponentAgreesWithSelection() {
        InstalledModification configurable = withComponents("configurable",
                new InventoryComponent(2, SlotType.INTERNAL, SlotFilter.WEAPON));
        assertTrue(ModificationComponentMenu.hasConfigurableComponent(configurable));
        assertEquals(InventoryComponent.TYPE, selectedType(configurable));
    }
}
