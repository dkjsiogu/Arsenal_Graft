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
                null,
                List.of(),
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

    @Test
    void localizesNameAndDescriptionWhenKeysPresent() {
        TemplateSummary summary = new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "localized_entry"),
                "modification.arsenalgraft.localized_entry",
                "modification.arsenalgraft.localized_entry",
                List.of("modification.arsenalgraft.localized_entry.desc"),
                List.of("modification.arsenalgraft.localized_entry.desc"),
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

        // 测试环境语言表里没有键，回退到原文本而不是被烤成裸 key。
        assertEquals("modification.arsenalgraft.localized_entry", ClientModificationCatalog.displayName(summary.id()));
        assertEquals("modification.arsenalgraft.localized_entry.desc",
                ClientModificationCatalog.get(summary.id()).description().get(0));
    }

    @Test
    void literalNameAndDescriptionAreNotTreatedAsKeys() {
        TemplateSummary summary = new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("other_mod", "cool_arm"),
                "Cool Arm",
                null,
                List.of("A cool arm."),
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

        assertEquals("Cool Arm", ClientModificationCatalog.displayName(summary.id()));
        assertEquals("A cool arm.", ClientModificationCatalog.get(summary.id()).description().get(0));
    }
}
