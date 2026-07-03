package com.arsenalgraft.body;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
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
    private static final String COPPER_LAMP_MEMORY_SOURCE = "copper_lamp_memory";
    private static final double TICK_DECAY = 0.25;
    private static final ConcurrentMap<UUID, BodySignalNetwork> NETWORKS = new ConcurrentHashMap<>();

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
    }

    /**
     * Advances all currently tracked player networks once per server tick.
     *
     * @param server Active server.
     */
    public static void tick(@Nonnull MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Collection<ModificationBodyProfile> profiles = activeProfiles(player);
            BodySignalNetwork network = NETWORKS.get(player.getUUID());
            if (network == null && BodyInertiaSignals.hasInertialFlywheel(profiles)) {
                network = network(player);
            }
            if (network != null) {
                network.endTick(TICK_DECAY);
                int regulated = applyRuntimeGovernors(network, profiles);
                if (regulated > 0) {
                    logSnapshot(player, "governor_runtime");
                }
                int memoryPulses = recordCopperLampMemory(network, profiles);
                if (memoryPulses > 0) {
                    logSnapshot(player, "copper_lamp_memory");
                }
                double inertiaStored = BodyInertiaSignals.tickPlayer(player, network, profiles);
                if (inertiaStored > 0.0D) {
                    logSnapshot(player, "inertial_flywheel");
                }
            }
        }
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
     * Records the copper lamp memory lung's latched body state.
     *
     * <p>The organ is intentionally contract-driven rather than id-driven: any active profile that listens to
     * stance/threat stress and exposes variable/trace outputs can participate. The latch is readable by the
     * Variable Neural Stack through existing diagnostic signals, so a single organ does not need private
     * protocol signals yet.</p>
     *
     * @param network Body signal network to update.
     * @param profiles Active body profiles.
     * @return Number of fixed-state output pulses emitted.
     */
    public static int recordCopperLampMemory(@Nonnull BodySignalNetwork network,
                                             @Nonnull Collection<ModificationBodyProfile> profiles) {
        Collection<ModificationBodyProfile> memoryLungs = copperLampMemoryProfiles(profiles);
        if (memoryLungs.isEmpty()) {
            return 0;
        }

        double stance = network.read(BodySignal.COMBAT_STANCE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        double incoming = pulseStrength(network, BodySignal.INCOMING_ATTACK);
        double heat = signalStrengthExcluding(network, BodySignal.HEAT, COPPER_LAMP_MEMORY_SOURCE);
        double rejection = signalStrengthExcluding(network, BodySignal.REJECTION, COPPER_LAMP_MEMORY_SOURCE);
        double arcane = signalStrengthExcluding(network, BodySignal.ARCANE_PRESSURE, COPPER_LAMP_MEMORY_SOURCE);
        double neural = signalStrengthExcluding(network, BodySignal.NEURAL_OVERLOAD, COPPER_LAMP_MEMORY_SOURCE);
        double stress = Math.max(incoming, Math.max(Math.max(heat, rejection), Math.max(arcane, neural)));
        if (stance <= 0.0D && incoming <= 0.0D && stress <= 0.0D) {
            clearCopperLampOverload(network);
            return 0;
        }

        EnumSet<BodySignal> outputs = memoryOutputs(memoryLungs);
        String previousLatch = network.read(BodySignal.SIGNAL_VARIABLE)
                .filter(value -> COPPER_LAMP_MEMORY_SOURCE.equals(value.source()))
                .map(BodySignalValue::subject)
                .orElse("");
        String latch = copperLampLatch(stance, incoming, stress, neural);
        boolean transition = !latch.equals(previousLatch) || incoming > 0.0D;
        double traceStrength = Math.min(8.0D, Math.max(1.0D, stance + incoming + stress));
        network.setState(BodySignal.SIGNAL_VARIABLE, traceStrength,
                COPPER_LAMP_MEMORY_SOURCE, latch);
        network.setDecayingState(BodySignal.DIAGNOSTIC_TRACE, traceStrength,
                COPPER_LAMP_MEMORY_SOURCE, "oxidation:" + copperLampOxidationBand(traceStrength));

        int emitted = 0;
        emitted += emitMemoryPulse(network, outputs, fixedGovernorSignal(latch),
                Math.max(0.5D, Math.min(3.0D, traceStrength * 0.5D)), latch);
        if (transition && outputs.contains(BodySignal.HEAT)
                && ("guard".equals(latch) || "flare".equals(latch))) {
            emitCopperLampHeat(network, "flare".equals(latch) ? 0.75D : 0.35D, latch);
        }
        if (transition && outputs.contains(BodySignal.NEURAL_OVERLOAD)
                && ("flare".equals(latch) || neural >= 3.0D || incoming >= 3.0D)) {
            network.setState(BodySignal.NEURAL_OVERLOAD, Math.max(1.0D, Math.min(4.0D, traceStrength * 0.4D)),
                    COPPER_LAMP_MEMORY_SOURCE, latch);
        } else if (!"flare".equals(latch)) {
            clearCopperLampOverload(network);
        }
        return emitted;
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

    public static void recordCastRequest(@Nonnull ServerPlayer player, @Nullable LivingEntity target) {
        recordCastRequest(network(player), target != null ? subject(target) : null);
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

    public static void recordVoidAspectCast(@Nonnull ServerPlayer player, int castCount,
                                            @Nullable LivingEntity target) {
        recordVoidAspectCast(network(player), castCount, target != null ? subject(target) : null);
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

    public static int recordSpellSignatureEchoes(@Nonnull ServerPlayer player) {
        return recordSpellSignatureEchoes(network(player), activeProfiles(player));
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

    public static void recordAttackRequest(@Nonnull ServerPlayer player, @Nonnull LivingEntity target,
                                           int weaponCount) {
        recordAttackRequest(network(player), weaponCount, subject(target));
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

    public static double recordIncomingThreat(@Nonnull ServerPlayer player, @Nonnull BodySignal incomingSignal,
                                              double strength, @Nullable Entity threat) {
        return recordIncomingThreat(network(player), incomingSignal, strength,
                threat != null ? subject(threat) : null);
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
        double absorbed = Math.max(0.1, impactStrength);
        network.pulse(BodySignal.PARRY_REQUEST, 1.0, "shield_arm", threatSubject);
        network.pulse(BodySignal.IMPACT_ABSORBED, absorbed, "shield_arm", threatSubject);
        return absorbed;
    }

    public static double recordReactiveParry(@Nonnull ServerPlayer player,
                                             @Nonnull BodySignal incomingSignal,
                                             double impactStrength,
                                             @Nullable Entity threat) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return recordReactiveParry(network(player), activeProfiles(data.getAllModifications()), incomingSignal,
                impactStrength, threat != null ? subject(threat) : null);
    }

    public static double storeAbsorbedImpact(@Nonnull BodySignalNetwork network,
                                             @Nonnull Collection<ModificationBodyProfile> profiles) {
        if (!hasActiveSignalContract(profiles, BodySignal.IMPACT_ABSORBED, BodySignal.STORED_IMPACT)) {
            return 0.0;
        }
        double stored = 0.0;
        for (BodySignalValue impact : network.pulses(BodySignal.IMPACT_ABSORBED)) {
            double strength = Math.max(0.0, impact.strength());
            if (strength <= 0.0) {
                continue;
            }
            network.addDecayingState(BodySignal.STORED_IMPACT, strength,
                    "kinetic_reservoir", impact.subject());
            stored += strength;
        }
        return stored;
    }

    public static double storeAbsorbedImpact(@Nonnull ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return storeAbsorbedImpact(network(player), activeProfiles(data.getAllModifications()));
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

    public static double recordSecondaryAttack(@Nonnull ServerPlayer player, @Nonnull LivingEntity target,
                                               int attackCount) {
        return recordSecondaryAttack(network(player), attackCount, subject(target));
    }

    public static double recordSecondaryAttack(@Nonnull ServerPlayer player, @Nonnull LivingEntity target,
                                               int attackCount, boolean consumeStoredImpact) {
        return recordSecondaryAttack(network(player), attackCount, subject(target), consumeStoredImpact);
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

    private static Collection<ModificationBodyProfile> copperLampMemoryProfiles(
            Collection<ModificationBodyProfile> profiles) {
        Collection<ModificationBodyProfile> matches = new ArrayList<>();
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.COMBAT_STANCE)
                    && profile.listens().contains(BodySignal.INCOMING_ATTACK)
                    && profile.outputs().contains(BodySignal.SIGNAL_VARIABLE)
                    && profile.outputs().contains(BodySignal.DIAGNOSTIC_TRACE)
                    && (profile.outputs().contains(BodySignal.COOLING)
                    || profile.outputs().contains(BodySignal.SUPPRESSION)
                    || profile.outputs().contains(BodySignal.STABILIZING))) {
                matches.add(profile);
            }
        }
        return matches;
    }

    private static EnumSet<BodySignal> memoryOutputs(Collection<ModificationBodyProfile> profiles) {
        EnumSet<BodySignal> outputs = EnumSet.noneOf(BodySignal.class);
        for (ModificationBodyProfile profile : profiles) {
            outputs.addAll(profile.outputs());
        }
        return outputs;
    }

    private static double signalStrengthExcluding(BodySignalNetwork network, BodySignal signal, String source) {
        return network.read(signal)
                .filter(value -> !source.equals(value.source()))
                .map(BodySignalValue::strength)
                .orElse(0.0D);
    }

    private static double pulseStrength(BodySignalNetwork network, BodySignal signal) {
        double total = 0.0D;
        for (BodySignalValue pulse : network.pulses(signal)) {
            total += Math.max(0.0D, pulse.strength());
        }
        return total;
    }

    private static String copperLampLatch(double stance, double incoming, double stress, double neural) {
        if (neural >= 3.0D || incoming >= 3.0D || stress >= 5.0D) {
            return "flare";
        }
        if (incoming > 0.0D || stance >= 0.7D || stress >= 2.0D) {
            return "guard";
        }
        if (stance <= 0.15D && stress <= 0.5D) {
            return "sleep";
        }
        return "cruise";
    }

    private static String copperLampOxidationBand(double strength) {
        if (strength >= 5.0D) {
            return "weathered";
        }
        if (strength >= 2.5D) {
            return "exposed";
        }
        return "fresh";
    }

    private static BodySignal fixedGovernorSignal(String latch) {
        return switch (latch) {
            case "sleep" -> BodySignal.SUPPRESSION;
            case "guard" -> BodySignal.STABILIZING;
            case "flare" -> BodySignal.COOLING;
            default -> BodySignal.SUPPRESSION;
        };
    }

    private static int emitMemoryPulse(BodySignalNetwork network, EnumSet<BodySignal> outputs,
                                       BodySignal signal, double strength, String subject) {
        if (!outputs.contains(signal)) {
            return 0;
        }
        network.pulse(signal, strength, COPPER_LAMP_MEMORY_SOURCE, subject);
        return 1;
    }

    private static void emitCopperLampHeat(BodySignalNetwork network, double strength, String latch) {
        Optional<BodySignalValue> current = network.read(BodySignal.HEAT);
        if (current.isPresent() && !COPPER_LAMP_MEMORY_SOURCE.equals(current.get().source())) {
            return;
        }
        network.addDecayingState(BodySignal.HEAT, strength, COPPER_LAMP_MEMORY_SOURCE, latch);
    }

    private static void clearCopperLampOverload(BodySignalNetwork network) {
        network.read(BodySignal.NEURAL_OVERLOAD)
                .filter(value -> COPPER_LAMP_MEMORY_SOURCE.equals(value.source()))
                .ifPresent(ignored -> network.clear(BodySignal.NEURAL_OVERLOAD));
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
