package com.k33bz.sanctuary.rift;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * The decisions behind re-seeding the gathering world, kept free of Minecraft types so they can be unit
 * tested: which seed the remade world gets, which rift records survive, and whether a folder is one this
 * mod may delete. {@link RiftWorldgen#applyPendingReseed} does the disk work around them.
 */
public final class RiftReseedPlan {

    private RiftReseedPlan() {
    }

    /**
     * The seed for the remade world: {@code requested} when an operator named one, otherwise the next
     * value from {@code random} that is usable. Zero means "follow the world seed" in the store, and a
     * seed equal to the current one would regenerate the same terrain, so neither is ever returned for a
     * random pick.
     */
    public static long chooseSeed(long requested, long current, LongSupplier random) {
        if (requested != 0L) {
            return requested;
        }
        for (int i = 0; i < 64; i++) {
            long s = random.getAsLong();
            if (s != 0L && s != current) {
                return s;
            }
        }
        return current == 1L ? 2L : 1L; // a supplier stuck on unusable values; still never 0 or current
    }

    /**
     * The rift records to keep after the gathering world is deleted: every end inside it is dropped
     * (the blocks are gone), and every other end is unlinked, so the next crossing builds a fresh return
     * rift in the new terrain. Returns the number of records dropped.
     */
    public static int forgetWorld(List<RiftStore.Rift> rifts, String riftDimension) {
        List<RiftStore.Rift> kept = new ArrayList<>();
        int dropped = 0;
        for (RiftStore.Rift r : rifts) {
            if (riftDimension.equals(r.dim)) {
                dropped++;
                continue;
            }
            if (riftDimension.equals(r.linkDim)) {
                r.linked = false;
                r.linkDim = null;
                r.linkX = 0;
                r.linkY = 0;
                r.linkZ = 0;
            }
            kept.add(r);
        }
        rifts.clear();
        rifts.addAll(kept);
        return dropped;
    }

    /**
     * True only for {@code <dims>/<namespace>/<path>} of a non-vanilla dimension id, resolved without
     * leaving {@code dims}. This is the one guard between a re-seed and a recursive delete, so anything
     * it cannot prove is refused: a malformed id, the {@code minecraft} namespace, or a path that climbs
     * out of the dimensions folder.
     */
    public static boolean deletable(Path dims, String dimensionId) {
        if (dims == null || dimensionId == null) {
            return false;
        }
        String[] parts = dimensionId.split(":", -1);
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty() || "minecraft".equals(parts[0])) {
            return false;
        }
        if (!parts[0].matches("[a-z0-9_.-]+") || !parts[1].matches("[a-z0-9_.-]+(/[a-z0-9_.-]+)*")
                || parts[0].contains("..") || parts[1].contains("..")) {
            return false;
        }
        Path root = dims.toAbsolutePath().normalize();
        Path target = root.resolve(parts[0]).resolve(parts[1]).normalize();
        return target.startsWith(root) && target.getNameCount() >= root.getNameCount() + 2;
    }
}
