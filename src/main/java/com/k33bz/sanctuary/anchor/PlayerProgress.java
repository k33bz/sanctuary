package com.k33bz.sanctuary.anchor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.StoreIO;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Per-player progression: how many sanctuaries a player may bind. Everyone starts at
 * {@code anchorCapBase} (1); each raise demands a Warden kill of the next tier up (any Warden,
 * then Feral+, Savage+, ... to Nightmare), bounded by {@code anchorCapMax} unless an admin sets
 * a player's cap directly. Persisted to {@code config/sanctuary_players.json}.
 */
public final class PlayerProgress {
    private PlayerProgress() {
    }

    /** uuid -> anchor cap (absent = base). */
    private static Map<String, Integer> caps;
    /** The unreadable file is still in place: saving would overwrite the only copy. */
    private static boolean saveBlocked = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("sanctuary_players.json");
    }

    private static Map<String, Integer> caps() {
        if (caps == null) {
            caps = load();
        }
        return caps;
    }

    /** This player's current anchor cap. */
    public static int capOf(String uuid, int base) {
        return Math.max(base, caps().getOrDefault(uuid, base));
    }

    /** Admin override — may exceed anchorCapMax. */
    public static void setCap(String uuid, int cap) {
        caps().put(uuid, cap);
        save();
    }

    /**
     * Warden tier required for this player's NEXT cap raise: the first raise takes any Warden
     * (tier 0+), each following raise the next tier up, clamped at Nightmare (4).
     */
    public static int requiredTierForNextRaise(String uuid, int base) {
        return AnchorCapRules.requiredTierForRaise(capOf(uuid, base), base);
    }

    /** Attempt a Warden-kill raise. Returns the new cap, or -1 if nothing changed. */
    public static int tryRaise(String uuid, int killTier, int base, int max) {
        int newCap = AnchorCapRules.raisedCap(capOf(uuid, base), killTier, base, max);
        if (newCap == AnchorCapRules.NO_RAISE) {
            return -1;
        }
        caps().put(uuid, newCap);
        save();
        return newCap;
    }

    private static Map<String, Integer> load() {
        try {
            if (Files.exists(path())) {
                Map<String, Integer> data = GSON.fromJson(Files.readString(path()),
                        new TypeToken<Map<String, Integer>>() {
                        }.getType());
                if (data != null) {
                    return data;
                }
                throw new IOException("the file is empty");
            }
        } catch (IOException | RuntimeException e) {
            Path kept = StoreIO.quarantine(path());
            saveBlocked = kept == null;
            Sanctuary.LOGGER.error("[sanctuary] Could not read the anchor caps; everyone is back at the base cap. {}",
                    kept != null ? "The damaged file was kept as " + kept
                            : path() + " could not be moved aside, so cap changes are not saved", e);
        }
        return new HashMap<>();
    }

    private static void save() {
        if (saveBlocked) {
            return;
        }
        try {
            StoreIO.writeAtomic(path(), GSON.toJson(caps()));
        } catch (IOException e) {
            Sanctuary.LOGGER.warn("[sanctuary] Failed to save player progress", e);
        }
    }
}
