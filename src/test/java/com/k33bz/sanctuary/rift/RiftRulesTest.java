package com.k33bz.sanctuary.rift;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void theCountdownRunsToTheEvacuationNotToTheWarning() {
        long interval = 12_096_000L;
        long day = 24L * 3600 * 20;
        assertEquals(-1L, RiftRules.ticksUntilScheduledReset(false, 0L, interval, 300, 100L), "reset off");
        assertEquals(-1L, RiftRules.ticksUntilScheduledReset(true, -1L, interval, 300, 100L), "never anchored");
        assertEquals(interval + 6000L, RiftRules.ticksUntilScheduledReset(true, 0L, interval, 300, 0L),
                "a full interval, then the 5 minute warning");
        assertEquals(day + 6000L, RiftRules.ticksUntilScheduledReset(true, 1000L, interval, 300,
                1000L + interval - day));
        assertEquals(interval, RiftRules.ticksUntilScheduledReset(true, 0L, interval, 0, 0L), "no warning");
        assertEquals(1L, RiftRules.ticksUntilScheduledReset(true, 0L, interval, 300, interval + 999_999L),
                "overdue is never 0: that reads as a reset under way");
    }

    @Test
    void theCountdownSaysHowLongIsLeftAndNothingWhenNoResetIsScheduled() {
        long sec = 20L;
        long min = 60 * sec;
        long hour = 60 * min;
        long day = 24 * hour;
        assertNull(RiftRules.countdownText(-1L), "no reset scheduled: no display");
        assertEquals("Being remade now", RiftRules.countdownText(0L));
        assertEquals("Resets in 1s", RiftRules.countdownText(1L), "rounded up while time is left");
        assertEquals("Resets in 59s", RiftRules.countdownText(59 * sec));
        assertEquals("Resets in 1m 0s", RiftRules.countdownText(min));
        assertEquals("Resets in 4m 59s", RiftRules.countdownText(5 * min - sec));
        assertEquals("Resets in 5m", RiftRules.countdownText(5 * min));
        assertEquals("Resets in 59m", RiftRules.countdownText(hour - sec));
        assertEquals("Resets in ~1h 0m", RiftRules.countdownText(hour));
        assertEquals("Resets in ~23h 59m", RiftRules.countdownText(day - min));
        assertEquals("Resets in ~1d 0h", RiftRules.countdownText(day));
        assertEquals("Resets in ~7d 0h", RiftRules.countdownText(12_096_000L + 6000L), "a fresh week");
        assertEquals("Resets in ~6d 23h", RiftRules.countdownText(12_096_000L - min));
    }

    @Test
    void theCountdownTurnsYellowInTheLastHourAndRedInTheLastFiveMinutes() {
        assertEquals("green", RiftRules.countdownColor(3600L * 20));
        assertEquals("yellow", RiftRules.countdownColor(3600L * 20 - 20));
        assertEquals("yellow", RiftRules.countdownColor(300L * 20));
        assertEquals("red", RiftRules.countdownColor(300L * 20 - 20));
        assertEquals("red", RiftRules.countdownColor(0L), "a reset under way");
    }

    @Test
    void theCountdownFloatsOverTheMiddleOfTheOpeningJustAboveTheFrame() {
        // The return portal RiftPortals builds: opening 2 wide (x 10..11), 3 tall (y 65..67), at z 7;
        // the frame's top row is y 68, so its upper face is y 69.
        RiftStore.Rift r = rift(RIFT, 10);
        r.y = 65;
        r.z = 7;
        r.portal = true;
        r.h = 3;
        r.membrane = new int[]{10, 65, 7, 10, 66, 7, 10, 67, 7, 11, 65, 7, 11, 66, 7, 11, 67, 7};
        double[] at = RiftRules.countdownPos(r);
        assertEquals(11.0, at[0], 1e-9, "between the two columns");
        assertEquals(69.3, at[1], 1e-9, "just over the frame");
        assertEquals(7.5, at[2], 1e-9);

        r.membrane = null; // a record from before the opening was stored
        at = RiftRules.countdownPos(r);
        assertEquals(10.5, at[0], 1e-9);
        assertEquals(69.3, at[1], 1e-9, "the same height from the rift's own block and height");
        assertEquals(7.5, at[2], 1e-9);
    }

    @Test
    void aStoreFromBeforeTheCountdownLoadsWithNoStaleDisplays() {
        RiftStore s = new Gson().fromJson("{\"rifts\":[],\"lastResetTick\":7}", RiftStore.class);
        assertTrue(s.staleCountdowns.isEmpty());
        s.staleCountdowns.add(new double[]{11.0, 69.3, 7.5});
        RiftStore back = new Gson().fromJson(new Gson().toJson(s), RiftStore.class);
        assertEquals(69.3, back.staleCountdowns.get(0)[1], 1e-9, "a pending take-down survives a restart");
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
