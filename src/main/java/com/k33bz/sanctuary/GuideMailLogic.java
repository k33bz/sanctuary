package com.k33bz.sanctuary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Game-independent half of {@link GuideMail}: the letter model, trigger parsing, the bot-name filter
 * and the default letters. No Minecraft classes, so it is unit-testable.
 */
public final class GuideMailLogic {
    private GuideMailLogic() {
    }

    /** One guide letter. Public fields for Gson. */
    public static final class Letter {
        /** Stable key recorded per player once the letter is sent (or skipped as already-known). */
        public String id;
        /** {@code join}, {@code crafted:<item>}, {@code used:<item>}, {@code custom:<stat>},
         *  {@code dimension:<id>} or {@code block:<id>} (a trailing {@code *} matches a prefix). */
        public String trigger;
        public String title;
        /** Book pages. Keep each under about 200 characters or the client clips it. */
        public List<String> pages = new ArrayList<>();

        public Letter() {
        }

        Letter(String id, String trigger, String title, String... pages) {
            this.id = id;
            this.trigger = trigger;
            this.title = title;
            this.pages = new ArrayList<>(List.of(pages));
        }
    }

    public enum Kind { JOIN, CRAFTED, USED, CUSTOM, DIMENSION, BLOCK }

    /** A parsed trigger: its kind and the id (or id prefix) it watches. */
    public record Trigger(Kind kind, String arg) {
        /** Stat and dimension triggers describe a standing fact that can be read at any time. */
        public boolean polled() {
            return kind == Kind.CRAFTED || kind == Kind.USED || kind == Kind.CUSTOM || kind == Kind.DIMENSION;
        }
    }

    /** Parse a trigger string; {@code null} when it is malformed (the letter is then ignored). */
    public static Trigger parse(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("join")) {
            return new Trigger(Kind.JOIN, "");
        }
        int colon = s.indexOf(':');
        if (colon <= 0 || colon == s.length() - 1) {
            return null;
        }
        String arg = s.substring(colon + 1);
        return switch (s.substring(0, colon)) {
            case "crafted" -> new Trigger(Kind.CRAFTED, arg);
            case "used" -> new Trigger(Kind.USED, arg);
            case "custom" -> new Trigger(Kind.CUSTOM, arg);
            case "dimension" -> new Trigger(Kind.DIMENSION, arg);
            case "block" -> new Trigger(Kind.BLOCK, arg);
            default -> null;
        };
    }

    /** True when {@code value} equals {@code pattern}, or {@code pattern} ends in {@code *} and
     *  {@code value} starts with the part before it. Case-insensitive. */
    public static boolean matches(String pattern, String value) {
        if (pattern == null || value == null) {
            return false;
        }
        String p = pattern.trim().toLowerCase(Locale.ROOT);
        String v = value.toLowerCase(Locale.ROOT);
        if (p.isEmpty()) {
            return false;
        }
        if (p.endsWith("*")) {
            return v.startsWith(p.substring(0, p.length() - 1));
        }
        return v.equals(p);
    }

    /** True when the player name matches any skip pattern (bots, test accounts). */
    public static boolean skipped(List<String> patterns, String name) {
        if (patterns == null) {
            return false;
        }
        for (String p : patterns) {
            if (matches(p, name)) {
                return true;
            }
        }
        return false;
    }

    /** A letter can be sent only with an id, a parseable trigger and at least one non-blank page. */
    public static boolean usable(Letter l) {
        if (l == null || l.id == null || l.id.isBlank() || parse(l.trigger) == null || l.pages == null) {
            return false;
        }
        for (String p : l.pages) {
            if (p != null && !p.isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** File-name-safe form of a letter id. */
    public static String safeId(String id) {
        return id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    public static List<Letter> defaults() {
        List<Letter> l = new ArrayList<>();
        l.add(new Letter("welcome", "join", "Welcome to Sanctuary",
                "Welcome to Sanctuary.\n\nThis letter covers the rules and how this world works. "
                        + "The rules are also posted in the spawn hall.",
                "THE RULES\n1. Be kind - this is a shared home.\n2. No griefing, stealing, or breaking "
                        + "others' builds.\n3. Ask before big terraforming near someone else.",
                "4. Keep builds tasteful and in-theme.\n5. PvP by mutual consent only.\n"
                        + "6. Sanctuaries are safe havens - respect them.\n7. Welcome newcomers. Have fun.",
                "HOW IT WORKS\nYour XP is your life force: it funds healing, shields and cheating death. "
                        + "The farther you roam from a sanctuary, the deadlier the mobs.",
                "SAFE HOME\nPlace a Sanctuary Anchor and feed it emeralds (right-click). Mobs stay weak "
                        + "inside its radius. To protect a build, claim the land with a golden hoe.",
                "RESOURCES\nStep into a wild ruined portal (crying obsidian with a green shimmer) to reach "
                        + "the gathering world. It resets on the 1st of each month, so do not build there.",
                "DEATH\nYour grave keeps your items. Right-click the headstone to reclaim them.\n\n"
                        + "MAIL\nAny mailbox shows your mail. More letters arrive as you discover things."));
        l.add(new Letter("claims", "crafted:minecraft:golden_hoe", "Claiming Land",
                "You made a golden hoe - the claim tool.\n\nRight-click two opposite corners to claim the "
                        + "land between them. Others cannot grief or loot inside a claim.",
                "A stick shows who owns a spot. /flan opens the claim menu, where you trust friends as "
                        + "Visitor or Co-Owner. You start with 500 claim blocks and earn more by playing."));
        l.add(new Letter("waystones", "block:sswaystones:*", "Waystones",
                "You found a waystone.\n\nRight-clicking one adds it to your network. Use any waystone to "
                        + "teleport to the others you have found.",
                "Public landmarks announce themselves as you pass."));
        l.add(new Letter("rift", "dimension:sanctuary:rssworld", "The Gathering World",
                "You crossed a rift into the gathering world. It is here for collecting resources.\n\n"
                        + "It is remade on the 1st of every month. Anything built or stored here is lost then.",
                "A warning is given before the reset and anyone still here is sent home. "
                        + "Leave the way you came: through the rift."));
        l.add(new Letter("graves", "custom:minecraft:deaths", "Your Grave",
                "You died. Your items are not lost: a headstone holds them where you fell.\n\n"
                        + "Right-click it to reclaim them.",
                "Graves left for a long time drift to a graveyard tended by the Gravekeeper. "
                        + "Find him to get yours back."));
        return l;
    }
}
