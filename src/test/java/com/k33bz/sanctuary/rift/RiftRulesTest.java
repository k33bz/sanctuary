package com.k33bz.sanctuary.rift;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRulesTest {

    private static final String OVER = "minecraft:overworld";
    private static final String RIFT = "sanctuary:rssworld";

    @Test
    void theWayOutStaysOpenDuringTheWarningAndADryRunLocksNothing() {
        assertFalse(RiftRules.travelLocked(false, false, false, false), "idle");
        assertFalse(RiftRules.travelLocked(true, true, false, true), "warning, leaving");
        assertTrue(RiftRules.travelLocked(true, true, false, false), "warning, entering");
        assertTrue(RiftRules.travelLocked(true, false, false, true), "clearing, leaving");
        assertTrue(RiftRules.travelLocked(true, false, false, false), "clearing, entering");
        assertFalse(RiftRules.travelLocked(true, false, true, true), "dry run, leaving");
        assertFalse(RiftRules.travelLocked(true, false, true, false), "dry run, entering");
    }

    @Test
    void onlyPlayersWhoMissedAResetAreMovedOnLogin() {
        assertFalse(RiftRules.missedReset(null, 0), "no reset has ever run");
        assertFalse(RiftRules.missedReset(3, 3), "logged out on the current ground");
        assertTrue(RiftRules.missedReset(2, 3), "one reset while away");
        assertTrue(RiftRules.missedReset(0, 1), "the first reset ever, while away");
        assertTrue(RiftRules.missedReset(null, 3), "away so long that the record was pruned");
    }

    @Test
    void abortsRetrySoonTwiceAndThenWaitForTheSchedule() {
        long interval = 12_096_000L;
        long now = 20_000_000L;
        for (int aborts = 1; aborts <= 2; aborts++) {
            long due = RiftRules.lastResetAfterAbort(now, interval, aborts) + interval;
            assertEquals(now + RiftRules.RETRY_BACKOFF_TICKS, due, "abort " + aborts);
        }
        assertEquals(now + interval, RiftRules.lastResetAfterAbort(now, interval, 3) + interval);
    }

    /** Negative means "never reset", which would switch the schedule off. */
    @Test
    void anAbortOnAYoungWorldKeepsTheScheduleArmed() {
        assertEquals(0L, RiftRules.lastResetAfterAbort(500L, 12_096_000L, 1));
        assertEquals(500L, RiftRules.lastResetAfterAbort(500L, 0L, 1));
    }

    @Test
    void aRemovedRiftsClusterStaysClosed() {
        List<int[]> closed = List.of(new int[]{100, 64, -200});
        assertTrue(RiftRules.isClosed(closed, 100, 64, -200));
        assertTrue(RiftRules.isClosed(closed, 108, 70, -195), "elsewhere in the same ruined portal");
        assertFalse(RiftRules.isClosed(closed, 100, 64, -183), "17 blocks away");
        assertFalse(RiftRules.isClosed(new ArrayList<>(), 100, 64, -200));
    }

    @Test
    void removingEitherEndTakesTheOtherWithIt() {
        for (int end = 0; end < 2; end++) {
            RiftStore.Rift over = rift(OVER, 10);
            RiftStore.Rift back = rift(RIFT, 10);
            RiftStore.Rift other = rift(OVER, 500);
            link(over, back);
            link(back, over);
            List<RiftStore.Rift> all = new ArrayList<>(List.of(over, other, back));
            List<RiftStore.Rift> gone = RiftRules.remove(all, end == 0 ? over : back, RIFT);
            assertEquals(2, gone.size());
            assertEquals(List.of(other), all);
        }
    }

    @Test
    void anUnlinkedRiftIsRemovedAlone() {
        RiftStore.Rift over = rift(OVER, 10);
        RiftStore.Rift other = rift(OVER, 500);
        List<RiftStore.Rift> all = new ArrayList<>(List.of(over, other));
        assertEquals(List.of(over), RiftRules.remove(all, over, RIFT));
        assertEquals(List.of(other), all);
    }

    /** Two overworld rifts can share one far end. Whichever goes, the other must not become one-way. */
    @Test
    void aSharedFarEndNeverLeavesAOneWayRift() {
        RiftStore.Rift first = rift(OVER, 10);
        RiftStore.Rift second = rift(OVER, 11);
        RiftStore.Rift back = rift(RIFT, 10);
        link(first, back);
        link(second, back);
        link(back, second);

        List<RiftStore.Rift> all = new ArrayList<>(List.of(first, second, back));
        assertEquals(List.of(first), RiftRules.remove(all, first, RIFT));
        assertTrue(second.linked && back.linked);

        first.linked = true;
        all = new ArrayList<>(List.of(first, second, back));
        assertEquals(2, RiftRules.remove(all, second, RIFT).size());
        assertEquals(List.of(first), all);
        assertFalse(first.linked, "its next crossing has to build a new way back");
    }

    /** A rifts file written before {@code closed} existed. */
    @Test
    void anOldFileStillLoads() {
        RiftStore s = new Gson().fromJson("{\"rifts\":[{\"id\":\"a\",\"dim\":\"minecraft:overworld\",\"x\":1}],"
                + "\"lastResetTick\":7,\"resetEpoch\":2,\"resetPhase\":\"RUNNING\",\"resetSeen\":{\"u\":1}}",
                RiftStore.class);
        assertEquals(1, s.rifts.size());
        assertEquals(2, s.resetEpoch);
        assertTrue(s.closed.isEmpty());
    }

    private static RiftStore.Rift rift(String dim, int x) {
        RiftStore.Rift r = new RiftStore.Rift();
        r.dim = dim;
        r.x = x;
        r.y = 64;
        r.z = 0;
        return r;
    }

    private static void link(RiftStore.Rift from, RiftStore.Rift to) {
        from.linked = true;
        from.linkDim = to.dim;
        from.linkX = to.x;
        from.linkY = to.y;
        from.linkZ = to.z;
    }
}
