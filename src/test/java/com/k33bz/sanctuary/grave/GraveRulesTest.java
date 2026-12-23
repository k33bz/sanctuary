package com.k33bz.sanctuary.grave;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rule under test is mostly "nobody loses items": what the caps, the item reader and the yard clock may touch. */
class GraveRulesTest {

    private static GraveRules.Slot<String> wild(String id, String owner, long diedAt) {
        return new GraveRules.Slot<>(id, owner, diedAt, false, false, false);
    }

    private static GraveRules.Slot<String> yard(String id, String owner, long diedAt) {
        return new GraveRules.Slot<>(id, owner, diedAt, false, true, false);
    }

    private static GraveRules.Slot<String> held(String id, String owner, long diedAt) {
        return new GraveRules.Slot<>(id, owner, diedAt, false, false, true);
    }

    private static GraveRules.Slot<String> looted(String id, boolean inYard, long diedAt) {
        return new GraveRules.Slot<>(id, "x", diedAt, true, inYard, false);
    }

    @Test
    void belowBothCapsNothingMoves() {
        var room = GraveRules.makeRoom(List.of(wild("a", "me", 1), looted("m", false, 2)), "me", 8, 3000);
        assertEquals(List.of(), room.drop());
        assertEquals(List.of(), room.hold());
    }

    @Test
    void ownerCapHoldsOnlyThatOwnersOldestWildGrave() {
        var graves = List.of(wild("new", "me", 30), wild("old", "me", 10), wild("other", "you", 1),
                yard("inYard", "me", 2), held("held", "me", 3));
        var room = GraveRules.makeRoom(graves, "me", 2, 0);
        assertEquals(List.of("old"), room.hold());
        assertEquals(List.of(), room.drop(), "unclaimed loot is never deleted");
    }

    @Test
    void totalCapDropsLootedStonesFirstWildBeforeYard() {
        var graves = List.of(wild("loot", "you", 1), looted("yardStone", true, 2), looted("wildNew", false, 9),
                looted("wildOld", false, 5));
        assertEquals(List.of("wildOld"), GraveRules.makeRoom(graves, "me", 0, 4).drop());
        assertEquals(List.of("wildOld", "wildNew", "yardStone"), GraveRules.makeRoom(graves, "me", 0, 2).drop());
        assertEquals(List.of(), GraveRules.makeRoom(graves, "me", 0, 2).hold());
    }

    @Test
    void totalCapNeverDropsLootEvenWhenOnlyLootIsLeft() {
        var graves = List.of(wild("b", "you", 2), wild("a", "you", 1), yard("y", "you", 0));
        var room = GraveRules.makeRoom(graves, "me", 0, 3);
        assertEquals(List.of(), room.drop());
        assertEquals(List.of("a"), room.hold());
    }

    @Test
    void heldGravesDoNotPushStandingOnesIntoTheHold() {
        var graves = List.of(held("h1", "you", 1), held("h2", "you", 2), held("h3", "you", 3), wild("w", "you", 4));
        var room = GraveRules.makeRoom(graves, "me", 0, 3);
        assertEquals(List.of(), room.drop());
        assertEquals(List.of(), room.hold());
    }

    @Test
    void ownerAndTotalCapDoNotMoveTheSameGraveTwice() {
        var graves = List.of(wild("a", "me", 1), wild("b", "me", 2), wild("c", "you", 3));
        assertEquals(List.of("a"), GraveRules.makeRoom(graves, "me", 2, 3).hold());
        assertEquals(List.of("a", "b"), GraveRules.makeRoom(graves, "me", 2, 2).hold());
    }

    @Test
    void unreadableItemsAreKeptNotLost() {
        List<String> unreadable = new ArrayList<>();
        List<Integer> read = GraveRules.readAll(List.of("1", "gone:item", "3"), e -> {
            try {
                return Optional.of(Integer.valueOf(e));
            } catch (NumberFormatException x) {
                return Optional.empty();
            }
        }, unreadable);
        assertEquals(List.of(1, 3), read);
        assertEquals(List.of("gone:item"), unreadable);
    }

    @Test
    void legacyGatheringWorldIdsFollowTheRename() {
        List<String> legacy = List.of("sanctuary:resource_world");
        assertEquals("sanctuary:rssworld",
                GraveRules.currentDim("sanctuary:resource_world", "sanctuary:rssworld", legacy));
        assertEquals("minecraft:the_nether", GraveRules.currentDim("minecraft:the_nether", "sanctuary:rssworld", legacy));
        assertEquals("a:b", GraveRules.currentDim("a:b", "sanctuary:rssworld", null));
        assertEquals("sanctuary:resource_world", GraveRules.currentDim("sanctuary:resource_world", null, legacy));
    }

    @Test
    void plotsStayNearTheYardsHeight() {
        assertTrue(GraveRules.plotInBand(64, 64));
        assertTrue(GraveRules.plotInBand(67, 64));
        assertTrue(GraveRules.plotInBand(61, 64));
        assertFalse(GraveRules.plotInBand(68, 64), "a roof");
        assertFalse(GraveRules.plotInBand(-64, 64), "a hole");
    }

    private static final long H = 3_600_000L;

    @Test
    void onlyAPlayersOrphanedYardIsRetiredAndOnlyAfterTheWait() {
        long t = 1_000 * H;
        assertFalse(GraveRules.retireDue(t, t - 23 * H, 24, true), "still waiting");
        assertTrue(GraveRules.retireDue(t, t - 24 * H, 24, true));
        assertFalse(GraveRules.retireDue(t, 0, 24, true), "has an anchor, or lost it before this was recorded");
        assertFalse(GraveRules.retireDue(t, t - 99 * H, 0, true), "0 = never");
        assertFalse(GraveRules.retireDue(t, t - 99 * H, 24, false), "made by command, or by an older version");
    }

    @Test
    void aNewAnchorAdoptsOnlyItsOwnersOrphanedYardInsideItsRadius() {
        var pen = new GraveyardBounds.Rect(0, 20, 0, 20);
        assertTrue(GraveRules.canAdopt(5, "me", "me", pen, 40, 10, 128));
        assertFalse(GraveRules.canAdopt(0, "me", "me", pen, 40, 10, 128), "the yard still has an anchor");
        assertFalse(GraveRules.canAdopt(5, "me", "you", pen, 40, 10, 128), "someone else's yard");
        assertFalse(GraveRules.canAdopt(5, null, null, pen, 40, 10, 128), "nobody's yard");
        assertFalse(GraveRules.canAdopt(5, "me", "me", pen, 130, 10, 128), "part of the pen is outside");
    }

    @Test
    void everyFlowerWePlantIsOneWeMayClear() {
        for (double roll = 0; roll < 1; roll += 0.05) {
            for (double pick = 0; pick < 1; pick += 0.05) {
                assertTrue(GraveFlora.isBloom(GraveFlora.flowerBlock(roll, pick, 0.3)));
            }
        }
        assertFalse(GraveFlora.isBloom("minecraft:chest"));
        assertFalse(GraveFlora.isBloom("minecraft:player_head"));
    }

    /** A thousand deaths with one dirt block each: every block is kept, in a handful of estates. */
    @Test
    void heldEstatesOfOnePlayerAreJoinedAndLoseNothing() {
        java.util.Map<String, Integer> stacks = new java.util.LinkedHashMap<>();
        List<GraveRules.Held<String>> held = new java.util.ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            stacks.put("g" + i, 1);
            held.add(new GraveRules.Held<>("g" + i, "me", "yard", 1));
        }
        held.add(new GraveRules.Held<>("other", "you", "yard", 1));
        held.add(new GraveRules.Held<>("elsewhere", "me", "yard2", 1));
        for (var m : GraveRules.mergeHeld(held)) {
            stacks.merge(m.into(), stacks.remove(m.from()), Integer::sum);
        }
        assertEquals(5, stacks.size());
        assertEquals(1000, stacks.values().stream().mapToInt(n -> n).sum());
        assertTrue(stacks.values().stream().allMatch(n -> n <= GraveRules.MERGED_ITEMS_MAX));
    }

    @Test
    void fullEstatesAreNotJoinedPastTheLimit() {
        var held = List.of(new GraveRules.Held<>("a", "me", "y", 150), new GraveRules.Held<>("b", "me", "y", 41),
                new GraveRules.Held<>("c", "me", "y", 41));
        assertEquals(List.of(new GraveRules.Merge<>("a", "b")), GraveRules.mergeHeld(held));
    }
}
