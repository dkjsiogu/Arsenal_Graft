package com.arsenalgraft.client;

import de.nick1st.imm_ptl.events.DimensionEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Collection;
import java.util.List;

/** 仅在安装 Immersive Portals 时加载的客户端世界生命周期桥接。 */
final class ImmersiveRealmClient {
    private ImmersiveRealmClient() {}

    /** 在客户端主线程通知门模组释放已休眠世界的渲染器和区块。 */
    static void dimensionsChanged(Collection<ResourceKey<Level>> dimensions) {
        // IP 的维度 ID 包只更新映射，不会发出触发世界释放的事件。
        NeoForge.EVENT_BUS.post(new DimensionEvents.CLIENT_DIMENSION_UPDATE_EVENT(List.copyOf(dimensions)));
    }
}
