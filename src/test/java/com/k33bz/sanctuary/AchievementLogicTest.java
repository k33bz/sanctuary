package com.k33bz.sanctuary;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AchievementLogicTest {

    private static AchievementLogic.Reward reward(String adv, String title, String note, Object... gifts) {
        AchievementLogic.Reward r = new AchievementLogic.Reward();
        r.advancement = adv;
        r.title = title;
        r.note = note;
        for (int i = 0; i < gifts.length; i += 2) {
            r.items.add(new AchievementLogic.Gift((String) gifts[i], (Integer) gifts[i + 1]));
        }
        return r;
    }

    @Test
    void usable_needsANamespacedIdAndARealGift() {
        assertTrue(AchievementLogic.usable(reward("minecraft:end/kill_dragon", "t", "n", "minecraft:emerald", 4)));
        assertFalse(AchievementLogic.usable((AchievementLogic.Reward) null));
        assertFalse(AchievementLogic.usable(reward(null, "t", "n", "minecraft:emerald", 4)));
        assertFalse(AchievementLogic.usable(reward("kill_dragon", "t", "n", "minecraft:emerald", 4)));
        assertFalse(AchievementLogic.usable(reward("minecraft:", "t", "n", "minecraft:emerald", 4)));
        assertFalse(AchievementLogic.usable(reward("minecraft:x", "t", "n")));
        assertFalse(AchievementLogic.usable(reward("minecraft:x", "t", "n", "minecraft:emerald", 0)));
        assertFalse(AchievementLogic.usable(reward("minecraft:x", "t", "n", "emerald", 4)));
    }

    @Test
    void usable_survivesANullGiftList() {
        AchievementLogic.Reward r = reward("minecraft:x", "t", "n");
        r.items = null;
        assertFalse(AchievementLogic.usable(r));
        assertEquals(0, AchievementLogic.emeralds(r));
    }

    @Test
    void key_isTrimmedAndLowerCase() {
        assertEquals("sanctuary:achievements/first_light", AchievementLogic.key("  Sanctuary:Achievements/First_Light "));
        assertEquals("", AchievementLogic.key(null));
    }

    @Test
    void letter_usesTheTitleAndNote() {
        AchievementLogic.Reward r = reward("minecraft:x", "Borrowed Time", "Here is some of it back.",
                "minecraft:emerald", 8);
        assertEquals("Borrowed Time", AchievementLogic.letterTitle(r));
        assertEquals("ACHIEVEMENT\nBorrowed Time\n\nHere is some of it back.", AchievementLogic.letterPage(r));
    }

    @Test
    void letter_hasFallbacksAndFitsABookTitle() {
        AchievementLogic.Reward blank = reward("minecraft:x", " ", null, "minecraft:emerald", 1);
        assertEquals("Achievement", AchievementLogic.letterTitle(blank));
        assertEquals("ACHIEVEMENT\n\nA reward is enclosed.", AchievementLogic.letterPage(blank));
        AchievementLogic.Reward longTitle = reward("minecraft:x", "x".repeat(60), "n", "minecraft:emerald", 1);
        assertEquals(32, AchievementLogic.letterTitle(longTitle).length());
    }

    @Test
    void emeralds_countsOnlyEmeralds() {
        assertEquals(12, AchievementLogic.emeralds(reward("minecraft:x", "t", "n",
                "minecraft:emerald", 8, "minecraft:diamond", 3, "minecraft:emerald", 4)));
    }

    @Test
    void defaults_areUsableUniqueAndFitAPage() {
        List<AchievementLogic.Reward> defaults = AchievementLogic.defaults();
        assertFalse(defaults.isEmpty());
        Set<String> seen = new HashSet<>();
        for (AchievementLogic.Reward r : defaults) {
            assertTrue(AchievementLogic.usable(r), r.advancement);
            assertTrue(seen.add(AchievementLogic.key(r.advancement)), "duplicate " + r.advancement);
            assertTrue(AchievementLogic.letterPage(r).length() <= 200, r.advancement + " page too long");
            assertTrue(AchievementLogic.emeralds(r) > 0, r.advancement + " pays no emeralds");
        }
    }

    /** Every default reward for one of the mod's own achievements must have its advancement file,
     *  and every shipped advancement must parse, name an existing parent and carry a display. */
    @Test
    void shippedAdvancements_matchTheDefaults() throws Exception {
        Gson gson = new Gson();
        for (AchievementLogic.Reward r : AchievementLogic.defaults()) {
            if (!r.advancement.startsWith(AchievementLogic.PREFIX)) {
                continue;
            }
            JsonObject adv = load(gson, r.advancement.substring(AchievementLogic.PREFIX.length()));
            assertNotNull(adv, "no advancement file for " + r.advancement);
            assertEquals(r.title, adv.getAsJsonObject("display").get("title").getAsString(),
                    "letter title and advancement title differ for " + r.advancement);
            assertTrue(adv.getAsJsonObject("criteria").size() > 0);
            String parent = adv.get("parent").getAsString();
            assertTrue(parent.startsWith(AchievementLogic.PREFIX));
            assertNotNull(load(gson, parent.substring(AchievementLogic.PREFIX.length())), "missing parent " + parent);
        }
        JsonObject root = load(gson, "root");
        assertNotNull(root);
        assertFalse(root.has("parent"));
        assertTrue(root.getAsJsonObject("display").has("background"));
    }

    /** SHIPPED is what the server checks at start, so it must list exactly the files in the jar. */
    @Test
    void shipped_listsEveryFileAndEveryOwnReward() throws Exception {
        Gson gson = new Gson();
        for (String name : AchievementLogic.SHIPPED) {
            assertNotNull(load(gson, name), "SHIPPED names a missing file: " + name);
        }
        for (AchievementLogic.Reward r : AchievementLogic.defaults()) {
            if (r.advancement.startsWith(AchievementLogic.PREFIX)) {
                assertTrue(AchievementLogic.SHIPPED.contains(r.advancement.substring(AchievementLogic.PREFIX.length())),
                        r.advancement + " is rewarded but not in SHIPPED");
            }
        }
        java.net.URL dir = AchievementLogicTest.class.getResource("/data/sanctuary/advancement/achievements/");
        assertNotNull(dir);
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of(dir.toURI()))) {
            assertEquals(AchievementLogic.SHIPPED.size(), files.count(), "a shipped file is not in SHIPPED");
        }
    }

    private static JsonObject load(Gson gson, String name) throws Exception {
        try (InputStream in = AchievementLogicTest.class.getResourceAsStream(
                "/data/sanctuary/advancement/achievements/" + name + ".json")) {
            return in == null ? null : gson.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
        }
    }

    @Test
    void rewardsWaitForTheMinimumPlaytime() {
        assertFalse(AchievementLogic.playedEnough(0, 30));
        assertFalse(AchievementLogic.playedEnough(30 * 60 * 20 - 1, 30));
        assertTrue(AchievementLogic.playedEnough(30 * 60 * 20, 30));
        assertTrue(AchievementLogic.playedEnough(0, 0)); // 0 = off
    }

    // --- rewards by frame ---

    /** Stack sizes as the game has them; 0 = no such item. */
    private static int maxStack(String id) {
        return switch (id) {
            case "minecraft:emerald", "minecraft:diamond", "minecraft:torch" -> 64;
            case "minecraft:ender_pearl" -> 16;
            case "minecraft:iron_sword" -> 1;
            case "somemod:coin" -> 99;
            default -> 0;
        };
    }

    private static List<AchievementLogic.Gift> gifts(Object... idsAndCounts) {
        return reward("minecraft:x", "t", "n", idsAndCounts).items;
    }

    private static Map<String, Integer> count(List<AchievementLogic.Gift> gifts) {
        Map<String, Integer> out = new TreeMap<>();
        gifts.forEach(g -> out.merge(g.id, g.count, Integer::sum));
        return out;
    }

    /** What the player unpacks: Postbox cuts a line to 1664 items and leaves out what is past 26 stacks. */
    private static Map<String, Integer> arrives(List<AchievementLogic.Parcel> parcels) {
        Map<String, Integer> out = new TreeMap<>();
        for (AchievementLogic.Parcel p : parcels) {
            int room = 26;
            for (AchievementLogic.Gift g : p.gifts()) {
                int left = Math.min(g.count, 64 * 26);
                while (left > 0 && room > 0) {
                    int n = Math.min(left, maxStack(g.id));
                    out.merge(g.id, n, Integer::sum);
                    left -= n;
                    room--;
                }
            }
        }
        return out;
    }

    private static Map<String, Integer> pays(SanctuaryConfig cfg, String key, String frame) {
        return count(AchievementLogic.frameGifts(cfg, AchievementLogic.ownKeys(cfg.achievementRewards), key, frame,
                AchievementLogicTest::maxStack));
    }

    private static List<AchievementLogic.Earned> earned(int n, Object... idsAndCounts) {
        List<AchievementLogic.Earned> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new AchievementLogic.Earned("pack:a" + i, "Title " + i, "Text " + i, gifts(idsAndCounts)));
        }
        return out;
    }

    /** The limits GuideMailLogicTest uses. */
    private static void assertFitsAPage(String page) {
        assertTrue(page.length() <= 200, "page too long (" + page.length() + ")");
        int lines = 0;
        for (String line : page.split("\n", -1)) {
            lines += Math.max(1, (int) Math.ceil(line.length() / 19.0));
        }
        assertTrue(lines <= 14, "page needs " + lines + " lines");
    }

    @Test
    void frames_payTheirOwnGifts() {
        SanctuaryConfig cfg = new SanctuaryConfig();
        assertEquals(Map.of("minecraft:emerald", 2), pays(cfg, "minecraft:story/mine_stone", "task"));
        assertEquals(Map.of("minecraft:diamond", 1), pays(cfg, "postbox:pen_pal", "goal"));
        assertEquals(Map.of("minecraft:diamond", 3), pays(cfg, "minecraft:nether/all_effects", "challenge"));
        assertEquals(Map.of(), pays(cfg, "somepack:x", "unheard_of"));
        cfg.achievementFrameRewards.task.clear();
        assertEquals(Map.of(), pays(cfg, "minecraft:story/mine_stone", "task"), "an empty list pays nothing");
    }

    @Test
    void frames_leaveOutWhatPostboxCouldNotDeliver() {
        SanctuaryConfig cfg = new SanctuaryConfig();
        cfg.achievementFrameRewards.goal = gifts("minecraft:emrald", 5, " minecraft:diamond ", 1, "minecraft:torch", 0);
        assertEquals(Map.of("minecraft:diamond", 1), pays(cfg, "minecraft:x", "goal"));
        cfg.achievementFrameRewards.goal = gifts("minecraft:emrald", 5);
        assertEquals(Map.of(), pays(cfg, "minecraft:x", "goal"), "a typo must not count as paid");
        cfg.achievementFrameRewards.goal = gifts("minecraft:emerald", Integer.MAX_VALUE);
        assertEquals(Map.of("minecraft:emerald", 1664), pays(cfg, "minecraft:x", "goal"));
    }

    @Test
    void excludedIdsAndDatapacksPayNothing() {
        SanctuaryConfig cfg = new SanctuaryConfig();
        cfg.achievementNoReward = List.of("somepack:*", "Minecraft:Story/Mine_Stone");
        assertEquals(Map.of(), pays(cfg, "somepack:deep/thing", "challenge"));
        assertEquals(Map.of(), pays(cfg, "minecraft:story/mine_stone", "task"));
        assertFalse(pays(cfg, "minecraft:story/mine_stone_2", "task").isEmpty(), "no * = the whole id");
        assertFalse(pays(cfg, "somepack2:thing", "task").isEmpty());
    }

    /** An advancement with an entry of its own never pays its frame too, listed as excluded or not. */
    @Test
    void ownEntriesWin() {
        SanctuaryConfig cfg = new SanctuaryConfig();
        for (AchievementLogic.Reward r : AchievementLogic.defaults()) {
            assertEquals(Map.of(), pays(cfg, AchievementLogic.key(r.advancement), "goal"), r.advancement);
        }
        cfg.achievementRewards = List.of(reward(" Minecraft:End/Kill_Dragon ", "t", "n", "minecraft:emerald", 64),
                reward("minecraft:story/mine_stone", "t", "n"));
        assertEquals(Map.of(), pays(cfg, "minecraft:end/kill_dragon", "goal"));
        assertEquals(Map.of("minecraft:emerald", 2), pays(cfg, "minecraft:story/mine_stone", "task"),
                "an entry without items is not a reward of its own");
    }

    @Test
    void aFewRewardsComeAsALetterEach() {
        List<AchievementLogic.Batch> batches = AchievementLogic.batches(earned(3, "minecraft:emerald", 2), 3,
                AchievementLogicTest::maxStack);
        assertEquals(3, batches.size());
        assertEquals(List.of("pack:a1"), batches.get(1).keys());
        AchievementLogic.Parcel p = batches.get(1).parcels().get(0);
        assertEquals("Title 1", p.title());
        assertEquals("ACHIEVEMENT\nTitle 1\n\nText 1", p.page());
        for (AchievementLogic.Batch b : batches) {
            assertEquals(1, b.parcels().size());
            assertEquals(Map.of("minecraft:emerald", 2), arrives(b.parcels()));
        }
        assertEquals(List.of(), AchievementLogic.batches(List.of(), 0, AchievementLogicTest::maxStack));
    }

    @Test
    void manyRewardsComeAsOneParcel() {
        List<AchievementLogic.Earned> due = earned(80, "minecraft:emerald", 2);
        due.addAll(earned(10, "minecraft:diamond", 1));
        due.addAll(earned(25, "minecraft:diamond", 3));
        List<AchievementLogic.Batch> batches = AchievementLogic.batches(due, 3, AchievementLogicTest::maxStack);
        assertEquals(1, batches.size());
        assertEquals(due.stream().map(AchievementLogic.Earned::key).toList(), batches.get(0).keys(),
                "every advancement is recorded with the parcel");
        assertEquals(1, batches.get(0).parcels().size());
        AchievementLogic.Parcel p = batches.get(0).parcels().get(0);
        assertEquals("Past Achievements", p.title());
        assertTrue(p.page().contains("115 achievements"), p.page());
        assertFitsAPage(p.page());
        assertEquals(Map.of("minecraft:diamond", 85, "minecraft:emerald", 160), arrives(List.of(p)));

        List<AchievementLogic.Batch> one = AchievementLogic.batches(earned(1, "minecraft:emerald", 2), 0,
                AchievementLogicTest::maxStack);
        assertTrue(one.get(0).parcels().get(0).page().contains(" 1 achievement you"), "0 = always combined");
    }

    /** Postbox silently leaves out what is past 26 stacks, so that must never be asked of it. */
    @Test
    void aFullParcelIsFollowedByAnother() {
        List<AchievementLogic.Batch> batches = AchievementLogic.batches(
                earned(1200, "minecraft:emerald", 3, "minecraft:iron_sword", 1, "minecraft:ender_pearl", 5,
                        "somemod:coin", 7), 3, AchievementLogicTest::maxStack);
        assertEquals(1, batches.size(), "all of it is recorded in one save");
        assertEquals(1200, batches.get(0).keys().size());
        List<AchievementLogic.Parcel> parcels = batches.get(0).parcels();
        assertEquals(Map.of("minecraft:emerald", 3600, "minecraft:iron_sword", 1200, "minecraft:ender_pearl", 6000,
                "somemod:coin", 8400), arrives(parcels));
        // 57 + 1200 + 375 + 85 full stacks, plus a few cut in two where a parcel or a line is full.
        assertEquals(67, parcels.size());
        assertTrue(parcels.get(1).page().contains("parcel 2 of 67"), parcels.get(1).page());
        parcels.forEach(p -> assertFitsAPage(p.page()));
    }

    @Test
    void oneRewardTooBigForAParcelIsSplitToo() {
        AchievementLogic.Batch b = AchievementLogic.batches(earned(1, "minecraft:iron_sword", 30,
                "minecraft:emerald", 1664), 3, AchievementLogicTest::maxStack).get(0);
        assertEquals(List.of("pack:a0"), b.keys());
        assertEquals(3, b.parcels().size());
        assertEquals(Map.of("minecraft:iron_sword", 30, "minecraft:emerald", 1664), arrives(b.parcels()));
    }

    @Test
    void anyAdvancementTextFitsAPage() {
        String[][] texts = {{"x".repeat(400), "y"}, {"Title", "word ".repeat(300)}, {"Title", "\n".repeat(60) + "end"},
                {"", ""}, {"a\nb\nc", "l\n".repeat(11)}};
        for (String[] t : texts) {
            AchievementLogic.Parcel p = AchievementLogic.batches(List.of(new AchievementLogic.Earned("pack:x", t[0],
                    t[1], gifts("minecraft:emerald", 2))), 3, AchievementLogicTest::maxStack).get(0).parcels().get(0);
            assertFitsAPage(p.page());
            assertFalse(p.page().isBlank());
            assertFalse(p.title().isBlank());
            assertTrue(p.title().length() <= 32);
        }
        String full = "a".repeat(200);
        assertEquals(full, AchievementLogic.fitPage(full), "a page that fits is not touched");
        assertEquals("a".repeat(197) + "...", AchievementLogic.fitPage(full + "a"));
    }

    @Test
    void onlyAPostboxThatDeliversItemsCounts() {
        for (String ok : List.of("0.1.6", "0.1.6+26.1.2", "0.1.7+26.1.2", "0.1.7", "0.1.10", "0.2.0+26.4.1", "1.0.0")) {
            assertTrue(AchievementLogic.deliversItems(ok), ok);
        }
        for (String no : List.of("0.1.5", "0.1.5+26.1.2", "0.1.4+99", "0.0.9", "0.1", "unspecified", "")) {
            assertFalse(AchievementLogic.deliversItems(no), no);
        }
    }
}
