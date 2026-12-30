package com.arsenalgraft.equipment;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.PlayerCleanupRegistry;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.CombatTuning;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.network.WillWorldPacket;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.rift.conquest.ConquestEncounterMechanics;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 装备属性与意志词条随真实物品生效；护甲磨损按身体承载规模折算，生命伤害仍走原管线。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class EquipmentGraftEvents {
    private static final Map<UUID, Long> WAVE_READY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SIPHON_READY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> GRAVITY_READY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SHATTER_READY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FULL_CHARGE_ATTACK_TICK = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> IN_AXIOM_EFFECT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    static {
        PlayerCleanupRegistry.register("EquipmentGraftEvents", uuid -> {
            WAVE_READY.remove(uuid);
            SIPHON_READY.remove(uuid);
            GRAVITY_READY.remove(uuid);
            SHATTER_READY.remove(uuid);
            FULL_CHARGE_ATTACK_TICK.remove(uuid);
        });
    }

    private EquipmentGraftEvents() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EquipmentGraft.reconcileInventory(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EquipmentGraft.reconcileInventory(player);
        }
    }

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        EquipmentGraft.reconcileEternalEdge(event.getTo(), player);
        if (event.getSlot() == EquipmentSlot.MAINHAND) {
            boolean hadOmni = EquipmentGraft.readAxioms(event.getFrom()).contains(EquipmentAxiom.OMNI_BREAKER);
            boolean hasOmni = EquipmentGraft.readAxioms(event.getTo()).contains(EquipmentAxiom.OMNI_BREAKER);
            if (hadOmni || hasOmni) {
                WillWorldPacket.syncTo(player);
            }
        }
    }

    @SubscribeEvent
    public static void onItemToss(ItemTossEvent event) {
        if (!event.getPlayer().level().isClientSide) {
            EquipmentGraft.reconcileEternalEdge(event.getEntity().getItem(), null);
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 10 == 0) {
            EquipmentGraft.reconcileInventory(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (player.getAttackStrengthScale(0.5F) >= 0.9F) {
                FULL_CHARGE_ATTACK_TICK.put(player.getUUID(), player.level().getGameTime());
            } else {
                FULL_CHARGE_ATTACK_TICK.remove(player.getUUID());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && player.containerMenu instanceof com.arsenalgraft.menu.EquipmentGraftMenu menu)
            menu.returnBeforeLogout(player);
    }

    @SubscribeEvent
    public static void attributes(ItemAttributeModifierEvent event) {
        var imprint = EquipmentGraft.read(event.getItemStack());
        if (imprint == null) return;
        int level = imprint.level();
        EquipmentSlot armor = EquipmentGraft.armorSlot(event.getItemStack());
        boolean shield = EquipmentGraft.isShieldItem(event.getItemStack());
        EquipmentSlotGroup slot = armor != null ? EquipmentSlotGroup.bySlot(armor)
                : shield ? EquipmentSlotGroup.HAND : EquipmentSlotGroup.MAINHAND;
        if (armor != null) {
            add(event, imprint, Attributes.ARMOR, level * (imprint.route() == com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL ? 2 : 1), slot, false);
            add(event, imprint, Attributes.ARMOR_TOUGHNESS, level, slot, false);
        } else if (!shield) {
            List<ItemAttributeModifiers.Entry> originals = List.copyOf(event.getModifiers());
            double damage = originals.stream().filter(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE)
                    && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE && entry.slot().test(EquipmentSlot.MAINHAND))
                    .mapToDouble(entry -> entry.modifier().amount()).sum();
            if (damage > 0) add(event, imprint, Attributes.ATTACK_DAMAGE, damage * EquipmentGraft.weaponGain(level), slot, false);
        }
        switch (imprint.route()) {
            case MECHANICAL -> add(event, imprint,
                    armor != null || shield ? Attributes.KNOCKBACK_RESISTANCE : Attributes.ATTACK_KNOCKBACK,
                    level * (armor != null || shield ? 0.02 : 0.1), slot, false);
            case MAGIC -> add(event, imprint, ArcaneEnergy.MAX_ENERGY, level * 20, slot, false);
            case FLESH -> add(event, imprint,
                    armor != null || shield ? Attributes.MOVEMENT_SPEED : Attributes.ATTACK_SPEED,
                    level * (armor != null || shield ? 0.01 : 0.04), slot, true);
        }
    }

    private static void add(ItemAttributeModifierEvent event, EquipmentGraft.Imprint imprint, Holder<Attribute> attribute,
                            double amount, EquipmentSlotGroup slot, boolean multiply) {
        event.addModifier(attribute, new AttributeModifier(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID,
                "equipment/" + imprint.id()), amount, multiply ? AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                : AttributeModifier.Operation.ADD_VALUE), slot);
    }

    /** 嫁接工具挖掘速度 (+15% × Level) 与「万象破壁」(+80% 通用破块适应性，需身体器官共鸣)。 */
    @SubscribeEvent
    public static void breakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return;
        boolean omniResonant = EquipmentAxiom.isAuthorizedByBody(player, EquipmentAxiom.OMNI_BREAKER);
        float updated = computeBreakSpeed(event.getNewSpeed(), held,
                held.isCorrectToolForDrops(event.getState()), omniResonant);
        if (updated != event.getNewSpeed()) {
            event.setNewSpeed(updated);
        }
    }

    public static float computeBreakSpeed(float currentSpeed, ItemStack stack, boolean isCorrectTool) {
        return computeBreakSpeed(currentSpeed, stack, isCorrectTool, true);
    }

    public static float computeBreakSpeed(float currentSpeed, ItemStack stack,
                                          boolean isCorrectTool, boolean omniBreakerResonant) {
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(stack);
        if (imprint == null || currentSpeed <= 0.0F) return currentSpeed;
        float speed = currentSpeed;
        if (EquipmentGraft.isToolItem(stack)) {
            speed *= (1.0F + 0.15F * imprint.level());
        }
        if (omniBreakerResonant && imprint.axioms().contains(EquipmentAxiom.OMNI_BREAKER)) {
            if (stack.getItem() instanceof SwordItem && !isCorrectTool && speed < 3.0F) {
                speed = 3.0F;
            }
            speed *= 1.80F;
        }
        return speed;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void projectileDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof AbstractArrow arrow) || arrow.getWeaponItem() == null) return;
        var imprint = EquipmentGraft.read(arrow.getWeaponItem());
        if (imprint != null) event.setAmount(event.getAmount() * (float) (1 + EquipmentGraft.weaponGain(imprint.level())));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamagePost(LivingDamageEvent.Post event) {
        if (IN_AXIOM_EFFECT.get() || event.getNewDamage() <= 0.0F) return;
        if (!(event.getSource().getDirectEntity() instanceof ServerPlayer attacker)) return;
        LivingEntity victim = event.getEntity();
        if (victim == attacker || !(attacker.level() instanceof ServerLevel level)) return;
        ItemStack held = attacker.getMainHandItem();
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(held);
        if (imprint == null || imprint.axioms().isEmpty()) return;

        long now = level.getGameTime();
        // AttackEntityEvent 在 Player.attack 重置 attackStrengthTicker 之前记录满蓄力标记。
        if (imprint.axioms().contains(EquipmentAxiom.CRESCENT_WAVE)
                && event.getSource().is(DamageTypes.PLAYER_ATTACK)) {
            Long chargedAt = FULL_CHARGE_ATTACK_TICK.remove(attacker.getUUID());
            if (chargedAt != null && chargedAt == now) {
                tryFireCrescentWaveInternal(attacker, held);
            }
        }
        if (imprint.axioms().contains(EquipmentAxiom.CRIMSON_SIPHON)
                && EquipmentAxiom.isAuthorizedByBody(attacker, EquipmentAxiom.CRIMSON_SIPHON)
                && RangedWeaponRuntime.canDamage(attacker, victim, false, false)
                && acquireCooldown(SIPHON_READY, attacker.getUUID(), now, 25L)) {
            float heal = 2.0F + imprint.level() * 0.5F;
            attacker.heal(heal);
            attacker.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 60, 0, true, false));
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.BLEED_BURST,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.6D, victim.getZ(),
                    0.0F, 0.0F, 0.0F, 1.8F, 0.95F, 0xE62E48, 0, 14);
        }
        if (imprint.axioms().contains(EquipmentAxiom.VOID_GRAVITY)
                && EquipmentAxiom.isAuthorizedByBody(attacker, EquipmentAxiom.VOID_GRAVITY)) {
            tryTriggerVoidGravity(level, attacker, victim.position(), now);
        }
        if (imprint.axioms().contains(EquipmentAxiom.SHATTER_IMPACT)
                && EquipmentAxiom.isAuthorizedByBody(attacker, EquipmentAxiom.SHATTER_IMPACT)) {
            tryTriggerShatterImpact(level, attacker, victim.position(), now);
        }
    }

    @SubscribeEvent
    public static void onShieldBlock(LivingShieldBlockEvent event) {
        if (!event.getBlocked() || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel level)) return;
        ItemStack active = player.getUseItem();
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(active);
        if (imprint == null || imprint.axioms().isEmpty()) return;
        long now = level.getGameTime();
        if (imprint.axioms().contains(EquipmentAxiom.VOID_GRAVITY)
                && EquipmentAxiom.isAuthorizedByBody(player, EquipmentAxiom.VOID_GRAVITY)) {
            tryTriggerVoidGravity(level, player, player.position(), now);
        }
        if (imprint.axioms().contains(EquipmentAxiom.SHATTER_IMPACT)
                && EquipmentAxiom.isAuthorizedByBody(player, EquipmentAxiom.SHATTER_IMPACT)) {
            tryTriggerShatterImpact(level, player, player.position(), now);
        }
    }

    /** 破空气刃（空挥入口校验满蓄力、生存态与 20 tick 独立冷却 + 器官共鸣）。 */
    public static boolean tryFireCrescentWave(ServerPlayer attacker, ItemStack held) {
        if (attacker == null || !attacker.isAlive() || attacker.isSpectator()) return false;
        if (attacker.getAttackStrengthScale(0.5F) < 0.9F) return false;
        return tryFireCrescentWaveInternal(attacker, held);
    }

    private static boolean tryFireCrescentWaveInternal(ServerPlayer attacker, ItemStack held) {
        if (attacker == null || !attacker.isAlive() || attacker.isSpectator()
                || !(attacker.level() instanceof ServerLevel level)) return false;
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(held);
        if (imprint == null || !imprint.axioms().contains(EquipmentAxiom.CRESCENT_WAVE)) return false;
        if (!EquipmentAxiom.isAuthorizedByBody(attacker, EquipmentAxiom.CRESCENT_WAVE)) return false;
        long now = level.getGameTime();
        if (!acquireCooldown(WAVE_READY, attacker.getUUID(), now, 20L)) return false;

        Vec3 look = attacker.getLookAngle().normalize();
        Vec3 origin = attacker.getEyePosition().add(look.scale(0.8D)).subtract(0.0D, 0.25D, 0.0D);
        float range = 7.0F;
        float damage = 4.5F + imprint.level() * 1.2F;

        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.BLADE_WAVE,
                origin.x, origin.y, origin.z,
                (float) look.x, (float) look.y, (float) look.z,
                range, 1.55F, 0xFFE066, (int) (now & 1), 16);
        level.playSound(null, attacker.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 0.75F, 1.2F);

        AABB search = attacker.getBoundingBox().expandTowards(look.scale(range)).inflate(1.6D);
        IN_AXIOM_EFFECT.set(Boolean.TRUE);
        try {
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, search,
                    e -> e.isAlive() && e != attacker && RangedWeaponRuntime.canDamage(attacker, e, false, false))) {
                Vec3 toTarget = target.getBoundingBox().getCenter().subtract(origin);
                double proj = toTarget.dot(look);
                if (proj < 0.0D || proj > range) continue;
                Vec3 perp = toTarget.subtract(look.scale(proj));
                if (perp.lengthSqr() > 2.2D * 2.2D) continue;
                RuleDamageDealer.dealWithOwnCooldown(attacker, target, ArsenalDamageTypes.KINETIC, damage);
            }
        } finally {
            IN_AXIOM_EFFECT.set(Boolean.FALSE);
        }
        return true;
    }

    private static void tryTriggerVoidGravity(ServerLevel level, ServerPlayer player, Vec3 center, long now) {
        if (!acquireCooldown(GRAVITY_READY, player.getUUID(), now, 35L)) return;
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                center.x, center.y + 0.3D, center.z,
                0.0F, 1.0F, 0.0F, 4.5F, 1.0F, 0xB878FF, 1, 20);
        level.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.55F, 0.75F);
        AABB area = new AABB(center, center).inflate(4.5D, 3.5D, 4.5D);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                e -> e.isAlive() && e != player && RangedWeaponRuntime.canDamage(player, e, false, false))) {
            Vec3 pull = center.subtract(target.position());
            double dist = Math.sqrt(pull.x * pull.x + pull.z * pull.z);
            if (dist > 4.5D) continue;
            if (dist > 0.25D) {
                target.push((pull.x / dist) * 0.45D, -0.45D, (pull.z / dist) * 0.45D);
            } else {
                target.setDeltaMovement(target.getDeltaMovement().x, Math.min(target.getDeltaMovement().y, -0.45D),
                        target.getDeltaMovement().z);
            }
            target.hurtMarked = true;
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1, true, false));
        }
    }

    private static void tryTriggerShatterImpact(ServerLevel level, ServerPlayer player, Vec3 center, long now) {
        if (!acquireCooldown(SHATTER_READY, player.getUUID(), now, 35L)) return;
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                center.x, center.y + 0.3D, center.z,
                0.0F, 1.0F, 0.0F, 4.5F, 1.0F, 0xFFAE38, 1, 20);
        level.playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS, 0.45F, 0.9F);
        AABB area = new AABB(center, center).inflate(4.5D, 3.0D, 4.5D);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                e -> e.isAlive() && e != player && RangedWeaponRuntime.canDamage(player, e, false, false))) {
            Vec3 away = target.position().subtract(center);
            double dist = Math.sqrt(away.x * away.x + away.z * away.z);
            if (dist > 4.5D) continue;
            target.knockback(0.85D, -away.x, -away.z);
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 1, true, false));
            if (target instanceof Mob mob) {
                ConquestEncounterMechanics.shatterEliteShield(mob, player, 100);
            }
        }
    }

    private static boolean acquireCooldown(Map<UUID, Long> map, UUID playerId, long now, long ticks) {
        Long readyAt = map.get(playerId);
        if (readyAt != null && now < readyAt) {
            return false;
        }
        map.put(playerId, now + ticks);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void armorWear(ArmorHurtEvent event) {
        if (!(event.getEntity() instanceof Player) || event.getDamageSource().is(DamageTypeTags.BYPASSES_ARMOR)) return;
        for (EquipmentSlot slot : event.getArmorMap().keySet()) {
            float damage = event.getNewDamage(slot);
            if (damage > 0) event.setNewDamage(slot, scaledWear(damage, event.getEntity().getMaxHealth()));
        }
    }

    public static float scaledWear(float damage, float maximumHealth) {
        double capacity = Math.max(1, maximumHealth / CombatTuning.BASE_MAX_HEALTH);
        return damage <= 0 ? damage : Math.min(damage, (float) Math.max(1, damage / capacity));
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var imprint = EquipmentGraft.readV2(event.getItemStack());
        if (imprint == null) return;
        event.getToolTip().add(Component.translatable("tooltip.arsenalgraft.equip.header",
                        Component.translatable(EquipmentGraft.routeNameKey(imprint.route())), imprint.level())
                .withStyle(ChatFormatting.AQUA));
        event.getToolTip().add(EquipmentGraft.benefitsComponent(event.getItemStack(), imprint.route(), imprint.level())
                .copy().withStyle(ChatFormatting.GRAY));
        if (imprint.baseDurability() > 0 && !imprint.axioms().contains(EquipmentAxiom.ETERNAL_EDGE)) {
            event.getToolTip().add(Component.translatable("tooltip.arsenalgraft.equip.durability", imprint.level() + 1)
                    .withStyle(ChatFormatting.GRAY));
        }
        Player viewer = event.getEntity();
        for (EquipmentAxiom axiom : imprint.axioms()) {
            boolean resonant = viewer == null || EquipmentAxiom.isAuthorizedByBody(viewer, axiom);
            if (resonant) {
                event.getToolTip().add(Component.translatable("tooltip.arsenalgraft.equip.axiom_line",
                                Component.translatable(axiom.translationKey()))
                        .withStyle(ChatFormatting.GOLD));
            } else {
                event.getToolTip().add(Component.translatable("tooltip.arsenalgraft.equip.axiom_dormant",
                                Component.translatable(axiom.translationKey()),
                                Component.translatable(axiom.requirementKey()))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        }
    }
}
