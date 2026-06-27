package com.arsenalgraft.combat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 武器冷却管理器 - 管理多武器攻击中各武器的独立冷却
 *
 * 使用游戏 tick 计时以确保与原版战斗系统同步。
 * 所有方法接受 currentTick 参数，避免维护过期的内部 tick 状态。
 */
public class WeaponCooldownManager {

    // 玩家 -> 冷却管理器映射
    private static final Map<UUID, WeaponCooldownManager> PLAYER_MANAGERS = new ConcurrentHashMap<>();

    // 武器槽位 -> 冷却结束 tick
    private final Map<String, Long> cooldownEndTicks = new ConcurrentHashMap<>();

    // 武器槽位 -> 总冷却 tick（用于计算进度）
    private final Map<String, Integer> totalCooldownTicks = new ConcurrentHashMap<>();

    /**
     * 获取玩家的冷却管理器
     */
    public static WeaponCooldownManager getForPlayer(UUID playerId) {
        return PLAYER_MANAGERS.computeIfAbsent(playerId, id -> new WeaponCooldownManager());
    }

    /**
     * 移除玩家的冷却管理器（玩家登出时调用）
     */
    public static void removePlayer(UUID playerId) {
        PLAYER_MANAGERS.remove(playerId);
    }

    /**
     * 检查武器是否就绪
     */
    public boolean isWeaponReady(String slotId, long currentTick) {
        Long cooldownEnd = cooldownEndTicks.get(slotId);
        return cooldownEnd == null || currentTick >= cooldownEnd;
    }

    /**
     * 使用武器并开始冷却（指定冷却 tick 数）
     *
     * @param slotId 武器槽位标识
     * @param cooldownTicks 冷却时间（tick）
     * @param currentTick 当前游戏 tick
     */
    public void useWeaponWithTicks(String slotId, int cooldownTicks, long currentTick) {
        cooldownEndTicks.put(slotId, currentTick + cooldownTicks);
        totalCooldownTicks.put(slotId, cooldownTicks);
    }

    /**
     * 获取剩余冷却时间（tick）
     */
    private long getRemainingCooldownTicks(String slotId, long currentTick) {
        Long cooldownEnd = cooldownEndTicks.get(slotId);
        if (cooldownEnd == null) {
            return 0;
        }
        long remaining = cooldownEnd - currentTick;
        return Math.max(0, remaining);
    }

    /**
     * 获取冷却进度（0-1，1表示就绪）
     */
    public float getCooldownProgress(String slotId, long currentTick) {
        long remaining = getRemainingCooldownTicks(slotId, currentTick);
        if (remaining <= 0) {
            return 1.0f;
        }

        Integer totalTicks = totalCooldownTicks.get(slotId);
        if (totalTicks == null || totalTicks <= 0) {
            return 1.0f;
        }

        return 1.0f - ((float) remaining / totalTicks);
    }

}
