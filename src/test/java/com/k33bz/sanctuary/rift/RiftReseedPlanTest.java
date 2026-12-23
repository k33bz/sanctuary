package com.k33bz.sanctuary.rift;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A re-seed deletes a world folder and rewrites the rift store, so what matters is that it can only ever
 * delete the gathering world, that the new world really is a different one, and that no rift is left
 * pointing at terrain that no longer exists.
 */
class RiftReseedPlanTest {

    private static final String RIFT = "sanctuary:rssworld";
    private static final Path DIMS = Path.of("/srv/world/dimensions");

    private static RiftStore.Rift rift(String dim, String linkDim) {
        RiftStore.Rift r = new RiftStore.Rift();
        r.dim = dim;
        r.linked = linkDim != null;
        r.linkDim = linkDim;
        r.linkX = 7;
        r.linkY = 70;
        r.linkZ = -7;
        return r;
    }

    @Test
    @DisplayName("an operator's seed is used as given")
    void requestedSeedWins() {
        assertEquals(42L, RiftReseedPlan.chooseSeed(42L, 5L, () -> 99L));
    }

    @Test
    @DisplayName("a random seed is never 0 (follow the world seed) and never the current seed")
    void randomSeedIsUsable() {
        long[] rolls = {0L, 5L, 0L, 77L};
        AtomicInteger i = new AtomicInteger();
        assertEquals(77L, RiftReseedPlan.chooseSeed(0L, 5L, () -> rolls[i.getAndIncrement()]));
        long stuck = RiftReseedPlan.chooseSeed(0L, 1L, () -> 0L);
        assertNotEquals(0L, stuck);
        assertNotEquals(1L, stuck);
    }

    @Test
    @DisplayName("ends inside the deleted world are dropped and their overworld partners are unlinked")
    void forgetsTheDeletedWorld() {
        List<RiftStore.Rift> rifts = new ArrayList<>(List.of(
                rift("minecraft:overworld", RIFT), rift(RIFT, "minecraft:overworld"),
                rift("minecraft:overworld", null)));
        assertEquals(1, RiftReseedPlan.forgetWorld(rifts, RIFT));
        assertEquals(2, rifts.size());
        for (RiftStore.Rift r : rifts) {
            assertEquals("minecraft:overworld", r.dim);
            assertFalse(r.linked, "no rift may still point into the deleted world");
            assertNull(r.linkDim);
        }
    }

    @Test
    @DisplayName("only a non-vanilla dimension folder inside dimensions/ may be deleted")
    void deleteGuard() {
        assertTrue(RiftReseedPlan.deletable(DIMS, RIFT));
        assertFalse(RiftReseedPlan.deletable(DIMS, "minecraft:overworld"));
        assertFalse(RiftReseedPlan.deletable(DIMS, "minecraft:the_nether"));
        assertFalse(RiftReseedPlan.deletable(DIMS, "sanctuary:../../world"));
        assertFalse(RiftReseedPlan.deletable(DIMS, "..:rssworld"));
        assertFalse(RiftReseedPlan.deletable(DIMS, "sanctuary:"));
        assertFalse(RiftReseedPlan.deletable(DIMS, "rssworld"));
        assertFalse(RiftReseedPlan.deletable(DIMS, null));
        assertFalse(RiftReseedPlan.deletable(null, RIFT));
    }
}
