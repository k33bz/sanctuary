package com.k33bz.sanctuary;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Guide mail: letters posted to a player through the Postbox mod. A welcome letter (rules + how the
 * world works) on join, and one-off tip letters the first time a player does something: crafts the
 * claim tool, touches a waystone, crosses a rift, dies, or reaches level 10 and crafts a brewing stand
 * (how to bottle XP). The letters and their triggers are config
 * ({@code guideMail}); what each player has already had is kept in {@code config/sanctuary_guidemail.json}.
 *
 * <p>Delivery uses Postbox's drop-folder ({@code config/postbox_outbox/}, one JSON request per letter),
 * so there is no compile-time dependency. Without Postbox the feature does nothing and records nothing.
 *
 * <p>Stat and dimension triggers that are ALREADY true when a player is first seen are recorded
 * without sending: a veteran does not get a tip for something they did months ago. The welcome letter
 * has no such rule, so existing players receive it on their next join. Neither has a letter marked
 * {@code sendIfAlreadyTrue}.
 *
 * <p>A {@code level:} condition is a milestone. The level a player has stood at is remembered in the
 * same file ({@code reached}), so falling back below it does not undo it. It is recorded when the level
 * is reached ({@link #onLevel}, from {@code PlayerLevelMixin}), not by the sweep, which would miss a
 * level that is spent again within seconds.
 */
public final class GuideMail {
    private GuideMail() {
    }

    /** Persisted record. Public fields for Gson. */
    public static final class Sent {
        /** Player uuid -> letter ids already handled. */
        public Map<String, List<String>> players = new HashMap<>();
        /** Player uuid -> level milestones stood at ({@code level:10}), kept when the player falls back. */
        public Map<String, List<String>> reached = new HashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int POLL_TICKS = 100;
    private static Sent state;
    private static boolean readFailed = false;
    private static long tick = 0;

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("sanctuary_guidemail.json");
    }

    private static Path outbox() {
        return FabricLoader.getInstance().getConfigDir().resolve("postbox_outbox");
    }

    private static Sent state() {
        if (state == null) {
            try {
                if (Files.exists(path())) {
                    state = GSON.fromJson(Files.readString(path()), Sent.class);
                    if (state == null) {
                        throw new java.io.IOException("the file is empty");
                    }
                }
            } catch (Exception e) {
                // An empty record here would re-mail every player, so stop sending instead.
                readFailed = true;
                Sanctuary.LOGGER.warn("[sanctuary] could not read the guide-mail record; no guide mail "
                        + "will be sent until it is readable again", e);
            }
            if (state == null) {
                state = new Sent();
            }
            if (state.players == null) {
                state.players = new HashMap<>();
            }
            if (state.reached == null) {
                state.reached = new HashMap<>();
            }
        }
        return state;
    }

    private static void save() {
        try {
            Path tmp = path().resolveSibling("sanctuary_guidemail.json.tmp");
            Files.writeString(tmp, GSON.toJson(state()));
            Files.move(tmp, path(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Sanctuary.LOGGER.warn("[sanctuary] failed to save the guide-mail record", e);
        }
    }

    private static boolean active(SanctuaryConfig cfg, ServerPlayer player) {
        if (cfg == null || !cfg.guideMailEnabled || cfg.guideMail == null || cfg.guideMail.isEmpty()
                || !FabricLoader.getInstance().isModLoaded("postbox")) {
            return false;
        }
        state();
        return !readFailed && !GuideMailLogic.skipped(cfg.guideMailSkipNames, player.getScoreboardName());
    }

    /** Join hook: send the join letters, and quietly record tips for things already done. */
    public static void onJoin(ServerPlayer player) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (!active(cfg, player)) {
            return;
        }
        List<String> done = doneFor(player);
        boolean dirty = false;
        for (GuideMailLogic.Letter letter : cfg.guideMail) {
            if (!GuideMailLogic.usable(letter) || done.contains(letter.id)) {
                continue;
            }
            List<GuideMailLogic.Trigger> parts = GuideMailLogic.parseAll(letter.trigger);
            dirty |= latch(player, parts);
            switch (GuideMailLogic.atJoin(letter, parts, () -> holds(player, parts))) {
                case SEND -> {
                    done.add(letter.id);
                    save();
                    dirty = false;
                    post(cfg, player, letter);
                }
                case RECORD -> {
                    done.add(letter.id); // already true before we ever looked: known, no tip
                    dirty = true;
                }
                default -> {
                }
            }
        }
        if (dirty) {
            save();
        }
    }

    /** Slow sweep over online players for stat, dimension and level triggers. */
    public static void tick(MinecraftServer server) {
        if (++tick % POLL_TICKS != 0) {
            return;
        }
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (cfg == null || !cfg.guideMailEnabled || cfg.guideMail == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!active(cfg, player)) {
                continue;
            }
            List<String> done = doneFor(player);
            boolean dirty = false;
            for (GuideMailLogic.Letter letter : cfg.guideMail) {
                if (!GuideMailLogic.usable(letter) || done.contains(letter.id)) {
                    continue;
                }
                List<GuideMailLogic.Trigger> parts = GuideMailLogic.parseAll(letter.trigger);
                if (!GuideMailLogic.polled(parts)) {
                    continue;
                }
                dirty |= latch(player, parts);
                if (holds(player, parts)) {
                    done.add(letter.id);
                    save();
                    dirty = false;
                    post(cfg, player, letter);
                }
            }
            if (dirty) {
                save();
            }
        }
    }

    /**
     * Level hook: the player's level has just changed. Remembers a milestone that a letter they have
     * not had is waiting for; the sweep mails the letter once its other conditions are true too.
     */
    public static void onLevel(ServerPlayer player) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (!active(cfg, player)) {
            return;
        }
        List<String> done = doneFor(player);
        boolean dirty = false;
        for (GuideMailLogic.Letter letter : cfg.guideMail) {
            if (GuideMailLogic.usable(letter) && !done.contains(letter.id)) {
                dirty |= latch(player, GuideMailLogic.parseAll(letter.trigger));
            }
        }
        if (dirty) {
            save();
        }
    }

    /** Right-click hook for {@code block:} triggers. Never consumes the interaction. */
    public static void onUseBlock(ServerPlayer player, BlockState block) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (!active(cfg, player)) {
            return;
        }
        List<String> done = null;
        String blockId = null;
        for (GuideMailLogic.Letter letter : cfg.guideMail) {
            if (!GuideMailLogic.usable(letter)) {
                continue;
            }
            GuideMailLogic.Trigger t = GuideMailLogic.parseAll(letter.trigger).get(0);
            if (t.kind() != GuideMailLogic.Kind.BLOCK) {
                continue;
            }
            if (done == null) {
                done = doneFor(player);
                blockId = BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString();
            }
            if (!done.contains(letter.id) && GuideMailLogic.matches(t.arg(), blockId)) {
                done.add(letter.id);
                save();
                post(cfg, player, letter);
            }
        }
    }

    private static List<String> doneFor(ServerPlayer player) {
        return state().players.computeIfAbsent(player.getUUID().toString(), k -> new ArrayList<>());
    }

    /** The level milestones remembered for the player. Never creates an entry. */
    private static List<String> reached(ServerPlayer player) {
        List<String> r = state().reached.get(player.getUUID().toString());
        return r == null ? List.of() : r;
    }

    /** Remember any level milestone in {@code parts} the player stands at. True when one was new. */
    private static boolean latch(ServerPlayer player, List<GuideMailLogic.Trigger> parts) {
        List<String> now = GuideMailLogic.newlyReached(parts, player.experienceLevel, reached(player));
        if (now.isEmpty()) {
            return false;
        }
        state().reached.computeIfAbsent(player.getUUID().toString(), k -> new ArrayList<>()).addAll(now);
        return true;
    }

    /** Whether every condition of a trigger is true for the player. */
    private static boolean holds(ServerPlayer player, List<GuideMailLogic.Trigger> parts) {
        return GuideMailLogic.holds(parts, player.experienceLevel, reached(player), t -> fact(player, t));
    }

    /** Whether a stat or dimension condition is true for the player right now. Unknown ids are simply false. */
    private static boolean fact(ServerPlayer player, GuideMailLogic.Trigger t) {
        try {
            Identifier id = Identifier.tryParse(t.arg());
            if (id == null) {
                return false;
            }
            return switch (t.kind()) {
                case CRAFTED -> BuiltInRegistries.ITEM.getOptional(id)
                        .map(i -> player.getStats().getValue(Stats.ITEM_CRAFTED.get(i)) > 0).orElse(false);
                case USED -> BuiltInRegistries.ITEM.getOptional(id)
                        .map(i -> player.getStats().getValue(Stats.ITEM_USED.get(i)) > 0).orElse(false);
                case CUSTOM -> BuiltInRegistries.CUSTOM_STAT.getOptional(id)
                        .map(s -> player.getStats().getValue(Stats.CUSTOM.get(s)) > 0).orElse(false);
                case DIMENSION -> player.level().dimension().identifier().equals(id);
                default -> false;
            };
        } catch (Exception e) {
            return false;
        }
    }

    /** Drop one request file into Postbox's outbox. Written to a temp name first, then renamed, so
     *  Postbox never ingests a half-written file. */
    private static void post(SanctuaryConfig cfg, ServerPlayer player, GuideMailLogic.Letter letter) {
        try {
            List<String> pages = new ArrayList<>();
            for (String p : letter.pages) {
                if (p != null && !p.isBlank()) {
                    pages.add(p);
                }
            }
            String from = cfg.guideMailFrom == null || cfg.guideMailFrom.isBlank() ? "Admin" : cfg.guideMailFrom;
            JsonObject req = new JsonObject();
            req.addProperty("toUuid", player.getUUID().toString());
            req.addProperty("toName", player.getScoreboardName());
            req.addProperty("from", from);
            req.addProperty("title", letter.title == null || letter.title.isBlank() ? "Letter" : letter.title);
            req.addProperty("body", String.join("\n\n", pages)); // for a Postbox that predates "pages"
            JsonArray arr = new JsonArray();
            pages.forEach(arr::add);
            req.add("pages", arr);

            Path dir = outbox();
            Files.createDirectories(dir);
            String name = "sanctuary-guide-" + player.getUUID() + "-" + GuideMailLogic.safeId(letter.id);
            Path tmp = dir.resolve(name + ".tmp");
            Files.writeString(tmp, GSON.toJson(req));
            Files.move(tmp, dir.resolve(name + ".json"), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Sanctuary.LOGGER.warn("[sanctuary] could not post guide letter '{}' to {}", letter.id,
                    player.getScoreboardName(), e);
        }
    }
}
