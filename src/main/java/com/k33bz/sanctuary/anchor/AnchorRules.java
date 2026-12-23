package com.k33bz.sanctuary.anchor;

/**
 * Pure, game-independent anchor rules (no Minecraft types; tested in {@code AnchorRulesTest}).
 */
public final class AnchorRules {
    private AnchorRules() {
    }

    /** Longest name a player can give a sanctuary, in chars. */
    public static final int NAME_MAX = 24;

    /**
     * Is the block {@code (x, y, z)} the anchor's own block? The caller checks the dimension first.
     *
     * <p>Y counts. Comparing only X and Z let anyone delete an anchor by breaking a mob head at the
     * same X/Z in another dimension or at another height. The oldest entries have no recorded height
     * ({@code legacy}: y == 0 and no owner), so those still match their whole column.
     */
    public static boolean isAnchorBlock(double ax, int ay, double az, boolean legacy, int x, int y, int z) {
        return Math.abs(ax - (x + 0.5)) < 0.51 && Math.abs(az - (z + 0.5)) < 0.51 && (legacy || ay == y);
    }

    /** An entry written before anchors recorded their height and owner. */
    public static boolean isLegacy(int y, String ownerId) {
        return y == 0 && ownerId == null;
    }

    /**
     * Clean a player-typed anchor name: no section signs or control characters (they would inject
     * formatting or break the label command), no unpaired surrogates (they cannot be saved as
     * UTF-8), at most {@link #NAME_MAX} chars and never cut through the middle of an emoji.
     * Returns null when nothing is left, which clears the name.
     */
    public static String cleanName(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder b = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\u00a7' || c < 0x20 || c == 0x7f) {
                b.append(' ');
            } else if (Character.isHighSurrogate(c)) {
                if (i + 1 < raw.length() && Character.isLowSurrogate(raw.charAt(i + 1))) {
                    b.append(c).append(raw.charAt(++i));
                }
            } else if (!Character.isLowSurrogate(c)) {
                b.append(c);
            }
        }
        String s = b.toString().trim();
        if (s.length() > NAME_MAX) {
            int end = Character.isHighSurrogate(s.charAt(NAME_MAX - 1)) ? NAME_MAX - 1 : NAME_MAX;
            s = s.substring(0, end).trim();
        }
        return s.isEmpty() ? null : s;
    }
}
