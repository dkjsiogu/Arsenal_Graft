package com.arsenalgraft.combat;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecondaryWeaponAttributeHandlerTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void heterograftAttackWeaponsAreCollectedForSecondaryAttributes() {
        ModificationTemplate template = ModificationTemplate.builder(id("heterograft_attribute_source"))
                .addComponent(new StubHeterograftComponent(List.of(
                        new HeterograftComponent.HeldItemInfo(ItemStack.EMPTY, 0, GripType.WEAPON_ACTIVE),
                        new HeterograftComponent.HeldItemInfo(ItemStack.EMPTY, 1, GripType.PHANTOM_GRIP)
                )))
                .build();
        InstalledModification installed = new InstalledModification(template);

        List<ItemStack> weapons = SecondaryWeaponAttributeHandler.collectSecondaryWeapons(
                List.of(installed),
                ignored -> true
        );

        assertEquals(1, weapons.size());
    }

    @Test
    void onlyWeaponFilteredInventoryContributesSecondaryAttributes() {
        InventoryComponent anyInventory = new InventoryComponent(1, SlotType.BACK, SlotFilter.ANY);
        InventoryComponent weaponInventory = new InventoryComponent(1, SlotType.HAND, SlotFilter.WEAPON);

        assertFalse(SecondaryWeaponAttributeHandler.contributesSecondaryWeaponAttributes(anyInventory));
        assertTrue(SecondaryWeaponAttributeHandler.contributesSecondaryWeaponAttributes(weaponInventory));
    }

    @Test
    void invalidatePlayerCacheClearsRespawnState() throws Exception {
        UUID playerId = UUID.randomUUID();
        lastSecondaryWeapons().put(playerId, List.of(ItemStack.EMPTY));
        appliedModifiers().put(playerId, Set.of());

        SecondaryWeaponAttributeHandler.invalidatePlayerCache(playerId);

        assertFalse(lastSecondaryWeapons().containsKey(playerId));
        assertFalse(appliedModifiers().containsKey(playerId));
    }

    @Test
    void secondaryModifierIdKeepsSameAttributeEntriesDistinct() {
        ResourceLocation first = SecondaryWeaponAttributeHandler.secondaryModifierId(0, 0, Attributes.ARMOR);
        ResourceLocation second = SecondaryWeaponAttributeHandler.secondaryModifierId(0, 1, Attributes.ARMOR);

        assertNotEquals(first, second);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, List<ItemStack>> lastSecondaryWeapons() throws Exception {
        Field field = SecondaryWeaponAttributeHandler.class.getDeclaredField("lastSecondaryWeapons");
        field.setAccessible(true);
        return (Map<UUID, List<ItemStack>>) field.get(null);
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Set<?>> appliedModifiers() throws Exception {
        Field field = SecondaryWeaponAttributeHandler.class.getDeclaredField("appliedModifiers");
        field.setAccessible(true);
        return (Map<UUID, Set<?>>) field.get(null);
    }

    private static final class StubHeterograftComponent extends HeterograftComponent {
        private final List<HeldItemInfo> heldItems;

        private StubHeterograftComponent(List<HeldItemInfo> heldItems) {
            this.heldItems = heldItems;
        }

        @Override
        public List<HeldItemInfo> getAllHeldItems() {
            return heldItems;
        }

        @Override
        public IModificationComponent copy() {
            return new StubHeterograftComponent(heldItems);
        }
    }
}
