package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodySignalDiagnosticsTest {
    @AfterEach
    void clearRegistry() {
        ModificationRegistry.clearAll();
    }

    @Test
    void activeVariableNeuralStackUnlocksSignalDiagnostics() {
        ModificationTemplate stack = template("variable_neural_stack", SlotType.HEAD,
                new ModificationBodyProfile(
                        BodyRoute.HYBRID,
                        BodyStage.LATE,
                        BodyOrganRole.CONVERTER,
                        Map.of(BodyResource.NEURAL_CAPACITY, 2),
                        Map.of(),
                        List.of(BodySignal.HEAT, BodySignal.ARCANE_PRESSURE, BodySignal.REJECTION),
                        List.of(BodySignal.SIGNAL_VARIABLE, BodySignal.DIAGNOSTIC_TRACE,
                                BodySignal.COOLING, BodySignal.STABILIZING, BodySignal.SUPPRESSION)
                ));
        ModificationTemplate arm = template("mechanical_arm", SlotType.HAND,
                new ModificationBodyProfile(
                        BodyRoute.MECHANICAL,
                        BodyStage.MID,
                        BodyOrganRole.ACTUATOR,
                        Map.of(BodyResource.STRUCTURAL_LOAD, 3),
                        Map.of(),
                        List.of(BodySignal.TARGET_LOCK, BodySignal.ATTACK_REQUEST),
                        List.of(BodySignal.SECONDARY_ATTACK, BodySignal.HEAT)
                ));
        ModificationRegistry.registerTemplate(stack);
        ModificationRegistry.registerTemplate(arm);

        BodySignalDiagnostics.Summary summary = BodySignalDiagnostics.summarize(List.of(
                new InstalledModification(stack),
                new InstalledModification(arm)
        ));

        assertTrue(summary.enabled());
        assertEquals(names(BodySignal.HEAT, BodySignal.ARCANE_PRESSURE, BodySignal.REJECTION), summary.variablesLine());
        assertEquals(names(BodySignal.COOLING, BodySignal.SUPPRESSION, BodySignal.STABILIZING), summary.governorLine());
        assertTrue(summary.outputs().contains(BodySignal.DIAGNOSTIC_TRACE));
    }

    @Test
    void inactiveVariableNeuralStackDoesNotUnlockDiagnostics() {
        ModificationTemplate stack = template("variable_neural_stack", SlotType.HEAD,
                new ModificationBodyProfile(
                        BodyRoute.HYBRID,
                        BodyStage.LATE,
                        BodyOrganRole.CONVERTER,
                        Map.of(),
                        Map.of(),
                        List.of(BodySignal.HEAT),
                        List.of(BodySignal.SIGNAL_VARIABLE)
                ));
        ModificationRegistry.registerTemplate(stack);
        InstalledModification installed = new InstalledModification(stack);
        installed.setActive(false);

        BodySignalDiagnostics.Summary summary = BodySignalDiagnostics.summarize(List.of(installed));

        assertFalse(summary.enabled());
        assertEquals("-", summary.variablesLine());
    }

    @Test
    void copperLampMemoryLungAppearsInVariableStackDiagnostics() {
        ModificationTemplate stack = template("variable_neural_stack", SlotType.HEAD,
                new ModificationBodyProfile(
                        BodyRoute.HYBRID,
                        BodyStage.LATE,
                        BodyOrganRole.CONVERTER,
                        Map.of(BodyResource.NEURAL_CAPACITY, 2),
                        Map.of(),
                        List.of(BodySignal.HEAT, BodySignal.ARCANE_PRESSURE, BodySignal.NEURAL_OVERLOAD),
                        List.of(BodySignal.SIGNAL_VARIABLE, BodySignal.DIAGNOSTIC_TRACE)
                ));
        ModificationTemplate copperLamp = template("copper_lamp_memory_lung", SlotType.CHEST,
                new ModificationBodyProfile(
                        BodyRoute.SURVIVAL,
                        BodyStage.MID,
                        BodyOrganRole.RESERVOIR,
                        Map.of(BodyResource.STRUCTURAL_LOAD, 2, BodyResource.NEURAL_CAPACITY, 1),
                        Map.of(),
                        List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK,
                                BodySignal.HEAT, BodySignal.REJECTION, BodySignal.ARCANE_PRESSURE),
                        List.of(BodySignal.SIGNAL_VARIABLE, BodySignal.DIAGNOSTIC_TRACE,
                                BodySignal.COOLING, BodySignal.SUPPRESSION, BodySignal.STABILIZING,
                                BodySignal.HEAT, BodySignal.NEURAL_OVERLOAD)
                ));
        ModificationRegistry.registerTemplate(stack);
        ModificationRegistry.registerTemplate(copperLamp);

        BodySignalDiagnostics.Summary summary = BodySignalDiagnostics.summarize(List.of(
                new InstalledModification(stack),
                new InstalledModification(copperLamp)
        ));

        assertTrue(summary.enabled());
        assertTrue(summary.outputs().contains(BodySignal.SIGNAL_VARIABLE));
        assertTrue(summary.outputs().contains(BodySignal.DIAGNOSTIC_TRACE));
        assertEquals(names(BodySignal.COOLING, BodySignal.SUPPRESSION, BodySignal.STABILIZING), summary.governorLine());
    }

    private static String names(BodySignal... signals) {
        return java.util.Arrays.stream(signals)
                .map(signal -> net.minecraft.network.chat.Component.translatable(signal.translationKey()).getString())
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static ModificationTemplate template(String path, SlotType slot, ModificationBodyProfile profile) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", path);
        return ModificationTemplate.builder(id)
                .slotType(slot)
                .bodyProfile(profile)
                .build();
    }
}
