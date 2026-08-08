package com.arsenalgraft.client;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientModificationCatalogTest {

    @Test
    void acceptReplacesCatalogAndAdvancesRevision() {
        long before = ClientModificationCatalog.revision();
        TemplateSummary summary = new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "entry"),
                "entry",
                List.of(),
                SlotType.HAND,
                1,
                List.of(),
                false,
                List.of(),
                List.of(),
                ModificationBodyProfile.EMPTY,
                List.of(),
                Map.of()
        );

        ClientModificationCatalog.accept(List.of(summary));

        assertTrue(ClientModificationCatalog.revision() > before);
        assertEquals(1, ClientModificationCatalog.size());
        assertEquals(List.of(summary), ClientModificationCatalog.bySlot(SlotType.HAND));
        assertEquals(List.of(), ClientModificationCatalog.bySlot(SlotType.BACK));
    }
}
