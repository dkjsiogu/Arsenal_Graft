package com.arsenalgraft.capability;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.SkillComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlayerModificationDataTest {

    @AfterEach
    void cleanRegistry() throws Exception {
        templates().clear();
    }

    @Test
    void serializeDeserializeRoundTripsModificationsAndLoadout() throws Exception {
        // 聚合层 serializeNBT→deserializeNBT 是同步给客户端的载荷，属于序列化 bug 反复区。
        // 验证：已安装改造、技能装配、槽位索引在往返后保持一致。
        McBootstrap.ensureBootstrap();
        HolderLookup.Provider provider = McBootstrap.provider();

        ResourceLocation templateId = id("round_trip_template");
        ResourceLocation skillId = id("blink");
        ModificationTemplate template = ModificationTemplate.builder(templateId)
                .slotType(SlotType.HAND)
                .addComponent(new SkillComponent().addSkill(skillId, 20))
                .build();
        templates().put(templateId, template);

        PlayerModificationData original = new PlayerModificationData();
        original.installModification(template);
        original.setSkillLoadout(0, skillId);
        original.setSelectedBodyHostType(BodyHostType.MAGIC_GOLEM);

        CompoundTag tag = original.serializeNBT(provider);
        PlayerModificationData restored = new PlayerModificationData();
        restored.deserializeNBT(provider, tag);

        assertEquals(1, restored.getAllModifications().size());
        assertEquals(skillId, restored.getSkillLoadout(0));
        assertEquals(BodyHostType.MAGIC_GOLEM, restored.getSelectedBodyHostType());
        assertEquals(BodyHostType.MAGIC_GOLEM, restored.selectedBodyHostProfile().type());
        assertEquals(1, restored.getModificationsBySlotType(SlotType.HAND).size());
        InstalledModification restoredMod = restored.getModificationsBySlotType(SlotType.HAND).get(0);
        assertEquals(templateId, restoredMod.getTemplateId());
        assertEquals(SlotType.HAND, restoredMod.getSlotType());
        // 组件应随往返恢复（SkillComponent 仍持有该技能）
        var restoredSkill = restoredMod.getComponent(SkillComponent.TYPE);
        assertSame(SkillComponent.class, restoredSkill.getClass());
    }

    @Test
    void clearAllModificationsClearsSkillLoadout() {
        PlayerModificationData data = new PlayerModificationData();
        data.setSkillLoadout(0, ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "first"));
        data.setSkillLoadout(1, ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "second"));
        data.setSelectedBodyHostType(BodyHostType.MECHANICAL_AUTOMATON);

        data.clearAllModifications(null);

        assertNull(data.getSkillLoadout(0));
        assertNull(data.getSkillLoadout(1));
        assertEquals(BodyHostType.MECHANICAL_AUTOMATON, data.getSelectedBodyHostType());
    }

    @Test
    void invalidSelectedBodyHostFallsBackToPlayerBody() {
        PlayerModificationData data = new PlayerModificationData();
        CompoundTag tag = new CompoundTag();
        tag.putString("SelectedBodyHost", "missing_host");

        data.deserializeNBT(McBootstrap.provider(), tag);

        assertEquals(BodyHostType.PLAYER_BODY, data.getSelectedBodyHostType());
    }

    @Test
    void clearAllModificationsContinuesWhenUninstallFails() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger uninstallCalls = new AtomicInteger();
        ModificationTemplate template = ModificationTemplate.builder(id("broken_uninstall"))
                .addComponent(new ThrowingUninstallComponent())
                .addComponent(new CountingUninstallComponent(uninstallCalls))
                .build();
        data.installModification(template);

        data.clearAllModifications(null);

        assertEquals(0, data.getInstalledCount());
        assertEquals(1, uninstallCalls.get());
    }

    @Test
    void installedModificationRefreshesTemplateAfterRegistryChanges() throws Exception {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation templateId = id("volatile_template");
        ModificationTemplate template = ModificationTemplate.builder(templateId).build();
        templates().put(templateId, template);

        InstalledModification installed = data.installModification(template);

        assertSame(template, installed.getTemplate());
        templates().clear();
        assertNull(installed.getTemplate());
    }

    @Test
    void removeUnavailableModificationsRebuildsIndexesForChangedTemplates() throws Exception {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation templateId = id("moved_template");
        ModificationTemplate handTemplate = ModificationTemplate.builder(templateId)
                .slotType(SlotType.HAND)
                .build();
        templates().put(templateId, handTemplate);
        data.installModification(handTemplate);

        ModificationTemplate backTemplate = ModificationTemplate.builder(templateId)
                .slotType(SlotType.BACK)
                .build();
        templates().put(templateId, backTemplate);

        assertEquals(0, data.removeUnavailableModifications(null));
        assertEquals(0, data.getModificationsBySlotType(SlotType.HAND).size());
        assertEquals(1, data.getModificationsBySlotType(SlotType.BACK).size());
    }

    @Test
    void removeUnavailableModificationsDropsOrphansAndInvalidLoadout() {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation missingTemplate = id("missing_template");
        ResourceLocation missingSkill = id("missing_skill");

        data.installModification(ModificationTemplate.builder(missingTemplate).build());
        data.setSkillLoadout(0, missingSkill);

        assertEquals(1, data.removeUnavailableModifications(null));
        assertEquals(0, data.getInstalledCount());
        assertNull(data.getSkillLoadout(0));
    }

    @Test
    void removeUnavailableModificationsKeepsLoadoutStillProvidedByActiveSkill() throws Exception {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation liveTemplateId = id("live_template");
        ResourceLocation skillId = id("live_skill");
        ModificationTemplate liveTemplate = ModificationTemplate.builder(liveTemplateId)
                .addComponent(new SkillComponent().addSkill(skillId))
                .build();
        templates().put(liveTemplateId, liveTemplate);

        data.installModification(liveTemplate);
        data.installModification(ModificationTemplate.builder(id("missing_template")).build());
        data.setSkillLoadout(0, skillId);

        assertEquals(1, data.removeUnavailableModifications(null));
        assertEquals(1, data.getInstalledCount());
        assertEquals(skillId, data.getSkillLoadout(0));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    private static final class ThrowingUninstallComponent extends BaseComponent {
        private static final String TYPE = "throwing_uninstall";

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        public void onUninstall(Player player) {
            throw new IllegalStateException("uninstall failed");
        }

        @Override
        public IModificationComponent copy() {
            return new ThrowingUninstallComponent();
        }
    }

    private static final class CountingUninstallComponent extends BaseComponent {
        private static final String TYPE = "counting_uninstall";
        private final AtomicInteger calls;

        private CountingUninstallComponent(AtomicInteger calls) {
            this.calls = calls;
        }

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        public void onUninstall(Player player) {
            calls.incrementAndGet();
        }

        @Override
        public IModificationComponent copy() {
            return new CountingUninstallComponent(calls);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<ResourceLocation, ModificationTemplate> templates() throws Exception {
        Field field = ModificationRegistry.class.getDeclaredField("TEMPLATES");
        field.setAccessible(true);
        return (Map<ResourceLocation, ModificationTemplate>) field.get(null);
    }
}
