package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.MechanicalArmWeaponCache.WeaponSlotInfo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = ArsenalGraft.MODID)
public class MultiWeaponAttackHandler {
    private static final Map<UUID, Boolean> isProcessingSecondary = new ConcurrentHashMap<>();

    static String toSlotId(int slotIndex) {
        return "slot_" + slotIndex;
    }

    static String cooldownSlotId(WeaponSlotInfo weaponInfo) {
        return weaponInfo.cooldownKey();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerAttackDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isProcessingSecondary.getOrDefault(player.getUUID(), false)) {
            return;
        }
        if (!source.is(DamageTypes.PLAYER_ATTACK)) {
            return;
        }

        LivingEntity target = event.getEntity();
        if (!target.isAlive()) {
            return;
        }

        List<WeaponSlotInfo> weapons = MechanicalArmWeaponCache.getWeapons(player);
        boolean hasSmartAttack = CombatIntelligenceController.hasActiveAutoAttack(player);
        if (weapons.isEmpty() && !hasSmartAttack) {
            return;
        }

        // 主手伤害事件只作为触发入口;真实主手动画不发机械臂挥击包。
        if (hasSmartAttack) {
            CombatIntelligenceController.handlePrimaryAttack(player, target);
            return;
        }

        if (!weapons.isEmpty()) {
            executeSameTickBurst(player, target, weapons);
        }
    }

    private static void executeSameTickBurst(ServerPlayer player, LivingEntity target, List<WeaponSlotInfo> weapons) {
        long currentTick = player.level().getGameTime();
        WeaponCooldownManager cooldownManager = WeaponCooldownManager.getForPlayer(player.getUUID());
        List<Integer> attackedSlots = new ArrayList<>();

        runSecondaryAttack(player, () -> {
            try (VanillaSecondaryAttackExecutor.ConcurrentDamageWindow damageWindow =
                         VanillaSecondaryAttackExecutor.ConcurrentDamageWindow.capture(target)) {
                for (WeaponSlotInfo weaponInfo : weapons) {
                    ItemStack weapon = weaponInfo.weapon();
                    if (weapon.isEmpty() || !target.isAlive()) {
                        continue;
                    }

                    String slotId = cooldownSlotId(weaponInfo);
                    // 非芯片路径先检查武器冷却,attack() 只负责临时主手模拟。
                    if (!cooldownManager.isWeaponReady(slotId, currentTick)) {
                        continue;
                    }

                    float cooldownProgress = Math.max(0.2F,
                            cooldownManager.getCooldownProgress(slotId, currentTick));

                    try {
                        boolean attacked = VanillaSecondaryAttackExecutor.attack(
                                player,
                                target,
                                weapon,
                                cooldownProgress,
                                damageWindow
                        );
                        if (attacked) {
                            attackedSlots.add(weaponInfo.slotIndex());
                            int cooldownTicks = getWeaponCooldownTicks(player, weapon);
                            cooldownManager.useWeaponWithTicks(slotId, cooldownTicks, currentTick);
                        }
                    } catch (Exception e) {
                        ArsenalGraft.LOGGER.warn("Mechanical arm attack failed for {}",
                                weapon.getHoverName().getString(), e);
                    }
                }
            }
        });

        sendWeaponSwingPacket(player, target, attackedSlots, weapons);
    }

    static void sendWeaponSwingPacket(ServerPlayer player, LivingEntity target,
                                      List<Integer> slots, List<WeaponSlotInfo> weapons) {
        List<ItemStack> swungWeapons = collectMechanicalSwingWeapons(slots, weapons);
        if (swungWeapons.isEmpty()) {
            return;
        }

        Vec3 targetPoint = targetPoint(target);
        WeaponSwingPacket packet = new WeaponSwingPacket(player.getId(), target.getId(),
                targetPoint.x, targetPoint.y, targetPoint.z, swungWeapons);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, packet);
    }

    static List<ItemStack> collectMechanicalSwingWeapons(List<Integer> slots, List<WeaponSlotInfo> weapons) {
        List<ItemStack> swungWeapons = new ArrayList<>();
        for (WeaponSlotInfo info : weapons) {
            if (!isMechanicalArmSwingSlot(info.slotIndex())) {
                continue;
            }
            if (slots.contains(info.slotIndex())) {
                swungWeapons.add(info.weapon());
            }
        }
        return swungWeapons;
    }

    static boolean isMechanicalArmSwingSlot(int slotIndex) {
        return slotIndex >= 0;
    }

    static Vec3 targetPoint(LivingEntity target) {
        return new Vec3(
                target.getX(),
                target.getBoundingBox().minY + target.getBbHeight() * 0.55,
                target.getZ()
        );
    }

    static int getWeaponCooldownTicks(ItemStack weapon) {
        if (weapon.isEmpty()) {
            return 10;
        }

        double baseSpeed = 4.0;
        double[] modifiers = {0.0, 0.0, 1.0};
        weapon.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (!attribute.equals(Attributes.ATTACK_SPEED)) {
                return;
            }
            if (modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                modifiers[0] += modifier.amount();
            } else if (modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) {
                modifiers[1] += modifier.amount();
            } else if (modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) {
                modifiers[2] *= 1.0 + modifier.amount();
            }
        });

        double attackSpeed = (baseSpeed + modifiers[0] + baseSpeed * modifiers[1]) * modifiers[2];
        return Math.max(1, (int) Math.ceil(20.0 / Math.max(0.1, attackSpeed)));
    }

    static int getWeaponCooldownTicks(ServerPlayer player, ItemStack weapon) {
        return VanillaSecondaryAttackExecutor.cooldownTicksFor(player, weapon);
    }

    static void runSecondaryAttack(ServerPlayer player, Runnable attack) {
        try {
            isProcessingSecondary.put(player.getUUID(), true);
            attack.run();
        } finally {
            isProcessingSecondary.put(player.getUUID(), false);
        }
    }

    public static void cleanupPlayer(UUID playerId) {
        isProcessingSecondary.remove(playerId);
        WeaponCooldownManager.removePlayer(playerId);
    }
}
