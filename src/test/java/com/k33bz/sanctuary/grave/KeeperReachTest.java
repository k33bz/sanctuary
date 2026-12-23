package com.k33bz.sanctuary.grave;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeeperReachTest {

    @Test
    void smallAndFencelessYardsKeepTheOldReach() {
        assertEquals(KeeperReach.MIN, KeeperReach.of(false, 0, 0, 0, 0, 0, 0));
        assertEquals(KeeperReach.MIN, KeeperReach.of(true, 0, 0, -5, 5, -5, 5));
    }

    /** Wherever the patrol can take the keeper inside the fence, the search box must contain him. */
    @Test
    void theBoxCoversEveryCornerOfTheLargestPen() {
        for (int span = 5; span <= 81; span++) {
            int min = 1000, max = min + span - 1, center = (min + max) / 2;
            int reach = KeeperReach.of(true, center, center, min, max, min, max);
            assertTrue(center - reach <= min && center + 1 + reach >= max + 1, "span " + span);
        }
    }

    @Test
    void distanceIsMeasuredToTheFence() {
        assertEquals(0.0, KeeperReach.distSqToFootprint(50, 50, 0, 80, 0, 80));
        assertEquals(9.0, KeeperReach.distSqToFootprint(84, 40, 0, 80, 0, 80), 1e-9);
        assertEquals(25.0, KeeperReach.distSqToFootprint(-3, -4, 0, 80, 0, 80), 1e-9);
    }
}
