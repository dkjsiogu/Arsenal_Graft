package com.arsenalgraft.integration;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * AxiomCore 钩子 - 实际调用 AxiomCore API 的类
 *
 * 这个类只在 AxiomCore 加载时才会被初始化
 * 使用反射调用 AxiomCore 的类
 *
 * 安全性说明：
 * - 使用 validateApi() 在初始化时验证所有必需的类和方法
 * - 所有反射调用都有完整的异常处理
 * - 反射缓存以提高性能
 */
public class AxiomCoreHooks {

    // 缓存的反射对象
    private static Class<?> axiomCapabilitiesClass;
    private static Class<?> playerAxiomDataClass;
    private static Object playerAxiomDataAttachment;
    private static java.lang.reflect.Method getDataMethod;
    private static java.lang.reflect.Method hasCoreDimensionMethod;
    private static java.lang.reflect.Method getCoreEnergyMethod;
    private static java.lang.reflect.Method getEnergyMethod;
    private static java.lang.reflect.Method extractEnergyMethod;
    private static java.lang.reflect.Method serializeDataMethod;
    private static java.lang.reflect.Constructor<?> syncPacketConstructor;

    /**
     * 验证 AxiomCore API 是否可用
     *
     * @return 如果所有必需的类和方法都可用则返回 true
     */
    public static boolean validateApi() {
        try {
            // 检查 AxiomCapabilities 类
            axiomCapabilitiesClass = Class.forName("com.axiomcore.capability.AxiomCapabilities");

            // 检查 PLAYER_AXIOM_DATA 字段
            var attachmentField = axiomCapabilitiesClass.getField("PLAYER_AXIOM_DATA");
            playerAxiomDataAttachment = attachmentField.get(null);

            if (playerAxiomDataAttachment == null) {
                ArsenalGraft.LOGGER.warn("AxiomCore API 验证失败: PLAYER_AXIOM_DATA 为 null");
                return false;
            }

            // 0.5 的公开字段是 Supplier<AttachmentType<...>>，不能当 AttachmentType 传入。
            getDataMethod = Player.class.getMethod("getData", java.util.function.Supplier.class);

            // 检查 PlayerAxiomData 类是否存在
            playerAxiomDataClass = Class.forName("com.axiomcore.capability.PlayerAxiomData");
            hasCoreDimensionMethod = playerAxiomDataClass.getMethod("hasCoreDimension");
            getCoreEnergyMethod = playerAxiomDataClass.getMethod("getCoreEnergy");

            Class<?> coreEnergyClass = getCoreEnergyMethod.getReturnType();
            getEnergyMethod = coreEnergyClass.getMethod("getStoredEnergy");
            extractEnergyMethod = coreEnergyClass.getMethod("extractEnergyLong", long.class, boolean.class);
            cacheSyncMethods();

            ArsenalGraft.LOGGER.info("AxiomCore API 验证成功");
            return true;

        } catch (ClassNotFoundException e) {
            ArsenalGraft.LOGGER.warn("AxiomCore API 验证失败: 类不存在 - {}", e.getMessage());
            return false;
        } catch (NoSuchFieldException e) {
            ArsenalGraft.LOGGER.warn("AxiomCore API 验证失败: 字段不存在 - {}", e.getMessage());
            return false;
        } catch (NoSuchMethodException e) {
            ArsenalGraft.LOGGER.warn("AxiomCore API 验证失败: 方法不存在 - {}", e.getMessage());
            return false;
        } catch (Exception e) {
            ArsenalGraft.LOGGER.warn("AxiomCore API 验证失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 初始化钩子
     */
    public static void init() {
        ArsenalGraft.LOGGER.info("AxiomCore 钩子初始化完成");
    }

    /**
     * 获取玩家的 AxiomData
     */
    private static Object getPlayerData(Player player) throws Exception {
        if (getDataMethod == null || playerAxiomDataAttachment == null) {
            throw new IllegalStateException("API 未正确初始化");
        }
        return getDataMethod.invoke(player, playerAxiomDataAttachment);
    }

    /**
     * 检查玩家是否已激活仙窍
     */
    public static boolean hasCoreDimension(Player player) {
        try {
            var playerData = getPlayerData(player);
            return (boolean) hasCoreDimensionMethod.invoke(playerData);
        } catch (Exception e) {
            ArsenalGraft.LOGGER.debug("检查仙窍状态失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 获取玩家的仙窍能量
     */
    public static long getCoreEnergy(Player player) {
        try {
            var playerData = getPlayerData(player);

            // 获取 CoreEnergy
            var coreEnergy = getCoreEnergyMethod.invoke(playerData);

            if (coreEnergy == null) {
                return 0;
            }

            // 获取能量值
            Object value = getEnergyMethod.invoke(coreEnergy);
            return value instanceof Number number ? number.longValue() : 0L;

        } catch (Exception e) {
            ArsenalGraft.LOGGER.debug("获取仙窍能量失败: {}", e.getMessage());
            return 0;
        }
    }

    /**
     * 消耗仙窍能量
     */
    public static boolean consumeCoreEnergy(Player player, long amount) {
        if (amount < 0) return false;
        if (amount == 0) return true;
        try {
            var playerData = getPlayerData(player);

            // 获取 CoreEnergy
            var coreEnergy = getCoreEnergyMethod.invoke(playerData);

            if (coreEnergy == null) {
                return false;
            }

            // 不足额时不能先扣光再返回失败；同一服务端线程先模拟再提交。
            Object available = extractEnergyMethod.invoke(coreEnergy, amount, true);
            if (!(available instanceof Number preview) || preview.longValue() < amount) return false;
            Object value = extractEnergyMethod.invoke(coreEnergy, amount, false);
            long extracted = value instanceof Number number ? number.longValue() : 0L;

            return extracted >= amount;

        } catch (Exception e) {
            ArsenalGraft.LOGGER.debug("消耗仙窍能量失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 同步玩家数据到客户端
     */
    public static void syncPlayerData(ServerPlayer player) {
        try {
            CompoundTag data = (CompoundTag) serializeDataMethod.invoke(getPlayerData(player), player.registryAccess());
            PacketDistributor.sendToPlayer(player, (CustomPacketPayload) syncPacketConstructor.newInstance(data));

        } catch (Exception e) {
            ArsenalGraft.LOGGER.debug("同步玩家数据失败: {}", e.getMessage());
        }
    }

    private static void cacheSyncMethods() throws ReflectiveOperationException {
        serializeDataMethod = playerAxiomDataClass.getMethod("serializeNBT", HolderLookup.Provider.class);
        var packetClass = Class.forName("com.axiomcore.network.SyncPlayerAxiomDataPacket");
        if (!CustomPacketPayload.class.isAssignableFrom(packetClass)) {
            throw new NoSuchMethodException("SyncPlayerAxiomDataPacket must implement CustomPacketPayload");
        }
        syncPacketConstructor = packetClass.getConstructor(CompoundTag.class);
    }
}
