package com.k33bz.sanctuary.rift;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.SanctuaryConfig;
import com.k33bz.sanctuary.StoreIO;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Persistent record of every open rift, in {@code config/sanctuary_rifts.json} (same Gson +
 * config-dir pattern as {@code AnchorState}/{@code PlayerProgress}). A rift is one air block a
 * player stands in (or a green ruined-portal opening); stepping onto it teleports to its linked rift in
 * the paired dimension. An overworld rift starts UNLINKED (established by {@link RiftPortals} from a
 * ruined portal); the resource-side return rift is created already linked the first time someone crosses.
 * Saves are synchronous — rifts are created rarely (a portal is discovered now and then), not per-death.
 */
public final class RiftStore {

    /** One end of a rift. Public mutable fields for trivial Gson (de)serialization. */
    public static final class Rift {
        public String id;
        public String dim;      // this end's dimension id, e.g. "minecraft:overworld"
        public int x;
        public int y;
        public int z;
        public boolean linked;  // whether the link* fields are set
        public String linkDim;  // paired end's dimension id
        public int linkX;
        public int linkY;
        public int linkZ;
        public String owner;    // creator display name (messaging / future per-player limits)
        public String ownerId;  // creator UUID string
        public boolean portal;  // true = a crying-obsidian ruined-portal rift gateway (bigger trigger box)
        public int h;           // portal interior height (for the portal trigger box); 0 for point rifts
        public int[] membrane;  // opening cells as flattened x,y,z triples — where the green PARTICLE plane
                                // is rendered (no blocks placed); null for point rifts / legacy records

        public boolean at(String d, int bx, int by, int bz) {
            return d.equals(dim) && bx == x && by == y && bz == z;
        }
    }

    public List<Rift> rifts = new ArrayList<>();
    /** Overworld spots (x,y,z) where an op removed a rift: no portal lights near them again. To open one
     *  up again, delete its entry from the file while the server is stopped. */
    public List<int[]> closed = new ArrayList<>();
    /** Gathering-world spots (x,y,z) whose countdown display outlived its rift: an op removed the rift
     *  while that end was not loaded. {@link Rifts} takes each down once its chunk is. */
    public List<double[]> staleCountdowns = new ArrayList<>();
    /** The unreadable store file could not be set aside, so nothing may be written over it. */
    private transient boolean saveBlocked;

    // --- Phase-2 weekly-reset schedule state (see com.k33bz.sanctuary.rift.RiftReset) ---
    public long lastResetTick = -1;   // overworld game-time of the last completed reset (-1 = never)
    public int resetEpoch = 0;        // bumped once per completed reset; drives offline login-rescue
    public String resetPhase = "IDLE";// crash-resume marker: IDLE, RUNNING, or CLEARING once chunks are being wiped
    public java.util.Map<String, Integer> resetSeen = new java.util.HashMap<>(); // uuid -> epoch already handled

    // --- gathering-world seed (see RiftWorldgen.applyPendingReseed + ServerLevelSeedMixin) ---
    public long seed = 0;                 // the gathering world's own seed; 0 = follow the world seed
    public boolean reseedPending = false; // true = delete the gathering world and re-seed it at the next start
    public long reseedRequested = 0;      // the seed an operator asked for; 0 = pick a random one

    private static RiftStore instance;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static RiftStore get() {
        if (instance == null) {
            instance = load();
        }
        return instance;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("sanctuary_rifts.json");
    }

    /** The rift whose stand-in block is exactly this position in this dimension, or null. */
    public Rift riftAt(String dim, BlockPos pos) {
        for (Rift r : rifts) {
            if (r.at(dim, pos.getX(), pos.getY(), pos.getZ())) {
                return r;
            }
        }
        return null;
    }

    /** True if a rift already stands in this block (so an anchor can't stack two on one spot). */
    public boolean exists(String dim, BlockPos pos) {
        return riftAt(dim, pos) != null;
    }

    /** Create and persist a new unlinked rift at this position. Returns the record. */
    public Rift create(String dim, BlockPos pos, String owner, String ownerId) {
        Rift r = new Rift();
        r.id = UUID.randomUUID().toString();
        r.dim = dim;
        r.x = pos.getX();
        r.y = pos.getY();
        r.z = pos.getZ();
        r.linked = false;
        r.owner = owner;
        r.ownerId = ownerId;
        rifts.add(r);
        save();
        return r;
    }

    /** Link two rifts to each other (both directions) and persist. */
    public void link(Rift a, Rift b) {
        a.linked = true;
        a.linkDim = b.dim;
        a.linkX = b.x;
        a.linkY = b.y;
        a.linkZ = b.z;
        b.linked = true;
        b.linkDim = a.dim;
        b.linkX = a.x;
        b.linkY = a.y;
        b.linkZ = a.z;
        save();
    }

    private static RiftStore load() {
        Path p = path();
        try {
            if (Files.exists(p)) {
                RiftStore s = GSON.fromJson(Files.readString(p), RiftStore.class);
                if (s == null) {
                    throw new IOException("the file is empty");
                }
                if (s.rifts == null) {
                    s.rifts = new ArrayList<>();
                }
                if (s.closed == null) {
                    s.closed = new ArrayList<>();
                }
                if (s.staleCountdowns == null) {
                    s.staleCountdowns = new ArrayList<>();
                }
                if (s.resetSeen == null) {
                    s.resetSeen = new java.util.HashMap<>();
                }
                if (s.resetPhase == null) {
                    s.resetPhase = "IDLE";
                }
                s.migrateDimensionIds();
                return s;
            }
        } catch (Exception e) {
            Path kept = StoreIO.quarantine(p);
            RiftStore s = new RiftStore();
            s.saveBlocked = kept == null;
            s.resetEpoch = 1; // the record of who missed a reset is gone too: rescue each such login once
            Sanctuary.LOGGER.error("[sanctuary] {} could not be read: ALL RIFT LINKS ARE LOST until it is"
                    + " repaired and put back while the server is stopped. {}", p,
                    kept != null ? "It was kept as " + kept
                            : "It could not be renamed, so it stays in place and no rift is saved", e);
            return s;
        }
        return new RiftStore();
    }

    /**
     * Rewrite any rift end that still names a legacy gathering-world id (see
     * {@link com.k33bz.sanctuary.SanctuaryConfig#riftDimensionLegacyIds}) to the current
     * {@code riftDimension}. Pairs with the save-folder move in
     * {@link RiftWorldgen#migrateLegacyWorldFolder}: the folder carries the blocks across a rename and
     * this carries the rifts, so a rename costs nothing. Overworld ends are never touched.
     */
    private void migrateDimensionIds() {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (cfg == null || cfg.riftDimension == null
                || cfg.riftDimensionLegacyIds == null || cfg.riftDimensionLegacyIds.isEmpty()) {
            return;
        }
        int moved = 0;
        for (Rift r : rifts) {
            if (cfg.riftDimensionLegacyIds.contains(r.dim)) {
                r.dim = cfg.riftDimension;
                moved++;
            }
            if (cfg.riftDimensionLegacyIds.contains(r.linkDim)) {
                r.linkDim = cfg.riftDimension;
                moved++;
            }
        }
        if (moved > 0) {
            Sanctuary.LOGGER.warn("[sanctuary] rewrote {} rift end(s) onto the renamed gathering world {}",
                    moved, cfg.riftDimension);
            save();
        }
    }

    public void save() {
        if (saveBlocked) {
            return;
        }
        try {
            StoreIO.writeAtomic(path(), GSON.toJson(this));
        } catch (IOException e) {
            Sanctuary.LOGGER.warn("[sanctuary] Failed to save rifts", e);
        }
    }
}
