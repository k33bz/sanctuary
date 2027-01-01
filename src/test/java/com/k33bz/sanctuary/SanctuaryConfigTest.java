package com.k33bz.sanctuary;

import com.google.gson.JsonSyntaxException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A typo in sanctuary.json used to replace every tuned setting on disk with the defaults. */
class SanctuaryConfigTest {

    private static final String TYPO = "{\"armorMax\": 7.0, \"anchors\": [{\"x\": 500.0 \"z\": 1.0}]}";

    @TempDir
    Path dir;

    private List<Path> setAside() throws Exception {
        try (var files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().contains(".corrupt-")).toList();
        }
    }

    @Test
    void bootKeepsTheBrokenFileAndStartsOnDefaults() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, TYPO);
        assertEquals(20.0, SanctuaryConfig.load(f).armorMax);
        assertEquals(1, setAside().size());
        assertEquals(TYPO, Files.readString(setAside().get(0)));
        assertEquals(20.0, SanctuaryConfig.read(f).armorMax, "a readable default file is in place");
    }

    @Test
    void aBrokenFilePaysNoAchievementRewards() throws Exception {
        // The file may be the one that switches them off, and mailed diamonds do not come back.
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, "{\"achievementNoReward\": \"somepack:*\"}"); // a string where a list belongs
        SanctuaryConfig.load(f);
        SanctuaryConfig restarted = SanctuaryConfig.load(f); // now reads the file written by the first
        assertEquals(1, setAside().size());
        for (SanctuaryConfig cfg : List.of(restarted, SanctuaryConfig.read(f))) {
            assertTrue(cfg.achievementsEnabled);
            assertTrue(cfg.achievementRewards.isEmpty());
            for (String frame : List.of("task", "goal", "challenge")) {
                assertTrue(cfg.achievementFrameRewards.of(frame).isEmpty(), frame);
            }
        }
        assertFalse(SanctuaryConfig.load(dir.resolve("none.json")).achievementRewards.isEmpty(), "a new server pays");
    }

    @Test
    void failedReloadLeavesTheFileAloneAndTheNextSaveSetsItAside() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, TYPO);
        assertThrows(JsonSyntaxException.class, () -> SanctuaryConfig.read(f));
        assertEquals(TYPO, Files.readString(f));

        SanctuaryConfig running = new SanctuaryConfig();
        running.armorMax = 12.0;
        running.save(f);
        assertEquals(12.0, SanctuaryConfig.read(f).armorMax);
        assertEquals(TYPO, Files.readString(setAside().get(0)), "the admin's edits are still there");
    }

    @Test
    void aFixedFileLoadsAndIsNotSetAside() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, TYPO);
        assertThrows(JsonSyntaxException.class, () -> SanctuaryConfig.read(f));
        Files.writeString(f, "{\"armorMax\": 7.0}");
        assertEquals(7.0, SanctuaryConfig.read(f).armorMax);
        assertEquals(0, setAside().size());
    }

    /** The default used to be a spot in gmc101's world, which opened a rift there on every server. */
    @Test
    void noRiftIsOpenedByDefaultAndASavedSpotIsKept() {
        assertEquals(0, new SanctuaryConfig().riftDefaultPortal.length);
        assertEquals(0, SanctuaryConfig.parse("{\"armorMax\": 7.0}").riftDefaultPortal.length);
        assertArrayEquals(new int[]{-490, 63, 276},
                SanctuaryConfig.parse("{\"riftDefaultPortal\": [-490, 63, 276]}").riftDefaultPortal);
    }

    @Test
    void emptyFileIsAFailureNotAReset() {
        assertThrows(JsonSyntaxException.class, () -> SanctuaryConfig.parse(""));
    }

    @Test
    void nullSectionsAndListsGetDefaults() {
        SanctuaryConfig c = SanctuaryConfig.parse("{\"nightEvents\": null, \"danger\": null, \"anchors\": null,"
                + " \"riftDimension\": null, \"mobScaling\": {\"edgeFuzz\": 0.5}}");
        assertNotNull(c.nightEvents.blood_moon);
        assertNotNull(c.danger);
        assertEquals(1, c.anchors.size());
        assertEquals(new SanctuaryConfig().riftDimension, c.riftDimension);
        assertEquals(0.5, c.mobScaling.edgeFuzz, "the values that are there are kept");

        SanctuaryConfig nested = SanctuaryConfig.parse("{\"nightEvents\": {\"seed\": 5, \"the_hunt\": null}}");
        assertEquals(5, nested.nightEvents.seed);
        assertNotNull(nested.nightEvents.the_hunt);
    }

    /** Gson reads the comma after the last anchor as a null anchor, which crashed the tick handler. */
    @Test
    void trailingCommaInAListAddsNoNullEntry() {
        SanctuaryConfig c = SanctuaryConfig.parse("{\"anchors\": [{\"x\": 5, \"z\": 6, \"safeRadius\": 7},]}");
        assertEquals(1, c.anchors.size());
        assertFalse(c.anchors.contains(null));
        assertEquals(5.0, c.anchors.get(0).x);
    }

    @Test
    void aFileFromBeforeTheNewKnobGetsItsDefault() {
        SanctuaryConfig c = SanctuaryConfig.parse("{\"mobScaling\": {\"damagePerBlock\": 0.002}}");
        assertEquals(1.0, c.mobScaling.indirectDamageFactor);
        assertEquals(0.002, c.mobScaling.damagePerBlock);
    }

    /** Gson reads 1e999 as Infinity and then cannot save it: that is a broken file too, not a reset. */
    @Test
    void aNumberTooLargeToSaveIsKeptAsABrokenFile() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        String text = "{\"armorMax\": 1e999, \"regenIntervalTicks\": 7}";
        Files.writeString(f, text);
        SanctuaryConfig.load(f);
        assertEquals(text, Files.readString(setAside().get(0)));
    }

    /** gmc101's saved file has its own achievementRewards and none of the keys for rewards by frame. */
    @Test
    void aFileFromBeforeFrameRewardsPaysThemAndKeepsItsOwn() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, "{\"achievementsEnabled\": true, \"achievementMinPlayMinutes\": 45.0,"
                + " \"achievementRewards\": [{\"advancement\": \"minecraft:end/kill_dragon\", \"title\": \"T\","
                + " \"note\": \"N\", \"items\": [{\"id\": \"minecraft:emerald\", \"count\": 5}]}]}");
        for (int boot = 1; boot <= 2; boot++) { // the second reads what the first wrote back
            SanctuaryConfig c = SanctuaryConfig.read(f);
            assertEquals(45.0, c.achievementMinPlayMinutes);
            assertEquals(1, c.achievementRewards.size());
            assertEquals(5, c.achievementRewards.get(0).items.get(0).count);
            assertEquals("minecraft:emerald", c.achievementFrameRewards.task.get(0).id);
            assertEquals(2, c.achievementFrameRewards.task.get(0).count);
            assertEquals("minecraft:diamond", c.achievementFrameRewards.goal.get(0).id);
            assertEquals(1, c.achievementFrameRewards.goal.get(0).count);
            assertEquals("minecraft:diamond", c.achievementFrameRewards.challenge.get(0).id);
            assertEquals(3, c.achievementFrameRewards.challenge.get(0).count);
            assertEquals(List.of(), c.achievementNoReward);
            assertEquals(3, c.achievementCombineAbove);
        }
    }

    @Test
    void anEmptiedFrameStaysEmptyAndTheOthersKeepTheirDefault() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, "{\"achievementFrameRewards\": {\"task\": [], \"challenge\": null}}");
        for (int boot = 1; boot <= 2; boot++) {
            SanctuaryConfig c = SanctuaryConfig.read(f);
            assertEquals(0, c.achievementFrameRewards.task.size());
            assertEquals(1, c.achievementFrameRewards.goal.size());
            assertEquals(1, c.achievementFrameRewards.challenge.size());
        }
        assertEquals(1, SanctuaryConfig.parse("{\"achievementFrameRewards\": null}").achievementFrameRewards.task.size());
    }

    /** What a server's file held before the bottling letter: its own copy of the five first letters. */
    private static String fileFromBeforeTheBottlingLetter() {
        StringBuilder b = new StringBuilder("{\"armorMax\": 7.0, \"guideMail\": [");
        for (String id : GuideMailLogic.ORIGINAL_DEFAULT_IDS) {
            b.append(b.charAt(b.length() - 1) == '[' ? "" : ",")
                    .append("{\"id\":\"").append(id).append("\",\"trigger\":\"join\",\"title\":\"Mine: ")
                    .append(id).append("\",\"pages\":[\"my own words\"]}");
        }
        return b.append("]}").toString();
    }

    private static List<String> letterIds(SanctuaryConfig cfg) {
        return cfg.guideMail.stream().map(l -> l.id).toList();
    }

    @Test
    void aFileFromBeforeTheBottlingLetterGainsItOnceAndKeepsItsOwnLetters() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, fileFromBeforeTheBottlingLetter());

        SanctuaryConfig cfg = SanctuaryConfig.read(f);
        assertEquals(List.of("welcome", "claims", "waystones", "rift", "graves", "xp_bottling"), letterIds(cfg));
        assertEquals("Mine: welcome", cfg.guideMail.get(0).title, "the admin's own text is untouched");
        assertEquals("level:10 & crafted:minecraft:brewing_stand", cfg.guideMail.get(5).trigger);
        assertTrue(cfg.guideMail.get(5).sendIfAlreadyTrue);
        assertFalse(cfg.guideMail.get(0).sendIfAlreadyTrue, "a letter written before the flag keeps the old rule");
        assertEquals(7.0, cfg.armorMax);
        assertTrue(Files.readString(f).contains("Bottling Your XP"), "written back, so the admin can edit it");

        assertEquals(6, SanctuaryConfig.read(f).guideMail.size(), "a second boot adds nothing");
    }

    @Test
    void aBottlingLetterTheAdminDeletedStaysDeleted() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        Files.writeString(f, fileFromBeforeTheBottlingLetter());
        SanctuaryConfig cfg = SanctuaryConfig.read(f);
        cfg.guideMail.removeIf(l -> l.id.equals("xp_bottling"));
        cfg.save(f);
        assertFalse(letterIds(SanctuaryConfig.read(f)).contains("xp_bottling"));
    }

    @Test
    void aNewServerGetsTheBottlingLetterOnce() throws Exception {
        Path f = dir.resolve("sanctuary.json");
        assertEquals(1, letterIds(SanctuaryConfig.read(f)).stream().filter("xp_bottling"::equals).count());
        assertEquals(1, letterIds(SanctuaryConfig.read(f)).stream().filter("xp_bottling"::equals).count());
    }
}
