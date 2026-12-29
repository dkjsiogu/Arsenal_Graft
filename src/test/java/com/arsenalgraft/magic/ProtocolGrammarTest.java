package com.arsenalgraft.magic;

import com.arsenalgraft.support.TemplateTestSupport;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.arsenalgraft.magic.ProtocolGrammar.Coupling;
import static com.arsenalgraft.magic.ProtocolGrammar.Delivery;
import static com.arsenalgraft.magic.ProtocolGrammar.Verb;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolGrammarTest {
    @Test
    void grammarHasTheApprovedOrthogonalVocabulary() {
        assertEquals(5, Delivery.values().length);
        assertEquals(8, Verb.values().length);
        assertEquals(8, Coupling.values().length);
        assertEquals(0, Delivery.SELF.costWeight());
        assertEquals(3, Delivery.RAY_LINE.costWeight());
        assertEquals(3, Verb.LUNGE_STEP.tier());
        assertEquals(2, Coupling.ECHO_REPLAY.costWeight());
        for (Delivery delivery : Delivery.values()) assertTrue(delivery.translationKey().startsWith("protocol.arsenalgraft.delivery."));
        for (Verb verb : Verb.values()) assertTrue(verb.translationKey().startsWith("protocol.arsenalgraft.verb."));
        for (Coupling coupling : Coupling.values()) assertTrue(coupling.translationKey().startsWith("protocol.arsenalgraft.coupling."));
    }

    @Test
    void bodyProtocolRoundTripsAndCapsCouplings() {
        BodyProtocol original = new BodyProtocol("proto:p2", "瞄准护壳", Delivery.AIM_POINT, Verb.STASIS_SHELL,
                List.of(Coupling.ANTIGRAVITY, Coupling.ECHO_REPLAY, Coupling.CHAIN_ARC));
        BodyProtocol copy = BodyProtocol.fromNbt(original.toNbt());
        assertEquals(original.id(), copy.id());
        assertEquals(original.customName(), copy.customName());
        assertEquals(original.delivery(), copy.delivery());
        assertEquals(original.verb(), copy.verb());
        assertEquals(List.of(Coupling.ANTIGRAVITY, Coupling.ECHO_REPLAY), copy.couplings());
    }

    @Test
    void costIsClampedAndCoolingVentReducesCooldown() {
        BodyProtocol protocol = new BodyProtocol("proto:p0", Delivery.ANCHOR, Verb.GRAVITY_WELL,
                List.of(Coupling.ECHO_REPLAY, Coupling.COOLING_VENT));
        ProtocolCost normal = ProtocolCost.compute(protocol, 1, List.of(Coupling.ECHO_REPLAY));
        ProtocolCost cooled = ProtocolCost.compute(protocol, 1, protocol.couplings());
        assertTrue(normal.cooldownTicks() >= 30 && normal.cooldownTicks() <= 240);
        assertTrue(cooled.cooldownTicks() < normal.cooldownTicks());
        assertTrue(cooled.fuelAmount() > 0.0F);
    }

    @Test
    void protocolDataCapsAtEightAndRemovesQuickSlotReferences() {
        var data = new com.arsenalgraft.capability.PlayerModificationData();
        BodyProtocol first = new BodyProtocol("proto:p0", Delivery.SELF, Verb.SONAR_PING, List.of());
        assertEquals("proto:p0", data.upsertCustomProtocol(first));
        data.setQuickSkillSlot(0, "proto:p0");
        assertTrue(data.removeCustomProtocol("proto:p0"));
        assertTrue(data.getQuickSkillSlots().stream().noneMatch("proto:p0"::equals));
        for (int i = 0; i < BodyProtocol.MAX_PROTOCOLS; i++) {
            assertEquals("proto:p" + i, data.upsertCustomProtocol(
                    new BodyProtocol("proto:p" + i, Delivery.SELF, Verb.SONAR_PING, List.of())));
        }
        assertEquals(null, data.upsertCustomProtocol(new BodyProtocol("proto:new", Delivery.SELF, Verb.SONAR_PING, List.of())));
        var copy = new com.arsenalgraft.capability.PlayerModificationData();
        copy.deserializeNBT(null, data.serializeNBT(null));
        assertEquals(data.getCustomProtocols(), copy.getCustomProtocols());
    }

    @Test
    void offlineAndDegradedBlueprintsPreserveGracefulLifecycle() {
        BodyProtocol protocol = new BodyProtocol("proto:p0", Delivery.AIM_POINT, Verb.STASIS_SHELL,
                List.of(Coupling.ECHO_REPLAY, Coupling.VENOM_MIST));
        var offline = protocol.availability(ProtocolGrantResolver.resolve(List.of()));
        assertEquals(BodyProtocol.Availability.OFFLINE, offline.status());
        assertFalse(offline.castable());

        var templates = TemplateTestSupport.loadAllTemplates();
        var pleura = templates.stream().filter(t -> t.getId().getPath().equals("territory_pleura")).findFirst().orElseThrow();
        var pendulum = templates.stream().filter(t -> t.getId().getPath().equals("antigravity_pendulum")).findFirst().orElseThrow();
        var grants = ProtocolGrantResolver.resolveTemplates(List.of(pleura, pendulum));
        BodyProtocol partial = new BodyProtocol("proto:p1", Delivery.AIM_POINT, Verb.STASIS_SHELL,
                List.of(Coupling.ANTIGRAVITY, Coupling.ECHO_REPLAY));
        var degraded = partial.availability(grants);
        assertEquals(BodyProtocol.Availability.DEGRADED, degraded.status());
        assertTrue(degraded.castable());
        assertEquals(List.of(Coupling.ANTIGRAVITY), degraded.activeCouplings());
        assertEquals(List.of(Coupling.ECHO_REPLAY), degraded.missingCouplings());
    }

    @Test
    void protocolUuidIsStableAndAltarSpecialCaseIsGone() throws Exception {
        assertEquals(ActiveSkills.protocolSource("proto:p0"), ActiveSkills.protocolSource("proto:p0"));
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String runtime = Files.readString(root.resolve("src/main/java/com/arsenalgraft/magic/ActiveSkillRuntime.java"), StandardCharsets.UTF_8);
        String executor = Files.readString(root.resolve("src/main/java/com/arsenalgraft/magic/ProtocolExecutor.java"), StandardCharsets.UTF_8);
        assertFalse(runtime.contains("RIFT_MECHANICAL_ALTAR"));
        assertFalse(executor.contains("RIFT_MECHANICAL_ALTAR"));
    }

    @Test
    void allShippedTemplatesContributeEveryProtocolToken() {
        var templates = TemplateTestSupport.loadAllTemplates();
        assertEquals(134, templates.size(), "the shipped organ catalog changed size");
        var grants = ProtocolGrantResolver.resolveTemplates(templates);
        for (Delivery delivery : Delivery.values()) assertTrue(grants.has(delivery), "missing delivery " + delivery);
        for (Verb verb : Verb.values()) assertTrue(grants.has(verb), "missing verb " + verb);
        for (Coupling coupling : Coupling.values()) assertTrue(grants.has(coupling), "missing coupling " + coupling);
    }
}
