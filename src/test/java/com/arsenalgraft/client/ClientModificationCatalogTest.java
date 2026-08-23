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
        // name/description 与 key 刻意取不同文本：翻不到 key 时必须回退到服务端解析好的
        // 文本，而不是把裸 key 当显示名。两者相同的话本用例无法区分这两条分支。
        TemplateSummary summary = new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "localized_entry"),
                "Localized Entry",
                "modification.arsenalgraft.localized_entry",
                List.of("A localized entry."),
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

        // 测试环境语言表里没有这两个键，回退到服务端文本而不是被烤成裸 key。
        assertEquals("Localized Entry", ClientModificationCatalog.displayName(summary.id()));
        assertEquals("Localized Entry", ClientModificationCatalog.get(summary.id()).name());
        assertEquals("A localized entry.",
                ClientModificationCatalog.get(summary.id()).description().get(0));
    }

    @Test
    void displayNameAndCatalogAgreeOnFallback() {
        // 回归：displayName 曾直接 Component.translatable(key).getString()，翻不到就返回裸 key，
        // 而 get()/all() 走 fallback —— 同一个面板里已装改造显示裸 key、候选项显示正常文本。
        TemplateSummary summary = new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "untranslated_entry"),
                "Untranslated Entry",
                "modification.arsenalgraft.untranslated_entry",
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

        assertEquals(ClientModificationCatalog.get(summary.id()).name(),
                ClientModificationCatalog.displayName(summary.id()));
        assertEquals(ClientModificationCatalog.all().get(0).name(),
                ClientModificationCatalog.displayName(summary.id()));
    }

    @Test
    void invalidateLocalizationRebuildsSnapshotAndAdvancesRevision() {
        TemplateSummary summary = new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "reload_entry"),
                "Reload Entry",
                "modification.arsenalgraft.reload_entry",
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
        long before = ClientModificationCatalog.revision();

        ClientModificationCatalog.invalidateLocalization();

        assertTrue(ClientModificationCatalog.revision() > before);
        assertEquals(1, ClientModificationCatalog.size());
        assertEquals("Reload Entry", ClientModificationCatalog.displayName(summary.id()));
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
