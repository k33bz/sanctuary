package com.k33bz.sanctuary;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreIOTest {

    @TempDir
    Path dir;

    @Test
    void replacesTheFileAndLeavesNoTempBehind() throws Exception {
        Path f = dir.resolve("sub/store.json");
        StoreIO.writeAtomic(f, "one");
        StoreIO.writeAtomic(f, "two");
        assertEquals("two", Files.readString(f));
        assertFalse(Files.exists(dir.resolve("sub/store.json.tmp")));
    }

    /** The bug this class exists for: one half emoji must not stop everyone's data being saved. */
    @Test
    void aBrokenCharacterDoesNotLoseTheRest() throws Exception {
        Path f = dir.resolve("anchors.json");
        StoreIO.writeAtomic(f, "{\"name\":\"aaa\uD83D\",\"fuel\":42}");
        String back = Files.readString(f);
        assertTrue(back.contains("\"fuel\":42"), back);
        assertTrue(back.contains("aaa?"), back);
    }
}
