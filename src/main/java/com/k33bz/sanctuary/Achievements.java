package com.k33bz.sanctuary;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Achievements: advancements this mod ships as data ({@code data/sanctuary/advancement/achievements/})
 * plus rewards mailed through Postbox when a player completes one. Clients need nothing: the server
 * sends the tab, the toasts and the chat line.
 *
 * <p>Advancements whose trigger vanilla cannot detect use {@code minecraft:impossible} and are granted
 * from code with {@link #grant}. Rewards ({@code achievementRewards}) are keyed by advancement id and
 * may point at any advancement, vanilla ones included. A slow sweep mails a reward once the
 * advancement is done; what each player has been sent is kept in {@code sanctuary_rewards.json} in
 * the world folder, so it resets with the world exactly as advancement progress does.
 *
 * <p>Delivery uses Postbox's drop-folder with an {@code items} list (Postbox 0.1.6+), which arrives
 * as a parcel. Without Postbox nothing is sent and nothing is recorded, so rewards are not lost.
 */
public final class Achievements {
    private Achievements() {
    }

    /** Persisted record: player uuid -> advancement ids already rewarded. Public field for Gson. */
    public static final class Sent {
        public Map<String, List<String>> players = new HashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int POLL_TICKS = 100;
    private static Sent state;
    private static Path statePath;
    private static boolean readFailed = false;
    private static long tick = 0;

    /** Forget the loaded record (server start: the world, and so the file, may have changed). */
    public static void reset(MinecraftServer server) {
        state = null;
        readFailed = false;
        statePath = server.getWorldPath(LevelResource.ROOT).resolve("sanctuary_rewards.json");
        reportLoaded(server);
    }

    /** Say how many shipped advancements the game loaded, loudly when one is missing, and name any
     *  configured reward whose advancement does not exist (a typo would otherwise never pay). */
    private static void reportLoaded(MinecraftServer server) {
        try {
            List<String> missing = new ArrayList<>();
            for (String name : AchievementLogic.SHIPPED) {
                Identifier id = Identifier.tryParse(AchievementLogic.PREFIX + name);
                if (id == null || server.getAdvancements().get(id) == null) {
                    missing.add(name);
                }
            }
            int total = AchievementLogic.SHIPPED.size();
            if (missing.isEmpty()) {
                Sanctuary.LOGGER.info("[sanctuary] achievements: {}/{} loaded", total, total);
            } else {
                Sanctuary.LOGGER.error("[sanctuary] achievements: {}/{} loaded; NOT loaded: {} (see the "
                        + "'Couldn't parse data file' lines above)", total - missing.size(), total, missing);
            }
            SanctuaryConfig cfg = Sanctuary.CONFIG;
            if (cfg != null && cfg.achievementRewards != null) {
                for (AchievementLogic.Reward r : cfg.achievementRewards) {
                    if (!AchievementLogic.usable(r)) {
                        continue;
                    }
                    Identifier id = Identifier.tryParse(AchievementLogic.key(r.advancement));
                    if (id == null || server.getAdvancements().get(id) == null) {
                        Sanctuary.LOGGER.warn("[sanctuary] achievementRewards names an advancement that "
                                + "does not exist: '{}'; it will never pay", r.advancement);
                    }
                }
            }
        } catch (Exception e) {
            Sanctuary.LOGGER.warn("[sanctuary] could not check the shipped achievements", e);
        }
    }

    private static Sent state() {
        if (state == null) {
            try {
                if (statePath != null && Files.exists(statePath)) {
                    state = GSON.fromJson(Files.readString(statePath), Sent.class);
                }
            } catch (Exception e) {
                // An empty record here would pay every reward again, so stop sending instead.
                readFailed = true;
                Sanctuary.LOGGER.warn("[sanctuary] could not read the achievement-reward record; no "
                        + "rewards will be sent until it is readable again", e);
            }
            if (state == null) {
                state = new Sent();
            }
            if (state.players == null) {
                state.players = new HashMap<>();
            }
        }
        return state;
    }

    private static boolean save() {
        try {
            Path tmp = statePath.resolveSibling("sanctuary_rewards.json.tmp");
            Files.writeString(tmp, GSON.toJson(state()));
            Files.move(tmp, statePath, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            Sanctuary.LOGGER.warn("[sanctuary] failed to save the achievement-reward record", e);
            return false;
        }
    }

    private static boolean skipped(SanctuaryConfig cfg, ServerPlayer player) {
        return GuideMailLogic.skipped(cfg.guideMailSkipNames, player.getScoreboardName());
    }

    /**
     * Complete one of the mod's own advancements for a player ({@code name} is the part after
     * {@code sanctuary:achievements/}). Safe to call repeatedly; does nothing when achievements are
     * off, the player is a skipped name (bots), or the advancement is not loaded.
     */
    public static void grant(ServerPlayer player, String name) {
        try {
            SanctuaryConfig cfg = Sanctuary.CONFIG;
            if (cfg == null || !cfg.achievementsEnabled || player == null || skipped(cfg, player)) {
                return;
            }
            MinecraftServer server = player.level().getServer();
            Identifier id = Identifier.tryParse(AchievementLogic.PREFIX + name);
            AdvancementHolder holder = id == null || server == null ? null : server.getAdvancements().get(id);
            if (holder == null) {
                return;
            }
            AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
            if (progress.isDone()) {
                return;
            }
            for (String criterion : new ArrayList<>(iterable(progress.getRemainingCriteria()))) {
                player.getAdvancements().award(holder, criterion);
            }
        } catch (Exception e) {
            Sanctuary.LOGGER.warn("[sanctuary] could not grant achievement '{}'", name, e);
        }
    }

    private static List<String> iterable(Iterable<String> it) {
        List<String> out = new ArrayList<>();
        it.forEach(out::add);
        return out;
    }

    /** Slow sweep: mail the reward for every configured advancement an online player has completed. */
    public static void tick(MinecraftServer server) {
        if (++tick % POLL_TICKS != 0) {
            return;
        }
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (cfg == null || !cfg.achievementsEnabled || cfg.achievementRewards == null
                || cfg.achievementRewards.isEmpty() || statePath == null
                || !FabricLoader.getInstance().isModLoaded("postbox")) {
            return;
        }
        state();
        if (readFailed) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // Too new: nothing is recorded, so a later sweep pays everything earned until then.
            if (skipped(cfg, player) || !AchievementLogic.playedEnough(
                    player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)), cfg.achievementMinPlayMinutes)) {
                continue;
            }
            List<String> done = state().players.computeIfAbsent(player.getUUID().toString(), k -> new ArrayList<>());
            for (AchievementLogic.Reward reward : cfg.achievementRewards) {
                if (!AchievementLogic.usable(reward)) {
                    continue;
                }
                String key = AchievementLogic.key(reward.advancement);
                if (done.contains(key) || !completed(server, player, key)) {
                    continue;
                }
                // Record first and only send once the record is on disk: a reward that cannot be
                // recorded would otherwise be paid again on every sweep.
                done.add(key);
                if (!save()) {
                    done.remove(key);
                    return;
                }
                post(cfg, player, reward, key);
            }
        }
    }

    private static boolean completed(MinecraftServer server, ServerPlayer player, String key) {
        try {
            Identifier id = Identifier.tryParse(key);
            AdvancementHolder holder = id == null ? null : server.getAdvancements().get(id);
            return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
        } catch (Exception e) {
            return false;
        }
    }

    /** Drop one parcel request into Postbox's outbox (temp name first, then renamed). */
    private static void post(SanctuaryConfig cfg, ServerPlayer player, AchievementLogic.Reward reward, String key) {
        try {
            String from = cfg.guideMailFrom == null || cfg.guideMailFrom.isBlank() ? "Admin" : cfg.guideMailFrom;
            String page = AchievementLogic.letterPage(reward);
            JsonObject req = new JsonObject();
            req.addProperty("toUuid", player.getUUID().toString());
            req.addProperty("toName", player.getScoreboardName());
            req.addProperty("from", from);
            req.addProperty("title", AchievementLogic.letterTitle(reward));
            req.addProperty("body", page);
            JsonArray pages = new JsonArray();
            pages.add(page);
            req.add("pages", pages);
            JsonArray items = new JsonArray();
            for (AchievementLogic.Gift g : reward.items) {
                if (AchievementLogic.usable(g)) {
                    JsonObject o = new JsonObject();
                    o.addProperty("id", g.id.trim());
                    o.addProperty("count", g.count);
                    items.add(o);
                }
            }
            req.add("items", items);

            Path dir = FabricLoader.getInstance().getConfigDir().resolve("postbox_outbox");
            Files.createDirectories(dir);
            String name = "sanctuary-reward-" + player.getUUID() + "-" + GuideMailLogic.safeId(key);
            Path tmp = dir.resolve(name + ".tmp");
            Files.writeString(tmp, GSON.toJson(req));
            Files.move(tmp, dir.resolve(name + ".json"), StandardCopyOption.REPLACE_EXISTING);
            Sanctuary.LOGGER.info("[sanctuary] achievement reward '{}' posted to {}", key,
                    player.getScoreboardName());
        } catch (Exception e) {
            Sanctuary.LOGGER.warn("[sanctuary] could not post the reward for '{}' to {}", key,
                    player.getScoreboardName(), e);
        }
    }
}
