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
}
