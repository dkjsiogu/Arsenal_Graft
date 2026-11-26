package com.arsenalgraft.energy;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

/**
 * 以太相引擎——机械路线的能量核心。
 *
 * <p>魔能(Arcane)是魔法侧的自建能量池;以太相(AetherPhase)是机械侧的对应物。
 * 当前阶段引擎直接输出无限能量,后续由玩家设计消耗经济。它提供:</p>
 *
 * <ul>
 *   <li>独立的 {@code max_aether_energy} / {@code aether_energy_regen} 属性,注册到玩家实体;</li>
 *   <li>服务端静态内存池(与 ArcaneEnergy 同构),当前 {@code current()} 恒等于 {@code max()}
 *        ——即"无限能量"语义,后续接入消耗时把 current 改为真实池;</li>
 *   <li>统一 API: {@code current/max/consume/restore/tick},消耗仍按真实扣减预留,
 *       但无限模式下 consume 恒返回请求量、池不下降。</li>
 * </ul>
 */
public final class AetherPhaseEnergy {

    /** 属性注册表(独立注册表,在 mod 构造期显式注册;不能复用已 fire 的 ArcaneEnergy 注册表)。 */
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.ATTRIBUTE, "arsenalgraft");

    public static final DeferredHolder<Attribute, Attribute> MAX_ENERGY = ATTRIBUTES.register("max_aether_energy",
            () -> new RangedAttribute("attribute.arsenalgraft.max_aether_energy", 100.0, 0.0, 1000000.0).setSyncable(true));

    public static final DeferredHolder<Attribute, Attribute> ENERGY_REGEN = ATTRIBUTES.register("aether_energy_regen",
            () -> new RangedAttribute("attribute.arsenalgraft.aether_energy_regen", 1.0, 0.0, 10000.0).setSyncable(true));

    /** 无限能量开关。true = 当前先无限输出,后续由经济设计接管。 */
    private static volatile boolean infinite = false;

    private static final ConcurrentHashMap<UUID, EnergyData> DATA = new ConcurrentHashMap<>();
    private static final double REGEN_INTERVAL = 1.0;

    private AetherPhaseEnergy() {}

    public static void setInfinite(boolean infinite) {
        AetherPhaseEnergy.infinite = infinite;
    }

    public static boolean isInfinite() {
        return infinite;
    }

    /** 当前以太相能量。无限模式下恒等于最大能量。 */
    public static double current(LivingEntity entity) {
        if (infinite) {
            return max(entity);
        }
        EnergyData data = DATA.get(entity.getUUID());
        return data != null ? Math.max(0, Math.min(max(entity), data.energy)) : 0;
    }

    public static double max(LivingEntity entity) {
        return entity.getAttributeValue(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(MAX_ENERGY.get()));
    }

    public static double ratio(LivingEntity entity) {
        double m = max(entity);
        return m <= 0 ? 0 : Math.min(1, current(entity) / m);
    }

    /** 消耗以太相能量。无限模式下返回请求量且不扣池;有限模式按真实余额扣。 */
    public static double consume(LivingEntity entity, double amount) {
        if (amount <= 0) return 0;
        if (infinite) return amount;
        EnergyData data = DATA.get(entity.getUUID());
        if (data == null) return 0;
        double spent = Math.min(data.energy, amount);
        data.energy -= spent;
        return spent;
    }

    /** 恢复以太相能量。无限模式下恒满,直接返回 amount。 */
    public static double restore(LivingEntity entity, double amount) {
        if (amount <= 0) return 0;
        if (infinite) return amount;
        EnergyData data = DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData());
        double max = max(entity);
        double restored = Math.min(amount, max - data.energy);
        if (restored <= 0) return 0;
        data.energy += restored;
        return restored;
    }

    public static void setCurrent(LivingEntity entity, double value) {
        if (infinite) return;
        EnergyData data = DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData());
        data.energy = Math.max(0.0D, Math.min(max(entity), value));
    }

    public static void tick(LivingEntity entity) {
        if (entity.level().isClientSide) return;
        double m = max(entity);
        if (m <= 0) return;
        if (infinite) return;
        EnergyData data = DATA.computeIfAbsent(entity.getUUID(), k -> new EnergyData());
        if (data.energy >= m) return;
        double regenRate = entity.getAttributeValue(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(ENERGY_REGEN.get()));
        double regen = m * regenRate * 0.01 * REGEN_INTERVAL;
        data.energy = Math.min(m, data.energy + regen);
    }

    public static void remove(UUID uuid) {
        DATA.remove(uuid);
    }

    public static void migrate(LivingEntity original, LivingEntity replacement) {
        if (original == null || replacement == null) return;
        if (infinite) return;
        double value = current(original);
        remove(original.getUUID());
        if (value > 0) setCurrent(replacement, value);
    }

    private static class EnergyData {
        double energy = 0;
    }
}
