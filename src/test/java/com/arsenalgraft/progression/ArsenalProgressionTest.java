package com.arsenalgraft.progression;

import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsenalProgressionTest {

    @Test
    void overloadMilestoneUsesResolvedBodyPressure() {
        BodyLoadSnapshot snapshot = ArsenalProgression.summarizeProfiles(List.of(
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 7), Map.of()),
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 6), Map.of())
        ));

        assertTrue(snapshot.hasPressure());
        assertFalse(ArsenalProgression.isStabilized(snapshot));
    }

    @Test
    void stabilizedMilestoneRequiresGovernorReliefToCancelRealOverload() {
        BodyLoadSnapshot snapshot = ArsenalProgression.summarizeProfiles(List.of(
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 13), Map.of()),
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 1), Map.of(BodyPressure.HEAT, 4))
        ));

        assertFalse(snapshot.hasPressure());
        assertTrue(ArsenalProgression.isStabilized(snapshot));
    }

    @Test
    void governorWithoutOverloadDoesNotCountAsStabilizedBody() {
        BodyLoadSnapshot snapshot = ArsenalProgression.summarizeProfiles(List.of(
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 2), Map.of(BodyPressure.HEAT, 4))
        ));

        assertFalse(snapshot.hasPressure());
        assertFalse(ArsenalProgression.isStabilized(snapshot));
    }

    private static ModificationBodyProfile profile(Map<BodyResource, Integer> resources,
                                                   Map<BodyPressure, Integer> governors) {
        return new ModificationBodyProfile(
                BodyRoute.MECHANICAL,
                BodyStage.MID,
                governors.isEmpty() ? BodyOrganRole.ACTUATOR : BodyOrganRole.GOVERNOR,
                resources,
                governors,
                List.of(),
                List.of()
        );
    }
}
