package com.arsenalgraft.client.rift;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OpeningDirectionTest {
    @Test void nearTargetsDoNotFlickerAndTurnDirectionsFollowPlayerYaw() {
        assertEquals("here", ConquestVisuals.directionKey(2, 172));
        assertEquals("right", ConquestVisuals.directionKey(17, 90));
        assertEquals("left", ConquestVisuals.directionKey(16, -90));
        assertEquals("behind", ConquestVisuals.directionKey(30, -169));
        assertEquals("ahead", ConquestVisuals.directionKey(8, 15));
    }
}
