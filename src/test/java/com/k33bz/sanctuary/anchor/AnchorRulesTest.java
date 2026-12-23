package com.k33bz.sanctuary.anchor;

import org.junit.jupiter.api.Test;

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
