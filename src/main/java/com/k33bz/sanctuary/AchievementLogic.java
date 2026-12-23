package com.k33bz.sanctuary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Game-independent half of {@link Achievements}: the reward model, its validation and the default
 * rewards. No Minecraft classes, so it is unit-testable.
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
