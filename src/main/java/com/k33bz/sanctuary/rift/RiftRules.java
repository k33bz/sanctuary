package com.k33bz.sanctuary.rift;

import java.util.ArrayList;
import java.util.List;

/**
 * Decisions about rifts and the gathering-world reset that need no Minecraft types, so
 * {@code RiftRulesTest} covers them.
 */
final class RiftRules {
    private RiftRules() {
    }

    /** ~5 min: how soon a reset that could not finish is tried again. */
    static final long RETRY_BACKOFF_TICKS = 6000;
    /** After this many failed runs in a row the automatic retries stop: every one evicts everybody. */
    static final int MAX_ABORTS_IN_A_ROW = 3;
    /** No portal lights this close to a rift an op removed: wide enough for one large ruined portal. */
    static final int CLOSED_RADIUS = 16;

    /**
     * May nobody cross right now? A dry run touches nothing, so it locks nothing. During the warning
     * the way out stays open (players are being told to leave) and the way in is shut. From the
     * evacuation on both are shut: an entry then loads a chunk of a world that is being cleared.
     */
    static boolean travelLocked(boolean running, boolean warning, boolean dryRun, boolean leaving) {
        return running && !dryRun && !(warning && leaving);
    }

    /**
     * Was the ground remade since this player last stood on it? {@code seenEpoch} null = no record:
     * nothing can have been missed while no reset has ever happened, and otherwise they may have been
     * away for several (old records are pruned), so they count as having missed one.
     */
    static boolean missedReset(Integer seenEpoch, int epoch) {
        return (seenEpoch == null ? 0 : seenEpoch) < epoch;
    }

    /**
     * The "last reset" time to store after a run that could not finish: due again after the backoff,
     * or, once {@link #MAX_ABORTS_IN_A_ROW} runs have failed, only after a full interval. Never
     * negative: that means "never reset" and would disarm the schedule.
     */
    static long lastResetAfterAbort(long now, long interval, int abortsInARow) {
        if (abortsInARow >= MAX_ABORTS_IN_A_ROW) {
            return now;
        }
        return Math.max(0L, now - interval + Math.min(interval, RETRY_BACKOFF_TICKS));
    }

    /** Is this spot within {@link #CLOSED_RADIUS} of a rift an op removed ({@code x,y,z} triples)? */
    static boolean isClosed(List<int[]> closed, int x, int y, int z) {
        for (int[] c : closed) {
            if (c == null || c.length < 3) {
                continue;
            }
            long dx = x - c[0];
            long dy = y - c[1];
            long dz = z - c[2];
            if (dx * dx + dy * dy + dz * dz <= (long) CLOSED_RADIUS * CLOSED_RADIUS) {
                return true;
            }
        }
        return false;
    }

    /**
     * Take {@code r} out of {@code rifts} together with the far end that leads back to it; returns
     * what was removed. A lone end is worse than none: it still teleports, one way. Another overworld
     * rift that shared the far end is unlinked, so its next crossing builds a new way back.
     */
    static List<RiftStore.Rift> remove(List<RiftStore.Rift> rifts, RiftStore.Rift r, String riftDim) {
        List<RiftStore.Rift> gone = new ArrayList<>();
        gone.add(r);
        for (RiftStore.Rift o : rifts) {
            if (o != r && leadsTo(r, o) && leadsTo(o, r)) {
                gone.add(o);
            }
        }
        rifts.removeAll(gone);
        for (RiftStore.Rift o : rifts) {
            if (!riftDim.equals(o.dim) && gone.stream().anyMatch(g -> leadsTo(o, g))) {
                o.linked = false;
            }
        }
        return gone;
    }

    private static boolean leadsTo(RiftStore.Rift from, RiftStore.Rift to) {
        return from.linked && from.linkDim != null && to.at(from.linkDim, from.linkX, from.linkY, from.linkZ);
    }
}
