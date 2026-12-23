package com.k33bz.sanctuary.grave;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraveSearchTest {

    @Test
    void aFreshGraveIsOnlyLocatedForItsOwnerAndOps() {
        assertFalse(GraveSearch.showsPlace("owner", "someone", false, false));
        assertTrue(GraveSearch.showsPlace("owner", "owner", false, false));
        assertTrue(GraveSearch.showsPlace("owner", "someone", true, false));
        assertTrue(GraveSearch.showsPlace("owner", "someone", false, true), "public: anyone may loot it");
    }

    @Test
    void anUnknownOwnerOrViewerMatchesNobody() {
        assertFalse(GraveSearch.showsPlace(null, null, false, false));
        assertFalse(GraveSearch.showsPlace(null, "someone", false, false));
    }

    @Test
    void ageReadsInHoursThenDays() {
        assertEquals("0 h old", GraveSearch.age(-0.5));
        assertEquals("47 h old", GraveSearch.age(47.9));
        assertEquals("3 days old", GraveSearch.age(80));
    }
}
