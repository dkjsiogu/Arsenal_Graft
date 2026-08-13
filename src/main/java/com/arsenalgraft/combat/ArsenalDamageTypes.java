package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Arsenal Graft 自己的伤害类型:让"路线身份"落到伤害层,而不只是模板上的一个字段。
 *
 * <p>类型定义在 {@code data/arsenalgraft/damage_type/*.json},死亡消息键是
 * {@code death.attack.arsenalgraft.<name>}。{@link #PIERCE} 被加进原版
 * {@code minecraft:bypasses_armor} 标签,所以它就是规则语言里 {@code armor_pierce} 的落地方式
 * ——不改护甲公式,而是把那部分伤害用一个绕甲类型发出去。</p>
 *
 * <p>规则语言经 {@code {"damage": {"type": "arsenalgraft:kinetic", ...}}} 使用它们;
 * 条件侧 {@code {"damage_type": "#arsenalgraft:graft_damage"}} 可以一次判定全部改造伤害。</p>
 */
public final class ArsenalDamageTypes {

    /** 机械路线:动能伤害。 */
    public static final ResourceKey<DamageType> KINETIC = key("kinetic");
    /** 魔法路线:奥术伤害。 */
    public static final ResourceKey<DamageType> ARCANE = key("arcane");
    /** 血肉路线:血肉伤害。 */
    public static final ResourceKey<DamageType> FLESH = key("flesh");
    /** 绕甲伤害({@code bypasses_armor} 标签成员),{@code armor_pierce} 效果用它。 */
    public static final ResourceKey<DamageType> PIERCE = key("pierce");

    /** 全部改造伤害的标签,便于"对改造伤害免疫/增伤"这类规则一次性判定。 */
    public static final TagKey<DamageType> GRAFT_DAMAGE = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "graft_damage"));

    private ArsenalDamageTypes() {
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, name));
    }

    /**
     * 构造一个带攻击者归属的伤害源。归属很重要:没有它,击杀不计入玩家、
     * 仇恨不会转移、掉落也不吃 looting。
     *
     * @param level  取注册表用的世界。
     * @param type   伤害类型键。
     * @param source 造成伤害的实体(可空 = 环境伤害)。
     */
    @Nonnull
    public static DamageSource of(@Nonnull Level level, @Nonnull ResourceKey<DamageType> type,
                                  @Nullable Entity source) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(type), source);
    }

    /** 按 id 解析伤害类型键;不是本 mod 的命名空间也允许(数据包可引用别的 mod 的类型)。 */
    @Nullable
    public static ResourceKey<DamageType> byId(@Nonnull String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? null : ResourceKey.create(Registries.DAMAGE_TYPE, location);
    }
}
