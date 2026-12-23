package com.k33bz.sanctuary.anchor;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which block IS an anchor, and what a player may call it. */
class AnchorRulesTest {

    @Test
    void onlyTheCrystalsOwnBlockIsTheAnchor() {
        // A crystal at 100, 70, -200.
        assertTrue(AnchorRules.isAnchorBlock(100.5, 70, -199.5, false, 100, 70, -200));
        assertFalse(AnchorRules.isAnchorBlock(100.5, 70, -199.5, false, 100, 71, -200), "head stacked on top");
        assertFalse(AnchorRules.isAnchorBlock(100.5, 70, -199.5, false, 100, -30, -200), "head far below");
        assertFalse(AnchorRules.isAnchorBlock(100.5, 70, -199.5, false, 101, 70, -200), "next block over");
    }

    @Test
    void anOwnedCrystalAtHeightZeroIsNotLegacy() {
        // y == 0 alone must not turn an anchor into a whole-column one: that would bring the
        // beacon-above-the-crystal egg farm back for anyone who builds at height 0.
        assertFalse(AnchorRules.isLegacy(0, "some-uuid"));
        assertTrue(AnchorRules.isLegacy(0, null));
        assertFalse(AnchorRules.isLegacy(64, null));
        assertTrue(AnchorRules.isAnchorBlock(0.5, 0, 0.5, true, 0, 90, 0), "legacy entries match their column");
    }

    // --- re-placing a crystal is not a refill ---

    private static final long H = (long) AnchorFuel.TICKS_PER_HOUR;

    /** Place a crystal at {@code now}, as AnchorState does: the used leftover is gone afterwards. */
    private static long place(List<Long> leftovers, long now) {
        long expiry = now + AnchorRules.startTicks(leftovers, 24);
        if (!leftovers.isEmpty()) {
            leftovers.removeFirst();
        }
        return expiry;
    }

    @Test
    void aFirstCrystalComesFullyCharged() {
        assertEquals(24 * H, AnchorRules.startTicks(null, 24));
        assertEquals(24 * H, AnchorRules.startTicks(List.of(), 24));
    }

    @Test
    void breakingAndPlacingAgainDoesNotRefill() {
        List<Long> leftovers = new ArrayList<>();
        long expiry = place(leftovers, 1_000);
        long now = 1_000 + 20 * H;
        AnchorRules.remember(leftovers, AnchorRules.leftoverTicks(expiry, now));
        now += 500 * H; // in the player's bag no fuel burns
        expiry = place(leftovers, now);
        assertEquals(4, AnchorFuel.hoursLeft(expiry, now), 1e-9);
        assertTrue(leftovers.isEmpty(), "each leftover counts once");
    }

    @Test
    void aDormantCrystalStaysDormant() {
        List<Long> leftovers = new ArrayList<>();
        long now = 1_000_000;
        AnchorRules.remember(leftovers, AnchorRules.leftoverTicks(now - 300 * H, now)); // long dry, not negative
        long expiry = place(leftovers, now);
        assertFalse(AnchorFuel.isActive(expiry, now), "only a dragon egg may relight it");
        assertFalse(AnchorFuel.isExempt(expiry), "and it must not turn eternal");
    }

    @Test
    void theEmptiestCrystalGoesFirstAndABankIsNotCarriedOver() {
        List<Long> leftovers = new ArrayList<>();
        AnchorRules.remember(leftovers, 1500 * H);
        AnchorRules.remember(leftovers, 0);
        AnchorRules.remember(leftovers, 3 * H);
        assertEquals(0, place(leftovers, 0));
        assertEquals(3 * H, place(leftovers, 0));
        assertEquals(24 * H, place(leftovers, 0), "never more than a fresh crystal");
    }

    @Test
    void theLeftoverListIsBoundedAndKeepsTheEmptiest() {
        List<Long> leftovers = new ArrayList<>();
        for (int i = 100; i >= 0; i--) {
            AnchorRules.remember(leftovers, i);
        }
        assertEquals(AnchorRules.LEFTOVERS_MAX, leftovers.size());
        assertEquals(0L, leftovers.getFirst());
    }

    @Test
    void aNameIsNeverCutThroughAnEmoji() {
        String emoji = "\uD83D\uDE00";
        String name = AnchorRules.cleanName("a".repeat(23) + emoji);
        assertEquals("a".repeat(23), name, "the emoji does not fit, so it goes entirely");
        assertEquals("a".repeat(22) + emoji, AnchorRules.cleanName("a".repeat(22) + emoji), "and stays when it fits");
        assertSavable(name);
    }

    @Test
    void brokenCharactersAreDropped() {
        for (String bad : new String[]{"x\uD83D", "\uDE00x", "a\uD83Db", "\uDE00\uD83D"}) {
            String name = AnchorRules.cleanName(bad);
            if (name != null) {
                assertSavable(name);
            }
        }
        assertEquals("ab", AnchorRules.cleanName("a\uD83Db"));
    }

    @Test
    void formattingAndControlCharactersAreStripped() {
        assertEquals("cRed", AnchorRules.cleanName("\u00a7cRed"));
        assertEquals("two lines", AnchorRules.cleanName("two\nlines"));
        assertEquals("Home", AnchorRules.cleanName("  Home  "));
        assertNull(AnchorRules.cleanName("   "));
        assertNull(AnchorRules.cleanName(null));
    }

    private static void assertSavable(String s) {
        assertTrue(java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(s), "must encode as UTF-8: " + s);
    }
}
