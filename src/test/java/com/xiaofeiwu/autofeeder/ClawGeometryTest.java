package com.xiaofeiwu.autofeeder;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClawGeometryTest {

    private static final int W = ClawGeometry.WIDTH, D = ClawGeometry.DEPTH;

    private static void assertOffset(double ex, double ez, double[] actual) {
        assertEquals(ex, actual[0], 1e-9, "dx");
        assertEquals(ez, actual[1], 1e-9, "dz");
    }

    @Test
    void theFrontLeftBlockCentreIsTheOrigin() {
        for (int f = 0; f < 4; f++) {
            assertOffset(0, 0, ClawGeometry.toWorldOffset(0.5, D - 0.5, f));
        }
    }

    @Test
    void facingNorthTheMachineRunsNorthAndEast() {
        // away from the player (towards the back wall) is north; to the right is east
        assertOffset(0, -(D - 1), ClawGeometry.toWorldOffset(0.5, 0.5, 0));
        assertOffset(W - 1, 0, ClawGeometry.toWorldOffset(W - 0.5, D - 0.5, 0));
        assertOffset(W - 1, -(D - 1), ClawGeometry.toWorldOffset(W - 0.5, 0.5, 0));
    }

    @Test
    void theOtherFacingsAreQuarterTurnsClockwise() {
        // the back-right corner: north faces north so it is north-east; east faces east so it is east-south; ...
        int a = W - 1, b = D - 1;
        assertOffset(a, -b, ClawGeometry.toWorldOffset(W - 0.5, 0.5, 0));
        assertOffset(b, a, ClawGeometry.toWorldOffset(W - 0.5, 0.5, 1));
        assertOffset(-a, b, ClawGeometry.toWorldOffset(W - 0.5, 0.5, 2));
        assertOffset(-b, -a, ClawGeometry.toWorldOffset(W - 0.5, 0.5, 3));
    }

    @Test
    void worldAndMachineFramesRoundTripForEveryFacing() {
        for (int f = 0; f < 4; f++) {
            for (double cx = ClawGeometry.X_MIN; cx <= ClawGeometry.X_MAX; cx += 0.37) {
                for (double cz = ClawGeometry.Z_MIN; cz <= ClawGeometry.Z_MAX; cz += 0.31) {
                    double[] w = ClawGeometry.toWorldOffset(cx, cz, f);
                    double[] back = ClawGeometry.fromWorldOffset(w[0], w[1], f);
                    assertEquals(cx, back[0], 1e-9);
                    assertEquals(cz, back[1], 1e-9);
                }
            }
        }
    }

    @Test
    void theChuteIsInTheFrontRightCorner() {
        // facing north the front is south and the right is east: the chute is far to the east, and just inside the front block
        double[] w = ClawGeometry.toWorldOffset(ClawGeometry.CHUTE_X, ClawGeometry.CHUTE_Z, 0);
        assertTrue(w[0] > W - 1.5, "to the right");
        assertTrue(w[1] < 0 && w[1] > -1.0, "inside the front block, a bit to the north of its middle");
    }

    @Test
    void theClawCanReachAllOfTheFloorButNotThroughTheWalls() {
        assertTrue(ClawGeometry.X_MIN > 0 && ClawGeometry.X_MAX < W);
        assertTrue(ClawGeometry.Z_MIN > 0 && ClawGeometry.Z_MAX < D - 0.5, "the cabinet takes the front half block");
    }

    @Test
    void steppingNeverOvershoots() {
        assertEquals(1.1, ClawGeometry.stepToward(1.0, 2.0, 0.1), 1e-9);
        assertEquals(0.9, ClawGeometry.stepToward(1.0, 0.0, 0.1), 1e-9);
        assertEquals(2.0, ClawGeometry.stepToward(1.95, 2.0, 0.1), 1e-9);
        assertEquals(1.0, ClawGeometry.stepToward(1.0, 1.0, 0.1), 1e-9);
    }

    @Test
    void clampKeepsTheClawInsideTheGlass() {
        assertEquals(ClawGeometry.X_MIN, ClawGeometry.clamp(-5, ClawGeometry.X_MIN, ClawGeometry.X_MAX));
        assertEquals(ClawGeometry.X_MAX, ClawGeometry.clamp(9, ClawGeometry.X_MIN, ClawGeometry.X_MAX));
        assertEquals(1.0, ClawGeometry.clamp(1.0, ClawGeometry.X_MIN, ClawGeometry.X_MAX));
    }
}
