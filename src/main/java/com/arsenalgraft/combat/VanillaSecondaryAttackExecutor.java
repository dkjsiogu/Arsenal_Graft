package com.arsenalgraft.combat;

import com.arsenalgraft.mixin.LivingEntityAccessor;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

final class VanillaSecondaryAttackExecutor {
    private VanillaSecondaryAttackExecutor() {
    }

    static boolean attack(ServerPlayer player, LivingEntity target, ItemStack weapon,
                          float cooldownProgress, ConcurrentDamageWindow damageWindow) {
        if (weapon.isEmpty() || !target.isAlive() || player.isDeadOrDying()) {
            return false;
        }

        LivingEntityAccessor playerAccess = (LivingEntityAccessor) player;
        int originalTicker = playerAccess.arsenalgraft$getAttackStrengthTicker();
        ItemStack originalMainHand = player.getMainHandItem();
        AttributeMap attributes = player.getAttributes();
        Multimap<Holder<Attribute>, AttributeModifier> originalModifiers = mainHandModifiers(originalMainHand);
        Multimap<Holder<Attribute>, AttributeModifier> weaponModifiers = mainHandModifiers(weapon);
        boolean originalSprinting = player.isSprinting();

        try {
            attributes.removeAttributeModifiers(originalModifiers);
            attributes.addTransientAttributeModifiers(weaponModifiers);
            player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            // 只压制冲刺(避免误触发冲刺击退);fallDistance/onGround 保持真实状态,
            // 让原版自己判定跳劈暴击与地面横扫——强制地面化会永久抹掉暴击条件。
            player.setSprinting(false);
            playerAccess.arsenalgraft$setAttackStrengthTicker(
                    attackStrengthTickerFor(player.getCurrentItemAttackStrengthDelay(), cooldownProgress)
            );

            damageWindow.openHit();
            player.attack(target);
            damageWindow.captureHitResult();
            return damageWindow.didHit();
        } finally {
            attributes.removeAttributeModifiers(weaponModifiers);
            attributes.addTransientAttributeModifiers(originalModifiers);
            restoreMainHand(player, weapon, originalMainHand);
            player.setSprinting(originalSprinting);
            playerAccess.arsenalgraft$setAttackStrengthTicker(originalTicker);
        }
    }

    /**
     * Puts the displaced main-hand item back. If the player died mid-swing (thorns and similar),
     * vanilla death loot already dropped the temporary arm weapon and cleared the slot: the ground
     * drop and the arm inventory share one ItemStack instance, so decouple the drop onto a copy and
     * empty the shared instance — the weapon then exists exactly once, on the ground. The displaced
     * original is dropped too instead of being buried in the already-cleared corpse inventory.
     */
    private static void restoreMainHand(ServerPlayer player, ItemStack weapon, ItemStack originalMainHand) {
        if (!player.isDeadOrDying() || !player.getMainHandItem().isEmpty() || weapon.isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, originalMainHand);
            return;
        }
        ItemEntity droppedWeapon = findDroppedStack(player, weapon);
        if (droppedWeapon != null) {
            droppedWeapon.setItem(weapon.copy());
            weapon.setCount(0);
        }
        // If another mod intercepted the death drop we cannot see the stack; leave the arm copy
        // untouched rather than risk destroying the intercepted one.
        if (!originalMainHand.isEmpty()) {
            player.drop(originalMainHand, true, false);
        }
    }

    /**
     * 死亡时找地上那件"刚掉出去的臂武器"。不能依赖引用相等:原版 {@code ItemEntity}
     * 每 tick 会把同种物品实体合并,合并后 {@code drop.getItem()} 是新的堆栈实例,
     * 引用匹配会失败 → 臂库存与地面各持一份 = 物品复制。这里按内容 + 数量匹配,
     * 并取离玩家最近的一件(死亡掉落就在脚边),把地上的堆替换成臂库存的副本。
     */
    private static ItemEntity findDroppedStack(ServerPlayer player, ItemStack stack) {
        ItemEntity best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (ItemEntity drop : player.serverLevel().getEntitiesOfClass(ItemEntity.class,
                player.getBoundingBox().inflate(4.0))) {
            ItemStack dropped = drop.getItem();
            if (dropped.isEmpty() || !ItemStack.isSameItemSameComponents(dropped, stack)) {
                continue;
            }
            // 掉落堆必须至少包含臂库存那份的数量,才是"被合并过也可能成立"的那件。
            if (dropped.getCount() < stack.getCount()) {
                continue;
            }
            double distSqr = drop.distanceToSqr(player);
            if (distSqr < bestDistSqr) {
                best = drop;
                bestDistSqr = distSqr;
            }
        }
        return best;
    }

    private static Multimap<Holder<Attribute>, AttributeModifier> mainHandModifiers(ItemStack stack) {
        Multimap<Holder<Attribute>, AttributeModifier> modifiers = HashMultimap.create();
        if (!stack.isEmpty()) {
            stack.forEachModifier(EquipmentSlot.MAINHAND, modifiers::put);
        }
        return modifiers;
    }

    static int cooldownTicksFor(ServerPlayer player, ItemStack weapon) {
        if (weapon.isEmpty()) {
            return 10;
        }

        ItemStack originalMainHand = player.getMainHandItem();
        AttributeMap attributes = player.getAttributes();
        Multimap<Holder<Attribute>, AttributeModifier> originalModifiers = mainHandModifiers(originalMainHand);
        Multimap<Holder<Attribute>, AttributeModifier> weaponModifiers = mainHandModifiers(weapon);

        try {
            attributes.removeAttributeModifiers(originalModifiers);
            attributes.addTransientAttributeModifiers(weaponModifiers);
            return Math.max(1, (int) Math.ceil(player.getCurrentItemAttackStrengthDelay()));
        } finally {
            attributes.removeAttributeModifiers(weaponModifiers);
            attributes.addTransientAttributeModifiers(originalModifiers);
        }
    }

    static int attackStrengthTickerFor(float attackDelay, float cooldownProgress) {
        if (cooldownProgress >= 1.0F) {
            return Math.max(0, (int) Math.ceil(attackDelay));
        }
        return Math.max(0, Math.round(cooldownProgress * attackDelay - 0.5F));
    }

    static final class ConcurrentDamageWindow implements AutoCloseable {
        private final LivingEntity target;
        private final LivingEntityAccessor targetAccess;
        private final int originalInvulnerableTime;
        private final int originalHurtTime;
        private final int originalHurtDuration;
        private final float originalLastHurt;
        private int maxInvulnerableTime;
        private int maxHurtTime;
        private int maxHurtDuration;
        private float maxLastHurt;
        private boolean lastOpenedHitDidDamage;
        private boolean preserveImmunity;

        private ConcurrentDamageWindow(LivingEntity target) {
            this.target = target;
            this.targetAccess = (LivingEntityAccessor) target;
            this.originalInvulnerableTime = target.invulnerableTime;
            this.originalHurtTime = target.hurtTime;
            this.originalHurtDuration = target.hurtDuration;
            this.originalLastHurt = targetAccess.arsenalgraft$getLastHurt();
            this.maxInvulnerableTime = originalInvulnerableTime;
            this.maxHurtTime = originalHurtTime;
            this.maxHurtDuration = originalHurtDuration;
            this.maxLastHurt = originalLastHurt;
        }

        static ConcurrentDamageWindow capture(LivingEntity target) {
            return new ConcurrentDamageWindow(target);
        }

        void preserveImmunity() {
            preserveImmunity = true;
        }

        void openHit() {
            target.invulnerableTime = 0;
            targetAccess.arsenalgraft$setLastHurt(0.0F);
            lastOpenedHitDidDamage = false;
        }

        void captureHitResult() {
            int currentInvulnerableTime = target.invulnerableTime;
            int currentHurtTime = target.hurtTime;
            int currentHurtDuration = target.hurtDuration;
            float currentLastHurt = targetAccess.arsenalgraft$getLastHurt();
            lastOpenedHitDidDamage = currentLastHurt > 0.0F || currentInvulnerableTime > 0;
            maxInvulnerableTime = Math.max(maxInvulnerableTime, target.invulnerableTime);
            maxHurtTime = Math.max(maxHurtTime, target.hurtTime);
            maxHurtDuration = Math.max(maxHurtDuration, target.hurtDuration);
            maxLastHurt = Math.max(maxLastHurt, targetAccess.arsenalgraft$getLastHurt());
        }

        boolean didHit() {
            return lastOpenedHitDidDamage;
        }

        @Override
        public void close() {
            target.invulnerableTime = preserveImmunity ? originalInvulnerableTime : maxInvulnerableTime;
            target.hurtTime = maxHurtTime;
            target.hurtDuration = maxHurtDuration;
            targetAccess.arsenalgraft$setLastHurt(preserveImmunity ? originalLastHurt : maxLastHurt);
        }
    }
}
