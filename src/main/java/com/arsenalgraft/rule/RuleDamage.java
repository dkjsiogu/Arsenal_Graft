package com.arsenalgraft.rule;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * 一次在飞的伤害:伤害源、承伤者、以及**可被规则改写**的伤害量。
 *
 * <p>{@code damage_taken} / {@code damage_dealt} 挂载点把它塞进 {@link BodyRuleContext},
 * 效果侧改 {@link #amount()},挂载点处理器再把结果写回原版事件。</p>
 *
 * <p>这是项目里第一次让伤害类型进入身体协议:在此之前 {@code DamageSource} 全项目只被读了 3 处,
 * 而且从不流经 {@code BodyEvent},所以"对火焰伤害 +X%""无视护甲"这类规则根本无从表达。</p>
 */
public final class RuleDamage {

    private final DamageSource source;
    private final LivingEntity victim;
    private float amount;

    public RuleDamage(@Nonnull DamageSource source, @Nonnull LivingEntity victim, float amount) {
        this.source = source;
        this.victim = victim;
        this.amount = amount;
    }

    @Nonnull
    public DamageSource source() {
        return source;
    }

    /** 承伤的实体。 */
    @Nonnull
    public LivingEntity victim() {
        return victim;
    }

    /** 造成这次伤害的实体(可空 = 环境伤害)。 */
    @Nullable
    public Entity attacker() {
        return source.getEntity();
    }

    /** 本次伤害的注册表 id(如 {@code arsenalgraft:kinetic});解析失败时 null。 */
    @Nullable
    public ResourceLocation typeId() {
        return source.typeHolder().unwrapKey().map(ResourceKey::location).orElse(null);
    }

    public float amount() {
        return amount;
    }

    public void setAmount(float amount) {
        this.amount = Math.max(0.0F, amount);
    }

    /**
     * 伤害类型是否命中给定 id 或标签。以 {@code #} 开头视为标签
     * (如 {@code #minecraft:is_fire}、{@code #arsenalgraft:graft_damage})。
     *
     * <p>无法解析的 id/标签一律不命中,而不是抛异常——数据包写错一个标签名不该炸掉一次受击。</p>
     */
    public boolean typeMatches(@Nonnull String typeOrTag) {
        String raw = typeOrTag.trim();
        if (raw.isEmpty()) {
            return false;
        }
        if (raw.charAt(0) == '#') {
            ResourceLocation tagId = ResourceLocation.tryParse(raw.substring(1));
            return tagId != null && source.is(TagKey.create(Registries.DAMAGE_TYPE, tagId));
        }
        ResourceLocation typeId = ResourceLocation.tryParse(raw);
        return typeId != null && source.is(ResourceKey.create(Registries.DAMAGE_TYPE, typeId));
    }
}
