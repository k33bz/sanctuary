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

    private static List<GuideMailLogic.Letter> originals() {
        List<GuideMailLogic.Letter> l = new java.util.ArrayList<>(GuideMailLogic.defaults());
        l.removeIf(x -> !GuideMailLogic.ORIGINAL_DEFAULT_IDS.contains(x.id));
        return l;
    }

    private static List<String> ids(List<GuideMailLogic.Letter> letters) {
        return letters.stream().map(x -> x.id).toList();
    }

    @Test
    void offer_aConfigFromBeforeGetsTheNewLetterOnceAndOnlyThat() {
        List<GuideMailLogic.Letter> letters = originals();
        List<String> offered = new java.util.ArrayList<>(GuideMailLogic.ORIGINAL_DEFAULT_IDS);
        assertEquals(5, letters.size(), "the five letters a server had before");

        assertEquals(1, GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults()));
        assertEquals(List.of("welcome", "claims", "waystones", "rift", "graves", "xp_bottling"), ids(letters));
        assertTrue(offered.contains("xp_bottling"));

        // every later boot: nothing more to offer, nothing duplicated
        assertEquals(0, GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults()));
        assertEquals(6, letters.size());
    }

    @Test
    void offer_aFreshConfigAlreadyHasEveryDefaultAndGainsNone() {
        List<GuideMailLogic.Letter> letters = GuideMailLogic.defaults();
        List<String> offered = new java.util.ArrayList<>(GuideMailLogic.ORIGINAL_DEFAULT_IDS);
        int before = letters.size();
        assertEquals(0, GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults()));
        assertEquals(before, letters.size());
        assertEquals(new HashSet<>(ids(GuideMailLogic.defaults())), new HashSet<>(offered));
    }

    @Test
    void offer_neverBringsBackALetterTheAdminRemoved() {
        // an original removed before the upgrade
        List<GuideMailLogic.Letter> letters = originals();
        letters.removeIf(x -> x.id.equals("waystones"));
        List<String> offered = new java.util.ArrayList<>(GuideMailLogic.ORIGINAL_DEFAULT_IDS);
        GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults());
        assertFalse(ids(letters).contains("waystones"));

        // the new one removed after it was offered
        letters.removeIf(x -> x.id.equals("xp_bottling"));
        assertEquals(0, GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults()));
        assertFalse(ids(letters).contains("xp_bottling"));
    }

    @Test
    void offer_keepsAnAdminsOwnLetterWithTheSameId() {
        List<GuideMailLogic.Letter> letters = originals();
        GuideMailLogic.Letter own = new GuideMailLogic.Letter("xp_bottling", "join", "House rules on XP", "Ask first.");
        letters.add(own);
        List<String> offered = new java.util.ArrayList<>(GuideMailLogic.ORIGINAL_DEFAULT_IDS);
        GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults());
        assertEquals(6, letters.size());
        assertEquals("House rules on XP", letters.get(5).title);
    }

    @Test
    void offer_addsNothingToAnEmptiedList() {
        List<GuideMailLogic.Letter> letters = new java.util.ArrayList<>();
        List<String> offered = new java.util.ArrayList<>(GuideMailLogic.ORIGINAL_DEFAULT_IDS);
        assertEquals(0, GuideMailLogic.offerNewDefaults(letters, offered, GuideMailLogic.defaults()));
        assertTrue(letters.isEmpty(), "no letters means the admin wants none");
        assertTrue(offered.contains("xp_bottling"), "and it is not offered again once letters return");
    }

    private static final String BOTTLING = "level:10 & crafted:minecraft:brewing_stand";

    @Test
    void theBottlingLetterWaitsForLevelTenAndABrewingStandAndSaysHow() {
        GuideMailLogic.Letter l = GuideMailLogic.defaults().stream()
                .filter(x -> x.id.equals("xp_bottling")).findFirst().orElseThrow();
        assertEquals(List.of(new GuideMailLogic.Trigger(GuideMailLogic.Kind.LEVEL, "10"),
                new GuideMailLogic.Trigger(GuideMailLogic.Kind.CRAFTED, "minecraft:brewing_stand")),
                GuideMailLogic.parseAll(l.trigger));
        assertTrue(l.sendIfAlreadyTrue, "bottling is new: players who already qualify must be told too");
        String text = String.join(" ", l.pages);
        for (String must : List.of("glass bottle", "Sneak", "right-click", "Throw", "100 levels", "chest")) {
            assertTrue(text.contains(must), "the letter must mention: " + must);
        }
    }

    @Test
    void parse_level() {
        assertEquals(new GuideMailLogic.Trigger(GuideMailLogic.Kind.LEVEL, "10"), GuideMailLogic.parse("level:10"));
        assertEquals("10", GuideMailLogic.parse(" Level:010 ").arg());
        assertTrue(GuideMailLogic.parse("level:10").polled());
        assertEquals("level:10", GuideMailLogic.parse("level:10").key());
        for (String bad : List.of("level:0", "level:-3", "level:ten", "level:", "level:1.5")) {
            assertNull(GuideMailLogic.parse(bad), bad);
        }
    }

    @Test
    void parseAll_joinsStandingConditionsOnly() {
        assertEquals(1, GuideMailLogic.parseAll("join").size());
        assertEquals(1, GuideMailLogic.parseAll("block:sswaystones:*").size());
        assertEquals(2, GuideMailLogic.parseAll(BOTTLING).size());
        assertEquals(GuideMailLogic.parseAll(BOTTLING), GuideMailLogic.parseAll("level:10&crafted:minecraft:brewing_stand"));
        assertEquals(3, GuideMailLogic.parseAll("level:5 & used:minecraft:bow & dimension:minecraft:the_nether").size());
        // join and block are moments, not conditions
        for (String bad : new String[] {"join & level:10", "level:10 & block:minecraft:anvil", "level:10 &",
                "& level:10", "level:10 & nonsense", "", null}) {
            assertNull(GuideMailLogic.parseAll(bad), String.valueOf(bad));
        }
        assertTrue(GuideMailLogic.polled(GuideMailLogic.parseAll(BOTTLING)));
        assertFalse(GuideMailLogic.polled(GuideMailLogic.parseAll("join")));
        assertFalse(GuideMailLogic.polled(GuideMailLogic.parseAll("block:minecraft:anvil")));
    }

    @Test
    void usable_takesAJoinedTriggerAndRefusesAMixedOne() {
        assertTrue(GuideMailLogic.usable(new GuideMailLogic.Letter("a", BOTTLING, "T", "page")));
        assertFalse(GuideMailLogic.usable(new GuideMailLogic.Letter("a", "join & level:10", "T", "page")));
    }

    /** One player's run through the bottling trigger: what the sweep remembers and whether it would mail. */
    private static final class Player {
        final List<GuideMailLogic.Trigger> parts = GuideMailLogic.parseAll(BOTTLING);
        final List<String> reached = new java.util.ArrayList<>();
        int level = 0;
        boolean craftedStand = false;

        /** One sweep: remember a milestone stood at, then say whether the letter goes out. */
        boolean sweep() {
            reached.addAll(GuideMailLogic.newlyReached(parts, level, reached));
            return GuideMailLogic.holds(parts, level, reached, t -> craftedStand);
        }
    }

    @Test
    void bottling_needsBothTheLevelAndTheStand() {
        Player p = new Player();
        assertFalse(p.sweep(), "a new player");
        p.level = 10;
        assertFalse(p.sweep(), "level 10 without a brewing stand");

        Player q = new Player();
        q.craftedStand = true;
        q.level = 9;
        assertFalse(q.sweep(), "a brewing stand at level 9");
        q.level = 10;
        assertTrue(q.sweep(), "then level 10");
    }

    @Test
    void bottling_levelTenCountsOnceReachedHoweverFarThePlayerFallsBack() {
        Player p = new Player();
        p.level = 10;
        assertFalse(p.sweep());
        assertEquals(List.of("level:10"), p.reached);

        p.level = 3; // spent at the enchanting table, or died
        assertFalse(p.sweep(), "still no brewing stand");
        p.craftedStand = true;
        assertTrue(p.sweep(), "the stand is crafted at level 3: the milestone still counts");

        p.level = 0;
        assertTrue(p.sweep());
        assertEquals(List.of("level:10"), p.reached, "remembered once, not once a sweep");
    }

    @Test
    void bottling_aPlayerWhoNeverStoodAtTenIsNotMailed() {
        Player p = new Player();
        p.craftedStand = true;
        for (int level = 0; level <= 9; level++) {
            p.level = level;
            assertFalse(p.sweep(), "level " + level);
        }
        assertTrue(p.reached.isEmpty());
    }

    @Test
    void levelMet_isReachedOrStandingThere() {
        GuideMailLogic.Trigger ten = GuideMailLogic.parse("level:10");
        assertFalse(GuideMailLogic.levelMet(ten, 9, List.of()));
        assertTrue(GuideMailLogic.levelMet(ten, 10, List.of()));
        assertTrue(GuideMailLogic.levelMet(ten, 37, List.of()));
        assertTrue(GuideMailLogic.levelMet(ten, 0, List.of("level:10")));
        assertFalse(GuideMailLogic.levelMet(ten, 9, List.of("level:5")), "another milestone does not count");
    }

    @Test
    void atJoin_aLetterAboutSomethingNewIsSentToThoseWhoAlreadyQualify() {
        GuideMailLogic.Letter tip = new GuideMailLogic.Letter("a", "crafted:minecraft:golden_hoe", "T", "page");
        GuideMailLogic.Letter news = new GuideMailLogic.Letter("b", BOTTLING, "T", "page");
        news.sendIfAlreadyTrue = true;
        List<GuideMailLogic.Trigger> tipParts = GuideMailLogic.parseAll(tip.trigger);
        List<GuideMailLogic.Trigger> newsParts = GuideMailLogic.parseAll(news.trigger);

        assertEquals(GuideMailLogic.Action.RECORD, GuideMailLogic.atJoin(tip, tipParts, () -> true),
                "a veteran gets no tip for something done months ago");
        assertEquals(GuideMailLogic.Action.SEND, GuideMailLogic.atJoin(news, newsParts, () -> true));
        assertEquals(GuideMailLogic.Action.NONE, GuideMailLogic.atJoin(tip, tipParts, () -> false));
        assertEquals(GuideMailLogic.Action.NONE, GuideMailLogic.atJoin(news, newsParts, () -> false));

        java.util.function.BooleanSupplier mustNotAsk = () -> {
            throw new AssertionError("join and block letters have no standing condition to read");
        };
        GuideMailLogic.Letter welcome = new GuideMailLogic.Letter("w", "join", "T", "page");
        GuideMailLogic.Letter stone = new GuideMailLogic.Letter("s", "block:sswaystones:*", "T", "page");
        assertEquals(GuideMailLogic.Action.SEND,
                GuideMailLogic.atJoin(welcome, GuideMailLogic.parseAll(welcome.trigger), mustNotAsk));
        assertEquals(GuideMailLogic.Action.NONE,
                GuideMailLogic.atJoin(stone, GuideMailLogic.parseAll(stone.trigger), mustNotAsk));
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
