package com.k33bz.sanctuary.anchor;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The anchors file format: what an older version wrote must still load. */
class AnchorStateTest {

    @Test
    void aFileFromBeforeLeftoverFuelStillLoads() {
        AnchorState s = new Gson().fromJson("{\"anchors\":[{\"x\":0.5,\"z\":8.5,\"radius\":128.0,\"y\":70,"
                + "\"ownerId\":\"u\",\"id\":\"a\",\"expiry\":99}],\"defaultRadius\":128.0}", AnchorState.class);
        assertEquals(99, s.anchors.getFirst().expiry);
        assertTrue(s.leftoverFuel.isEmpty());
        assertEquals(1_728_000L, s.startTicks("u", 24));
    }

    @Test
    void leftoverFuelSurvivesARestart() {
        AnchorState s = new AnchorState();
        s.leftoverFuel.put("u", List.of(0L, 72_000L));
        AnchorState back = new Gson().fromJson(new Gson().toJson(s), AnchorState.class);
        assertEquals(0L, back.startTicks("u", 24));
        assertEquals(List.of(0L, 72_000L), back.leftoverFuel.get("u"));
    }
}
