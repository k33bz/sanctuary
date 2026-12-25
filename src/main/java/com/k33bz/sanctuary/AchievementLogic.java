package com.k33bz.sanctuary;

import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Game-independent half of {@link Achievements}: the reward model, its validation, the default
 * rewards, and what the rewards by frame add up to and how they are packed. No Minecraft classes, so
 * it is unit-testable; where an item's stack size matters it comes in as a function (0 = no such item).
 */
public final class AchievementLogic {
    private AchievementLogic() {
    }

    /** Namespace and folder of the advancements this mod ships. */
    public static final String PREFIX = "sanctuary:achievements/";

    /** Every advancement file this mod ships (names after {@link #PREFIX}). Checked at server start:
     *  advancement JSON is version-specific, and before 26.3 a file the game cannot parse is skipped
     *  with one log line and the achievement silently does not exist. */
    public static final List<String> SHIPPED = List.of("root", "staked_claim", "first_light",
            "unfinished_business", "borrowed_time", "through_the_rift", "hallowed_ground",
            "silence_the_deep");

    /** The first Postbox that delivers {@code items}; an older one mails the letter without them. */
    private static final String MIN_POSTBOX = "0.1.6";

    /** What Postbox takes: stacks in one parcel, and items in one gift line. The rest is left out. */
    static final int PARCEL_STACKS = 26;
    static final int MAX_COUNT = 64 * PARCEL_STACKS;

    /** What a written-book page shows: characters in all, lines, characters to a line. */
    private static final int PAGE_CHARS = 200;
    private static final int PAGE_LINES = 14;
    private static final int LINE_CHARS = 19;

    /** One gift line: an item id and how many. Public fields for Gson. */
    public static final class Gift {
        public String id;
        public int count;

        public Gift() {
        }

        Gift(String id, int count) {
            this.id = id;
            this.count = count;
        }
    }

    /** What a player is mailed for completing one advancement. Public fields for Gson. */
    public static final class Reward {
        /** Full advancement id, the mod's own ({@code sanctuary:achievements/...}) or any other. */
        public String advancement;
        /** Shown as the letter's title and first line. */
        public String title;
        /** The letter's text. Keep under about 200 characters or the client clips the page. */
        public String note;
        public List<Gift> items = new ArrayList<>();

        public Reward() {
        }

        Reward(String advancement, String title, String note, Gift... items) {
            this.advancement = advancement;
            this.title = title;
            this.note = note;
            this.items = new ArrayList<>(List.of(items));
        }
    }

    /** True when the gift names an item and a positive count. */
    public static boolean usable(Gift g) {
        return g != null && g.id != null && !g.id.isBlank() && g.id.indexOf(':') > 0 && g.count > 0;
    }

    /** A reward is sent only with a namespaced advancement id and at least one usable gift. */
    public static boolean usable(Reward r) {
        if (r == null || r.advancement == null || r.items == null) {
            return false;
        }
        String id = r.advancement.trim();
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1) {
            return false;
        }
        for (Gift g : r.items) {
            if (usable(g)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a player has been on the server long enough ({@code minMinutes} played) to be mailed rewards. */
    public static boolean playedEnough(long playTicks, double minMinutes) {
        return playTicks >= minMinutes * 1200.0;
    }

    /** The advancement id as recorded and compared: trimmed, lower case. */
    public static String key(String advancement) {
        return advancement == null ? "" : advancement.trim().toLowerCase(Locale.ROOT);
    }

    /** Letter title: the reward's own, or a fallback; never longer than a book title allows. */
    public static String letterTitle(Reward r) {
        String t = r.title == null || r.title.isBlank() ? "Achievement" : r.title.trim();
        return t.length() > 32 ? t.substring(0, 32) : t;
    }

    /** The single page of the reward letter. */
    public static String letterPage(Reward r) {
        String head = "ACHIEVEMENT\n" + (r.title == null || r.title.isBlank() ? "" : r.title.trim());
        String note = r.note == null || r.note.isBlank() ? "A reward is enclosed." : r.note.trim();
        return head.trim() + "\n\n" + note;
    }

    /** Lines a page takes at {@link #LINE_CHARS} characters to a line. */
    static int lines(String page) {
        int lines = 0;
        for (String line : page.split("\n", -1)) {
            lines += Math.max(1, (line.length() + LINE_CHARS - 1) / LINE_CHARS);
        }
        return lines;
    }

    /** The text, cut with "..." when a book page cannot show all of it. */
    static String fitPage(String text) {
        String page = text;
        int end = Math.min(text.length(), PAGE_CHARS - 2);
        while (page.length() > PAGE_CHARS || lines(page) > PAGE_LINES) {
            page = text.substring(0, --end).stripTrailing() + "...";
        }
        return page;
    }

    /** Whether this Postbox version delivers items. One that is not a normal version number does not count. */
    public static boolean deliversItems(String postboxVersion) {
        try {
            Version v = Version.parse(postboxVersion);
            return v instanceof SemanticVersion && v.compareTo(Version.parse(MIN_POSTBOX)) >= 0;
        } catch (VersionParsingException e) {
            return false;
        }
    }

    // --- rewards by frame: every announced advancement without an entry of its own ---

    /** A completed advancement and the default reward it is owed. */
    public record Earned(String key, String title, String description, List<Gift> gifts) {
    }

    /** One parcel: its letter and the gifts in it, never more than Postbox carries. */
    public record Parcel(String title, String page, List<Gift> gifts) {
    }

    /** Parcels to send together and the advancement ids they pay for (recorded in one save). */
    public record Batch(List<String> keys, List<Parcel> parcels) {
    }

    /** The advancements with a usable entry in {@code achievementRewards}. */
    public static Set<String> ownKeys(List<Reward> rewards) {
        Set<String> keys = new HashSet<>();
        if (rewards != null) {
            for (Reward r : rewards) {
                if (usable(r)) {
                    keys.add(key(r.advancement));
                }
            }
        }
        return keys;
    }

    /**
     * What an advancement pays by its frame ({@code task}, {@code goal} or {@code challenge}). Empty
     * when it has a reward of its own, is excluded, or the frame pays nothing. Gifts that name no
     * item are left out: they would be recorded as paid and never arrive.
     */
    public static List<Gift> frameGifts(SanctuaryConfig cfg, Set<String> own, String key, String frame,
                                        ToIntFunction<String> maxStack) {
        List<Gift> out = new ArrayList<>();
        if (own.contains(key) || GuideMailLogic.skipped(cfg.achievementNoReward, key)) {
            return out;
        }
        for (Gift g : cfg.achievementFrameRewards.of(frame)) {
            if (usable(g) && maxStack.applyAsInt(g.id.trim()) > 0) {
                out.add(new Gift(g.id.trim(), Math.min(g.count, MAX_COUNT)));
            }
        }
        return out;
    }

    /** One letter per advancement, or, past {@code combineAbove} of them, everything in one parcel
     *  (more only when it does not fit). */
    public static List<Batch> batches(List<Earned> earned, int combineAbove, ToIntFunction<String> maxStack) {
        List<Batch> out = new ArrayList<>();
        if (earned.isEmpty()) {
            return out;
        }
        if (earned.size() <= combineAbove) {
            for (Earned e : earned) {
                Reward letter = new Reward(e.key(), e.title(), e.description());
                List<Parcel> parcels = new ArrayList<>();
                for (List<Gift> gifts : split(e.gifts(), maxStack)) {
                    parcels.add(new Parcel(letterTitle(letter), fitPage(letterPage(letter)), gifts));
                }
                out.add(new Batch(List.of(e.key()), parcels));
            }
            return out;
        }
        List<String> keys = new ArrayList<>();
        Map<String, Gift> total = new LinkedHashMap<>();
        for (Earned e : earned) {
            keys.add(e.key());
            for (Gift g : e.gifts()) {
                total.computeIfAbsent(g.id, id -> new Gift(id, 0)).count += g.count;
            }
        }
        List<List<Gift>> packed = split(total.values(), maxStack);
        List<Parcel> parcels = new ArrayList<>();
        for (List<Gift> gifts : packed) {
            String which = packed.size() == 1 ? "This parcel holds"
                    : "This is parcel " + (parcels.size() + 1) + " of " + packed.size() + ". Together they hold";
            Reward letter = new Reward(null, "Past Achievements", which + " the rewards for " + keys.size()
                    + (keys.size() == 1 ? " achievement" : " achievements") + " you have earned.");
            parcels.add(new Parcel(letterTitle(letter), letterPage(letter), gifts));
        }
        out.add(new Batch(keys, parcels));
        return out;
    }

    /** Spread gifts over as many parcels as they need, so that none is over Postbox's limits. */
    static List<List<Gift>> split(Iterable<Gift> gifts, ToIntFunction<String> maxStack) {
        List<List<Gift>> parcels = new ArrayList<>();
        List<Gift> parcel = new ArrayList<>();
        int room = PARCEL_STACKS;
        for (Gift g : gifts) {
            int stack = maxStack.applyAsInt(g.id);
            int left = g.count;
            while (left > 0) {
                if (room == 0) {
                    parcels.add(parcel);
                    parcel = new ArrayList<>();
                    room = PARCEL_STACKS;
                }
                int n = Math.min(left, Math.min(room * stack, MAX_COUNT));
                parcel.add(new Gift(g.id, n));
                room -= (n + stack - 1) / stack;
                left -= n;
            }
        }
        if (!parcel.isEmpty()) {
            parcels.add(parcel);
        }
        return parcels;
    }

    /** Emeralds across a reward's gifts (for the summary line and tests). */
    public static int emeralds(Reward r) {
        int n = 0;
        if (r != null && r.items != null) {
            for (Gift g : r.items) {
                if (usable(g) && g.id.trim().equals("minecraft:emerald")) {
                    n += g.count;
                }
            }
        }
        return n;
    }

    private static Gift g(String id, int count) {
        return new Gift(id, count);
    }

    public static List<Reward> defaults() {
        List<Reward> l = new ArrayList<>();
        l.add(new Reward(PREFIX + "staked_claim", "Staked a Claim",
                "You made the claim tool. Light the land you take.",
                g("minecraft:emerald", 4), g("minecraft:torch", 16)));
        l.add(new Reward(PREFIX + "first_light", "A Light in the Wild",
                "Your first sanctuary stands. This will keep it burning a while longer.",
                g("minecraft:emerald", 16)));
        l.add(new Reward(PREFIX + "unfinished_business", "Unfinished Business",
                "You went back for what was yours. Eat something.",
                g("minecraft:emerald", 4), g("minecraft:cooked_beef", 8)));
        l.add(new Reward(PREFIX + "borrowed_time", "Borrowed Time",
                "You paid in levels to stay alive. Here is some of it back.",
                g("minecraft:emerald", 8), g("minecraft:experience_bottle", 8)));
        l.add(new Reward(PREFIX + "through_the_rift", "Through the Rift",
                "You reached the gathering world. Dig deep; it is remade every month.",
                g("minecraft:emerald", 8), g("minecraft:iron_pickaxe", 1)));
        l.add(new Reward(PREFIX + "hallowed_ground", "Hallowed Ground",
                "A graveyard is consecrated and the Gravekeeper has work. Thank you.",
                g("minecraft:emerald", 24), g("minecraft:lantern", 4)));
        l.add(new Reward(PREFIX + "silence_the_deep", "Silence the Deep",
                "You killed a Warden. Few will.",
                g("minecraft:emerald", 48), g("minecraft:diamond", 4)));
        l.add(new Reward("minecraft:story/enter_the_nether", "Into the Nether",
                "The Nether is not scaled by distance. It is dangerous enough.",
                g("minecraft:emerald", 8), g("minecraft:golden_carrot", 8)));
        l.add(new Reward("minecraft:end/kill_dragon", "Dragonslayer",
                "The dragon is dead. The server thanks you.",
                g("minecraft:emerald", 64), g("minecraft:diamond", 8)));
        return l;
    }
}
