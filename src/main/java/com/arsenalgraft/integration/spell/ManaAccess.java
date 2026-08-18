package com.arsenalgraft.integration.spell;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * 铁魔法法力的读写原语——规则语言的法力后端。
 *
 * <p>存在的理由:在这个类之前,法力对改造系统是**只读的静态属性**。全部法力类改造读的都是
 * {@code irons_spellbooks:max_mana}(上限),没有任何路径读或花**当前**法力,于是"血转蓝"
 * "蓝转甲"这类转换退化成 `属性A × 常数 → 属性B` 的静态映射:永不枯竭、无时序、无取舍。
 * 本类把当前法力接进规则语言,法力才成为真正的流量货币。</p>
 *
 * <p>Iron's 的法力经济(3.16.1 实测):回蓝每 10 tick 触发一次,
 * {@code regen = maxMana × mana_regen × 0.01 × 配置倍率}。所以**回蓝速率与 max_mana 成正比**,
 * 池子大小同时决定弹匣深度与装填速度——设计法力出口时必须按这个口径估算稀缺性。</p>
 *
 * <p>Iron's 缺失时全部查询返回 0、全部写入静默跳过,不抛异常(与 {@code CuriosCompat} 同口径)。</p>
 *
 * <p><b>客户端同步</b>:Iron's 自己在 {@code MagicManager.tick} 里当 {@code mana != maxMana}
 * 时下发 {@code SyncManaPacket}。本类扣蓝后必然满足该条件,所以最迟在下一个回蓝 tick(≤10 tick,
 * 0.5 秒)客户端法力条自动跟上,不需要我们自己发包。</p>
 */
public final class ManaAccess {

    private static final Logger LOGGER = LoggerFactory.getLogger(ManaAccess.class);
    private static final String MAGIC_DATA_CLASS = "io.redspace.ironsspellbooks.api.magic.MagicData";
    /** Iron's 的最大法力属性;命名空间非 minecraft,不走 vanilla 的 generic. 前缀补全。 */
    private static final ResourceLocation MAX_MANA_ATTRIBUTE =
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "max_mana");

    private static volatile boolean resolved;
    private static Method getPlayerMagicData;
    private static Method getMana;
    private static Method setMana;

    private ManaAccess() {
    }

    /** Iron's 法力 API 是否可用。缺失时所有读返回 0、所有写是 no-op。 */
    public static boolean isAvailable() {
        resolve();
        return getPlayerMagicData != null && getMana != null && setMana != null;
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> magicData = Class.forName(MAGIC_DATA_CLASS);
            getPlayerMagicData = magicData.getMethod("getPlayerMagicData", LivingEntity.class);
            getMana = magicData.getMethod("getMana");
            setMana = magicData.getMethod("setMana", float.class);
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("Iron's Spells 法力 API 不可用,法力规则将读作 0: {}", e.toString());
        }
    }

    // ==================== 读 ====================

    /** 当前法力;Iron's 缺失或非法术实体读作 0。 */
    public static float current(@Nullable LivingEntity entity) {
        Object data = magicData(entity);
        if (data == null) {
            return 0.0F;
        }
        try {
            return (float) getMana.invoke(data);
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("读取当前法力失败: {}", e.toString());
            return 0.0F;
        }
    }

    /** 最大法力(属性值);属性未注册读作 0。 */
    public static float max(@Nullable LivingEntity entity) {
        if (entity == null) {
            return 0.0F;
        }
        Attribute attribute = BuiltInRegistries.ATTRIBUTE.get(MAX_MANA_ATTRIBUTE);
        if (attribute == null) {
            return 0.0F;
        }
        Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute);
        if (entity.getAttributes() == null || !entity.getAttributes().hasAttribute(holder)) {
            return 0.0F;
        }
        return (float) entity.getAttributeValue(holder);
    }

    /** 当前法力 ÷ 最大法力,0..1;无法力池读作 0。 */
    public static float ratio(@Nullable LivingEntity entity) {
        float maxMana = max(entity);
        return maxMana <= 0.0F ? 0.0F : Math.min(1.0F, current(entity) / maxMana);
    }

    // ==================== 写 ====================

    /**
     * 尝试扣除 {@code amount} 点法力,返回**实际扣掉的量**。
     *
     * <p>不足额时按剩余量部分扣除(与 {@code consume_signal} 的"扣光即清除"同口径),
     * 调用方按返回值兑现产出——这样"蓝不够"自然退化成"效果按比例缩水",而不是全有或全无。</p>
     */
    public static float consume(@Nullable LivingEntity entity, float amount) {
        if (amount <= 0.0F) {
            return 0.0F;
        }
        Object data = magicData(entity);
        if (data == null) {
            return 0.0F;
        }
        try {
            float mana = (float) getMana.invoke(data);
            float spent = Math.min(mana, amount);
            if (spent <= 0.0F) {
                return 0.0F;
            }
            setMana.invoke(data, mana - spent);
            return spent;
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("扣除法力失败: {}", e.toString());
            return 0.0F;
        }
    }

    /** 恢复法力,钳在最大法力以内;返回实际恢复量。 */
    public static float restore(@Nullable LivingEntity entity, float amount) {
        if (amount <= 0.0F) {
            return 0.0F;
        }
        Object data = magicData(entity);
        if (data == null) {
            return 0.0F;
        }
        try {
            float mana = (float) getMana.invoke(data);
            float maxMana = max(entity);
            if (maxMana <= 0.0F) {
                return 0.0F;
            }
            float restored = Math.min(amount, maxMana - mana);
            if (restored <= 0.0F) {
                return 0.0F;
            }
            setMana.invoke(data, mana + restored);
            return restored;
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("恢复法力失败: {}", e.toString());
            return 0.0F;
        }
    }

    @Nullable
    private static Object magicData(@Nullable LivingEntity entity) {
        if (entity == null || entity.level().isClientSide() || !isAvailable()) {
            return null;
        }
        try {
            Object result = getPlayerMagicData.invoke(null, entity);
            // Iron's 在不同版本里返回 MagicData 或 Optional<MagicData>,两种都接。
            if (result instanceof Optional<?> optional) {
                return optional.orElse(null);
            }
            return result;
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("获取 Iron's MagicData 失败: {}", e.toString());
            return null;
        }
    }

    /** 反射解析状态的只读快照,用于诊断日志。 */
    @Nonnull
    public static String diagnostic() {
        resolve();
        return "ManaAccess[available=" + isAvailable() + "]";
    }
}
