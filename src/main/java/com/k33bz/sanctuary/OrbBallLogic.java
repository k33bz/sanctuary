package com.k33bz.sanctuary;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Game-free maths and command text for the ball drawn on a big XP orb (wiring in {@link OrbBalls}).
 *
 * <p>The client draws every orb in a fixed 0.3-block square and only swaps between eleven sprites, the
 * last one from 2,477 points up, so an orb holding more than that cannot look any bigger by itself. The
 * ball is an {@code item_display} riding the orb, scaled so that its volume follows the points held:
 * the width grows with the cube root.
 */
public final class OrbBallLogic {

    /** Carried by every ball, so one left behind can be found: {@code kill @e[tag=sanctuary_orb_ball]}. */
    public static final String TAG = "sanctuary_orb_ball";
    /** A ball is redrawn only when its scale has moved by this much. */
    public static final double STEP = 0.02;
    /** Drawn when {@code bigOrbBallItem} is not a usable item id. */
    public static final String DEFAULT_ITEM = "minecraft:slime_ball";
    /** Ticks a ball takes to swell to a new size. */
    public static final int GROW_TICKS = 10;

    private static final Pattern ITEM_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private OrbBallLogic() {
    }

    /**
     * XP points an orb pays out. Vanilla stacks equal orbs as {@code value x count}. Clumps folds the
     * whole total into {@code value} and reuses {@code count} for the number of orbs merged.
     */
    public static long points(int value, int count, boolean clumps) {
        if (value <= 0) {
            return 0;
        }
        return clumps ? value : (long) value * Math.max(1, count);
    }

    /**
     * Scale of the ball for an orb holding {@code points}, or 0 for no ball:
     * {@code base x (points / minPoints) ^ growth}, never below {@code base} and capped at {@code max}.
     */
    public static double scale(long points, int minPoints, double base, double growth, double max) {
        if (minPoints < 1 || points < minPoints || !(base > 0) || Double.isInfinite(base)) {
            return 0;
        }
        double exponent = growth > 0 && !Double.isInfinite(growth) ? growth : 0;
        double grown = base * Math.pow((double) points / minPoints, exponent);
        double cap = max >= base && !Double.isInfinite(max) ? max : base;
        return Math.min(cap, grown);
    }

    /** The scale in whole {@link #STEP}s; 0 means no ball. A ball that exists is at least one step. */
    public static int steps(double scale) {
        if (!(scale > 0)) {
            return 0;
        }
        return (int) Math.max(1, Math.round(scale / STEP));
    }

    /** The configured item id if it has the shape of one, else {@link #DEFAULT_ITEM}. */
    public static String item(String configured) {
        if (configured == null) {
            return DEFAULT_ITEM;
        }
        String id = configured.trim().toLowerCase(Locale.ROOT);
        if (!id.contains(":")) {
            id = "minecraft:" + id;
        }
        return ITEM_ID.matcher(id).matches() ? id : DEFAULT_ITEM;
    }

    /**
     * The {@code summon} for one ball. It is given its UUID so the caller can pick it up afterwards; it
     * faces the camera, is drawn at full brightness, and {@code offsetY} slides it down from the orb's
     * seat (half a block above its feet) onto the orb's sprite.
     */
    public static String summon(String dimension, double x, double y, double z, UUID id, String item,
            boolean glint, int steps, double offsetY) {
        long most = id.getMostSignificantBits();
        long least = id.getLeastSignificantBits();
        return String.format(Locale.ROOT,
                "execute in %s run summon minecraft:item_display %.3f %.3f %.3f "
                        + "{UUID:[I;%d,%d,%d,%d],Tags:[\"%s\"],billboard:\"center\","
                        + "item:{id:\"%s\",count:1%s},brightness:{sky:15,block:15},%s}",
                dimension, x, y, z,
                (int) (most >> 32), (int) most, (int) (least >> 32), (int) least, TAG,
                item(item), glint ? ",components:{\"minecraft:enchantment_glint_override\":1b}" : "",
                transformation(steps, offsetY));
    }

    /** The {@code data merge} that swells a ball to a new size over {@link #GROW_TICKS}. */
    public static String resize(UUID id, int steps, double offsetY) {
        return String.format(Locale.ROOT,
                "data merge entity %s {start_interpolation:0,interpolation_duration:%d,%s}",
                id, GROW_TICKS, transformation(steps, offsetY));
    }

    private static String transformation(int steps, double offsetY) {
        double scale = steps * STEP;
        return String.format(Locale.ROOT,
                "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],"
                        + "translation:[0f,%.3ff,0f],scale:[%.2ff,%.2ff,%.2ff]}",
                Double.isFinite(offsetY) ? offsetY : 0.0, scale, scale, scale);
    }
}
