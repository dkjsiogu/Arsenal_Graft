package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 副武器属性处理器
 *
 * 负责将副武器槽位中的武器属性动态应用到玩家身上
 * 这样mod武器的护甲、速度等被动属性也能生效
 *
 * 工作原理：
 * - 在玩家tick时检查副武器槽位
 * - 将副武器的属性作为临时修饰符应用到玩家
 * - 当武器变化时更新修饰符
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public class SecondaryWeaponAttributeHandler {

    // 已应用的属性修饰符 (玩家UUID -> 修饰符ID列表)
    private static final Map<UUID, Set<AppliedModifier>> appliedModifiers = new ConcurrentHashMap<>();

    // 属性修饰符前缀
    private static final String MODIFIER_PREFIX = "arsenalgraft_secondary_";

    // 上次检查的副武器状态（用于检测变化）
    private static final Map<UUID, List<ItemStack>> lastSecondaryWeapons = new ConcurrentHashMap<>();

    /**
     * 每tick检查并更新副武器属性
     */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();

        // 只在服务端处理
        if (player.level().isClientSide()) {
            return;
        }

        // 每20tick检查一次（1秒），减少性能开销
        if (player.tickCount % 20 != 0) {
            return;
        }

        // 获取当前副武器列表
        List<ItemStack> currentWeapons = getSecondaryWeapons(player);
        List<ItemStack> previousWeapons = lastSecondaryWeapons.getOrDefault(player.getUUID(), List.of());

        // 检查是否有变化
        if (!weaponsChanged(currentWeapons, previousWeapons)) {
            return;
        }

        // 更新属性
        updateSecondaryWeaponAttributes(player, currentWeapons);
        lastSecondaryWeapons.put(player.getUUID(), new ArrayList<>(currentWeapons));
    }

    /**
     * 更新副武器属性
     */
    private static void updateSecondaryWeaponAttributes(Player player, List<ItemStack> weapons) {
        UUID playerId = player.getUUID();

        // 移除旧的修饰符
        removeAllModifiers(player);

        // 如果没有副武器，直接返回
        if (weapons.isEmpty()) {
            return;
        }

        Set<AppliedModifier> newModifiers = new HashSet<>();

        try {
            // 为每把副武器应用属性
            for (int i = 0; i < weapons.size(); i++) {
                ItemStack weapon = weapons.get(i);
                if (weapon.isEmpty()) continue;

                ItemAttributeModifiers itemModifiers = weapon.getAttributeModifiers();

                int modifierIndex = 0;
                for (var entry : itemModifiers.modifiers()) {
                    int entryIndex = modifierIndex++;
                    var attribute = entry.attribute();
                    AttributeModifier originalMod = entry.modifier();
                    EquipmentSlotGroup slotGroup = entry.slot();

                    if (slotGroup != EquipmentSlotGroup.MAINHAND && slotGroup != EquipmentSlotGroup.ANY) {
                        continue;
                    }

                    if (attribute.equals(Attributes.ATTACK_DAMAGE) || attribute.equals(Attributes.ATTACK_SPEED)) {
                        continue;
                    }

                    ResourceLocation modifierId = secondaryModifierId(i, entryIndex, attribute);
                    AttributeModifier newMod = new AttributeModifier(
                            modifierId,
                            originalMod.amount(),
                            originalMod.operation()
                    );

                    var attrInstance = player.getAttribute(attribute);
                    if (attrInstance != null) {
                        attrInstance.removeModifier(modifierId);
                        attrInstance.addTransientModifier(newMod);
                        newModifiers.add(new AppliedModifier(attribute, modifierId));

                        ArsenalGraft.LOGGER.debug("应用副武器属性: {} -> {} ({})",
                                weapon.getHoverName().getString(),
                                attribute.getRegisteredName(),
                                originalMod.amount());
                    }
                }
            }
        } catch (RuntimeException e) {
            removeAppliedModifiers(player, newModifiers);
            throw e;
        }

        appliedModifiers.put(playerId, newModifiers);
    }

    /**
     * 移除所有已应用的修饰符
     */
    private static void removeAllModifiers(Player player) {
        UUID playerId = player.getUUID();
        Set<AppliedModifier> modifiers = appliedModifiers.remove(playerId);

        if (modifiers == null || modifiers.isEmpty()) {
            return;
        }

        for (AppliedModifier modifier : modifiers) {
            var attrInstance = player.getAttribute(modifier.attribute());
            if (attrInstance != null) {
                attrInstance.removeModifier(modifier.id());
            }
        }
    }

    private static void removeAppliedModifiers(Player player, Set<AppliedModifier> modifiers) {
        for (AppliedModifier modifier : modifiers) {
            var attrInstance = player.getAttribute(modifier.attribute());
            if (attrInstance != null) {
                attrInstance.removeModifier(modifier.id());
            }
        }
    }

    static ResourceLocation secondaryModifierId(int weaponIndex, int modifierIndex, Holder<Attribute> attribute) {
        return ResourceLocation.fromNamespaceAndPath(
                ArsenalGraft.MODID,
                MODIFIER_PREFIX + weaponIndex + "_" + modifierIndex + "_"
                        + attribute.getRegisteredName().replace(":", "_")
        );
    }

    private record AppliedModifier(Holder<Attribute> attribute, ResourceLocation id) {
    }

    /**
     * 获取玩家的副武器列表
     */
    private static List<ItemStack> getSecondaryWeapons(Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return collectSecondaryWeapons(data.getAllModifications());
    }

    static List<ItemStack> collectSecondaryWeapons(Collection<InstalledModification> modifications) {
        return collectSecondaryWeapons(modifications, WeaponUtils::isWeapon);
    }

    static List<ItemStack> collectSecondaryWeapons(Collection<InstalledModification> modifications,
                                                   Predicate<ItemStack> weaponPredicate) {
        List<ItemStack> weapons = new ArrayList<>();

        for (InstalledModification mod : modifications) {
            if (!mod.isActive()) continue;

            for (var component : mod.getComponents().values()) {
                if (component instanceof HeterograftComponent heteroComp) {
                    for (var heldItem : heteroComp.getAllHeldItems()) {
                        if (heldItem.gripType().canAttack() && weaponPredicate.test(heldItem.item())) {
                            weapons.add(heldItem.item());
                        }
                    }
                } else if (component instanceof InventoryComponent invComp) {
                    if (!contributesSecondaryWeaponAttributes(invComp)) {
                        continue;
                    }
                    // 从武器槽位获取物品
                    for (int i = 0; i < invComp.getSlotCount(); i++) {
                        ItemStack item = invComp.getItem(i);
                        if (!item.isEmpty() && weaponPredicate.test(item)) {
                            weapons.add(item);
                        }
                    }
                }
            }
        }

        return weapons;
    }

    static boolean contributesSecondaryWeaponAttributes(InventoryComponent inventory) {
        return inventory.getSlotFilter() == com.arsenalgraft.api.SlotFilter.WEAPON;
    }

    /**
     * 检查武器列表是否有变化
     */
    private static boolean weaponsChanged(List<ItemStack> current, List<ItemStack> previous) {
        if (current.size() != previous.size()) {
            return true;
        }

        for (int i = 0; i < current.size(); i++) {
            if (!ItemStack.isSameItemSameComponents(current.get(i), previous.get(i))) {
                return true;
            }
        }

        return false;
    }

    /**
     * 玩家退出时清理
     */
    public static void onPlayerLogout(Player player) {
        removeAllModifiers(player);
        invalidatePlayerCache(player.getUUID());
    }

    public static void invalidatePlayerCache(UUID playerId) {
        appliedModifiers.remove(playerId);
        lastSecondaryWeapons.remove(playerId);
    }
}
