package com.k33bz.sanctuary.grave;

import java.util.Locale;

/** What {@code /sanctuarygrave search} may tell whom. No Minecraft types; see {@code GraveSearchTest}. */
public final class GraveSearch {
    private GraveSearch() {
    }

    /** Lines sent per search; the rest is a count. Unlooted graves never decay, so the list only grows. */
    public static final int MAX_LINES = 20;

    /**
     * May this viewer see where the grave is, what it holds and its id? Theirs, anybody's once it is
     * public, and all of them for an op. Otherwise a search would point at every fresh death (and the
     * base it happened in) long before the grave may be opened.
     */
    static boolean showsPlace(String ownerId, String viewerId, boolean op, boolean isPublic) {
        return op || isPublic || (viewerId != null && viewerId.equals(ownerId));
    }

    /** "5 h old", from two days on "3 days old". */
    static String age(double hours) {
        return hours < 48 ? String.format(Locale.ROOT, "%d h old", (long) Math.max(0, hours))
                : String.format(Locale.ROOT, "%d days old", (long) (hours / 24));
    }
}
