package com.arsenalgraft.network;

import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SyncCatalogPacketTest {

    @AfterEach
    void cleanRegistry() throws Exception {
        templates().clear();
    }

    @Test
    void createTruncatesToClientDecodeLimit() throws Exception {
        Map<ResourceLocation, ModificationTemplate> templates = templates();
        templates.clear();
        for (int i = 0; i < 1025; i++) {
            ResourceLocation id = id("entry_" + i);
            templates.put(id, ModificationTemplate.builder(id).build());
        }

        SyncCatalogPacket packet = SyncCatalogPacket.create();

        assertEquals(1024, packet.summaries().size());
    }

    @Test
    void constructorRejectsOversizedPayload() {
        TemplateSummary summary = new TemplateSummary(
                id("entry"),
                "entry",
                null,
                List.of(),
                List.of(),
                SlotType.UNIVERSAL,
                0,
                List.of(),
                false,
                List.of(),
                List.of(),
                ModificationBodyProfile.EMPTY,
                List.of(),
                Map.of()
        );

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCatalogPacket(Collections.nCopies(1025, summary)));
    }

    @Test
    void constructorRejectsOversizedTextPayload() {
        TemplateSummary summary = new TemplateSummary(
                id("large_entry"),
                "x".repeat(300_000),
                null,
                List.of(),
                List.of(),
                SlotType.UNIVERSAL,
                0,
                List.of(),
                false,
                List.of(),
                List.of(),
                ModificationBodyProfile.EMPTY,
                List.of(),
                Map.of()
        );

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCatalogPacket(List.of(summary)));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    @SuppressWarnings("unchecked")
    private static Map<ResourceLocation, ModificationTemplate> templates() throws Exception {
        Field field = ModificationRegistry.class.getDeclaredField("TEMPLATES");
        field.setAccessible(true);
        return (Map<ResourceLocation, ModificationTemplate>) field.get(null);
    }
}
