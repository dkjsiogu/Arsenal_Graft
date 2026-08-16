package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventDispatcher;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.event.BodySourceArchetype;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.combat.MechanicalArmWeaponCache.WeaponSlotInfo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import com.arsenalgraft.network.WeaponSwingPacket;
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
                    if (player.isDeadOrDying()) {
                        break;
                    }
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
                            // 机械臂命中反馈:金属撞击声(原版挥击音只覆盖主手,副臂需自播)。
                            player.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                                    SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.PLAYERS, 0.7F, 1.2F);
                        }
                    } catch (Exception e) {
                        ArsenalGraft.LOGGER.warn("Mechanical arm attack failed for {}",
                                weapon.getHoverName().getString(), e);
                    }
                }
            }
        });

        if (!attackedSlots.isEmpty()) {
            PlayerBodySignalRuntime.refreshInstalledLoad(player);
            double storedImpact = recordMechanicalBurstSignals(
                    player,
                    attackedSlots.size(),
                    PlayerBodySignalRuntime.subject(target),
                    true);
            CombatIntelligenceController.applyStoredImpactDamage(player, target, storedImpact);
            PlayerBodySignalRuntime.logSnapshot(player, "mechanical_arm_burst");
        }
        sendWeaponSwingPacket(player, target, attackedSlots, weapons);
    }

    /** Executes one real mechanical-arm burst against an explicit target. Used by deterministic live validation. */
    public static void executeMechanicalBurst(ServerPlayer player, LivingEntity target) {
        executeSameTickBurst(player, target, MechanicalArmWeaponCache.getWeapons(player));
    }

    /**
     * Emits the mechanical-arm burst's body signals by dispatching a real ATTACK event on the body
     * event bus, instead of writing signals unconditionally. Source/modifier/reactor organs are
     * contract-gated, so the writes only happen for a body whose installed organs source the attack.
     *
     * @return stored impact spent into this burst (applied downstream as bonus damage).
     */
    static double recordMechanicalBurstSignals(ServerPlayer player, int attackCount,
                                               String targetSubject, boolean consumeStoredImpact) {
        if (attackCount <= 0) {
            return 0.0;
        }
        return dispatchAttackBurst(BodyTickPipeline.contextFor(player), attackCount, targetSubject,
                consumeStoredImpact);
    }

    /**
     * Dispatches one mechanical burst as an ATTACK body event against a resolved context.
     * Separated from the player overload so it is unit-testable with a detached context.
     *
     * @return stored impact spent into this burst.
     */
    static double dispatchAttackBurst(BodyContext context, int attackCount, String targetSubject,
                                      boolean consumeStoredImpact) {
        if (attackCount <= 0) {
            return 0.0;
        }
        BodyEvent event = new BodyEvent(BodyEventType.ATTACK, BodySourceArchetype.LIMB,
                BodyRoute.MECHANICAL, attackCount, targetSubject);
        if (consumeStoredImpact) {
            event.addFlag(BodyEventFlag.CONSUME_STORED_IMPACT);
        }
        BodyEventDispatcher.dispatch(context, event);
        return event.bonus();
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
            isProcessingSecondary.remove(player.getUUID());
        }
    }

    public static void cleanupPlayer(UUID playerId) {
        isProcessingSecondary.remove(playerId);
        WeaponCooldownManager.removePlayer(playerId);
    }
}
