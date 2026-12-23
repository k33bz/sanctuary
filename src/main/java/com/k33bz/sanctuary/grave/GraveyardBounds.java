package com.k33bz.sanctuary.grave;

/**
 * Pure, game-independent validation for RESIZING a graveyard (re-consecrating the effigy with a
 * larger fence). No Minecraft types here, so it is unit-testable. The caller ({@link GraveyardRitual})
 * supplies the old fence bounds, the new flood-filled bounds, and the (x,z) of every grave already
 * resting in the yard; this decides whether the resize is allowed.
 *
 * <p>Rules: the new bounds must be STRICTLY LARGER in area (a genuine expansion, not a same-size or
 * smaller re-run) AND must fully contain every existing grave. Otherwise the resize is rejected
 * (a smaller pen, or one that would strand a grave outside the fence, is refused so no grave is
 * ever lost or orphaned).
 */
public final class GraveyardBounds {
    private GraveyardBounds() {
    }

    /** Inclusive integer rectangle in x/z (block coords). */
    public record Rect(int minX, int maxX, int minZ, int maxZ) {
        public long area() {
            return (long) (maxX - minX + 1) * (maxZ - minZ + 1);
        }

        public boolean contains(double x, double z) {
            return x >= minX && x <= maxX + 1 && z >= minZ && z <= maxZ + 1;
        }
    }

    /**
     * Does the whole pen lie within {@code radius} (horizontal) of the anchor? A circle is convex, so
     * the four corner blocks decide it.
     */
    public static boolean insideRadius(Rect pen, double anchorX, double anchorZ, double radius) {
        double dx = Math.max(Math.abs(pen.minX() + 0.5 - anchorX), Math.abs(pen.maxX() + 0.5 - anchorX));
        double dz = Math.max(Math.abs(pen.minZ() + 0.5 - anchorZ), Math.abs(pen.maxZ() + 0.5 - anchorZ));
        return dx * dx + dz * dz <= radius * radius;
    }

    /** Is there fence (or wall, or gate) at this column? */
    public interface Fence {
        boolean at(int x, int z);
    }

    /**
     * Flood a pen outward from the effigy until the fence stops it. Returns the ground inside the
     * fence, or null once that is more than {@code max} blocks wide either way: the pen is open or
     * too large. Only the interior is measured, so a full {@code max} x {@code max} pen is allowed
     * wherever in it the effigy stands.
     */
    public static Rect flood(int originX, int originZ, int max, Fence fence) {
        java.util.Set<Long> visited = new java.util.HashSet<>();
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        queue.add(new int[]{originX, originZ});
        visited.add(key(originX, originZ));
        int minX = originX, maxX = originX, minZ = originZ, maxZ = originZ;
        while (!queue.isEmpty()) {
            int[] cell = queue.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = cell[0] + d[0], nz = cell[1] + d[1];
                if (!visited.add(key(nx, nz)) || fence.at(nx, nz)) {
                    continue; // seen before, or the fence holds
                }
                minX = Math.min(minX, nx);
                maxX = Math.max(maxX, nx);
                minZ = Math.min(minZ, nz);
                maxZ = Math.max(maxZ, nz);
                if (maxX - minX + 1 > max || maxZ - minZ + 1 > max) {
                    return null;
                }
                queue.add(new int[]{nx, nz});
            }
        }
        return new Rect(minX, maxX, minZ, maxZ);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    /** Why a resize was rejected (or {@link #OK}). */
    public enum Result {
        OK, NOT_LARGER, STRANDS_GRAVE
    }

    /** What a re-consecration should do given the existing yard's state. */
    public enum Consecration {
        FRESH,      // no existing yard for this anchor — create one
        UPGRADE,    // the only yard is the auto/default hold-only one — upgrade it in place
        RESIZE,     // a manual yard exists — try to resize (validate bounds separately)
        REJECT_OWNER // a manual yard owned by someone else — reject
    }

    /**
     * Decide the consecration action for an anchor. {@code hasExisting} = a yard already exists for
     * this anchor; {@code existingIsAuto} = that yard is the auto/default hold-only one;
     * {@code sameOwner} = the consecrating player owns the existing yard (or is creative/admin).
     */
    public static Consecration consecrationAction(boolean hasExisting, boolean existingIsAuto,
                                                  boolean sameOwner) {
        if (!hasExisting) {
            return Consecration.FRESH;
        }
        if (existingIsAuto) {
            return Consecration.UPGRADE; // the default yard is always upgradeable by the anchor owner
        }
        if (!sameOwner) {
            return Consecration.REJECT_OWNER;
        }
        return Consecration.RESIZE;
    }

    /**
     * Decide whether re-consecrating with {@code next} bounds is a valid resize of {@code current},
     * given the block positions of every grave already in the yard.
     */
    public static Result validateResize(Rect current, Rect next, java.util.List<double[]> gravePositions) {
        if (next.area() <= current.area()) {
            return Result.NOT_LARGER;
        }
        if (gravePositions != null) {
            for (double[] pos : gravePositions) {
                if (pos == null || pos.length < 2) {
                    continue;
                }
                if (!next.contains(pos[0], pos[1])) {
                    return Result.STRANDS_GRAVE;
                }
            }
        }
        return Result.OK;
    }
}
