package com.k33bz.sanctuary.grave;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit coverage for the resize-graveyard validation (part d): accept a strictly-larger pen that
 * still contains all graves; reject a smaller/same pen; reject one that would strand a grave.
 */
class GraveyardBoundsTest {

    private static final GraveyardBounds.Rect BASE = new GraveyardBounds.Rect(0, 8, 0, 8); // 9x9

    @Test
    void acceptsLargerPenContainingAllGraves() {
        GraveyardBounds.Rect bigger = new GraveyardBounds.Rect(-2, 12, -2, 12); // 15x15
        List<double[]> graves = List.of(new double[]{4.5, 4.5}, new double[]{1.5, 7.5});
        assertEquals(GraveyardBounds.Result.OK, GraveyardBounds.validateResize(BASE, bigger, graves));
    }

    @Test
    void rejectsSmallerOrSamePen() {
        GraveyardBounds.Rect smaller = new GraveyardBounds.Rect(0, 6, 0, 6); // 7x7
        assertEquals(GraveyardBounds.Result.NOT_LARGER,
                GraveyardBounds.validateResize(BASE, smaller, List.of()));
        GraveyardBounds.Rect same = new GraveyardBounds.Rect(0, 8, 0, 8); // 9x9 identical area
        assertEquals(GraveyardBounds.Result.NOT_LARGER,
                GraveyardBounds.validateResize(BASE, same, List.of()));
    }

    @Test
    void rejectsResizeThatWouldStrandAGrave() {
        // larger overall, but shifted so a grave at the old far corner falls outside
        GraveyardBounds.Rect shifted = new GraveyardBounds.Rect(5, 25, 5, 25); // bigger area, moved
        List<double[]> graves = List.of(new double[]{1.5, 1.5}); // sits in the OLD yard, outside the new
        assertEquals(GraveyardBounds.Result.STRANDS_GRAVE,
                GraveyardBounds.validateResize(BASE, shifted, graves));
    }

    @Test
    void largerWithNoGravesIsFine() {
        GraveyardBounds.Rect bigger = new GraveyardBounds.Rect(0, 20, 0, 20);
        assertEquals(GraveyardBounds.Result.OK, GraveyardBounds.validateResize(BASE, bigger, null));
        assertEquals(GraveyardBounds.Result.OK, GraveyardBounds.validateResize(BASE, bigger, List.of()));
    }

    @Test
    void containmentTreatsBlockCellsInclusively() {
        // a grave centered at x=8.5 sits in block cell 8, which the rect [0..8] must contain
        GraveyardBounds.Rect bigger = new GraveyardBounds.Rect(0, 10, 0, 10);
        assertEquals(GraveyardBounds.Result.OK,
                GraveyardBounds.validateResize(BASE, bigger, List.of(new double[]{8.5, 8.5})));
    }

    // --- consecrationAction (default-keeper upgrade vs manual resize/reject) ---

    @Test
    void noExistingYardIsFresh() {
        assertEquals(GraveyardBounds.Consecration.FRESH,
                GraveyardBounds.consecrationAction(false, false, false));
        assertEquals(GraveyardBounds.Consecration.FRESH,
                GraveyardBounds.consecrationAction(false, true, true));
    }

    @Test
    void autoDefaultYardIsAlwaysUpgraded() {
        // the auto/default hold-only yard never blocks consecration — it upgrades in place
        assertEquals(GraveyardBounds.Consecration.UPGRADE,
                GraveyardBounds.consecrationAction(true, true, true));
        assertEquals(GraveyardBounds.Consecration.UPGRADE,
                GraveyardBounds.consecrationAction(true, true, false));
    }

    @Test
    void manualYardResizesForOwnerRejectsForOthers() {
        assertEquals(GraveyardBounds.Consecration.RESIZE,
                GraveyardBounds.consecrationAction(true, false, true));
        assertEquals(GraveyardBounds.Consecration.REJECT_OWNER,
                GraveyardBounds.consecrationAction(true, false, false));
    }

    // --- flooding the pen from the effigy ---

    /** A fence around a size x size interior whose north-west corner block is (0,0). */
    private static GraveyardBounds.Fence penOf(int size) {
        return (x, z) -> x == -1 || z == -1 || x == size || z == size;
    }

    @Test
    void aFullSizePenIsAcceptedWhereverTheEffigyStands() {
        GraveyardBounds.Rect whole = new GraveyardBounds.Rect(0, 80, 0, 80);
        assertEquals(whole, GraveyardBounds.flood(40, 40, 81, penOf(81)), "effigy in the middle");
        assertEquals(whole, GraveyardBounds.flood(0, 0, 81, penOf(81)), "effigy in a corner");
        assertEquals(whole, GraveyardBounds.flood(80, 3, 81, penOf(81)), "effigy against the fence");
    }

    @Test
    void aPenOneBlockTooWideIsRefused() {
        assertNull(GraveyardBounds.flood(40, 40, 81, penOf(82)));
        // Too long one way only.
        assertNull(GraveyardBounds.flood(5, 5, 81, (x, z) -> x == -1 || z == -1 || x == 82 || z == 10));
    }

    @Test
    void anOpenPenIsRefused() {
        assertNull(GraveyardBounds.flood(0, 0, 81, (x, z) -> false), "no fence at all");
        assertNull(GraveyardBounds.flood(5, 5, 81, (x, z) -> penOf(11).at(x, z) && !(x == 11 && z == 5)),
                "one gap in the fence");
    }

    // --- the pen must lie inside the owner's own sanctuary ---

    @Test
    void aPenMustLieWhollyInsideTheRadius() {
        assertTrue(GraveyardBounds.insideRadius(new GraveyardBounds.Rect(-10, 10, -10, 10), 0.5, 0.5, 128));
        // Its centre is well inside, one corner pokes out over the neighbour's land.
        assertFalse(GraveyardBounds.insideRadius(new GraveyardBounds.Rect(60, 100, 60, 100), 0.5, 0.5, 128));
        assertFalse(GraveyardBounds.insideRadius(new GraveyardBounds.Rect(500, 520, 0, 20), 0.5, 0.5, 128));
    }
}
