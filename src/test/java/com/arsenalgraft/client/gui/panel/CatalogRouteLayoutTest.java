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

    private TemplateSummary summary(String path, BodyRoute route, BodyStage stage) {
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
                SlotType.BACK,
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
