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

    /** Tag on the text display that floats over a gathering-world portal. */
    static final String COUNTDOWN_TAG = "sanctuary_rift_countdown";

    /**
     * Ticks from {@code now} until a scheduled reset moves everyone out: what is left of the interval
     * since the last one, then the warning. {@code -1} = none is scheduled. Never {@code 0}: that is
     * how {@link #countdownText} is told that a reset is under way.
     */
    static long ticksUntilScheduledReset(boolean enabled, long lastReset, long interval, int warnSeconds,
                                         long now) {
        if (!enabled || lastReset < 0) {
            return -1L;
        }
        return Math.max(1L, lastReset + interval + Math.max(0, warnSeconds) * 20L - now);
    }

    /**
     * What floats over a gathering-world portal. Null = nothing: no reset is scheduled. The schedule
     * counts game ticks, which fall behind the clock when the server lags or is down, so anything an
     * hour or more away is marked as about that long; the last five minutes count in seconds.
     */
    static String countdownText(long ticks) {
        if (ticks < 0) {
            return null;
        }
        if (ticks == 0) {
            return "Being remade now";
        }
        long s = (ticks + 19) / 20; // rounded up: it never says 0s while time is left
        if (s < 60) {
            return "Resets in " + s + "s";
        }
        long m = s / 60;
        if (m < 5) {
            return "Resets in " + m + "m " + (s % 60) + "s";
        }
        if (m < 60) {
            return "Resets in " + m + "m";
        }
        long h = m / 60;
        if (h < 24) {
            return "Resets in ~" + h + "h " + (m % 60) + "m";
        }
        return "Resets in ~" + (h / 24) + "d " + (h % 24) + "h";
    }

    /** Green while there is time, yellow in the last hour, red in the last five minutes and during a reset. */
    static String countdownColor(long ticks) {
        long s = (ticks + 19) / 20;
        return s < 300 ? "red" : s < 3600 ? "yellow" : "green";
    }

    /**
     * Where the countdown of a portal rift floats: centred over its opening, just above the frame's
     * top row. The opening is the rift's membrane cells; a record without them has its own block and
     * height to go by.
     */
    static double[] countdownPos(RiftStore.Rift r) {
        if (r.membrane == null || r.membrane.length < 3) {
            return new double[]{r.x + 0.5, r.y + Math.max(1, r.h) + 1.3, r.z + 0.5};
        }
        double sumX = 0;
        double sumZ = 0;
        int top = Integer.MIN_VALUE;
        int cells = 0;
        for (int i = 0; i + 2 < r.membrane.length; i += 3) {
            sumX += r.membrane[i];
            top = Math.max(top, r.membrane[i + 1]);
            sumZ += r.membrane[i + 2];
            cells++;
        }
        return new double[]{sumX / cells + 0.5, top + 2.3, sumZ / cells + 0.5};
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
