package com.k33bz.sanctuary;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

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
         *  {@code dimension:<id>}, {@code level:<n>} or {@code block:<id>} (a trailing {@code *} matches a
         *  prefix). Conditions joined by {@code &} must all be true; {@code join} and {@code block:}
         *  are moments, not conditions, and cannot be joined. */
        public String trigger;
        public String title;
        /** Book pages. Keep each under about 200 characters or the client clips it. */
        public List<String> pages = new ArrayList<>();
        /** Mail it even when the trigger was already true the first time the player was seen. For a
         *  letter about something new, which long-standing players need as much as new ones. */
        public boolean sendIfAlreadyTrue = false;

        public Letter() {
        }

        Letter(String id, String trigger, String title, String... pages) {
            this.id = id;
            this.trigger = trigger;
            this.title = title;
            this.pages = new ArrayList<>(List.of(pages));
        }
    }

    public enum Kind { JOIN, CRAFTED, USED, CUSTOM, DIMENSION, LEVEL, BLOCK }

    /** What to do, at join, with a letter the player has not had. */
    public enum Action { NONE, SEND, RECORD }

    /** A parsed condition: its kind and the id (or id prefix, or level) it watches. */
    public record Trigger(Kind kind, String arg) {
        /** Stat, dimension and level triggers describe a standing fact that can be read at any time. */
        public boolean polled() {
            return kind == Kind.CRAFTED || kind == Kind.USED || kind == Kind.CUSTOM || kind == Kind.DIMENSION
                    || kind == Kind.LEVEL;
        }

        /** The name a reached level milestone is remembered under: {@code level:10}. */
        public String key() {
            return kind.name().toLowerCase(Locale.ROOT) + ":" + arg;
        }
    }

    /**
     * Parse a whole trigger: one condition, or several joined by {@code &}. {@code null} when any part
     * is malformed, or when {@code join} or {@code block:} is joined to anything (the letter is then
     * ignored).
     */
    public static List<Trigger> parseAll(String raw) {
        if (raw == null) {
            return null;
        }
        List<Trigger> parts = new ArrayList<>();
        for (String bit : raw.split("&", -1)) {
            Trigger t = parse(bit);
            if (t == null) {
                return null;
            }
            parts.add(t);
        }
        if (parts.size() > 1) {
            for (Trigger t : parts) {
                if (!t.polled()) {
                    return null;
                }
            }
        }
        return parts;
    }

    /** True for a trigger made of standing conditions, which the sweep reads; false for join and block. */
    public static boolean polled(List<Trigger> parts) {
        return parts.get(0).polled();
    }

    /**
     * A level is a milestone: once the player has stood at it, it stays reached however far they fall
     * back (spending, bottling, dying). {@code reached} is what is remembered for the player.
     */
    public static boolean levelMet(Trigger t, int level, Collection<String> reached) {
        return reached.contains(t.key()) || level >= Integer.parseInt(t.arg());
    }

    /** The level milestones in {@code parts} the player stands at now and is not yet remembered for. */
    public static List<String> newlyReached(List<Trigger> parts, int level, Collection<String> reached) {
        List<String> now = List.of();
        for (Trigger t : parts) {
            if (t.kind() == Kind.LEVEL && !reached.contains(t.key()) && level >= Integer.parseInt(t.arg())) {
                if (now.isEmpty()) {
                    now = new ArrayList<>();
                }
                now.add(t.key());
            }
        }
        return now;
    }

    /** Every condition is true. Levels are answered here; {@code fact} answers what is read from the game. */
    public static boolean holds(List<Trigger> parts, int level, Collection<String> reached, Predicate<Trigger> fact) {
        for (Trigger t : parts) {
            if (!(t.kind() == Kind.LEVEL ? levelMet(t, level, reached) : fact.test(t))) {
                return false;
            }
        }
        return true;
    }

    /**
     * At join: a join letter is sent. A letter whose conditions are already true is recorded without
     * sending (a veteran gets no tip for something done months ago) unless it asks to be sent anyway.
     * {@code holds} is only asked for a trigger made of standing conditions.
     */
    public static Action atJoin(Letter letter, List<Trigger> parts, BooleanSupplier holds) {
        if (parts.get(0).kind() == Kind.JOIN) {
            return Action.SEND;
        }
        if (!polled(parts) || !holds.getAsBoolean()) {
            return Action.NONE;
        }
        return letter.sendIfAlreadyTrue ? Action.SEND : Action.RECORD;
    }

    /** Parse one condition; {@code null} when it is malformed. */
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
            case "level" -> level(arg);
            case "block" -> new Trigger(Kind.BLOCK, arg);
            default -> null;
        };
    }

    private static Trigger level(String arg) {
        try {
            int n = Integer.parseInt(arg);
            return n >= 1 ? new Trigger(Kind.LEVEL, Integer.toString(n)) : null;
        } catch (NumberFormatException e) {
            return null;
        }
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
        if (l == null || l.id == null || l.id.isBlank() || parseAll(l.trigger) == null || l.pages == null) {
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

    /**
     * The default letters that shipped before new defaults were offered to existing configs. A config
     * written back then has had every one of these, or its admin took it out on purpose.
     */
    public static final List<String> ORIGINAL_DEFAULT_IDS =
            List.of("welcome", "claims", "waystones", "rift", "graves");

    /**
     * Give a config the default letters it has never been offered. A config file keeps its own copy of
     * the letters, so one added in a later version would otherwise reach new servers only.
     *
     * <p>Each default is offered once, by id: it is appended unless a letter with that id is already
     * there, and its id goes into {@code offered} either way. A letter the admin later deletes or
     * rewrites therefore stays deleted or rewritten.
     *
     * <p>An empty {@code letters} is an admin who wants no guide mail: the new defaults are recorded as
     * offered and none is added.
     *
     * @return how many letters were added
     */
    public static int offerNewDefaults(List<Letter> letters, List<String> offered, List<Letter> defaults) {
        boolean wanted = !letters.isEmpty();
        int added = 0;
        for (Letter d : defaults) {
            if (d == null || d.id == null || offered.contains(d.id)) {
                continue;
            }
            offered.add(d.id);
            boolean present = false;
            for (Letter have : letters) {
                if (have != null && d.id.equals(have.id)) {
                    present = true;
                    break;
                }
            }
            if (wanted && !present) {
                letters.add(d);
                added++;
            }
        }
        return added;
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
        // Mailed once the player has XP worth saving and has started brewing. The level is a milestone:
        // reached once, it counts even after they fall back. Bottling is new to everyone, so players who
        // already qualify get the letter too.
        Letter bottling = new Letter("xp_bottling", "level:10 & crafted:minecraft:brewing_stand", "Bottling Your XP",
                "An enchanting table can also bottle your XP.\n\nRight-click it with a glass bottle in your hand: 12 XP becomes a Bottle o' Enchanting.",
                "SAVE IT ALL\nSneak and right-click the table with a glass bottle. All your XP goes into one Charged Bottle. One bottle holds up to 100 levels' worth.",
                "Sneak and right-click again with that bottle to add more.\n\nThrow it to get the XP back. Damaged Mending gear is repaired first.",
                "A Charged Bottle is an item. Keep one in a chest and that XP is safe when you die.");
        bottling.sendIfAlreadyTrue = true;
        l.add(bottling);
        return l;
    }
}
