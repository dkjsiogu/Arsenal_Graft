package com.arsenalgraft.body;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyMoveEvents;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.network.BodySignalEventPacket;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Server-side per-player body signal blackboard used by migrated organs. */
public final class PlayerBodySignalRuntime {
    private static final String ENTITY_SUBJECT_PREFIX = "entity:";
    private static final String BODY_LOAD_SOURCE = "body_load";
    private static final String PRESSURE_MODIFIER_PREFIX = "pressure_";
    private static final ConcurrentMap<UUID, BodySignalNetwork> NETWORKS = new ConcurrentHashMap<>();
    /** 每玩家每压力是否已跨过超载阈值(降回阈值以下才允许再次触发,防刷屏)。 */
    private static final ConcurrentMap<UUID, EnumMap<BodyPressure, Boolean>> OVERLOAD_LATCH = new ConcurrentHashMap<>();

    private PlayerBodySignalRuntime() {}

    /**
     * Returns the live signal network for a player UUID.
     *
     * @param playerId Player UUID.
     * @return The mutable per-player network.
     */
    @Nonnull
    public static BodySignalNetwork network(@Nonnull UUID playerId) {
        return NETWORKS.computeIfAbsent(playerId, ignored -> new BodySignalNetwork());
    }

    /**
     * Returns the live signal network for a server player.
     *
     * @param player Server player.
     * @return The mutable per-player network.
     */
    @Nonnull
    public static BodySignalNetwork network(@Nonnull ServerPlayer player) {
        return network(player.getUUID());
    }

    /**
     * Removes all transient signal state for a player.
     *
     * @param playerId Player UUID.
     */
    public static void cleanupPlayer(@Nonnull UUID playerId) {
        NETWORKS.remove(playerId);
        BodyInertiaSignals.cleanupPlayer(playerId);
        OVERLOAD_LATCH.remove(playerId);
    }

    /**
     * Refreshes installed-load pressure signals from active modification profiles.
     *
     * @param player Server player.
     * @return The refreshed network.
     */
    @Nonnull
    public static BodySignalNetwork refreshInstalledLoad(@Nonnull ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return refreshInstalledLoad(network(player), activeProfiles(data.getAllModifications()),
                data.selectedBodyHostProfile());
    }

    /**
     * Refreshes installed-load pressure signals from a profile collection.
     *
     * @param network Body signal network to update.
     * @param profiles Active body profiles.
     * @return The same network after refresh.
     */
    @Nonnull
    public static BodySignalNetwork refreshInstalledLoad(@Nonnull BodySignalNetwork network,
                                                        @Nonnull Collection<ModificationBodyProfile> profiles) {
        return refreshInstalledLoad(network, profiles, BodyHostProfile.PLAYER);
    }

    @Nonnull
    public static BodySignalNetwork refreshInstalledLoad(@Nonnull BodySignalNetwork network,
                                                        @Nonnull Collection<ModificationBodyProfile> profiles,
                                                        @Nonnull BodyHostProfile host) {
        BodyLoadSnapshot snapshot = BodyLoadAnalyzer.summarize(profiles, host);
        for (BodyPressure pressure : BodyPressure.values()) {
            BodySignal signal = pressure.signal();
            int pressureValue = snapshot.pressure(pressure);
            Optional<BodySignalValue> current = network.read(signal);
            if (pressureValue <= 0) {
                if (current.map(value -> BODY_LOAD_SOURCE.equals(value.source())).orElse(false)) {
                    network.clear(signal);
                }
                continue;
            }
            if (current.isPresent()
                    && !BODY_LOAD_SOURCE.equals(current.get().source())
                    && current.get().strength() > pressureValue) {
                continue;
            }
            if (signal.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
                network.setDecayingState(signal, pressureValue, BODY_LOAD_SOURCE, pressure.id());
            } else {
                network.setState(signal, pressureValue, BODY_LOAD_SOURCE, pressure.id());
            }
        }
        return network;
    }

    /**
     * Applies installed Governor organs to pressure produced by live actions.
     *
     * @param network Body signal network to regulate.
     * @param profiles Active body profiles.
     * @return Number of pressure signals reduced.
     */
    public static int applyRuntimeGovernors(@Nonnull BodySignalNetwork network,
                                            @Nonnull Collection<ModificationBodyProfile> profiles) {
        Map<BodyPressure, Integer> relief = runtimeGovernorRelief(profiles);
        int regulated = 0;
        for (BodyPressure pressure : BodyPressure.values()) {
            int amount = relief.getOrDefault(pressure, 0);
            if (amount <= 0) {
                continue;
            }
            Optional<BodySignalValue> current = network.read(pressure.signal());
            if (current.isEmpty() || BODY_LOAD_SOURCE.equals(current.get().source())) {
                continue;
            }
            double reduced = current.get().strength() - amount;
            emitGovernorPulse(network, pressure, Math.min(current.get().strength(), amount),
                    current.get().subject());
            if (reduced <= 0.0) {
                network.clear(pressure.signal());
            } else if (pressure.signal().lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
                network.setDecayingState(pressure.signal(), reduced, current.get().source(),
                        current.get().subject());
            } else {
                network.setState(pressure.signal(), reduced, current.get().source(), current.get().subject());
            }
            regulated++;
        }
        return regulated;
    }

    /**
     * Summarizes pressure penalties from the current signal network.
     *
     * <p>Pure seam: reads the four pressure signals, resolves each to its penalty tier/softness
     * via {@link PressurePenaltyTable}, and aggregates into a {@link PressurePenaltySnapshot}.
     * No player/attribute coupling here — the CONSEQUENCE behavior applies the snapshot.</p>
     *
     * @param network Body signal network.
     * @return Snapshot of active pressure penalties.
     */
    @Nonnull
    public static PressurePenaltySnapshot summarizePressurePenalties(@Nonnull BodySignalNetwork network) {
        EnumMap<BodyPressure, PressurePenaltyTable.Tier> tiers = new EnumMap<>(BodyPressure.class);
        EnumMap<BodyPressure, Double> softness = new EnumMap<>(BodyPressure.class);
        EnumMap<BodyPressure, Double> movement = new EnumMap<>(BodyPressure.class);
        EnumMap<BodyPressure, Double> attackSpeed = new EnumMap<>(BodyPressure.class);
        EnumMap<BodyPressure, Double> attackDamage = new EnumMap<>(BodyPressure.class);

        double maxStrength = 0.0;
        BodyPressure dominant = null;
        boolean skillLocked = false;

        for (BodyPressure pressure : BodyPressure.values()) {
            PressurePenaltyTable.Penalty penalty = PressurePenaltyTable.penalty(pressure);
            double strength = network.read(pressure.signal()).map(BodySignalValue::strength).orElse(0.0);
            if (strength > maxStrength) {
                maxStrength = strength;
                dominant = pressure;
            }
            if (penalty == null || strength <= 0.0) {
                tiers.put(pressure, PressurePenaltyTable.Tier.NONE);
                softness.put(pressure, 0.0);
                movement.put(pressure, 0.0);
                attackSpeed.put(pressure, 0.0);
                attackDamage.put(pressure, 0.0);
                continue;
            }
            PressurePenaltyTable.Tier tier = penalty.tier(strength);
            double s = penalty.softness(strength);
            tiers.put(pressure, tier);
            softness.put(pressure, s);
            movement.put(pressure, penalty.movementMult() * s);
            attackSpeed.put(pressure, penalty.attackSpeedMult() * s);
            attackDamage.put(pressure, penalty.attackDamageMult() * s);
            if (tier == PressurePenaltyTable.Tier.HARD && penalty.hardLocksSkills()) {
                skillLocked = true;
            }
        }

        return new PressurePenaltySnapshot(tiers, softness, movement, attackSpeed, attackDamage,
                skillLocked, maxStrength, dominant);
    }

    /**
     * Applies pressure penalties as transient attribute modifiers on a player.
     *
     * <p>Recomputes the snapshot every call and refreshes the fixed-ID modifiers, so a pressure
     * that decays back below threshold removes its penalty automatically. Only runs server-side
     * from the CONSEQUENCE behavior.</p>
     *
     * @param player Server player.
     * @param network Body signal network.
     */
    public static void applyPressurePenalties(@Nonnull Player player,
                                              @Nonnull BodySignalNetwork network) {
        PressurePenaltySnapshot snapshot = summarizePressurePenalties(network);
        applyAttributeModifier(player, Attributes.MOVEMENT_SPEED, snapshot.movementPenalty());
        applyAttributeModifier(player, Attributes.ATTACK_SPEED, snapshot.attackSpeedPenalty());
        applyAttributeModifier(player, Attributes.ATTACK_DAMAGE, snapshot.attackDamagePenalty());
    }

    /** 该玩家是否处于技能锁(任一压力到硬档)。技能激活的唯一咽喉读取它。 */
    public static boolean isSkillLocked(@Nonnull Player player) {
        return summarizePressurePenalties(network(player.getUUID())).skillLocked();
    }

    /**
     * Emits a one-shot overload feedback per pressure when it crosses its soft threshold.
     *
     * <p>Generalizes the old {@code OverheatNotifier} (HEAT-only) to all four pressures; each
     * pressure latches until it falls back below its soft threshold before it can fire again.</p>
     *
     * @param player Server player.
     * @param network Body signal network.
     */
    public static void tickPressureOverload(@Nonnull ServerPlayer player,
                                            @Nonnull BodySignalNetwork network) {
        PressurePenaltySnapshot snapshot = summarizePressurePenalties(network);
        EnumMap<BodyPressure, Boolean> latch = OVERLOAD_LATCH.computeIfAbsent(
                player.getUUID(), ignored -> new EnumMap<>(BodyPressure.class));
        for (BodyPressure pressure : BodyPressure.values()) {
            boolean overloaded = snapshot.tier(pressure) != PressurePenaltyTable.Tier.NONE;
            boolean was = latch.getOrDefault(pressure, false);
            if (overloaded && !was) {
                double strength = network.read(pressure.signal())
                        .map(BodySignalValue::strength).orElse(0.0);
                overloadEventKind(pressure).ifPresent(kind ->
                        BodySignalEventPacket.send(player, kind, (float) strength));
            }
            latch.put(pressure, overloaded);
        }
    }

    private static void applyAttributeModifier(@Nonnull Player player,
                                               @Nonnull Holder<Attribute> attribute,
                                               @Nonnull Map<BodyPressure, Double> penalties) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        ResourceLocation id = pressureModifierId(attribute);
        instance.removeModifier(id);
        double total = 0.0;
        for (Double value : penalties.values()) {
            total += value;
        }
        if (Math.abs(total) > 1e-9) {
            instance.addTransientModifier(new AttributeModifier(
                    id, total, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    private static ResourceLocation pressureModifierId(@Nonnull Holder<Attribute> attribute) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID,
                PRESSURE_MODIFIER_PREFIX + attribute.getRegisteredName().replace(":", "_"));
    }

    private static Optional<BodySignalEventPacket.EventKind> overloadEventKind(BodyPressure pressure) {
        return switch (pressure) {
            case HEAT -> Optional.of(BodySignalEventPacket.EventKind.OVERHEAT);
            case REJECTION -> Optional.of(BodySignalEventPacket.EventKind.REJECTION_OVERLOAD);
            case ARCANE_PRESSURE -> Optional.of(BodySignalEventPacket.EventKind.ARCANE_OVERLOAD);
            case NEURAL_OVERLOAD -> Optional.of(BodySignalEventPacket.EventKind.NEURAL_OVERLOAD);
        };
    }

    /**
     * Clears volatile target/channel state when a player releases targeting.
     *
     * @param player Server player.
     */
    public static void clearTargeting(@Nonnull ServerPlayer player) {
        BodySignalNetwork network = network(player);
        network.clear(BodySignal.TARGET_LOCK);
        network.clear(BodySignal.THREAT_SCORE);
        network.clear(BodySignal.SPELL_CHANNEL_READY);
    }

    /**
     * Records a sensor lock and threat score.
     *
     * @param network Body signal network.
     * @param targetSubject Stable target subject.
     * @param threatScore Threat score strength.
     */
    public static void recordTargetLock(@Nonnull BodySignalNetwork network,
                                        @Nonnull String targetSubject,
                                        double threatScore) {
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", targetSubject);
        network.setState(BodySignal.THREAT_SCORE, clampStrength(threatScore), "magic_targeting", targetSubject);
    }

    public static void recordTargetLock(@Nonnull ServerPlayer player, @Nonnull LivingEntity target,
                                        double threatScore) {
        recordTargetLock(network(player), subject(target), threatScore);
    }

    public static void recordCastRequest(@Nonnull BodySignalNetwork network, @Nullable String targetSubject) {
        network.pulse(BodySignal.CAST_REQUEST, 1.0, "player_input", targetSubject);
    }

    public static void recordSpellChannels(@Nonnull BodySignalNetwork network, int channelCount) {
        if (channelCount <= 0) {
            network.clear(BodySignal.SPELL_CHANNEL_READY);
            return;
        }
        network.setState(BodySignal.SPELL_CHANNEL_READY, channelCount, "void_aspect", null);
    }

    public static void recordSpellChannels(@Nonnull ServerPlayer player, int channelCount) {
        recordSpellChannels(network(player), channelCount);
    }

    public static void recordVoidAspectCast(@Nonnull BodySignalNetwork network, int castCount,
                                            @Nullable String targetSubject) {
        if (castCount <= 0) {
            return;
        }
        network.setState(BodySignal.SPELL_SIGNATURE, castCount, "void_aspect", targetSubject);
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, castCount, "void_aspect", targetSubject);
    }

    public static int recordSpellSignatureEchoes(@Nonnull BodySignalNetwork network,
                                                 @Nonnull Collection<ModificationBodyProfile> profiles) {
        Optional<BodySignalValue> signature = network.read(BodySignal.SPELL_SIGNATURE);
        if (signature.isEmpty() || signature.get().strength() <= 0.0) {
            return 0;
        }
        int echoCount = spellSignatureEchoCount(profiles);
        if (echoCount <= 0) {
            return 0;
        }
        BodySignalValue value = signature.get();
        network.setState(BodySignal.SPELL_SIGNATURE, value.strength() + echoCount,
                "spell_echo", value.subject());
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, echoCount,
                "spell_echo", value.subject());
        return echoCount;
    }

    public static void recordHexCoreOvercast(@Nonnull BodySignalNetwork network, int overcastBonus,
                                             @Nullable String spellSubject) {
        if (overcastBonus <= 0) {
            return;
        }
        String subject = network.read(BodySignal.TARGET_LOCK)
                .map(BodySignalValue::subject)
                .orElse(spellSubject);
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, overcastBonus, "hex_core", subject);
    }

    public static void recordHexCoreOvercast(@Nonnull ServerPlayer player, int overcastBonus,
                                             @Nullable String spellSubject) {
        recordHexCoreOvercast(network(player), overcastBonus, spellSubject);
    }

    public static void recordAttackRequest(@Nonnull BodySignalNetwork network, int weaponCount,
                                           @Nullable String targetSubject) {
        network.setState(BodySignal.FREE_LIMB, Math.max(1, weaponCount), "combat_intelligence", null);
        network.pulse(BodySignal.ATTACK_REQUEST, Math.max(1, weaponCount),
                "combat_intelligence", targetSubject);
    }

    public static double recordIncomingThreat(@Nonnull BodySignalNetwork network, @Nonnull BodySignal incomingSignal,
                                              double strength, @Nullable String threatSubject) {
        return recordIncomingThreat(network, incomingSignal, strength, "threat_sensor", threatSubject);
    }

    public static double recordIncomingThreat(@Nonnull BodySignalNetwork network, @Nonnull BodySignal incomingSignal,
                                              double strength, @Nonnull String source,
                                              @Nullable String threatSubject) {
        if (incomingSignal != BodySignal.INCOMING_PROJECTILE && incomingSignal != BodySignal.INCOMING_ATTACK) {
            throw new IllegalArgumentException("Unsupported incoming signal: " + incomingSignal.id());
        }
        double signalStrength = Math.max(0.1, strength);
        network.pulse(incomingSignal, signalStrength, source, threatSubject);
        return signalStrength;
    }

    public static double recordReactiveParry(@Nonnull BodySignalNetwork network,
                                             @Nonnull Collection<ModificationBodyProfile> profiles,
                                             @Nonnull BodySignal incomingSignal,
                                             double impactStrength,
                                             @Nullable String threatSubject) {
        if (!hasActiveSignalContract(profiles, incomingSignal,
                BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED)) {
            return 0.0;
        }
        // Absorb exactly the budget the caller computed — never more (the old 0.1 floor could
        // out-absorb a sub-0.1 budget and mint stored impact out of nothing).
        double absorbed = Math.max(0.0, impactStrength);
        if (absorbed <= 0.0) {
            return 0.0;
        }
        network.pulse(BodySignal.PARRY_REQUEST, 1.0, "shield_arm", threatSubject);
        network.pulse(BodySignal.IMPACT_ABSORBED, absorbed, "shield_arm", threatSubject);
        return absorbed;
    }

    /**
     * Stores one parry's absorbed impact into {@code stored_impact}, contract-gated on an installed
     * reservoir. Takes the absorbed amount explicitly instead of rescanning the network's
     * {@code impact_absorbed} pulses: pulses live until end-of-tick, so a rescan double-counted
     * every earlier same-tick parry.
     */
    public static double storeAbsorbedImpact(@Nonnull BodySignalNetwork network,
                                             @Nonnull Collection<ModificationBodyProfile> profiles,
                                             double absorbedAmount,
                                             @Nullable String threatSubject) {
        if (absorbedAmount <= 0.0
                || !hasActiveSignalContract(profiles, BodySignal.IMPACT_ABSORBED, BodySignal.STORED_IMPACT)) {
            return 0.0;
        }
        network.addDecayingState(BodySignal.STORED_IMPACT, absorbedAmount,
                "kinetic_reservoir", threatSubject);
        return absorbedAmount;
    }

    /**
     * Records explicit player motion as spendable flywheel inertia.
     *
     * @param player Player whose active body profile owns the flywheel contract.
     * @param horizontalDelta Horizontal movement in blocks.
     * @param yawDeltaDegrees Absolute body yaw change in degrees.
     * @param subject Optional signal subject.
     * @return Stored inertia strength emitted by the flywheel.
     */
    public static double recordMotionImpulse(@Nonnull ServerPlayer player,
                                             double horizontalDelta,
                                             double yawDeltaDegrees,
                                             @Nullable String subject) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        BodyContext context = new BodyContext(network(player), activeProfiles(data.getAllModifications()),
                data.selectedBodyHostProfile(), player, player, player.serverLevel().getGameTime());
        BodyEvent event = BodyMoveEvents.dispatch(context,
                BodyInertiaSignals.movementImpulse(horizontalDelta, yawDeltaDegrees), subject);
        return BodyInertiaSignals.hasInertialFlywheel(context.profiles()) && event.isSourced()
                ? event.totalMagnitude()
                : 0.0D;
    }

    public static double consumeStoredImpact(@Nonnull BodySignalNetwork network) {
        Optional<BodySignalValue> storedImpact = network.read(BodySignal.STORED_IMPACT);
        if (storedImpact.isEmpty()) {
            return 0.0;
        }
        network.clear(BodySignal.STORED_IMPACT);
        return Math.max(0.0, storedImpact.get().strength());
    }

    public static double recordSecondaryAttack(@Nonnull BodySignalNetwork network, int attackCount,
                                               @Nullable String targetSubject) {
        return recordSecondaryAttack(network, attackCount, targetSubject, true);
    }

    public static double recordSecondaryAttack(@Nonnull BodySignalNetwork network, int attackCount,
                                               @Nullable String targetSubject,
                                               boolean consumeStoredImpact) {
        if (attackCount <= 0) {
            return 0.0;
        }
        double storedImpact = consumeStoredImpact ? consumeStoredImpact(network) : 0.0;
        network.pulse(BodySignal.SECONDARY_ATTACK, attackCount + storedImpact,
                "combat_intelligence", targetSubject);
        network.addDecayingState(BodySignal.HEAT, Math.max(1.0, attackCount * 0.5 + storedImpact * 0.25),
                "combat_intelligence", targetSubject);
        return storedImpact;
    }

    public static boolean hasActiveSignalContract(@Nonnull Collection<ModificationBodyProfile> profiles,
                                                  @Nonnull BodySignal listened,
                                                  @Nonnull BodySignal... outputs) {
        return profiles.stream().anyMatch(profile ->
                profile.listens().contains(listened) && profile.outputs().containsAll(Arrays.asList(outputs)));
    }

    public static boolean hasActiveSignalOutput(@Nonnull Collection<ModificationBodyProfile> profiles,
                                                @Nonnull BodySignal output) {
        return profiles.stream().anyMatch(profile -> profile.outputs().contains(output));
    }

    @Nonnull
    public static Collection<ModificationBodyProfile> activeProfiles(@Nonnull ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return activeProfiles(data.getAllModifications());
    }

    public static int preferredTargetId(@Nonnull BodySignalNetwork network, int fallbackTargetId) {
        OptionalInt signalTarget = targetEntityId(network);
        return signalTarget.orElse(fallbackTargetId);
    }

    public static int preferredTargetId(@Nonnull ServerPlayer player, int fallbackTargetId) {
        int targetId = preferredTargetId(network(player), fallbackTargetId);
        if (targetId < 0) {
            return fallbackTargetId;
        }
        Entity entity = player.serverLevel().getEntity(targetId);
        return entity instanceof LivingEntity living && living.isAlive() ? targetId : fallbackTargetId;
    }

    public static OptionalInt targetEntityId(@Nonnull BodySignalNetwork network) {
        Optional<BodySignalValue> value = network.read(BodySignal.TARGET_LOCK);
        if (value.isEmpty()) {
            return OptionalInt.empty();
        }
        return parseEntitySubject(value.get().subject());
    }

    @Nonnull
    public static String subject(@Nonnull Entity entity) {
        return ENTITY_SUBJECT_PREFIX + entity.getId();
    }

    public static OptionalInt parseEntitySubject(@Nullable String subject) {
        if (subject == null || !subject.startsWith(ENTITY_SUBJECT_PREFIX)) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of(Integer.parseInt(subject.substring(ENTITY_SUBJECT_PREFIX.length())));
        } catch (NumberFormatException ignored) {
            return OptionalInt.empty();
        }
    }

    public static double threatScore(@Nonnull ServerPlayer player, @Nonnull LivingEntity target, double maxRange) {
        double range = Math.max(1.0, maxRange);
        double distance = Math.sqrt(player.distanceToSqr(target));
        return clampStrength(1.0 - distance / range);
    }

    public static void logSnapshot(@Nonnull ServerPlayer player, @Nonnull String source) {
        if (!Boolean.getBoolean("arsenalgraft.bodySignalDebug")) {
            return;
        }
        BodySignalNetwork network = network(player);
        ArsenalGraft.LOGGER.info("[bodySignal] {} {} target={} incomingProjectiles={} parryPulses={} "
                        + "impactPulses={} storedImpact={} castPulses={} attackPulses={} secondaryPulses={} "
                        + "spellSignature={} heat={} arcane={} coolingPulses={} suppressionPulses={} "
                        + "stabilizingPulses={}",
                player.getGameProfile().getName(),
                source,
                network.read(BodySignal.TARGET_LOCK).map(BodySignalValue::subject).orElse("-"),
                network.pulses(BodySignal.INCOMING_PROJECTILE).size(),
                network.pulses(BodySignal.PARRY_REQUEST).size(),
                network.pulses(BodySignal.IMPACT_ABSORBED).size(),
                network.read(BodySignal.STORED_IMPACT).map(BodySignalValue::strength).orElse(0.0),
                network.pulses(BodySignal.CAST_REQUEST).size(),
                network.pulses(BodySignal.ATTACK_REQUEST).size(),
                network.pulses(BodySignal.SECONDARY_ATTACK).size(),
                network.read(BodySignal.SPELL_SIGNATURE).map(BodySignalValue::strength).orElse(0.0),
                network.read(BodySignal.HEAT).map(BodySignalValue::strength).orElse(0.0),
                network.read(BodySignal.ARCANE_PRESSURE).map(BodySignalValue::strength).orElse(0.0),
                network.pulses(BodySignal.COOLING).size(),
                network.pulses(BodySignal.SUPPRESSION).size(),
                network.pulses(BodySignal.STABILIZING).size());
    }

    private static Collection<ModificationBodyProfile> activeProfiles(Collection<InstalledModification> modifications) {
        Collection<ModificationBodyProfile> profiles = new ArrayList<>();
        for (InstalledModification modification : modifications) {
            if (!modification.isActive()) {
                continue;
            }
            ModificationTemplate template = modification.getTemplate();
            if (template != null) {
                profiles.add(template.getBodyProfile());
            }
        }
        return profiles;
    }

    private static int spellSignatureEchoCount(Collection<ModificationBodyProfile> profiles) {
        int count = 0;
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.SPELL_SIGNATURE)
                    && profile.outputs().contains(BodySignal.SPELL_SIGNATURE)
                    && profile.outputs().contains(BodySignal.ARCANE_PRESSURE)) {
                count++;
            }
        }
        return count;
    }

    private static Map<BodyPressure, Integer> runtimeGovernorRelief(
            Collection<ModificationBodyProfile> profiles) {
        Map<BodyPressure, Integer> relief = new EnumMap<>(BodyPressure.class);
        for (ModificationBodyProfile profile : profiles) {
            for (var entry : profile.governors().entrySet()) {
                BodyPressure pressure = entry.getKey();
                if (!profile.listens().contains(pressure.signal())) {
                    continue;
                }
                Optional<BodySignal> governorSignal = governorSignal(pressure);
                if (governorSignal.isPresent() && !profile.outputs().contains(governorSignal.get())) {
                    continue;
                }
                relief.merge(pressure, Math.max(0, entry.getValue()), Integer::sum);
            }
        }
        return relief;
    }

    private static void emitGovernorPulse(BodySignalNetwork network, BodyPressure pressure,
                                          double strength, @Nullable String subject) {
        governorSignal(pressure).ifPresent(signal ->
                network.pulse(signal, Math.max(0.1, strength), "governor", subject));
    }

    private static Optional<BodySignal> governorSignal(BodyPressure pressure) {
        return switch (pressure) {
            case HEAT -> Optional.of(BodySignal.COOLING);
            case REJECTION -> Optional.of(BodySignal.SUPPRESSION);
            case ARCANE_PRESSURE -> Optional.of(BodySignal.STABILIZING);
            case NEURAL_OVERLOAD -> Optional.empty();
        };
    }

    private static double clampStrength(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }
}
