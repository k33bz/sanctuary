package com.k33bz.sanctuary.grave;

/**
 * Pure geometry (no Minecraft types; tested in {@code KeeperReachTest}): how far from a yard's centre
 * its Gravekeeper may be and still be found, and how far a player is from a yard.
 */
public final class KeeperReach {
    private KeeperReach() {
    }

    /** Reach for a small or fence-less yard. */
    public static final int MIN = 24;
    /** Slack past the fence, so a keeper nudged just outside is still found. */
    private static final int SLACK = 4;

    /**
     * Horizontal half-width of the box around the centre that must contain the keeper. The keeper
     * patrols the whole pen, so in a pen wider than {@link #MIN} on a side a fixed 24 lost sight of
     * him near the far fence, and the self-heal raised another invulnerable keeper every pass.
     */
    public static int of(boolean hasBounds, int centerX, int centerZ, int minX, int maxX, int minZ, int maxZ) {
        if (!hasBounds) {
            return MIN;
        }
        int far = Math.max(Math.max(centerX - minX, maxX - centerX), Math.max(centerZ - minZ, maxZ - centerZ));
        return Math.max(MIN, far + SLACK);
    }

    /** Squared horizontal distance from a point to the yard's footprint; 0 when standing inside it. */
    public static double distSqToFootprint(double px, double pz, int minX, int maxX, int minZ, int maxZ) {
        double dx = Math.max(0.0, Math.max(minX - px, px - (maxX + 1)));
        double dz = Math.max(0.0, Math.max(minZ - pz, pz - (maxZ + 1)));
        return dx * dx + dz * dz;
    }
}
