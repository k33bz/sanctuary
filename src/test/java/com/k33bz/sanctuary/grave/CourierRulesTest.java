package com.k33bz.sanctuary.grave;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A summon fee is only kept for a grave that is really moved, and never taken for one already here. */
class CourierRulesTest {

    private static final String HERE = "anchor-here";
    private static final String OTHER = "anchor-other";

    private static CourierRules.Spot spot(double x, boolean inYard, boolean held, String anchor) {
        return new CourierRules.Spot("minecraft:overworld", x, 64, 10.5, inYard, held, anchor);
    }

    @Test
    void gravesAlreadyWithThisKeeperAreNotSummoned() {
        assertTrue(spot(5.5, true, false, HERE).isWith(HERE), "resting in this yard");
        assertTrue(spot(5.5, false, true, HERE).isWith(HERE), "in this keeper's hold");
    }

    @Test
    void wildAndRivalGravesCanBeSummoned() {
        assertFalse(spot(5.5, false, false, null).isWith(HERE), "wild");
        assertFalse(spot(5.5, true, false, OTHER).isWith(HERE), "another graveyard");
        assertFalse(spot(5.5, false, true, OTHER).isWith(HERE), "another keeper's hold");
    }

    @Test
    void anUntouchedGraveIsDelivered() {
        assertTrue(CourierRules.deliverable(spot(5.5, false, false, null),
                spot(5.5, false, false, null), false, false));
        assertTrue(CourierRules.deliverable(spot(5.5, true, false, OTHER),
                spot(5.5, true, false, OTHER), false, false));
    }

    @Test
    void aGraveClaimedDuringTheFlightIsNotDelivered() {
        CourierRules.Spot wild = spot(5.5, false, false, null);
        assertFalse(CourierRules.deliverable(wild, wild, true, true), "claimed");
        assertFalse(CourierRules.deliverable(wild, wild, false, true), "emptied");
    }

    @Test
    void aGraveMovedDuringTheFlightIsNotDelivered() {
        CourierRules.Spot wild = spot(5.5, false, false, null);
        assertFalse(CourierRules.deliverable(wild, spot(80.5, true, false, OTHER), false, false), "drifted");
        assertFalse(CourierRules.deliverable(wild, spot(5.5, false, true, HERE), false, false), "taken into a hold");
        assertFalse(CourierRules.deliverable(spot(5.5, true, false, OTHER),
                spot(8.5, true, false, OTHER), false, false), "re-laid by a resize");
    }
}
