package com.xiaofeiwu.autofeeder;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineDemandTest {

    @Test
    void underTheLowerNumberItWorks_atTheUpperItStops() {
        assertTrue(LineDemand.producing(false, true, 15, 16, 64));
        assertFalse(LineDemand.producing(true, true, 64, 16, 64));
        assertFalse(LineDemand.producing(true, true, 500, 16, 64));
        assertTrue(LineDemand.producing(false, true, 0, 1, 2));
    }

    @Test
    void inBetweenItGoesOnAsItWas() {
        for (int count = 16; count < 64; count++) {
            assertTrue(LineDemand.producing(true, true, count, 16, 64), "working at " + count);
            assertFalse(LineDemand.producing(false, true, count, 16, 64), "idle at " + count);
        }
    }

    @Test
    void aStockThatCannotBeReadIsNotTakenForEmpty() {
        assertFalse(LineDemand.producing(false, false, 0, 16, 64));
        assertTrue(LineDemand.producing(true, false, 9999, 16, 64));
    }

    @Test
    void aWholeRunFromEmptyToFullAndBack() {
        boolean working = true;
        int switches = 0;
        int[] stock = {0, 10, 30, 63, 64, 70, 40, 16, 15, 20, 64, 15};
        boolean[] expected = {true, true, true, true, false, false, false, false, true, true, false, true};
        for (int i = 0; i < stock.length; i++) {
            boolean next = LineDemand.producing(working, true, stock[i], 16, 64);
            assertEquals(expected[i], next, "at " + stock[i]);
            switches += next != working ? 1 : 0;
            working = next;
        }
        assertEquals(4, switches);
    }

    @Test
    void theUpperNumberStaysAboveTheLower() {
        assertEquals(63, LineDemand.low(200, 64));
        assertEquals(0, LineDemand.low(-5, 64));
        assertEquals(17, LineDemand.high(16, 3));
        assertEquals(1, LineDemand.high(0, 0));
        assertEquals(LineDemand.MOST, LineDemand.high(16, Integer.MAX_VALUE));
    }
}
