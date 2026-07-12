package com.arsenalgraft.component;

import com.google.gson.JsonObject;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * IModificationComponent - 改造组件接口
 *
 * 所有改造功能组件的基础接口
 */
public interface IModificationComponent extends INBTSerializable<CompoundTag> {

    /**
     * 获取组件类型ID
     */
    @Nonnull
    String getComponentType();

    /**
     * 安装时调用。
     * <p>
     * <b>幂等契约</b>：本方法必须可安全重复调用且效果等价于一次调用。玩家重生（{@code PlayerEvent.Clone}，
     * 含死亡与末地往返）会基于已持久化的数据重新触发 {@code onInstall} 以重建运行时副作用（如属性修饰符、
     * 全局监听器），此时同一组件实例可能被再次安装。实现方应自行去重——参考 {@code AttributeComponent}
     * 用持久化 modifierId + {@code hasModifier} 判定的做法。切勿在此方法中累加无去重标识的状态。
     */
    default void onInstall(@Nonnull Player player) {}

    /**
     * 卸载时调用。
     * <p>
     * <b>幂等契约</b>：与 {@link #onInstall} 对称，本方法必须可安全重复调用。末地往返时旧玩家实体会先
     * {@code onUninstall} 再由新玩家 {@code onInstall}。实现方应仅清理本组件注册的可识别副作用，
     * 对不存在的状态做无操作处理，不得抛异常导致后续组件清理被跳过。
     */
    default void onUninstall(@Nonnull Player player) {}

    /**
     * 停用时调用（GUI 停用开关、非死亡克隆清理旧实体）。
     * <p>
     * 与 {@link #onUninstall} 的唯一区别：<b>保留组件内存储的物品</b>——它们随组件 NBT 持久化，
     * 停用只是让副作用（属性、效果、技能）失效，不是把储物倒在地上。持有物品的组件必须覆写本方法
     * 跳过掉落；无物品的组件用默认实现即可。
     */
    default void onDeactivate(@Nonnull Player player) {
        onUninstall(player);
    }

    /**
     * 每 tick 调用（仅当 isActive() 返回 true 时）
     */
    default void tick(@Nonnull Player player) {}

    /**
     * 是否激活
     */
    boolean isActive();

    /**
     * 设置激活状态
     */
    void setActive(boolean active);

    /**
     * 深拷贝组件
     */
    @Nullable
    IModificationComponent copy();

    /**
     * 从改造数据包 JSON 配置组件。
     *
     * 默认无配置字段；需要数据驱动的组件应覆盖此方法。
     */
    default void deserializeFromJson(@Nonnull JsonObject json) {}

    /**
     * 反序列化
     */
    void deserializeNBT(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag);
}
