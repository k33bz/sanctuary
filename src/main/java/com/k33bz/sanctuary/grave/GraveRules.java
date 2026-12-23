package com.k33bz.sanctuary.grave;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Pure decisions about stored graves and yards (no Minecraft types; tested in {@code GraveRulesTest}).
 * {@link Graves} applies them to the world.
 */
public final class GraveRules {
    private GraveRules() {
    }

    // --- grave caps ---

    /** What the caps need to know about one stored grave. */
    public record Slot<T>(T grave, String owner, long diedAtMs, boolean looted, boolean inYard, boolean held) {
    }

    /** What must leave before one more grave is stored: records to delete, graves to hand to a keeper. */
    public record Room<T>(List<T> drop, List<T> hold) {
    }

    /**
     * Make room for one more grave of {@code owner}. Only LOOTED records are ever dropped; a grave
     * with loot in it at most moves into a keeper's hold. A held grave has no stone and cannot be
     * dropped, so it counts toward the total only while there is something looted to drop.
     *
     * @param maxPerOwner unclaimed wild graves per player (0 = unlimited)
     * @param maxTotal    stored graves (0 = unlimited)
     */
    public static <T> Room<T> makeRoom(List<Slot<T>> graves, String owner, int maxPerOwner, int maxTotal) {
        List<T> drop = new ArrayList<>();
        List<T> hold = new ArrayList<>();
        if (maxPerOwner > 0) {
            List<T> own = oldestFirst(graves,
                    s -> !s.looted() && !s.held() && !s.inYard() && Objects.equals(owner, s.owner()));
            hold.addAll(first(own, own.size() - maxPerOwner + 1));
        }
        if (maxTotal > 0) {
            List<T> looted = oldestFirst(graves, Slot::looted);
            drop.addAll(first(looted, graves.size() - maxTotal + 1));
            if (drop.size() == looted.size()) {
                List<T> standing = oldestFirst(graves, s -> !s.looted() && !s.held());
                standing.removeAll(hold);
                hold.addAll(first(standing, standing.size() - maxTotal + 1));
            }
        }
        return new Room<>(drop, hold);
    }

    /** An unclaimed grave in a keeper's hold. */
    public record Held<T>(T grave, String owner, String yard, int items) {
    }

    /** Move {@code from}'s items into {@code into} and drop the empty record. */
    public record Merge<T>(T into, T from) {
    }

    /** Most stacks one joined estate may hold: about five full inventories. */
    static final int MERGED_ITEMS_MAX = 200;

    /** Which held graves to join: same owner, same keeper, up to {@link #MERGED_ITEMS_MAX} stacks each. */
    public static <T> List<Merge<T>> mergeHeld(List<Held<T>> held) {
        List<Merge<T>> out = new ArrayList<>();
        Map<List<String>, Held<T>> open = new HashMap<>();
        for (Held<T> h : held) {
            List<String> key = List.of(h.owner(), h.yard());
            Held<T> into = open.get(key);
            if (into != null && into.items() + h.items() <= MERGED_ITEMS_MAX) {
                out.add(new Merge<>(into.grave(), h.grave()));
                open.put(key, new Held<>(into.grave(), h.owner(), h.yard(), into.items() + h.items()));
            } else if (into == null || h.items() < into.items()) {
                open.put(key, h);
            }
        }
        return out;
    }

    /** Matching graves, wild ones before those in a yard, oldest first within each. */
    private static <T> List<T> oldestFirst(List<Slot<T>> graves, Predicate<Slot<T>> match) {
        List<T> out = new ArrayList<>();
        graves.stream().filter(match)
                .sorted(Comparator.comparing((Slot<T> s) -> s.inYard()).thenComparingLong(s -> s.diedAtMs()))
                .forEach(s -> out.add(s.grave()));
        return out;
    }

    private static <T> List<T> first(List<T> list, int n) {
        return list.subList(0, Math.clamp(n, 0, list.size()));
    }

    // --- stored items ---

    /**
     * Read stored entries. Returns those {@code read} understands; every other one goes to
     * {@code unreadable}, so the caller can keep it. Nothing is ever dropped here.
     */
    public static <E, T> List<T> readAll(List<E> entries, Function<E, Optional<T>> read, List<E> unreadable) {
        List<T> out = new ArrayList<>();
        for (E entry : entries) {
            Optional<T> value = read.apply(entry);
            if (value.isPresent()) {
                out.add(value.get());
            } else {
                unreadable.add(entry);
            }
        }
        return out;
    }

    // --- renamed gathering world ---

    /** A stored dimension id, with a legacy gathering-world id replaced by the current one. */
    public static String currentDim(String dim, String riftDimension, List<String> legacyIds) {
        return riftDimension != null && legacyIds != null && legacyIds.contains(dim) ? riftDimension : dim;
    }

    // --- yard plots ---

    /** How far above or below the yard's own height a plot may lie. The pen's fence is matched in the same band. */
    public static final int PLOT_HEIGHT_BAND = 3;

    /** Is a plot whose headstone would stand at {@code plotY} close enough to the yard's height? */
    public static boolean plotInBand(int plotY, int yardY) {
        return Math.abs(plotY - yardY) <= PLOT_HEIGHT_BAND;
    }

    // --- yards without an anchor ---

    /**
     * Is an orphaned yard (its anchor ended at {@code orphanedAtMs}; 0 = never) due to be given up?
     * Only one known to come from a player's ritual: an admin's yard must stay, and yards from older
     * versions do not say which they are.
     */
    public static boolean retireDue(long nowMs, long orphanedAtMs, double orphanHours, boolean byRitual) {
        return orphanedAtMs > 0 && orphanHours > 0 && byRitual
                && GraveLifecycle.elapsedHours(nowMs, orphanedAtMs) >= orphanHours;
    }

    /** May {@code placer}'s new anchor take over this yard? Only their own, orphaned, and wholly in its radius. */
    public static boolean canAdopt(long orphanedAtMs, String yardOwner, String placer, GraveyardBounds.Rect pen,
                                   double anchorX, double anchorZ, double radius) {
        return orphanedAtMs > 0 && yardOwner != null && yardOwner.equals(placer)
                && GraveyardBounds.insideRadius(pen, anchorX, anchorZ, radius);
    }
}
