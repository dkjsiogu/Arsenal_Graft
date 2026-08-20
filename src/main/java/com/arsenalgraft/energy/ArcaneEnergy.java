package com.arsenalgraft.energy;

import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

/**
 * 魔能系统——独立于 Iron's Spells 的本模组法力池。
 *
 * <p>魔能是本模组的自建能量系统,不依赖任何外部 mod。它有自己的属性(attribute),
 * 自己的当前值存储(PlayerAttachment),以及一套完整的规则语言表达式。
 * 这样以后接入任何魔法 mod 只需要写一个转换桥,而不是把整个系统挂在那家 mod 上。</p>
 *
 * <p>存储方案:最大魔能走原版属性系统(Attribute),当前魔能走 PlayerAttachment。
 * 回能算法:每 tick 回复 maxEnergy × regenRate / 100,登录/重生时从 NBT 恢复。</p>
 */
public final class ArcaneEnergy {

    /** 魔能属性注册表 */
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.ATTRIBUTE, "arsenalgraft");

    public static final DeferredHolder<Attribute, Attribute> MAX_ENERGY = ATTRIBUTES.register("max_arcane_energy",
            () -> new RangedAttribute("attribute.arsenalgraft.max_arcane_energy", 100.0, 0.0, 1000000.0).setSyncable(true));

    public static final DeferredHolder<Attribute, Attribute> ENERGY_REGEN = ATTRIBUTES.register("arcane_energy_regen",
            () -> new RangedAttribute("attribute.arsenalgraft.arcane_energy_regen", 1.0, 0.0, 10000.0).setSyncable(true));

    private static final ConcurrentHashMap<UUID, EnergyData> DATA = new ConcurrentHashMap<>();
    private static final double REGEN_INTERVAL = 1.0; // per tick, 20/s

    private ArcaneEnergy() {}

    /** 获取当前魔能(0 到 maxEnergy)。不存在时返回 0。 */
    public static double current(LivingEntity entity) {
        EnergyData data = DATA.get(entity.getUUID());
        return data != null ? Math.max(0, Math.min(max(entity), data.energy)) : 0;
    }

    /** 最大魔能(属性值,默认 100)。 */
    public static double max(LivingEntity entity) {
        return entity.getAttributeValue(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(MAX_ENERGY.get()));
    }

    /** 当前/最大,0..1。 */
    public static double ratio(LivingEntity entity) {
        double m = max(entity);
        return m <= 0 ? 0 : Math.min(1, current(entity) / m);
    }

    /** 消耗魔能,返回实际消耗量(不足额时按剩余量)。 */
    public static double consume(LivingEntity entity, double amount) {
        if (amount <= 0) return 0;
        EnergyData data = DATA.get(entity.getUUID());
        if (data == null) return 0;
        double spent = Math.min(data.energy, amount);
        data.energy -= spent;
        sync(entity);
        return spent;
    }

    /** 恢复魔能,钳在最大以内,返回实际恢复量。 */
    public static double restore(LivingEntity entity, double amount) {
        if (amount <= 0) return 0;
        EnergyData data = DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData());
        double max = max(entity);
        double restored = Math.min(amount, max - data.energy);
        if (restored <= 0) return 0;
        data.energy += restored;
        sync(entity);
        return restored;
    }

    /** 直接设置当前魔能(登录/重生时从持久 NBT 恢复),钳在 0..max。 */
    public static void setCurrent(LivingEntity entity, double value) {
        EnergyData data = DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData());
        data.energy = Math.max(0.0D, Math.min(max(entity), value));
        sync(entity);
    }

    /** 每 tick 回能。由服务器 tick 事件调用。 */
    public static void tick(LivingEntity entity) {
        if (entity.level().isClientSide) return;
        double m = max(entity);
        if (m <= 0) return;
        EnergyData data = DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData());
        if (data.energy >= m) return;
        double regenRate = entity.getAttributeValue(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(ENERGY_REGEN.get()));
        double regen = m * regenRate * 0.01 * REGEN_INTERVAL;
        data.energy = Math.min(m, data.energy + regen);
    }

    /** 登录/重生时从 NBT 恢复。 */
    public static void load(LivingEntity entity, CompoundTag tag) {
        double val = tag.getDouble("arcane_energy");
        if (val > 0) {
            DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData()).energy = val;
        }
    }

    /** 保存到 NBT。 */
    public static void save(LivingEntity entity, CompoundTag tag) {
        EnergyData data = DATA.get(entity.getUUID());
        if (data != null) {
            tag.putDouble("arcane_energy", data.energy);
        }
    }

    /** 清理(登出/死亡)。 */
    public static void remove(UUID uuid) {
        DATA.remove(uuid);
    }

    private static void sync(LivingEntity entity) {
        // 未来:在这里发同步包给客户端
    }

    private static class EnergyData {
        double energy = 0;
    }
}