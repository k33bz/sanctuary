package com.k33bz.sanctuary;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which blocks XP orbs pass through, worked out from the {@code xpPassThrough} config section.
 * No Minecraft types: the game is reached through {@link Lookup}, so this is unit-tested.
 *
 * <p>The section is a list of named entries, each with its own switch. An entry's {@code blocks}
 * and {@code except} hold block ids ({@code minecraft:hopper}) and block tags
 * ({@code #c:glass_blocks}). An entry gives its blocks minus its own exceptions; the answer is
 * every enabled entry's blocks together. An exception only removes from the entry it is in.
 */
public final class XpPassRules {

    private XpPassRules() {
    }

    public static final String HOPPER = "hopper";
    public static final String GLASS = "glass";

    /** One entry as the config holds it. Either list may be null. */
    public record Group(String name, boolean enabled, List<String> blocks, List<String> except) {
    }

    /** What the game knows about block ids and tags. */
    public interface Lookup {
        boolean isBlock(String id);

        /** The ids of the blocks in a tag; empty when there is no such tag. */
        Collection<String> tag(String id);
    }

    /** The block ids orbs pass through, and what in the config could not be used. */
    public record Resolved(Set<String> blocks, List<String> problems) {
    }

    /**
     * What a fresh config ships with: hoppers, and all glass and glass panes except tinted glass,
     * which is left as the glass that still holds XP.
     */
    public static List<Group> defaults() {
        return List.of(
                new Group(HOPPER, true, List.of("minecraft:hopper"), List.of()),
                new Group(GLASS, true, List.of("#c:glass_blocks", "#c:glass_panes"),
                        List.of("minecraft:tinted_glass")));
    }

    public static Resolved resolve(Collection<Group> groups, Lookup lookup) {
        Set<String> all = new LinkedHashSet<>();
        List<String> problems = new ArrayList<>();
        if (groups != null) {
            for (Group group : groups) {
                if (group == null || !group.enabled()) {
                    continue; // a switched-off entry is not read, so its typos are not reported either
                }
                Set<String> in = expand(group.name(), "blocks", group.blocks(), lookup, problems);
                in.removeAll(expand(group.name(), "except", group.except(), lookup, problems));
                all.addAll(in);
            }
        }
        return new Resolved(Collections.unmodifiableSet(all), List.copyOf(problems));
    }

    private static Set<String> expand(String group, String list, List<String> entries, Lookup lookup,
                                      List<String> problems) {
        Set<String> out = new LinkedHashSet<>();
        if (entries == null) {
            return out;
        }
        for (String raw : entries) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String entry = raw.trim();
            boolean tag = entry.startsWith("#");
            String id = qualify(tag ? entry.substring(1) : entry);
            if (tag) {
                Collection<String> members = lookup.tag(id);
                if (members == null || members.isEmpty()) {
                    problems.add(group + "." + list + ": the tag #" + id + " holds no blocks");
                } else {
                    out.addAll(members);
                }
            } else if (lookup.isBlock(id)) {
                out.add(id);
            } else {
                problems.add(group + "." + list + ": there is no block " + id);
            }
        }
        return out;
    }

    /** {@code hopper} means {@code minecraft:hopper}, as in commands. */
    static String qualify(String id) {
        String trimmed = id.trim();
        return trimmed.indexOf(':') < 0 ? "minecraft:" + trimmed : trimmed;
    }
}
