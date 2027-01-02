package com.k33bz.sanctuary;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What matters for the ball is its size: nothing below the threshold, the size of the largest vanilla orb
 * at it, bigger for every orb that holds more, and never a command the game cannot read.
 */
class OrbBallLogicTest {

    private static final SanctuaryConfig CFG = new SanctuaryConfig();
    /** Width of the largest vanilla orb: its sprite fills the 0.3-block square the client draws. */
    private static final double VANILLA_ORB_WIDTH = 0.30;
    /** Part of an item display's scale that the slime ball's 12-of-16-pixel sprite covers. */
    private static final double SLIME_BALL_FILL = 0.75;

    private static double scale(long points) {
        return OrbBallLogic.scale(points, CFG.bigOrbMinPoints, CFG.bigOrbBallScale, CFG.bigOrbBallGrowth,
                CFG.bigOrbBallMaxScale);
    }

    @Test
    void anOrbTheClientCanStillDrawGetsNoBall() {
        assertEquals(0, scale(1));
        assertEquals(0, scale(2476));
        assertEquals(0, OrbBallLogic.steps(scale(2476)));
    }

    @Test
    void atTheThresholdTheBallIsAsWideAsTheLargestVanillaOrb() {
        assertEquals(2477, CFG.bigOrbMinPoints, "2477 is where the client stops changing the sprite");
        assertEquals(VANILLA_ORB_WIDTH, scale(2477) * SLIME_BALL_FILL, 1e-9);
    }

    @Test
    void aFullChargedBottleIsAboutTwoAndAThirdTimesAsWide() {
        double full = scale(CFG.xpBottleMaxPoints);
        assertEquals(2.32, full / scale(2477), 0.01, "cube root of 30970 / 2477");
        assertEquals(0.70, full * SLIME_BALL_FILL, 0.01, "blocks");
    }

    @Test
    void anOrbThatHoldsMoreNeverGetsASmallerBall() {
        double last = 0;
        for (long points = 2477; points < 5_000_000; points += 1 + points / 7) {
            double now = scale(points);
            assertTrue(now >= last, points + " points: " + now + " < " + last);
            last = now;
        }
        assertEquals(CFG.bigOrbBallMaxScale, last, 1e-9, "and stops at the cap");
        assertEquals(CFG.bigOrbBallMaxScale, scale(Long.MAX_VALUE), 1e-9);
    }

    @Test
    void doublingTheHeldXpShowsOnTheBall() {
        // The ball is only redrawn when its step changes: a merge of two equal big orbs must change it.
        assertTrue(OrbBallLogic.steps(scale(4954)) > OrbBallLogic.steps(scale(2477)));
        assertTrue(OrbBallLogic.steps(scale(30970)) > OrbBallLogic.steps(scale(15485)));
    }

    @Test
    void stepsRoundTheScaleAndKeepAnExistingBallVisible() {
        assertEquals(20, OrbBallLogic.steps(0.4));
        assertEquals(46, OrbBallLogic.steps(0.928));
        assertEquals(1, OrbBallLogic.steps(0.001), "a ball that should exist is never scaled to nothing");
        assertEquals(0, OrbBallLogic.steps(0));
        assertEquals(0, OrbBallLogic.steps(Double.NaN));
    }

    @Test
    void aMistypedKnobNeverShrinksOrBreaksTheBall() {
        assertEquals(0, OrbBallLogic.scale(5000, 0, 0.4, 0.333, 1.5), "no threshold: off");
        assertEquals(0, OrbBallLogic.scale(5000, 2477, 0, 0.333, 1.5), "no size: off");
        assertEquals(0, OrbBallLogic.scale(5000, 2477, -1, 0.333, 1.5));
        assertEquals(0, OrbBallLogic.scale(5000, 2477, Double.NaN, 0.333, 1.5));
        assertEquals(0, OrbBallLogic.scale(5000, 2477, Double.POSITIVE_INFINITY, 0.333, 1.5));
        assertEquals(0.4, OrbBallLogic.scale(50000, 2477, 0.4, -2, 1.5), "negative growth: flat, not shrinking");
        assertEquals(0.4, OrbBallLogic.scale(50000, 2477, 0.4, Double.NaN, 1.5));
        assertEquals(0.4, OrbBallLogic.scale(50000, 2477, 0.4, Double.POSITIVE_INFINITY, 1.5));
        assertEquals(0.4, OrbBallLogic.scale(50000, 2477, 0.4, 0.333, 0.1), "a cap below the base is the base");
        assertEquals(0.4, OrbBallLogic.scale(50000, 2477, 0.4, 0.333, Double.NaN));
    }

    @Test
    void pointsAreWhatTheOrbPaysOut() {
        assertEquals(29724, OrbBallLogic.points(2477, 12, false), "vanilla stacks equal orbs: value x count");
        assertEquals(30970, OrbBallLogic.points(30970, 14, true), "Clumps: the value is already the total");
        assertEquals(2477, OrbBallLogic.points(2477, 0, false), "a count below one still pays once");
        assertEquals(0, OrbBallLogic.points(0, 5, false));
        assertEquals(0, OrbBallLogic.points(-3, 5, true));
        assertEquals(2477L * Integer.MAX_VALUE, OrbBallLogic.points(2477, Integer.MAX_VALUE, false), "no overflow");
    }

    @Test
    void onlyAnItemIdReachesTheCommand() {
        assertEquals("minecraft:slime_ball", OrbBallLogic.item(null));
        assertEquals("minecraft:slime_ball", OrbBallLogic.item("  "));
        assertEquals("minecraft:ender_eye", OrbBallLogic.item("ender_eye"));
        assertEquals("minecraft:ender_eye", OrbBallLogic.item(" Minecraft:Ender_Eye "));
        assertEquals("some_mod:orb/big", OrbBallLogic.item("some_mod:orb/big"));
        assertEquals("minecraft:slime_ball", OrbBallLogic.item("minecraft:slime_ball\"},Tags:[\"x"));
        assertEquals("minecraft:slime_ball", OrbBallLogic.item("a:b:c"));
        assertEquals("minecraft:slime_ball", OrbBallLogic.item("minecraft:"));
    }

    @Test
    void theSummonIsReadableNbtInAnyLocale() throws Exception {
        UUID id = UUID.fromString("9c2f4a10-7b3e-4d55-8a01-f2e6b1c0d9a7");
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY); // would write 0,40 for 0.40
        try {
            for (boolean glint : new boolean[] {true, false}) {
                String command = OrbBallLogic.summon("minecraft:overworld", 10.5, 64.25, -3.125, id,
                        "minecraft:slime_ball", glint, 46, -0.27);
                assertTrue(command.startsWith(
                        "execute in minecraft:overworld run summon minecraft:item_display 10.500 64.250 -3.125 {"),
                        command);
                CompoundTag tag = TagParser.parseCompoundFully(command.substring(command.indexOf('{')));
                String nbt = tag.toString();
                assertEquals(uuidArray(id), String.valueOf(tag.get("UUID")), "the caller finds the ball by this");
                assertTrue(String.valueOf(tag.get("Tags")).contains(OrbBallLogic.TAG), nbt);
                assertTrue(String.valueOf(tag.get("billboard")).contains("center"), nbt);
                assertTrue(String.valueOf(tag.get("item")).contains("minecraft:slime_ball"), nbt);
                assertEquals(glint, nbt.contains("enchantment_glint_override"), nbt);
                assertTrue(String.valueOf(tag.get("brightness")).contains("15"), nbt);
                String transformation = String.valueOf(tag.get("transformation"));
                assertTrue(transformation.contains("0.92f,0.92f,0.92f"), transformation);
                assertTrue(transformation.contains("-0.27f"), transformation);
            }
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void theResizeNamesTheBallAndGrowsSmoothly() throws Exception {
        UUID id = UUID.fromString("00000000-0000-0001-ffff-ffffffffffff");
        String command = OrbBallLogic.resize(id, 75, Double.NaN);
        String head = "data merge entity " + id + " ";
        assertTrue(command.startsWith(head), command);
        CompoundTag tag = TagParser.parseCompoundFully(command.substring(head.length()));
        assertEquals(String.valueOf(OrbBallLogic.GROW_TICKS), String.valueOf(tag.get("interpolation_duration")));
        assertEquals("0", String.valueOf(tag.get("start_interpolation")));
        String transformation = String.valueOf(tag.get("transformation"));
        assertTrue(transformation.contains("1.5f,1.5f,1.5f"), transformation);
        assertFalse(transformation.contains("NaN"), "a broken offset knob is drawn as no offset");
    }

    @Test
    void theUuidSurvivesTheIntArray() {
        assertEquals("[I;0,1,-1,-1]", uuidArray(UUID.fromString("00000000-0000-0001-ffff-ffffffffffff")));
        assertTrue(OrbBallLogic.summon("minecraft:the_nether", 0, 0, 0,
                UUID.fromString("00000000-0000-0001-ffff-ffffffffffff"), "x", false, 20, 0)
                .contains("UUID:[I;0,1,-1,-1]"));
    }

    private static String uuidArray(UUID id) {
        long most = id.getMostSignificantBits();
        long least = id.getLeastSignificantBits();
        return "[I;" + (int) (most >> 32) + "," + (int) most + "," + (int) (least >> 32) + "," + (int) least + "]";
    }
}
