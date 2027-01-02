package com.k33bz.sanctuary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class XpPassRulesTest {

    private static final List<String> COLOURS = List.of("white", "orange", "magenta", "light_blue", "yellow",
            "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    /** The game as far as these rules see it: the glass tags as fabric-api ships them, and a few blocks. */
    private static final XpPassRules.Lookup GAME = new XpPassRules.Lookup() {
        private final Map<String, List<String>> tags = Map.of(
                "c:glass_blocks", glassBlocks(),
                "c:glass_panes", glassPanes(),
                "c:glass_blocks/tinted", List.of("minecraft:tinted_glass"));

        @Override
        public boolean isBlock(String id) {
            return glassBlocks().contains(id) || glassPanes().contains(id)
                    || Set.of("minecraft:hopper", "minecraft:white_wool", "minecraft:iron_bars").contains(id);
        }

        @Override
        public Collection<String> tag(String id) {
            return tags.getOrDefault(id, List.of());
        }
    };

    private static List<String> glassBlocks() {
        List<String> out = new ArrayList<>(List.of("minecraft:glass", "minecraft:tinted_glass"));
        COLOURS.forEach(c -> out.add("minecraft:" + c + "_stained_glass"));
        return out;
    }

    private static List<String> glassPanes() {
        List<String> out = new ArrayList<>(List.of("minecraft:glass_pane"));
        COLOURS.forEach(c -> out.add("minecraft:" + c + "_stained_glass_pane"));
        return out;
    }

    private static XpPassRules.Group group(String name, boolean enabled, List<String> blocks, List<String> except) {
        return new XpPassRules.Group(name, enabled, blocks, except);
    }

    @Test
    void asShippedOrbsPassHoppersAndAllGlassButTintedGlass() {
        XpPassRules.Resolved r = XpPassRules.resolve(XpPassRules.defaults(), GAME);
        assertTrue(r.blocks().contains("minecraft:hopper"));
        assertTrue(r.blocks().contains("minecraft:glass"));
        assertTrue(r.blocks().contains("minecraft:glass_pane"));
        for (String colour : COLOURS) {
            assertTrue(r.blocks().contains("minecraft:" + colour + "_stained_glass"), colour);
            assertTrue(r.blocks().contains("minecraft:" + colour + "_stained_glass_pane"), colour);
        }
        assertFalse(r.blocks().contains("minecraft:tinted_glass"), "tinted glass is the glass that holds XP");
        assertEquals(1 + 17 + 17, r.blocks().size());
        assertEquals(List.of(), r.problems());
    }

    @Test
    void eachEntryHasItsOwnSwitch() {
        List<XpPassRules.Group> shipped = XpPassRules.defaults();
        XpPassRules.Group hopper = shipped.get(0);
        XpPassRules.Group glass = shipped.get(1);
        XpPassRules.Group hopperOff = group(hopper.name(), false, hopper.blocks(), hopper.except());
        XpPassRules.Group glassOff = group(glass.name(), false, glass.blocks(), glass.except());

        Set<String> glassOnly = XpPassRules.resolve(List.of(hopperOff, glass), GAME).blocks();
        assertFalse(glassOnly.contains("minecraft:hopper"));
        assertTrue(glassOnly.contains("minecraft:glass"));

        assertEquals(Set.of("minecraft:hopper"), XpPassRules.resolve(List.of(hopper, glassOff), GAME).blocks());
        assertEquals(Set.of(), XpPassRules.resolve(List.of(hopperOff, glassOff), GAME).blocks());
    }

    @Test
    void aBlockAddedToAnEntryOrInAnEntryOfItsOwnPasses() {
        List<XpPassRules.Group> groups = new ArrayList<>(XpPassRules.defaults());
        groups.add(group("mine", true, List.of("minecraft:white_wool", "iron_bars"), null));
        Set<String> blocks = XpPassRules.resolve(groups, GAME).blocks();
        assertTrue(blocks.contains("minecraft:white_wool"));
        assertTrue(blocks.contains("minecraft:iron_bars"), "an id without a namespace is minecraft's");
        assertTrue(blocks.contains("minecraft:hopper"));
    }

    @Test
    void anExceptionMayBeATagAndOnlyCountsInItsOwnEntry() {
        XpPassRules.Group glass = group("glass", true, List.of("#c:glass_blocks"), List.of("#c:glass_blocks/tinted"));
        assertFalse(XpPassRules.resolve(List.of(glass), GAME).blocks().contains("minecraft:tinted_glass"));

        XpPassRules.Group alsoTinted = group("tinted", true, List.of("minecraft:tinted_glass"), List.of());
        assertTrue(XpPassRules.resolve(List.of(glass, alsoTinted), GAME).blocks().contains("minecraft:tinted_glass"),
                "another entry may still list what this one leaves out");
    }

    @Test
    void whatCannotBeUsedIsReportedAndTheRestStillWorks() {
        XpPassRules.Group g = group("mine", true,
                Arrays.asList("minecraft:hopper", "minecraft:hoper", "#c:no_such_tag", " ", null), List.of("nope"));
        XpPassRules.Resolved r = XpPassRules.resolve(List.of(g), GAME);
        assertEquals(Set.of("minecraft:hopper"), r.blocks());
        assertEquals(List.of(
                "mine.blocks: there is no block minecraft:hoper",
                "mine.blocks: the tag #c:no_such_tag holds no blocks",
                "mine.except: there is no block minecraft:nope"), r.problems());
    }

    @Test
    void aSwitchedOffEntryIsNotReadAtAll() {
        XpPassRules.Group off = group("mine", false, List.of("minecraft:hoper"), List.of());
        XpPassRules.Resolved r = XpPassRules.resolve(List.of(off), GAME);
        assertEquals(Set.of(), r.blocks());
        assertEquals(List.of(), r.problems());
    }

    @Test
    void nothingListedMeansVanilla() {
        assertEquals(Set.of(), XpPassRules.resolve(null, GAME).blocks());
        assertEquals(Set.of(), XpPassRules.resolve(List.of(), GAME).blocks());
        assertEquals(Set.of(), XpPassRules.resolve(Arrays.asList((XpPassRules.Group) null), GAME).blocks());
        assertEquals(Set.of(), XpPassRules.resolve(List.of(group("empty", true, null, null)), GAME).blocks());
    }
}
