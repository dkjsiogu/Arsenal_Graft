package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalCategory;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Contract-level summary unlocked by the Variable Neural Stack dashboard. */
final class BodySignalDiagnostics {
    static final ResourceLocation VARIABLE_NEURAL_STACK =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "variable_neural_stack");

    private static final List<BodySignal> VARIABLE_PRIORITY = List.of(
            BodySignal.HEAT,
            BodySignal.ARCANE_PRESSURE,
            BodySignal.REJECTION,
            BodySignal.NEURAL_OVERLOAD,
            BodySignal.THREAT_SCORE,
            BodySignal.VIBRATION_MAP,
            BodySignal.TARGET_LOCK,
            BodySignal.COMBAT_STANCE
    );

    private BodySignalDiagnostics() {}

    static Summary summarize(Collection<InstalledModification> modifications) {
        boolean enabled = false;
        int activeProfiles = 0;
        EnumSet<BodySignal> listens = EnumSet.noneOf(BodySignal.class);
        EnumSet<BodySignal> outputs = EnumSet.noneOf(BodySignal.class);
        EnumSet<BodySignal> pressureOutputs = EnumSet.noneOf(BodySignal.class);
        EnumSet<BodySignal> governorOutputs = EnumSet.noneOf(BodySignal.class);

        for (InstalledModification modification : modifications) {
            if (!modification.isActive()) {
                continue;
            }
            if (VARIABLE_NEURAL_STACK.equals(modification.getTemplateId())) {
                enabled = true;
            }
            ModificationBodyProfile profile = BodyProfilePanelSupport.profileFor(modification);
            if (!profile.hasLoadData()) {
                continue;
            }
            activeProfiles++;
            listens.addAll(profile.listens());
            outputs.addAll(profile.outputs());
            for (BodySignal signal : profile.outputs()) {
                if (signal.category() == BodySignalCategory.PRESSURE) {
                    pressureOutputs.add(signal);
                } else if (signal.category() == BodySignalCategory.GOVERNOR) {
                    governorOutputs.add(signal);
                }
            }
        }

        return new Summary(enabled, activeProfiles, listens, outputs, pressureOutputs,
                governorOutputs, trackedVariables(listens, outputs));
    }

    private static List<BodySignal> trackedVariables(Set<BodySignal> listens, Set<BodySignal> outputs) {
        List<BodySignal> tracked = new ArrayList<>(3);
        for (BodySignal signal : VARIABLE_PRIORITY) {
            if (listens.contains(signal) || outputs.contains(signal)) {
                tracked.add(signal);
                if (tracked.size() == 3) {
                    break;
                }
            }
        }
        return List.copyOf(tracked);
    }

    record Summary(
            boolean enabled,
            int activeProfiles,
            Set<BodySignal> listens,
            Set<BodySignal> outputs,
            Set<BodySignal> pressureOutputs,
            Set<BodySignal> governorOutputs,
            List<BodySignal> trackedVariables
    ) {
        String listensOutputsLine() {
            return listens.size() + " / " + outputs.size();
        }

        String variablesLine() {
            return signalIds(trackedVariables);
        }

        String pressureLine() {
            return signalIds(pressureOutputs);
        }

        String governorLine() {
            return signalIds(governorOutputs);
        }

        private static String signalIds(Collection<BodySignal> signals) {
            if (signals.isEmpty()) {
                return "-";
            }
            List<String> ids = new ArrayList<>();
            for (BodySignal signal : signals) {
                ids.add(shortId(signal));
            }
            return String.join(", ", ids);
        }

        private static String shortId(BodySignal signal) {
            return switch (signal) {
                case ARCANE_PRESSURE -> "arcane";
                case NEURAL_OVERLOAD -> "neural";
                case THREAT_SCORE -> "threat";
                case VIBRATION_MAP -> "vibration";
                case TARGET_LOCK -> "target";
                case COMBAT_STANCE -> "stance";
                case SIGNAL_VARIABLE -> "variable";
                case DIAGNOSTIC_TRACE -> "trace";
                case SECONDARY_ATTACK -> "secondary";
                case INCOMING_PROJECTILE -> "projectile";
                case INCOMING_ATTACK -> "incoming";
                case SPELL_CHANNEL_READY -> "channel";
                case SPELL_SIGNATURE -> "signature";
                case STORED_IMPACT, IMPACT_ABSORBED -> "impact";
                case ATTACK_REQUEST -> "attack";
                case CAST_REQUEST -> "cast";
                case PARRY_REQUEST -> "parry";
                case SUPPRESSION -> "suppress";
                case STABILIZING -> "stabilize";
                default -> signal.id();
            };
        }
    }
}
