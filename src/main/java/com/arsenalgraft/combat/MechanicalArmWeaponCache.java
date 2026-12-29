package com.arsenalgraft.combat;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 机械臂武器缓存 - 避免每帧/每次攻击重复查询
 *
 * 缓存策略：
 * - 每个玩家独立缓存
 * - 缓存有效期：默认10 tick（0.5秒）
 * - 改造变更时手动失效
 */
public class MechanicalArmWeaponCache {

    // 玩家UUID -> 缓存条目
    private static final Map<CacheKey, CacheEntry> playerCaches = new ConcurrentHashMap<>();

    // 缓存有效期（tick）
    private static final int CACHE_TTL_TICKS = 10;

    /**
     * 获取玩家的机械臂武器（带缓存）
     */
    public static List<WeaponSlotInfo> getWeapons(Player player) {
        UUID playerId = player.getUUID();
        CacheKey key = new CacheKey(playerId, player.level().isClientSide);
        long currentTick = player.level().getGameTime();

        CacheEntry cache = playerCaches.get(key);

        // 检查缓存是否有效
        if (cache != null && cache.isValid(currentTick)) {
            return cache.weapons;
        }

        // 重新获取武器列表
        List<WeaponSlotInfo> weapons = fetchWeaponsFromModifications(player);
        List<RenderArmSlot> renderArms = fetchRenderArmsFromModifications(player);

        // 更新缓存
        playerCaches.put(key, new CacheEntry(weapons, renderArms, currentTick));

        return weapons;
    }

    /** Render-only arm slots. Empty weapon slots are deliberately retained so an installed arm is visible. */
    public static List<RenderArmSlot> getRenderArms(Player player) {
        UUID playerId = player.getUUID();
        CacheKey key = new CacheKey(playerId, player.level().isClientSide);
        long currentTick = player.level().getGameTime();
        CacheEntry cache = playerCaches.get(key);
        if (cache != null && cache.isValid(currentTick)) return cache.renderArms;
        List<WeaponSlotInfo> weapons = fetchWeaponsFromModifications(player);
        List<RenderArmSlot> renderArms = fetchRenderArmsFromModifications(player);
        playerCaches.put(key, new CacheEntry(weapons, renderArms, currentTick));
        return renderArms;
    }

    /**
     * 使缓存失效
     */
    public static void invalidate(UUID playerId) {
        playerCaches.remove(new CacheKey(playerId, false));
        playerCaches.remove(new CacheKey(playerId, true));
    }

    /**
     * 使所有缓存失效
     */
    public static void invalidateAll() {
        playerCaches.clear();
    }

    /** 超过该 tick 数未被读取的条目视为死条目,由 {@link #prune} 清扫。 */
    private static final long PRUNE_AFTER_TICKS = 600L;

    /**
     * 清扫长时间未访问的条目(客户端 tick 调用)。
     *
     * <p>TTL 到期只是读侧判定失效,条目本身不驱逐——远程玩家退出渲染范围后条目会常驻到断线。
     * 游戏时间双端同钟,单机集成服的共享表也安全。</p>
     */
    public static void prune(long currentTick) {
        playerCaches.entrySet().removeIf(
                entry -> currentTick - entry.getValue().createdTick > PRUNE_AFTER_TICKS);
    }

    /**
     * 从改造系统获取武器列表（仅主动武器，用于攻击）
     *
     * <p>客户端渲染远程玩家时读 {@link RemotePlayerModifications} 的同步快照,
     * 其余场景(服务端结算、本地玩家)走 capability 真源。</p>
     */
    private static List<WeaponSlotInfo> fetchWeaponsFromModifications(Player player) {
        List<WeaponSlotInfo> weapons = new ArrayList<>();
        int globalSlotIndex = 0;

        PlayerModificationData data = RemotePlayerModifications.view(player);

        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;

            for (var component : mod.getComponents().values()) {
                // 优先处理 HeterograftComponent（异质移植）
                if (component instanceof HeterograftComponent heteroComp) {
                    // 只获取主动武器（canAttack = true）
                    for (var heldItem : heteroComp.getAllHeldItems()) {
                        if (heldItem.gripType().canAttack() && WeaponUtils.isWeapon(heldItem.item())) {
                            weapons.add(new WeaponSlotInfo(
                                    heldItem.item(),
                                    globalSlotIndex,
                                    mod.getId(),
                                    heldItem.gripType(),
                                    heldItemCooldownKey(mod.getId(), heldItem.slotIndex())
                            ));
                            globalSlotIndex++;
                        }
                    }
                }
                // 兼容旧的 InventoryComponent
                else if (component instanceof InventoryComponent invComp) {
                    if (!isWeaponInventoryComponent(invComp)) continue;

                    for (int i = 0; i < invComp.getSlotCount(); i++) {
                        ItemStack item = invComp.getItem(i);
                        if (!item.isEmpty() && WeaponUtils.isWeapon(item)) {
                            weapons.add(new WeaponSlotInfo(
                                    item,
                                    globalSlotIndex,
                                    mod.getId(),
                                    GripType.WEAPON_ACTIVE,
                                    inventoryCooldownKey(mod.getId(), i)
                            ));
                            globalSlotIndex++;
                        }
                    }
                }
            }
        }

        return weapons;
    }

    private static List<RenderArmSlot> fetchRenderArmsFromModifications(Player player) {
        List<RenderArmSlot> arms = new ArrayList<>();
        PlayerModificationData data = RemotePlayerModifications.view(player);
        int slot = 0;
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;
            for (var component : mod.getComponents().values()) {
                if (component instanceof HeterograftComponent hetero) {
                    for (var config : hetero.getArmConfigs()) {
                        if (config.slotIndex() < 0
                                || config.slotIndex() >= hetero.getTotalSlots()) continue;
                        ItemStack item = hetero.getItem(config.slotIndex());
                        arms.add(new RenderArmSlot(item, mod.getTemplateId(), mod.getId(), slot++,
                                config.gripType(), item.isEmpty()));
                    }
                } else if (component instanceof InventoryComponent inv
                        && inv.getSlotFilter() == SlotFilter.WEAPON) {
                    for (int i = 0; i < inv.getSlotCount(); i++) {
                        ItemStack item = inv.getItem(i);
                        arms.add(new RenderArmSlot(item, mod.getTemplateId(), mod.getId(), slot++,
                                GripType.WEAPON_ACTIVE, item.isEmpty()));
                    }
                }
            }
        }
        return arms;
    }

    /**
     * 检查改造是否有武器类型的物品栏组件
     */
    private static boolean isWeaponInventoryComponent(InventoryComponent invComp) {
        return invComp.getSlotFilter() == SlotFilter.WEAPON;
    }

    static String heldItemCooldownKey(String modificationId, int slotIndex) {
        return modificationId + ":held:" + slotIndex;
    }

    static String inventoryCooldownKey(String modificationId, int slotIndex) {
        return modificationId + ":inventory:" + slotIndex;
    }

    /**
     * 武器槽位信息
     */
    public record WeaponSlotInfo(ItemStack weapon, int slotIndex, String modificationId, GripType gripType,
                                 String cooldownKey) {
        public WeaponSlotInfo(ItemStack weapon, int slotIndex, String modificationId, GripType gripType) {
            this(weapon, slotIndex, modificationId, gripType, MultiWeaponAttackHandler.toSlotId(slotIndex));
        }

        public ItemStack copy() {
            return weapon.copy();
        }
    }

    public record RenderArmSlot(ItemStack weapon, ResourceLocation templateId, String modificationId,
                                int slotIndex, GripType gripType, boolean empty) {
        public RenderArmSlot {
            weapon = weapon == null ? ItemStack.EMPTY : weapon;
            empty = weapon.isEmpty();
        }
    }

    /**
     * 缓存条目
     */
    private static class CacheEntry {
        final List<WeaponSlotInfo> weapons;
        final List<RenderArmSlot> renderArms;
        final long createdTick;

        CacheEntry(List<WeaponSlotInfo> weapons, List<RenderArmSlot> renderArms, long createdTick) {
            this.weapons = List.copyOf(weapons);
            this.renderArms = List.copyOf(renderArms);
            this.createdTick = createdTick;
        }

        boolean isValid(long currentTick) {
            long age = currentTick - createdTick;
            return age >= 0 && age < CACHE_TTL_TICKS;
        }
    }

    private record CacheKey(UUID playerId, boolean clientSide) {
    }
}
