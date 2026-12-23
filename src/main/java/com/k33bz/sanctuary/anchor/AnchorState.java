package com.k33bz.sanctuary.anchor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.StoreIO;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runtime registry of player-placed sanctuary anchors, persisted to a small JSON file so it survives
 * restarts independently of chunk loading (a real SavedData Codec would also work, but JSON keeps this
 * self-contained and matches the mod's config style). Feeds the System 4 / System 7 distance math.
 */
public class AnchorState {

    /**
     * First 8 chars of an id for display, null/short-safe. Anchor ids are UUIDs (36 chars) so the
     * short case is only theoretical, but harden at the sink rather than trust the id's shape.
     */
    public static String shortId(String id) {
        if (id == null || id.isEmpty()) {
            return "????????";
        }
        return id.length() >= 8 ? id.substring(0, 8) : id;
    }

    public static class PlacedAnchor {
        public double x;
        public double z;
        public double radius;
        /** Block Y of the crystal (0 for legacy entries). */
        public int y;
        /** Display name + UUID of the placing player (null for legacy/server anchors). */
        public String owner;
        public String ownerId;
        /** This anchor's OWN unique id — full UUID targets exactly one sanctuary. */
        public String id;
        /** Player-given display name (null = unnamed). Shown on the label and in anchor list. */
        public String name;
        /**
         * Game time when the fuel runs out. {@code <= 0} = exempt/eternal (admin anchors and
         * grandfathered legacy entries). Dormant anchors keep their entry but grant no safety.
         */
        public long expiry;
        /**
         * System 12: the owner's chosen repair speed (a {@link BaseRepairRules.Mode} name). Null =
         * the server default ({@code baseRepairDefaultMode}), so legacy entries need no migration.
         */
        public String repairMode;
        /**
         * Id of the Flan claim THIS anchor created (0.8.12.0). Removal only ever deletes the claim
         * with this id, so a dormant anchor can no longer delete an unrelated admin claim it sat in.
         * Null on legacy entries (removal then falls back to an exact-footprint match).
         */
        public String flanClaimId;
        /** Repair fuel spent in 24 h window {@code repairDay} (see {@code baseRepairDailyFuelHours}). */
        public long repairDay;
        public double repairSpentHours;
        /**
         * This version has seen the crystal standing. Only then does the anchor's end note leftover fuel:
         * one that lost its crystal before the update ran dry with no way to feed it.
         */
        public boolean seen;

        public PlacedAnchor() {
        }

        public PlacedAnchor(double x, double z, double radius) {
            this.x = x;
            this.z = z;
            this.radius = radius;
        }

        /** Written before anchors recorded a height and an owner. */
        public boolean isLegacy() {
            return AnchorRules.isLegacy(y, ownerId);
        }

        public boolean isExempt() {
            return AnchorFuel.isExempt(expiry);
        }

        /** Does this anchor burn fuel? Not when it is exempt, nor while the server has upkeep turned off. */
        public boolean needsFuel() {
            return !isExempt() && (Sanctuary.CONFIG == null || Sanctuary.CONFIG.anchorUpkeepEnabled);
        }

        public boolean isActive(long now) {
            return !needsFuel() || AnchorFuel.isActive(expiry, now);
        }

        /** Hours of fuel remaining ({@code Double.MAX_VALUE} if exempt). */
        public double hoursLeft(long now) {
            return AnchorFuel.hoursLeft(expiry, now);
        }
    }

    /** Server game time, refreshed by the tick loop; used to judge which anchors are active. */
    public static volatile long NOW = 0L;

    public List<PlacedAnchor> anchors = new ArrayList<>();
    public double defaultRadius = 128.0;
    /**
     * Fuel ticks (0 = dormant) that each player's removed crystals had left, by owner id, lowest
     * first. Their next crystals start with it (see {@link AnchorRules#startTicks}).
     */
    public Map<String, List<Long>> leftoverFuel = new HashMap<>();

    private static AnchorState instance;
    /** The file could not be read at start, so missing anchors are not proof that they are gone. */
    static boolean unreadable = false;
    /** The unreadable file is still in place: saving would overwrite the only copy. */
    private static boolean saveBlocked = false;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static AnchorState get() {
        if (instance == null) {
            instance = load();
        }
        return instance;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("sanctuary_anchors.json");
    }

    /** Register an anchor at this position if not already present (idempotent). */
    public void ensureRegistered(BlockPos pos) {
        ensureRegistered(pos, 0L);
    }

    /** Register an anchor with an explicit fuel expiry ({@code <= 0} = exempt/eternal). */
    public void ensureRegistered(BlockPos pos, long expiry) {
        ensureRegistered(pos, expiry, null, null);
    }

    /** Register an anchor with expiry and owner identity. */
    public void ensureRegistered(BlockPos pos, long expiry, String owner, String ownerId) {
        double px = pos.getX() + 0.5;
        double pz = pos.getZ() + 0.5;
        for (PlacedAnchor a : anchors) {
            if (near(a, px, pz)) {
                return; // already registered
            }
        }
        PlacedAnchor a = new PlacedAnchor(px, pz, defaultRadius);
        a.id = java.util.UUID.randomUUID().toString();
        a.y = pos.getY();
        a.expiry = expiry;
        a.owner = owner;
        a.ownerId = ownerId;
        a.seen = true;
        anchors.add(a);
        List<Long> leftovers = leftoverFuel.get(ownerId);
        if (a.needsFuel() && leftovers != null) {
            leftovers.removeFirst(); // the one startTicks() answered with
            if (leftovers.isEmpty()) {
                leftoverFuel.remove(ownerId);
            }
        }
        save();
        Sanctuary.LOGGER.info("[sanctuary] Sanctuary anchor formed at {},{} (radius {}, {})",
                pos.getX(), pos.getZ(), defaultRadius, expiry <= 0 ? "eternal" : "fueled");
    }

    /** Fuel ticks this player's next crystal starts with; {@link #ensureRegistered} then uses that up. */
    public long startTicks(String ownerId, double startHours) {
        return AnchorRules.startTicks(leftoverFuel.get(ownerId), startHours);
    }

    /**
     * Selector match: full UUID (36 chars) = exact anchor id or owner id; a string with {@code *}
     * = case-insensitive glob over anchor id, owner id, and owner name; otherwise = id prefix
     * (anchor or owner) or exact owner name.
     */
    public static boolean matches(PlacedAnchor a, String selector) {
        String sel = selector.toLowerCase(java.util.Locale.ROOT);
        String id = a.id == null ? "" : a.id.toLowerCase(java.util.Locale.ROOT);
        String ownerId = a.ownerId == null ? "" : a.ownerId.toLowerCase(java.util.Locale.ROOT);
        String owner = a.owner == null ? "" : a.owner.toLowerCase(java.util.Locale.ROOT);
        if (sel.indexOf('*') >= 0) {
            String regex = ("\\Q" + sel.replace("*", "\\E.*\\Q") + "\\E");
            return id.matches(regex) || ownerId.matches(regex) || owner.matches(regex);
        }
        if (sel.length() == 36) {
            return id.equals(sel) || ownerId.equals(sel);
        }
        return (!id.isEmpty() && id.startsWith(sel))
                || (!ownerId.isEmpty() && ownerId.startsWith(sel))
                || owner.equals(sel);
    }

    /** How many placed anchors this player owns. */
    public int countOwnedBy(String ownerId) {
        int n = 0;
        for (PlacedAnchor a : anchors) {
            if (ownerId.equals(a.ownerId)) {
                n++;
            }
        }
        return n;
    }

    /** Center distance to the nearest placed anchor ({@code Double.MAX_VALUE} if none). */
    public double nearestAnchorDistance(double x, double z) {
        double best = Double.MAX_VALUE;
        for (PlacedAnchor a : anchors) {
            double d = Math.hypot(x - a.x, z - a.z);
            if (d < best) {
                best = d;
            }
        }
        return best;
    }

    /**
     * The placed anchor whose own block is {@code pos} in {@code level}, or {@code null}. Anchors
     * only exist in the scaling dimension(s), and the height must match: a block that merely shares
     * the X/Z (another dimension, another Y) is not the anchor. See {@link AnchorRules#isAnchorBlock}.
     */
    public PlacedAnchor anchorAt(Level level, BlockPos pos) {
        if (Sanctuary.CONFIG == null || !Sanctuary.CONFIG.isScalingDimension(level)) {
            return null;
        }
        for (PlacedAnchor a : anchors) {
            if (AnchorRules.isAnchorBlock(a.x, a.y, a.z, a.isLegacy(), pos.getX(), pos.getY(), pos.getZ())) {
                return a;
            }
        }
        return null;
    }

    public boolean isAnchor(Level level, BlockPos pos) {
        return anchorAt(level, pos) != null;
    }

    /** Remove this anchor from the registry. World clean-up is {@link AnchorUpkeep#dissolve}'s job. */
    void unregister(PlacedAnchor anchor, long now) {
        if (anchors.remove(anchor)) {
            if (anchor.ownerId != null && anchor.seen && anchor.needsFuel()) {
                AnchorRules.remember(leftoverFuel.computeIfAbsent(anchor.ownerId, k -> new ArrayList<>()),
                        AnchorRules.leftoverTicks(anchor.expiry, now));
            }
            save();
            Sanctuary.LOGGER.info("[sanctuary] Sanctuary anchor removed at {},{}",
                    (int) Math.floor(anchor.x), (int) Math.floor(anchor.z));
        }
    }

    /** Column test, for the one-anchor-per-column rule in {@link #ensureRegistered} only. */
    private static boolean near(PlacedAnchor a, double px, double pz) {
        return Math.abs(a.x - px) < 0.51 && Math.abs(a.z - pz) < 0.51;
    }

    /**
     * System 12: the ACTIVE placed anchor whose radius covers this XZ position (nearest wins when
     * radii overlap), or {@code null}. Dormant anchors cover nothing — they can't pay for repairs.
     */
    public PlacedAnchor activeAnchorCovering(double x, double z) {
        PlacedAnchor best = null;
        double bestSq = Double.MAX_VALUE;
        long now = NOW;
        for (PlacedAnchor a : anchors) {
            if (!a.isActive(now) || !BaseRepairRules.covers(a.x, a.z, a.radius, x, z)) {
                continue;
            }
            double dx = x - a.x;
            double dz = z - a.z;
            double sq = dx * dx + dz * dz;
            if (sq < bestSq) {
                bestSq = sq;
                best = a;
            }
        }
        return best;
    }

    /** The placed anchor with this exact id, or {@code null}. */
    public PlacedAnchor byId(String id) {
        if (id == null) {
            return null;
        }
        for (PlacedAnchor a : anchors) {
            if (id.equals(a.id)) {
                return a;
            }
        }
        return null;
    }

    /** Blocks beyond the nearest ACTIVE placed anchor's safe radius; {@code Double.MAX_VALUE} if none. */
    public double blocksBeyondSafe(double x, double z) {
        double best = Double.MAX_VALUE;
        long now = NOW;
        for (PlacedAnchor a : anchors) {
            if (!a.isActive(now)) {
                continue; // dormant: grants no safety until refueled
            }
            double dx = x - a.x;
            double dz = z - a.z;
            double beyond = Math.sqrt(dx * dx + dz * dz) - a.radius;
            if (beyond < best) {
                best = beyond;
            }
        }
        return best;
    }

    private static AnchorState load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                AnchorState s = GSON.fromJson(Files.readString(p), AnchorState.class);
                if (s != null) {
                    if (s.anchors == null) {
                        s.anchors = new ArrayList<>();
                    }
                    if (s.leftoverFuel == null) {
                        s.leftoverFuel = new HashMap<>();
                    }
                    s.leftoverFuel.values().removeIf(l -> l == null || l.isEmpty() || l.contains(null));
                    // Backfill anchor ids on legacy entries so every anchor is targetable.
                    boolean dirty = false;
                    for (PlacedAnchor a : s.anchors) {
                        if (a.id == null) {
                            a.id = java.util.UUID.randomUUID().toString();
                            dirty = true;
                        }
                    }
                    if (dirty) {
                        s.save();
                    }
                    return s;
                }
                throw new IOException("the file is empty");
            }
        } catch (Exception e) {
            unreadable = true;
            Path kept = StoreIO.quarantine(path());
            saveBlocked = kept == null;
            Sanctuary.LOGGER.error("[sanctuary] Could not read the sanctuary anchors: the server runs WITHOUT them. {}",
                    kept != null ? "The damaged file was kept as " + kept + ". Stop the server, repair it or take a"
                            + " backup, and put it back as " + path().getFileName() + "."
                            : "The damaged file " + path() + " could not be moved aside, so no anchor changes are"
                            + " saved until it is repaired and the server restarted.", e);
        }
        return new AnchorState();
    }

    public void save() {
        if (saveBlocked) {
            return;
        }
        try {
            StoreIO.writeAtomic(path(), GSON.toJson(this));
        } catch (IOException e) {
            Sanctuary.LOGGER.warn("[sanctuary] Failed to save anchors", e);
        }
    }
}
