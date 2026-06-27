package com.arsenalgraft.integration;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * AxiomCore 集成模块
 *
 * 提供与 AxiomCore mod 的可选集成功能
 * 当 AxiomCore 加载时，提供额外的改造能力
 *
 * 安全性说明：
 * - 所有 API 调用都有异常处理
 * - 初始化失败不会影响主模组功能
 * - 使用懒加载验证 API 可用性
 */
public class AxiomCoreIntegration {

    private static boolean initialized = false;
    private static boolean apiAvailable = false;

    /**
     * 初始化集成
     */
    public static void init() {
        if (!ArsenalGraft.isAxiomCoreLoaded()) {
            ArsenalGraft.LOGGER.info("AxiomCore 未加载，跳过集成初始化");
            return;
        }

        try {
            // 验证 API 可用性
            apiAvailable = AxiomCoreHooks.validateApi();

            if (apiAvailable) {
                AxiomCoreHooks.init();
                initialized = true;
                ArsenalGraft.LOGGER.info("AxiomCore 集成初始化成功");
            } else {
                String initError = "API 验证失败，可能版本不兼容";
                ArsenalGraft.LOGGER.warn("AxiomCore 集成初始化失败: {}", initError);
            }
        } catch (Exception e) {
            ArsenalGraft.LOGGER.error("AxiomCore 集成初始化失败: {}", e.getMessage());
        }
    }

    /**
     * 检查集成是否已初始化且可用
     */
    public static boolean isAvailable() {
        return initialized && apiAvailable;
    }

    /**
     * 检查玩家是否已激活仙窍
     */
    public static boolean hasCoreDimension(Player player) {
        if (!isAvailable()) return false;
        try {
            return AxiomCoreHooks.hasCoreDimension(player);
        } catch (Exception e) {
            ArsenalGraft.LOGGER.warn("检查仙窍状态失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 获取玩家的仙窍能量
     */
    public static long getCoreEnergy(Player player) {
        if (!isAvailable()) return 0;
        try {
            return AxiomCoreHooks.getCoreEnergy(player);
        } catch (Exception e) {
            ArsenalGraft.LOGGER.warn("获取仙窍能量失败: {}", e.getMessage());
            return 0;
        }
    }

    /**
     * 消耗仙窍能量
     *
     * @param player 玩家
     * @param amount 消耗量
     * @return 是否成功消耗
     */
    public static boolean consumeCoreEnergy(Player player, long amount) {
        if (!isAvailable()) return false;
        try {
            return AxiomCoreHooks.consumeCoreEnergy(player, amount);
        } catch (Exception e) {
            ArsenalGraft.LOGGER.warn("消耗仙窍能量失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 同步玩家数据到客户端
     */
    public static void syncPlayerData(ServerPlayer player) {
        if (!isAvailable()) return;
        try {
            AxiomCoreHooks.syncPlayerData(player);
        } catch (Exception e) {
            ArsenalGraft.LOGGER.warn("同步玩家数据失败: {}", e.getMessage());
        }
    }
}
