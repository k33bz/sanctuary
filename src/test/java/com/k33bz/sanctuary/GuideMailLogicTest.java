package com.k33bz.sanctuary;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuideMailLogicTest {

    @Test
    void parse_readsEveryKind() {
        assertEquals(GuideMailLogic.Kind.JOIN, GuideMailLogic.parse(" Join ").kind());
        GuideMailLogic.Trigger crafted = GuideMailLogic.parse("crafted:minecraft:golden_hoe");
        assertEquals(GuideMailLogic.Kind.CRAFTED, crafted.kind());
        assertEquals("minecraft:golden_hoe", crafted.arg());
        assertEquals(GuideMailLogic.Kind.USED, GuideMailLogic.parse("used:minecraft:stick").kind());
        assertEquals(GuideMailLogic.Kind.CUSTOM, GuideMailLogic.parse("custom:minecraft:deaths").kind());
        assertEquals(GuideMailLogic.Kind.DIMENSION, GuideMailLogic.parse("dimension:sanctuary:rssworld").kind());
        assertEquals("sswaystones:*", GuideMailLogic.parse("block:sswaystones:*").arg());
    }

    @Test
    void parse_rejectsMalformed() {
        assertNull(GuideMailLogic.parse(null));
        assertNull(GuideMailLogic.parse(""));
        assertNull(GuideMailLogic.parse("crafted:"));
        assertNull(GuideMailLogic.parse(":minecraft:stick"));
        assertNull(GuideMailLogic.parse("nonsense:minecraft:stick"));
    }

    @Test
    void polled_isOnlyStandingFacts() {
        assertTrue(GuideMailLogic.parse("crafted:minecraft:golden_hoe").polled());
        assertTrue(GuideMailLogic.parse("dimension:sanctuary:rssworld").polled());
        assertFalse(GuideMailLogic.parse("join").polled());
        assertFalse(GuideMailLogic.parse("block:sswaystones:*").polled());
    }

    @Test
    void matches_exactAndPrefix() {
        assertTrue(GuideMailLogic.matches("sswaystones:*", "sswaystones:stone_brick"));
        assertFalse(GuideMailLogic.matches("sswaystones:*", "minecraft:stone"));
        assertTrue(GuideMailLogic.matches("minecraft:stone", "Minecraft:Stone"));
        assertFalse(GuideMailLogic.matches("minecraft:stone", "minecraft:stone_bricks"));
        assertFalse(GuideMailLogic.matches("", "anything"));
        assertFalse(GuideMailLogic.matches(null, "anything"));
    }

    @Test
    void skipped_filtersBotNames() {
        List<String> patterns = List.of("bf_*", "Probe*", "Dopey");
        assertTrue(GuideMailLogic.skipped(patterns, "bf_miner2"));
        assertTrue(GuideMailLogic.skipped(patterns, "probe_wheat"));
        assertTrue(GuideMailLogic.skipped(patterns, "dopey"));
        assertFalse(GuideMailLogic.skipped(patterns, "Dopey2"));
        assertFalse(GuideMailLogic.skipped(patterns, "k33bz"));
        assertFalse(GuideMailLogic.skipped(null, "k33bz"));
    }

    @Test
    void usable_needsIdTriggerAndText() {
        GuideMailLogic.Letter l = new GuideMailLogic.Letter("a", "join", "T", "hello");
        assertTrue(GuideMailLogic.usable(l));
        l.trigger = "bogus";
        assertFalse(GuideMailLogic.usable(l));
        l.trigger = "join";
        l.pages = List.of(" ");
        assertFalse(GuideMailLogic.usable(l));
        l.pages = null;
        assertFalse(GuideMailLogic.usable(l));
        assertFalse(GuideMailLogic.usable(null));
    }

    @Test
    void safeId_isFileNameSafe() {
        assertEquals("my_letter-1", GuideMailLogic.safeId("My Letter-1"));
        assertEquals("______etc", GuideMailLogic.safeId("../../etc"));
    }

    @Test
    void defaults_areUsableUniqueAndFitABookPage() {
        List<GuideMailLogic.Letter> letters = GuideMailLogic.defaults();
        assertFalse(letters.isEmpty());
        assertEquals("join", letters.get(0).trigger);
        Set<String> ids = new HashSet<>();
        for (GuideMailLogic.Letter l : letters) {
            assertTrue(GuideMailLogic.usable(l), l.id);
            assertTrue(ids.add(l.id), "duplicate id " + l.id);
            assertNotNull(l.title);
            assertTrue(l.title.length() <= 32, "book titles cap at 32 chars: " + l.title);
            for (String page : l.pages) {
                // A written-book page shows 14 lines of roughly 19 characters; stay well inside it.
                assertTrue(page.length() <= 200, l.id + " page too long (" + page.length() + ")");
                int lines = 0;
                for (String line : page.split("\n", -1)) {
                    lines += Math.max(1, (int) Math.ceil(line.length() / 19.0));
                }
                assertTrue(lines <= 14, l.id + " page needs " + lines + " lines");
            }
        }
    }
}
