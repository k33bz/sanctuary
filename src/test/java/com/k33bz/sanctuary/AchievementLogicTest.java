package com.k33bz.sanctuary;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
}
