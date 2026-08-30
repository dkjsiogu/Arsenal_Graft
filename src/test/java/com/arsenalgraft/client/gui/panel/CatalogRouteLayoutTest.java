package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogRouteLayoutTest {

    @Test
    void groupsCatalogByRouteThenStage() {
        List<CatalogRouteLayout.Row> rows = CatalogRouteLayout.buildRows(List.of(
                summary("void_aspect", BodyRoute.MAGIC, BodyStage.LATE),
                summary("reinforced_arm", BodyRoute.MECHANICAL, BodyStage.EARLY),
                summary("mechanical_arm", BodyRoute.MECHANICAL, BodyStage.MID),
                summary("hex_core_prismatic_eye", BodyRoute.MAGIC, BodyStage.EARLY)
        ));

        assertEquals(10, rows.size());
        assertEquals(BodyRoute.MECHANICAL, rows.get(0).route());
        assertEquals(BodyStage.EARLY, rows.get(1).stage());
        assertEquals("reinforced_arm", rows.get(2).summary().name());
        assertEquals(BodyStage.MID, rows.get(3).stage());
        assertEquals("mechanical_arm", rows.get(4).summary().name());
        assertEquals(BodyRoute.MAGIC, rows.get(5).route());
        assertEquals(BodyStage.EARLY, rows.get(6).stage());
        assertEquals("hex_core_prismatic_eye", rows.get(7).summary().name());
        assertEquals(BodyStage.LATE, rows.get(8).stage());
        assertEquals("void_aspect", rows.get(9).summary().name());
    }

    /**
     * 改造库的三个筛选条件叠加:搜索词 ∧ 路线 ∧ 槽位。
     *
     * <p>槽位那一维由躯体图点击驱动("点身体部位 → 右边只剩装得进那儿的改造"),
     * 是这次重写的核心联动;而截图验不了点击,只能在这里把谓词钉死。</p>
     */
    @Test
    void libraryFilterCombinesQueryRouteAndSlot() {
        TemplateSummary arm = summary("reinforced_arm", BodyRoute.MECHANICAL, BodyStage.EARLY, SlotType.HAND);

        assertTrue(ModificationLibrary.matches(arm, "", null, null), "无筛选时应全部通过");
        assertTrue(ModificationLibrary.matches(arm, "", BodyRoute.MECHANICAL, SlotType.HAND));
        assertFalse(ModificationLibrary.matches(arm, "", null, SlotType.HEAD), "槽位不符仍通过");
        assertFalse(ModificationLibrary.matches(arm, "", BodyRoute.MAGIC, null), "路线不符仍通过");
        // 槽位对但路线不对 —— 三个条件是"与"不是"或"。
        assertFalse(ModificationLibrary.matches(arm, "", BodyRoute.MAGIC, SlotType.HAND));

        assertTrue(ModificationLibrary.matches(arm, "ARM", null, null), "搜索应忽略大小写");
        assertTrue(ModificationLibrary.matches(arm, "reinforced", null, null), "应能按 id 路径搜");
        assertFalse(ModificationLibrary.matches(arm, "voidwalker", null, null));

        // 再点一次同一个部位 = 取消筛选,否则玩家会被困在某个部位里出不来。
        ModificationLibrary library = new ModificationLibrary();
        library.setSlotFilter(SlotType.CHEST);
        assertEquals(SlotType.CHEST, library.slotFilter());
        library.setSlotFilter(SlotType.CHEST);
        assertNull(library.slotFilter(), "重复点击没有取消筛选");
    }

    private TemplateSummary summary(String path, BodyRoute route, BodyStage stage) {
        return summary(path, route, stage, SlotType.BACK);
    }

    private TemplateSummary summary(String path, BodyRoute route, BodyStage stage, SlotType slot) {
        ModificationBodyProfile profile = new ModificationBodyProfile(
                route,
                stage,
                BodyOrganRole.SUPPORT,
                Map.of(),
                Map.of(),
                List.of(),
                List.of()
        );
        return new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", path),
                path,
                null,
                List.of(),
                List.of(),
                slot,
                1,
                List.of(),
                false,
                List.of(),
                List.of(),
                profile,
                List.of(),
                Map.of()
        );
    }
}
