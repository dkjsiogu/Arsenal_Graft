package com.arsenalgraft.support;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;

/**
 * 测试用的 Minecraft 初始化辅助。
 *
 * 纯 JUnit 的测试 JVM 未启动 FML,因此 {@link Bootstrap#bootStrap()} 会在
 * FeatureFlags.&lt;clinit&gt;(依赖 FML 的 LoadingModList)处抛 ExceptionInInitializerError。
 * 但在抛出之前,bootStrap 已完成足够的早期初始化,使 {@link net.minecraft.world.item.ItemStack}
 * 等类可被加载——这足以支撑"空物品"的组件构造与 NBT 往返测试。
 */
public final class McBootstrap {

    private static boolean attempted = false;

    private McBootstrap() {}

    /**
     * 尽力初始化 ItemStack 等类所需的 Minecraft 前置(版本常量 + 原版 Bootstrap 早期阶段)。
     * 吞掉 FML 缺失导致的初始化异常 —— 不依赖 FML,不需要改 build.gradle。
     */
    public static synchronized void ensureBootstrap() {
        if (attempted) {
            return;
        }
        attempted = true;
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (Throwable ignored) {
            // 纯 JUnit 无 FML:FeatureFlags 初始化失败可忽略,
            // 早期注册已足以支撑空物品的组件测试。
        }
    }

    /**
     * 完整 HolderLookup.Provider —— 需要完整 Bootstrap(即需 FML)才能可靠工作,
     * 纯 JUnit 环境不可用。仅供启用 NeoForge unitTest 后的物品往返测试使用。
     */
    public static synchronized HolderLookup.Provider provider() {
        ensureBootstrap();
        return VanillaRegistries.createLookup();
    }
}
