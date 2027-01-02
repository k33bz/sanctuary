package com.k33bz.sanctuary;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * GSON-backed config, written to {@code config/sanctuary.json} on first run.
 * Every balance lever lives here so the mechanics can be tuned without recompiling.
 */
public class SanctuaryConfig {

    // System 1 — passive regen
    public boolean regenEnabled = true;
    public int regenIntervalTicks = 20;       // once per second
    public float regenHealPerInterval = 2.0f; // one heart per interval (fast emergency heal, ~1 heart/sec)
    public float regenXpPerHealth = 2.0f;     // XP points drained per 1.0 health restored

    // System 2 — level-scaled damage reduction, delivered as real vanilla armor points
    // (shows as armor icons; reduction uses vanilla's armor curve).
    public boolean armorEnabled = true;
    public double armorPerLevel = 0.25;  // armor points per level
    public double armorMax = 20.0;       // cap (20 = full armor bar)

    // System 5a — bonus max-health hearts granted at level milestones.
    public boolean heartsEnabled = true;
    public List<Integer> milestones = defaultMilestones();
    public double hpPerMilestone = 2.0;  // 2.0 HP = one heart per milestone

    // System 5b — absorption "XP shield": progress past the current milestone, as a fraction of max health.
    public boolean shieldEnabled = true;
    public double shieldMaxFraction = 2.0; // clamp on the (level/milestone - 1) fraction
    // Shield only refills after this long out of combat; reduced per milestone (veterans recover faster).
    public double shieldRegenCooldownBase = 10.0;        // seconds
    public double shieldRegenCooldownPerMilestone = 1.0; // seconds off per milestone reached
    public double shieldRegenCooldownMin = 1.0;          // floor (seconds)

    // System 6 — underwater breath via the OXYGEN_BONUS attribute (air lasts ~(bonus+1)*15s).
    public boolean breathEnabled = true;
    public double oxygenPerLevel = 1.0;   // level 500 -> ~2 hours underwater
    public double oxygenMax = 1000.0;

    // Raw kill history: one NDJSON line per mob death, per-day files under
    // config/sanctuary_kill_logs/. Cheap (buffered sequential appends); ~150 bytes per kill.
    // Convertible to SQLite/pandas any time. Disable if disk is precious.
    public boolean killEventLogEnabled = true;

    // System 8 — soul retention: keep a level-scaled fraction of XP levels on death, so a
    // veteran's death is a setback instead of a total reset (vanilla zeroes everything, which
    // in this mod also strips armor/hearts/shield — a rage-quit generator). Higher level =
    // higher retained fraction, via the milestone count.
    public boolean deathKeepEnabled = true;
    public double deathKeepBase = 0.30;         // fraction kept before any milestones
    public double deathKeepPerMilestone = 0.05; // extra per milestone reached
    public double deathKeepMax = 0.80;          // ceiling

    // System 9 — respawn choice: death sends you to the nearest active sanctuary for free; a
    // dialog then offers paid upgrades (return to bed / resurrect at the death site), priced as
    // a fraction of the level you died with, times (1 + escalation). Escalation grows per death,
    // decays with time PLAYED (PLAY_TIME stat — can't be waited out offline), and resets fully
    // when a new milestone is reached. The free option never charges.
    public boolean respawnChoiceEnabled = true;
    public double respawnBedCostFraction = 0.05;
    public double respawnBackCostFraction = 0.15;
    public int respawnMinCostLevels = 1;
    public double respawnEscalationPerDeath = 0.25;     // +25% surcharge per recent death
    public double respawnEscalationDecayPer10Min = 0.01; // shed per 10 minutes played
    public int respawnOfferTimeoutSeconds = 120;

    // Mob-griefing refinements. Creepers: explosions hurt entities at full strength but only
    // player-placed doors and their threshold (mobscaling.frameRadius) blocks ever break -- the
    // landscape and world-gen structures never crater, your doorstep still can. Endermen: they
    // carry a CLONE of a block instead of removing it (worst case: a stray dirt block planted
    // somewhere). Both server-side; vanilla clients see it all natively.
    // AFK tagging: idle players (no movement or camera turn for afkMinutes) get an [AFK]
    // prefix in the tab list plus a quiet chat notice. Team-color friendly (no scoreboard
    // teams touched), unlike the VT afk pack.
    public boolean afkTagEnabled = true;
    public double afkMinutes = 5.0;

    // Sleep-progress broadcast: when overworld players get into bed, announce "<names> are resting
    // (N/R) — X more needed to pass the night" to the overworld so everyone knows how many more
    // sleepers are required (governed by the vanilla players_sleeping_percentage gamerule). Only the
    // overworld is tracked — the resource world never darkens, so its sleep can't advance the day.
    public boolean sleepBroadcastEnabled = true;

    // System 10 -- graves & graveyards. Death seals the inventory into a grave (JSON-backed,
    // despawn-proof). After graveDriftHours (real time) it drifts to the nearest sanctuary
    // graveyard (/sanctuarygraveyard set); after gravePublicHours anyone may loot it. Claiming
    // your own grave from a graveyard costs graveClaimFeeFraction of your levels; the
    // Gravekeeper NPC summons remote loot-bearing graves for graveSummonFeeFraction. Never
    // enable the bundled VT graves pack alongside this.
    public boolean gravesEnabled = true;
    public double graveDriftHours = 504.0; // 21 days; 15-30 days recommended
    public double gravePublicHours = 48.0;
    public double graveClaimFeeFraction = 0.02;
    public double graveSummonFeeFraction = 0.05;
    public int graveyardDefaultRadius = 8;
    // Death-spam guards. Unclaimed loot is never deleted: a grave over a cap moves to a keeper's hold
    // (or stays, over the cap, when no graveyard exists anywhere).
    public int graveMaxPerOwner = 8;   // a player's simultaneous unclaimed WILD graves (0 = unlimited)
    public int graveMaxTotal = 3000;   // stored graves (0 = unlimited); looted memorials are dropped first
    // WILD looted/empty memorials crumble after this many real days (0 = never); stones
    // standing in a graveyard never decay -- eviction is the cemetery's groundskeeper.
    // Unlooted graves NEVER decay -- drift, eviction-to-hold, and robbery are their only fates.
    public double graveMemorialDecayDays = 14.0;
    public int graveyardMinSize = 9;   // ritual pen minimum interior span (9x9)
    public int graveyardMaxSize = 81;  // ritual pen maximum span (81x81)
    // Real hours a player's graveyard outlives its anchor (0 = for ever). A new anchor of the same owner
    // that covers the whole pen takes it over; after that it is given up and its loot goes to the
    // nearest other keeper. Yards made by command, those from before 0.8.17 and the default keeper are never given up.
    public double graveyardOrphanHours = 24.0;

    // Grave robbing (0.8.8.0, issue #7). A NON-owner can dig up a WILD grave at night once it has
    // sat public a while, taking the buried soul (a flat XP reward) plus a fraction of the goods.
    // Desecration is lossy and risky: some stacks shatter, some come up damaged, and the disturbed
    // dead may rise and curse the robber. The headstone crumbles and the owner is notified. Never
    // robs graveyard graves (the keeper's ground stays sacrosanct), fresh graves, or your own.
    public boolean graveRobbingEnabled = true;
    public boolean graveRobNightOnly = true;         // only diggable between dusk (13000) and dawn (23000)
    public double graveRobbableAfterHours = 24.0;    // real hours since death before a wild grave is robbable (never before gravePublicHours)
    public int graveRobXpPoints = 30;                // soul XP the robber gains on a successful rob
    public double graveRobItemYieldFraction = 0.60;  // per-stack chance an item transfers (else it shatters)
    public double graveRobItemDamageFraction = 0.25; // per-yielded-stack chance a damageable item is damaged
    public double graveRobWraithChance = 0.35;       // chance the disturbed dead rise + curse the robber
    public int graveRobWraithCount = 2;              // hostiles raised when the wraith outcome fires
    public int graveRobCurseSeconds = 30;            // Wither + Weakness applied to the robber on a wraith
    public boolean graveRobMailOwner = true;         // mail the owner a rob notice (if postbox is present)

    // Headstone epitaph fuzzing (0.8.2): line 2 blurs BOTH cause and time as the grave ages, in
    // REAL days since death. <epitaphExactDays: exact cause + in-game day ("Slain by a skeleton -
    // Day 16"); <epitaphVagueDays: cause + "some weeks past"; <epitaphGenericDays: cause collapses
    // to a generic place ("Fell in the wilds, long ago"); beyond: "Lost to time".
    public double epitaphExactDays = 7.0;
    public double epitaphVagueDays = 28.0;
    public double epitaphGenericDays = 90.0;

    // Nature reclaims a grave plot (0.8.2): the ground block under a grave ages in REAL days.
    // fresh = podzol; >= graveFloraGrassDays = grass block; >= graveFloraFlowerDays = grass + a
    // flower on top. Flora is weighted (common lily-of-the-valley / oxeye daisy / white tulip),
    // with a rare wither rose (graveWitherRoseChance) that keeps its real wither hazard.
    public double graveFloraGrassDays = 3.0;
    public double graveFloraFlowerDays = 7.0;
    public double graveWitherRoseChance = 0.05;

    // Default gravekeeper (0.8.2): on server start, if no graveyard has been consecrated yet but at
    // least one sanctuary anchor exists, raise a stationary keeper at the OLDEST anchor as a
    // HOLD-ONLY yard (no physical grave plots) so there is always a reclaim/hold hub — drift,
    // clearworld, and "nearest keeper hold" always have a target. Consecrating a real graveyard
    // upgrades/relocates this default in place.
    public boolean graveDefaultKeeper = true;

    // Gravekeeper smite (0.8.3): every graveyardSmiteIntervalTicks, each keeper calls down
    // VISUAL-ONLY lightning on hostile mobs inside its yard bounds (auto/radius-0 default yards use
    // a small radius around the keeper) expanded by graveyardSmiteMargin horizontally (± a Y band),
    // then kills them with direct lightning damage. Visual-only so the wooden fence never catches
    // fire and mobs are never transformed (creeper->charged, pig->piglin, villager->witch, etc.).
    // Players, passive/neutral mobs, couriers, and the keepers themselves are never zapped. Capped
    // per sweep so a horde doesn't become a blinding storm — survivors die next sweep.
    public boolean graveyardSmiteEnabled = true;
    public int graveyardSmiteMargin = 10;
    public int graveyardSmiteIntervalTicks = 20;

    // Gravekeeper slow patrol (0.8.4): when keeperPatrol is on, the keeper drifts VERY slowly around
    // its yard (NoAI + NoGravity retained — this is our own server-side drift, not vanilla villager
    // goals) instead of standing frozen. It eases toward a wander target — preferring grave positions,
    // drifting between graves — at keeperPatrolSpeed blocks/tick (a small fraction of walk speed, so
    // it reads as a ghostly float, never brisk), keeping keeperWanderMargin blocks inside the fence so
    // it never paths outside the yard. On arriving (or after a max travel time) it hovers in place for
    // a random keeperLingerTicksMin..keeperLingerTicksMax before choosing the next target. The gentle
    // hover-bob is layered on top of the drift. Set keeperPatrol=false for the 0.8.3.3 stationary
    // hover. Movement FEEL (speed/linger) is best judged in-world — these are the tuning levers.
    public boolean keeperPatrol = true;
    public double keeperPatrolSpeed = 0.025; // blocks/tick — slow, deliberate; cap on the per-tick step
    public int keeperLingerTicksMin = 60;    // ~3s pause on reaching a target
    public int keeperLingerTicksMax = 160;   // ~8s max pause
    public double keeperWanderMargin = 2.0;  // blocks kept inside the fence (never path to the edge)

    // Gravekeeper spectral aura (0.8.4, issue #5): a faint soul/sculk shimmer around the keeper that
    // echoes the smite's surface/underground theming without touching the (Polymer-less) villager skin.
    // An OPEN-SKY keeper shows the aura AT NIGHT only; an UNDERGROUND (roofed) keeper shows it ALWAYS.
    // Emitted every keeperAuraIntervalTicks, staggered per keeper so puffs never pulse in lockstep.
    public boolean keeperAura = true;
    public int keeperAuraIntervalTicks = 15; // ~0.75s between shimmer puffs

    // Gravekeeper mutterings (0.8.5): occasionally the keeper says ONE quiet flavor line to himself as
    // he patrols, delivered ONLY to players within keeperMutterRadius (so it reads as muttering, never
    // global chat). Cadence is a per-keeper jittered interval in
    // [keeperMutterIntervalMin..keeperMutterIntervalMax] ticks (~40-90s). The backbone is a somber
    // static pool (assets/sanctuary/lang/en_us.json); lower-weight contextual lines (night/day, "so
    // many graves") and — the payoff — grave-MEMORY lines are sprinkled in. When lingering beside a
    // grave that captured death data, the keeper reveals the TRUE cause + day the weathered headstone
    // no longer shows; a grave with no captured cause yields a poignant "lost memory" line. Never the
    // same static line twice in a row. keeperMutter=false disables muttering entirely (silent).
    // keeperMutterSound plays a quiet villager ambient to the same nearby players. Tone/feel is best
    // judged in-world — flagged for a k33bz playtest.
    public boolean keeperMutter = true;
    public double keeperMutterRadius = 14.0;      // blocks; a player must be this close to hear a mutter
    public int keeperMutterIntervalMin = 800;     // ticks (~40s) — min gap between mutters, per keeper
    public int keeperMutterIntervalMax = 1800;    // ticks (~90s) — max gap between mutters, per keeper
    public boolean keeperMutterSound = true;      // quiet villager ambient sound alongside the line
    public double keeperMutterGraveWeight = 0.65; // chance to speak a grave-memory line when one is near
    public double keeperMutterContextWeight = 0.30; // chance to speak a night/day/many-graves line

    // Graveyard yard grief-protection (0.8.3.3): a consecrated yard's ENTIRE footprint is protected,
    // not just registered grave plots. ANY block inside the fence bounds, from graveyardProtectDepth
    // blocks below the floor up through graveyardProtectHeight above it, is unbreakable by everyone
    // (region-based, incl. ops) and no block may be placed or bucket emptied there — closing the gap where the bare
    // yard floor and old/unregistered graves could be dug/griefed. Harvestable flora on graves stays
    // breakable. Set graveyardYardProtect=false to disable both the break- and place-deny.
    public boolean graveyardYardProtect = true;
    public int graveyardProtectDepth = 4;   // blocks below the floor kept protected (anti-tunnel)
    public int graveyardProtectHeight = 20; // blocks above the floor (fence + headstones + airspace)

    // Dimensions where a grave/graveyard LOCKS terrain (the unbreakable plot ground + yard region).
    // Graves still FORM everywhere so a death always preserves the loot — but in a transient gathering
    // dimension (sanctuary:resource_world) that whole world exists to be mined, so a protected plot
    // there just blocks mining. Default: the home overworld only. Graves outside this list are
    // claimable by right-click but never lock the ground. Empty list = protect nowhere.
    public List<String> graveProtectDimensions = new ArrayList<>(List.of("minecraft:overworld"));

    // The Restless: once per night, an underground player carrying restlessMinInsomniaDays+
    // of sleep debt is visited by Restless Creakings spawned in the dark nearby (count grows
    // with insomnia, capped). They only move unwatched, dissolve at dawn, and never bother the
    // rested. Phantoms own the surface; these own the mines.
    public boolean restlessEnabled = true;
    public int restlessMinInsomniaDays = 2;
    public int restlessMaxCount = 3;

    public boolean creeperTerrainProtection = true;
    public boolean endermanCloneNotSteal = true;

    // System 3 — XP-funded lethal save
    public boolean lethalSaveEnabled = true;
    public float lethalSaveLevelsPerDamage = 0.5f; // levels per point of killing-hit damage
    public int lethalSaveMinLevels = 1;
    public float lethalSaveReviveHealth = 2.0f;    // ~1 heart, then regen takes over

    // System 4 — world-danger damage scaling
    public DangerScaling danger = new DangerScaling();
    public List<Anchor> anchors = defaultAnchors();

    // Dimensions where distance-based scaling (Systems 4 & 7) and anchors apply. Anchor distances
    // are Overworld x/z; in the Nether (coords are /8) or the End they'd be nonsense, so every
    // other dimension stays vanilla unless explicitly added here.
    public List<String> scalingDimensions = new ArrayList<>(List.of("minecraft:overworld"));

    // Anchor visuals + the Sanctuary Crystal economy. The crystal (a textured player head) is
    // the anchor block itself: placing one forms a sanctuary. As of 0.8.0 there is NO mob-drop
    // path for the crystal — it is obtained ONLY through the crafted-sanctuary chain (Wild Essence
    // -> Raw Wild Membrane -> temper in a lava cauldron -> Wild Membrane -> + Conduit + Dragon Egg
    // + 3 Bottle o' Enchanting + Ominous Bottle + Rabbit's Foot + Poisonous Potato -> Sanctuary
    // Crystal). Expansion is gated on conquering the frontier for the reagents.
    public boolean anchorShowLabel = true;   // floating "Sanctuary Anchor" text above the anchor
    public double anchorLabelHeight = 1.6;   // height of the label above the crystal
    // Wild Essence — the raw reagent of the crafted chain, dropped by player-attributed kills.
    // A WARDEN always yields 1 (pairs with the Warden -> anchor-cap attunement: one fight, both
    // rewards). Otherwise only the mod's TOP scaling tier ("Nightmare", tier 4) drops it, by
    // chance. Lower/unscaled mobs drop nothing. wildEssenceEnabled gates the whole crafted chain
    // (drops, both special recipes, and the lava-cauldron cook).
    public boolean wildEssenceEnabled = true;
    public double wardenEssenceChance = 1.0;       // Warden kill: guaranteed
    public double nightmareEssenceChance = 0.03;   // top tier (Nightmare / tier 4): 3%

    // Native replacements for the load-bearing Vanilla Tweaks drop packs (were opt-in datapacks that
    // could be silently disabled). dragonDropsEnabled keeps dragon eggs RENEWABLE -- the Sanctuary
    // Crystal recipe requires a dragon egg, so this ships in code, not a forgettable opt-in pack.
    public boolean dragonDropsEnabled = true;      // ender dragon drops a dragon egg + elytra each kill
    public boolean batMembranesEnabled = true;     // bats drop a phantom membrane (0-1)
    public boolean xpBottlingEnabled = true;       // right-click enchant table w/ glass bottle -> bottle 12 XP
    // Charged bottles: SNEAK + right-click the table to pour everything held into one bottle (a glass
    // bottle becomes a charged bottle, a charged one is topped up). Thrown, it gives back exactly what
    // it holds. The cap is in XP points: 30970 is level 0 to level 100. Needs xpBottlingEnabled; bottles
    // that already exist keep paying out when this is switched off.
    public boolean xpBottleChargeEnabled = true;
    public int xpBottleMaxPoints = 30970;
    // Big-orb ball: the client draws every orb the same size and stops changing its sprite at 2477
    // points, so an orb holding more (Clumps merges, a thrown charged bottle) wears a ball that grows
    // with it. scale = bigOrbBallScale x (points / bigOrbMinPoints) ^ bigOrbBallGrowth, capped at
    // bigOrbBallMaxScale. The scale is the display's, in blocks; the slime ball's sprite fills 3/4 of
    // it, and 0.4 makes it as wide as the largest vanilla orb. bigOrbBallOffsetY slides the ball from
    // where a rider sits (half a block above the orb's feet) down onto the orb's sprite. Cosmetic: the
    // orb and what it pays are untouched. Leftovers: kill @e[tag=sanctuary_orb_ball].
    public boolean bigOrbBallEnabled = true;
    public int bigOrbMinPoints = 2477;
    public double bigOrbBallScale = 0.4;
    public double bigOrbBallGrowth = 0.333;
    public double bigOrbBallMaxScale = 1.5;
    public double bigOrbBallOffsetY = -0.27;
    public String bigOrbBallItem = "minecraft:slime_ball";
    public boolean bigOrbBallGlint = true;
    // XP orbs pass through the blocks listed here as if they were air. Each entry has its own
    // switch. "blocks" and "except" take block ids ("minecraft:hopper") and block tags
    // ("#c:glass_blocks"); an entry gives its blocks minus its own "except". To let orbs through
    // another block, add it to an entry or add an entry of your own, then /sanctuary reload.
    // Shipped: hoppers (an orb that lands in the bowl sits there, out of reach of a player beside
    // it) and all glass and glass panes except tinted glass, which is left as the glass that holds
    // XP. Only orbs pass: items, mobs and players meet these blocks as before.
    public java.util.LinkedHashMap<String, XpPassGroup> xpPassThrough = defaultXpPassThrough();

    public static class XpPassGroup {
        public boolean enabled = true;
        public List<String> blocks = new ArrayList<>();
        public List<String> except = new ArrayList<>();
    }

    public static java.util.LinkedHashMap<String, XpPassGroup> defaultXpPassThrough() {
        java.util.LinkedHashMap<String, XpPassGroup> out = new java.util.LinkedHashMap<>();
        for (XpPassRules.Group shipped : XpPassRules.defaults()) {
            XpPassGroup g = new XpPassGroup();
            g.enabled = shipped.enabled();
            g.blocks = new ArrayList<>(shipped.blocks());
            g.except = new ArrayList<>(shipped.except());
            out.put(shipped.name(), g);
        }
        return out;
    }

    // The lava-cauldron temper (Raw Wild Membrane -> Wild Membrane) empties the lava cauldron back
    // to a plain cauldron, consuming the lava. Set false to keep the lava (temper is then free).
    public boolean beaconLavaConsumed = true;
    // Per-player anchor cap: everyone starts able to bind ONE sanctuary. Each raise demands a
    // Warden kill of the next tier up (any Warden -> cap 2, Feral+ -> 3, Savage+ -> 4, ... to
    // Nightmare), bounded by anchorCapMax unless an admin sets a player's cap directly
    // (/sanctuary cap set <player> <n>). Creative placement ignores the cap.
    public int anchorCapBase = 1;
    public int anchorCapMax = 3;

    // Minimum center-to-center distance between anchors (config or placed). 1.5x the 128 radius:
    // close enough to chain overlapping safe corridors, far enough to prevent stacking. Creative
    // placement bypasses (admins can build monuments wherever).
    public double anchorMinSpacing = 192.0;

    // Upkeep: player-raised sanctuaries burn fuel (real hours of server uptime). Feed the crystal
    // emeralds to extend it (right-click; sneak = whole stack; emerald block = 9 emeralds). A dry
    // anchor goes dormant (no safety, no Flan claim) until refueled. Admin/creative-placed
    // anchors are exempt, as are legacy pre-upkeep anchors.
    // Sanctuaries actually shelter: natural hostile spawns are suppressed inside active safe
    // zones (spawner blocks / eggs / commands unaffected; wanderers get the revert treatment).
    public boolean suppressHostileSpawnsInSanctuary = true;

    // A/B experiment: use the native-dialog anchor menu (vanilla 1.21.6+ Dialog system, buttons
    // pulling fuel from inventory) instead of the sgui furnace menu (cursor deposits + flame
    // gauge). Toggle live: /sanctuary toggle dialogMenu.
    public boolean anchorDialogMenu = false;

    public boolean anchorUpkeepEnabled = true;
    public double anchorStartHours = 24.0;          // charge a fresh crystal comes with (the most a re-placed one keeps)
    // Fuel rates: a block is deliberately ~6.7% MORE efficient than 9 loose emeralds
    // (9 x 2.5h = 22.5h vs 24h) — compressed vitality keeps better. One block = one day.
    public double anchorHoursPerEmerald = 2.5;
    public double anchorHoursPerEmeraldBlock = 24.0;
    public double anchorHoursPerEgg = 168.0;        // a dragon egg adds 7 days — and is the ONLY
                                                    // way to rekindle a dormant anchor
    public double anchorMaxFuelHours = 1536.0;      // 64 days banked max — exactly one stack of
                                                    // emerald blocks (one block = one day)

    // Optional Flan integration: active anchors carry an auto-created admin claim of this radius
    // around the crystal (protection for the anchor + its immediate town core). Requires Flan.
    public boolean flanIntegration = true;
    public int flanClaimRadius = 16;
    // The anchor's owner gets full rights in the anchor claim (an ownerless admin claim locked non-op
    // owners out of their own core). Off = no rights, the pre-0.8.12 behaviour. Server/admin anchors
    // have no owner and are unaffected. The key name dates from 0.8.12.0, which transferred the claim;
    // 0.8.12.1 keeps the admin claim and adds the owner to flanAnchorOwnerGroup instead, because an
    // owned claim is charged against the owner's Flan claim blocks.
    public boolean flanClaimOwnedByAnchorOwner = true;
    // Flan permission group the anchor's owner joins in the anchor claim. Co-Owner is Flan's default
    // near-full group (build, containers, edit_perms to trust friends). Config file only.
    public String flanAnchorOwnerGroup = "Co-Owner";

    // System 12 — base auto-repair. Damage that isn't the owner's doing inside an ACTIVE sanctuary
    // (explosions, mobs breaking blocks, zombie door-breaking, trampled farmland, fire) is journaled
    // instead of dropped and rebuilt later, paid for out of the anchor's fuel bank. The broken block
    // drops NOTHING (that is the anti-dupe: no "creeper my netherite wall, keep the drops, let the
    // base rebuild it"). Blocks with block entities (chests, shulkers, signs, beds) are never
    // journaled — they break exactly as vanilla, contents and all. Leaf decay and ice melt are
    // deliberately NOT repaired (they loop); `/sanctuary heal report` shows the gamerules instead.
    // Blocks broken by other players are logged (config/sanctuary_repair_logs/) but not rebuilt.
    public boolean baseRepairEnabled = true;
    public String baseRepairDefaultMode = "NORMAL";   // OFF | SLOW | NORMAL | FAST | TURBO
    // Tier = value class. Hardness ceilings for tiers 0,1,2 (above the last = tier 3); precious ids
    // are always tier 3 however soft. Cheaper tiers wait less and burn less fuel.
    public List<Double> baseRepairTierHardness = new ArrayList<>(List.of(0.6, 2.0, 5.0));
    public List<String> baseRepairPreciousBlocks = new ArrayList<>(List.of(
            "minecraft:diamond_block", "minecraft:emerald_block", "minecraft:netherite_block",
            "minecraft:gold_block", "minecraft:iron_block", "minecraft:lapis_block",
            "minecraft:ancient_debris", "minecraft:beacon", "minecraft:conduit",
            "minecraft:crying_obsidian", "minecraft:respawn_anchor", "minecraft:lodestone"));
    // Per-tier wait before rebuilding at NORMAL speed (seconds): 1 min, 5 min, 30 min, 4 h.
    public List<Double> baseRepairTierDelaySeconds = new ArrayList<>(List.of(60.0, 300.0, 1800.0, 14400.0));
    // Per-tier fuel per rebuilt block at NORMAL speed (hours). A 40-block creeper-and-mob mess of
    // stone and planks costs ~0.2 h; one netherite block costs half an hour.
    public List<Double> baseRepairTierCostHours = new ArrayList<>(List.of(0.001, 0.005, 0.05, 0.5));
    // Repairs never spend a fueled anchor below this many hours (never tip it into dormancy).
    public double baseRepairFuelReserveHours = 1.0;
    /** Most fuel (hours) one anchor may spend on repairs per 24 h; the rest waits. 0 = no limit. */
    public double baseRepairDailyFuelHours = 24.0;
    public int baseRepairMaxPerTick = 8;              // rebuilds per second, server-wide
    public int baseRepairMaxQueue = 20000;            // journal cap (oldest dropped past it)
    public boolean baseRepairLogPlayerBreaks = true;  // log non-owner block breaks in sanctuaries

    // Rift anchors (the gathering dimension). A Rift Anchor used on open ground OUTSIDE a sanctuary
    // tears a persistent rift to riftDimension; stepping on it teleports across (a return rift opens
    // on the far side the first time). Only creation is gated — you must explore into the wild — so
    // players don't strip-mine the home world. See com.k33bz.sanctuary.rift.Rifts.
    // A traveller's kit handed out once on first join (Middle-earth fare: lembas, cram,
    // honey-cakes, miruvor, ent-draught, breeches and boots). Roster: config/sanctuary_kit.json.
    public boolean startingKitEnabled = true;

    // Guide mail (needs the Postbox mod; inert without it). A welcome letter on join plus one-off tip
    // letters the first time a player does something. Each entry: id, trigger (join | crafted:<item> |
    // used:<item> | custom:<stat> | dimension:<id> | level:<n> | block:<id>, trailing * = prefix;
    // conditions joined by & must all be true; a level counts once reached), title, pages, and
    // sendIfAlreadyTrue (mail it even to a player for whom the trigger was true when first seen).
    // Players whose name matches guideMailSkipNames (trailing * = prefix) get none: bots, test accounts.
    // Record of what each player has had: config/sanctuary_guidemail.json.
    public boolean guideMailEnabled = true;
    public String guideMailFrom = "Admin";
    public List<String> guideMailSkipNames = new ArrayList<>(List.of("bf_*"));
    public List<GuideMailLogic.Letter> guideMail = GuideMailLogic.defaults();
    // Ids of the default letters this file has been offered. A default that is not listed is added to
    // guideMail once (and listed), so a letter from a newer version reaches a server whose file predates
    // it. Delete or rewrite a letter freely: it is never offered twice. Leave this list alone.
    public List<String> guideMailDefaultsOffered = new ArrayList<>(GuideMailLogic.ORIGINAL_DEFAULT_IDS);

    // Achievements: the mod's own advancements (data/sanctuary/advancement/achievements/) and the
    // rewards mailed for them through Postbox 0.1.6+ as a parcel. Each reward: advancement (any
    // advancement id, vanilla ones included), title, note, items [{id, count}]. Sender and skipped
    // names are guideMailFrom / guideMailSkipNames. Off = no code-granted achievements, no rewards.
    // Record of what each player has been sent: sanctuary_rewards.json in the world folder.
    public boolean achievementsEnabled = true;
    public List<AchievementLogic.Reward> achievementRewards = AchievementLogic.defaults();
    // Minutes a player must have played before rewards are mailed; earlier ones wait until then. Keeps
    // throwaway accounts from farming the easy ones (offline-mode servers). 0 = mail at once.
    public double achievementMinPlayMinutes = 30.0;
    // Every other advancement that is announced in chat (vanilla and datapacks; no recipes, no tab roots)
    // pays by its frame: [{id, count}] each, an empty list = that frame pays nothing. achievementNoReward
    // leaves advancement ids out (trailing * = prefix, "somepack:*" = a whole datapack); it does not
    // touch the entries in achievementRewards, which are paid instead of the frame's reward.
    public AchievementFrameRewards achievementFrameRewards = new AchievementFrameRewards();
    public List<String> achievementNoReward = new ArrayList<>();
    // More than this many frame rewards due at once (a veteran's first join, the minimum playtime
    // reached) come as one "Past Achievements" parcel instead of a letter each. 0 = always one parcel.
    public int achievementCombineAbove = 3;

    public static class AchievementFrameRewards {
        public List<AchievementLogic.Gift> task = gift("minecraft:emerald", 2);
        public List<AchievementLogic.Gift> goal = gift("minecraft:diamond", 1);
        public List<AchievementLogic.Gift> challenge = gift("minecraft:diamond", 3);

        private static List<AchievementLogic.Gift> gift(String id, int count) {
            return new ArrayList<>(List.of(new AchievementLogic.Gift(id, count)));
        }

        /** The gifts for an advancement frame by its data name; a frame without a list pays nothing. */
        public List<AchievementLogic.Gift> of(String frame) {
            return switch (frame) {
                case "task" -> task;
                case "goal" -> goal;
                case "challenge" -> challenge;
                default -> List.of();
            };
        }
    }

    public boolean riftsEnabled = true;
    public String riftDimension = "sanctuary:rssworld";
    // Dimension ids this world has been known by before. On boot, RiftWorldgen moves the matching save
    // folder to the current id and RiftStore rewrites stored rift records, so renaming riftDimension is
    // lossless rather than stranding the generated world. Keep old ids here forever; they cost nothing
    // once migrated, and dropping one turns a later rename into silent data loss.
    public List<String> riftDimensionLegacyIds = new ArrayList<>(List.of("sanctuary:resource_world"));
    // The gathering world is wiped weekly, so vanilla Nether/End portals must NOT work inside it — a working
    // gate would let a player stash items and progress OUTSIDE the reset. A frame can still be BUILT; it just
    // never lights (PortalIgnitionMixin refuses the portal shape at its single chokepoint, so hand-lighting,
    // dispensers, fire charges, lava spread and ghast fireballs are all covered). RiftSeal adds the
    // player-facing refusal, the eye-of-ender block, and a sweep for stray portal blocks.
    public boolean sealResourcePortals = true;
    // Structures in the gathering world. It is mined out and discarded weekly, so loot structures are a
    // progression leak and explorable ones are wasted generation: nothing generates by default. Exceptions
    // go in riftAllowedStructures as either a plain id ("minecraft:mineshaft") or a #tag ("#minecraft:village").
    // Strictly per-dimension: the home world is untouched. See rift.RiftWorldgen + mixin.StructureSuppressMixin.
    public boolean riftSuppressStructures = true;
    public List<String> riftAllowedStructures = new ArrayList<>();
    // Worldgen FEATURES suppressed in the gathering world, by feature-type id. Monster rooms are a feature
    // rather than a structure, so they need this list instead of riftSuppressStructures; the one entry covers
    // both the shallow and deep dungeon placements. Ores/caves/vegetation are deliberately not listed.
    public List<String> riftSuppressedFeatures = new ArrayList<>(List.of("minecraft:monster_room"));
    public int riftTravelCooldownTicks = 60;   // suppress re-teleport for ~3s after a crossing
    public double riftTriggerRadius = 0.6;      // horizontal distance to a point rift that triggers travel
    // Rift portals: a nether-portal frame containing CRYING OBSIDIAN, lit with flint & steel, fills with a
    // green membrane and becomes a resource-world gateway (plain obsidian frames stay Nether). See RiftPortals.
    public double riftPortalTriggerRadius = 1.4; // step-into distance for a green-membrane portal
    public int riftMinCrying = 2;                // crying-obsidian blocks within 2 of a player = a ruined-portal gateway
    // NOTE: kept low on purpose — real ruined portals carry only ~2-3 crying-obsidian blocks, so raising this
    // would break detection on genuine world-gen portals. Forging is instead gated by overworld-only +
    // wild-only + frame-adjacency + the caps below (see com.k33bz.sanctuary.rift.RiftPortals.checkRuined).
    public int riftMaxPerPlayer = 8;             // max rift portals one player may open (0 = unlimited)
    public int riftMaxTotal = 500;               // global rift-portal cap — bounds the store + weekly-reset pads
    // [x, y, z] of an overworld ruined portal to open as a rift at every start; empty = none. It is opened
    // whatever stands there, so it must be a spot in THIS world (0.8.17 and older had gmc101's built in).
    public int[] riftDefaultPortal = {};

    // Phase-2: weekly LIVE regeneration of sanctuary:resource_world (blocks/entities/poi) OUTSIDE a
    // small preserved pad around each rift, so bases near rifts survive and the wild refreshes. OFF
    // by default — opt in per server after a dry-run. See com.k33bz.sanctuary.rift.RiftReset.
    public boolean riftResetEnabled = false;
    public int riftResetIntervalTicks = 12_096_000;  // 7 real days * 24 * 3600 * 20 tps
    public int riftResetPadChunks = 1;               // preserved each side of a rift -> (2r+1)^2 = 3x3
    public int riftResetChunksPerTick = 128;         // CLEAR throttle (each chunk = 3 async region writes)
    public int riftResetRegionsPerTick = 64;         // ENUMERATE throttle (region-header reads per tick)
    public int riftResetWarnSeconds = 300;           // countdown broadcast before evacuation (0 = none)
    // While a reset is scheduled, each gathering-world portal carries a floating countdown to it (a text
    // display over the frame, kept by com.k33bz.sanctuary.rift.Rifts). Overworld ends never show one.
    public boolean riftResetCountdown = true;
    public int riftResetUnloadTimeoutTicks = 1200;   // 60s to reach full unload or ABORT (world untouched)
    public int riftResetFlushTimeoutTicks = 2400;    // 120s per flush wait or ABORT
    // Snapshot-restore: when true, the weekly reset RESTORES each non-pad chunk from a pristine snapshot
    // (instant-ready, no gen-lag, deterministic) instead of clearing it to regenerate from seed. Capture
    // the snapshot once, from a freshly pre-generated + untouched resource world (save-all flush, then copy
    // its region/ entities/ poi/ folders into riftSnapshotDir). Missing snapshot -> falls back to regen.
    public boolean riftResetRestoreFromSnapshot = false;
    public String riftSnapshotDir = "sanctuary_rift_snapshot"; // relative to the server game dir, or absolute

    // Night events — themed nightly events on a deterministic seeded schedule. Effects only touch the
    // wild + overworld (sanctuaries/Nether/End/rift are spared). See com.k33bz.sanctuary.event.NightEvents.
    public NightEvents nightEvents = new NightEvents();

    public static class NightEvents {
        public boolean enabled = true;
        public long seed = 0;                 // world seed, published on SERVER_STARTED so mc.kast.ro agrees
        public int scheduleVersion = 2;       // bump = intentional reshuffle of the whole future schedule
        public int nightStartTime = 13000;    // daytime tick where the night window opens
        public int firstEventDay = 3;         // fresh-world grace: earlier days are always ordinary
        public boolean noRepeat = true;       // event(d) != event(d-1)
        public int exportUpcomingDays = 14;
        public int exportRefreshTicks = 200;
        // A player is "underground" for cave events when this many blocks below the surface heightmap.
        public int undergroundDepth = 6;
        public Ordinary ordinary = new Ordinary();
        // Surface events
        public BloodMoon blood_moon = new BloodMoon();
        public Hunt the_hunt = new Hunt();
        public Meteor meteor_shower = new Meteor();
        public Still still_night = new Still();
        // Underground events (fire only for players below the surface, out in the wild)
        public BadAir bad_air = new BadAir();
        public Swarm the_swarm = new Swarm();
        public Tremors tremors = new Tremors();
        public Gloom the_gloom = new Gloom();
        public DeepRiches deep_riches = new DeepRiches();

        // Ordinary strongly dominates so a special night is ~1 in 8 (events sum 20 vs ordinary 140 = 12.5%).
        public static class Ordinary { public boolean enabled = true; public int weight = 140; }
        public static class BloodMoon { public boolean enabled = true; public int weight = 2;
            public double powerFactor = 1.6; public int extraPerPlayer = 3; public int spawnIntervalTicks = 200;
            public int spawnRadiusMin = 24; public int spawnRadiusMax = 44;
            // Per-player LOCAL hostile ceiling (within 48 blocks): stop adding wild spawns once this many
            // hostiles already crowd the player. Kept at/under the vanilla local monster budget (~70).
            public int maxNearbyHostiles = 32; }
        public static class Hunt { public boolean enabled = true; public int weight = 2;
            public double followRangeMult = 3.0; public boolean doorBreak = true;
            public int retargetIntervalTicks = 40; public double retargetRange = 48.0; }
        public static class Meteor { public boolean enabled = true; public int weight = 2;
            public int intervalTicks = 120; public int perInterval = 2; public int radiusMin = 8;
            public int radiusMax = 40; public int warnTicks = 25; public int startHeight = 90;
            public float power = 2.0f; public boolean blockDamage = false; }
        public static class Still { public boolean enabled = true; public int weight = 3;
            public double spawnCut = 0.6; public int boonSeconds = 3; public int boonAmplifier = 0; }
        // Bad Air: deep wild players suffocate unless they carry Water Breathing (or Conduit Power). No
        // water is placed — foul air is modeled as drown-type damage + a choking Nausea, gated on the potion.
        public static class BadAir { public boolean enabled = true; public int weight = 2;
            // Toxic damage every intervalTicks (spaced wider than the ~10-tick invuln window so it lands
            // reliably) + a choking Nausea. Warded by Water Breathing. ~2 HP/s by default = ~10s to kill.
            public float damage = 2.0f; public int intervalTicks = 20; public boolean nausea = true; }
        // The Swarm: extra weighted cave-mob spawns around deep wild players.
        public static class Swarm { public boolean enabled = true; public int weight = 2;
            public int extraPerPlayer = 3; public int spawnIntervalTicks = 180; public int maxNearbyHostiles = 24; }
        // Tremors: interval rumbles — brief Blindness/Nausea + a small chance of falling-debris damage.
        public static class Tremors { public boolean enabled = true; public int weight = 2;
            public int intervalTicks = 140; public int blindnessTicks = 40;
            public float debrisDamage = 3.0f; public double debrisChance = 0.35; }
        // The Gloom: continuous Darkness underground + fewer-but-tougher extra spawns.
        public static class Gloom { public boolean enabled = true; public int weight = 2;
            public double powerFactor = 1.5; public int extraPerPlayer = 2; public int spawnIntervalTicks = 240;
            public int maxNearbyHostiles = 20; public boolean darkness = true; }
        // Deep Riches: a mining boon — Haste + Night Vision for deep wild diggers.
        public static class DeepRiches { public boolean enabled = true; public int weight = 3;
            public int hasteAmplifier = 1; public boolean nightVision = true; public int boonSeconds = 6; }
    }

    // System 7 — spawn-based wild-mob difficulty: hostiles are buffed by their distance from the
    // nearest anchor when they spawn (baked into their attributes), with tiered names + particles.
    public MobScaling mobScaling = new MobScaling();

    public static class MobScaling {
        // Linear "frontier" curve (see SPEC): +1x damage per 1000 blocks beyond a safe zone. The ≤~8k
        // zone stays balanced (under the caps); separate caps let the DEEP wildlands become a true death
        // zone (one-shots) without making mobs absurdly spongy or uncontrollably fast.
        public boolean enabled = true;
        public double healthPerBlock = 0.0015;
        public double damagePerBlock = 0.001;    // +1x damage per 1000 blocks
        // Damage/XP curve shape: 1.0 = linear; >1 ramps the deep wildlands superlinearly
        // (1.5 at 4000 blocks: 1+4^1.5 = 9x instead of 5x). Health/speed stay linear.
        public double damageCurveExponent = 1.0;
        // Fuzzy zone edges: each spawn's effective distance is jittered by a gaussian with this
        // sigma (fraction of distance). Near a tier boundary mobs can roll a tier up or down.
        public double edgeFuzz = 0.12;
        public double speedPerBlock = 0.00003;   // gentle
        public double healthMaxMultiplier = 12.0;
        public double damageMaxMultiplier = 60.0; // deep wildlands one-shot fresh AND geared players
        public double speedMaxMultiplier = 1.4;   // fast + menacing but still controllable
        // Arrows, fireballs, potions, fangs and blasts do not read a mob's attack attribute, so its
        // damage bonus is applied to them on hit. This scales that bonus: 1 = same as melee, 0 = vanilla.
        public double indirectDamageFactor = 1.0;
        public double xpPerBlock = 0.0015;        // deeper mobs drop more XP (risk/reward)
        public double xpMaxMultiplier = 20.0;
        public double particleRange = 48.0;       // emit threat particles within this range of a player

        // Hunters: deep mobs notice and track players from farther away (FOLLOW_RANGE multiplier).
        public double followPerBlock = 0.0001;    // +1x notice range per 10k blocks
        public double followMaxMultiplier = 3.0;
        // Door-breakers: zombies spawning past the start distance roll a chance to break wooden
        // doors on ANY difficulty (vanilla only allows this on Hard). Needs mobGriefing=true.
        public double doorBreakStartBlocks = 1000.0;
        public double doorBreakChancePerBlock = 0.00015; // +15% per 1000 blocks past start (100% ~7.6k)

        // Actionbar message when a player crosses a threat-zone boundary (safe <-> wild, tier ups/downs),
        // rate-limited so bouncing on a boundary doesn't spam.
        public boolean boundaryMessages = true;
        public double boundaryMessageCooldownSeconds = 10.0;
        // Skull scale calibration: player levels that offset one +1x of zone damage. At this
        // default a level-25 player entering a 2.5x zone reads ~3/5 skulls (an even fight).
        public double skullLevelsPerMultiplier = 15.0;

        // Anti-farming: a buffed wild mob that ends up inside a sanctuary safe zone (dragged,
        // nametagged, or wandered in) reverts to vanilla strength — and its scaled XP reverts
        // with it, so hauling Nightmare mobs home isn't an XP printer. A player-given name tag
        // survives the revert; only the mod's tier name is cleared.
        public boolean revertInSanctuary = true;

        // Rabid wildlife: in Savage+ zones (tier 2+), animals roll this chance, once each, to turn
        // rabid — buffed like monsters and hunting players. Tamed animals and babies are exempt. Damage
        // is rabidBaseDamage scaled by the zone's damage multiplier (animals have no attack
        // attribute of their own).
        public boolean rabidEnabled = true;
        public double rabidChance = 0.25;
        public double rabidBaseDamage = 2.0;

        // Feral eggs: an egg appearing within a block of a living feral (rabid) hen becomes a
        // Feral Egg carrying her tier (name color) and her bloodline's star quality (0-5 stars in
        // the name; wild-turned hens lay 0-star). Hatch odds come from the star table in
        // SurvivalLogic.feralEggHatchOutcome — most eggs hatch a plain chick; stars shift the
        // odds toward the bloodline tier and, rarely, one above it. Destined chicks carry hidden
        // destiny + generation tags (never shown on the bird), turn rabid at adulthood, and lay
        // eggs one star deeper (cap 5). Sanctuaries pacify a destined bird while inside; the
        // bloodline survives and the wilds wake it again.
        public boolean feralEggsEnabled = true;
        // RESERVED, not wired yet: vanilla's egg->chick odds (1/8, quad 1/32) are untouched and
        // changing this value currently has no effect. It exists so worlds already carry the
        // setting the day feral eggs earn their own hatch odds as a balance lever.
        public double eggChickChance = 0.125;

        // Frame smashing: door-breaker zombies that can't path to their target may smash a few
        // soft blocks around a PLAYER-PLACED wooden door (never world-generated structures).
        public boolean frameSmashEnabled = true;
        public int frameRadius = 1;             // blocks around the door that are at risk
        public double frameSearchRange = 4.0;   // mob must be this close to a tracked door to start
        public double frameMaxHardness = 2.0;   // only blocks this soft break (planks=2.0, obsidian never)
        public int frameSmashTimeTicks = 160;   // ~8s of pounding per block
    }

    public static class DangerScaling implements SurvivalLogic.DangerParams {
        public boolean enabled = true;
        public float difficultyWeight = 0.15f; // per difficulty id (peaceful=0 .. hard=3)
        // Per in-game day the world has survived. Keep this SMALL: an always-on server burns ~72
        // in-game days per real day, so 0.02 hit the 4x cap in ~2.5 real days — everywhere, spawn
        // included. 0.0005 is a months-scale slow burn (~+1x per month of server uptime).
        public double perDayWeight = 0.0005;
        // Per block beyond the nearest safe radius. Default 0: mob attributes (System 7) already
        // scale with distance, and this multiplied ON TOP of them (~24x at 5k instead of 6x).
        // Left as a knob for deliberate double-dipping experiments later.
        public double perBlockWeight = 0.0;
        public float maxMultiplier = 4.0f;

        @Override
        public float difficultyWeight() {
            return difficultyWeight;
        }

        @Override
        public double perDayWeight() {
            return perDayWeight;
        }

        @Override
        public double perBlockWeight() {
            return perBlockWeight;
        }

        @Override
        public float maxMultiplier() {
            return maxMultiplier;
        }

    }

    public static class Anchor {
        public double x;
        public double z;
        public double safeRadius;

        public Anchor() {
        }

        public Anchor(double x, double z, double safeRadius) {
            this.x = x;
            this.z = z;
            this.safeRadius = safeRadius;
        }
    }

    private static List<Anchor> defaultAnchors() {
        List<Anchor> list = new ArrayList<>();
        list.add(new Anchor(0, 0, 128)); // spawn is the default safe zone
        return list;
    }

    private static List<Integer> defaultMilestones() {
        return new ArrayList<>(List.of(10, 25, 50, 100, 250, 500, 1000, 2500, 5000));
    }

    /** Milestones as an ascending int[] (nulls dropped, sorted) for the pure-logic helpers. */
    public int[] milestonesArray() {
        if (milestones == null || milestones.isEmpty()) {
            return new int[0];
        }
        return milestones.stream()
                .filter(java.util.Objects::nonNull)
                .sorted()
                .mapToInt(Integer::intValue)
                .toArray();
    }

    /** Whether distance-based scaling + anchors apply in this dimension (default: Overworld only). */
    public boolean isScalingDimension(net.minecraft.world.level.Level level) {
        return scalingDimensions != null
                && scalingDimensions.contains(level.dimension().identifier().toString());
    }

    /** Blocks the player is beyond the nearest anchor's safe radius (0 if inside any safe zone). */
    public double blocksBeyondSafe(double px, double pz) {
        if (anchors == null || anchors.isEmpty()) {
            return 0.0;
        }
        double best = Double.MAX_VALUE;
        for (Anchor a : anchors) {
            double dx = px - a.x;
            double dz = pz - a.z;
            double beyond = Math.sqrt(dx * dx + dz * dz) - a.safeRadius;
            if (beyond < best) {
                best = beyond;
            }
        }
        return Math.max(0.0, best);
    }

    // --- persistence ---

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("sanctuary.json");
    }

    /** Persist the current values to the standard config path. */
    public void save() {
        save(path());
    }

    /** The admin's file on disk could not be read: the next save must set it aside, not replace it. */
    private static boolean fileUnreadable = false;

    /** At boot: the config on disk, or the defaults if there is none or it cannot be read. */
    public static SanctuaryConfig load() {
        return load(path());
    }

    static SanctuaryConfig load(Path path) {
        try {
            return read(path);
        } catch (IOException | RuntimeException e) {
            Sanctuary.LOGGER.error("[sanctuary] {} could not be read; starting on DEFAULT settings, with "
                    + "achievement rewards off", path, e);
        }
        SanctuaryConfig cfg = new SanctuaryConfig();
        // Mailed rewards cannot be taken back, and the unreadable file may have switched them off.
        // Nothing is recorded meanwhile, so whatever is due is paid once the admin's file is back.
        cfg.achievementRewards = new ArrayList<>();
        cfg.achievementFrameRewards.task = new ArrayList<>();
        cfg.achievementFrameRewards.goal = new ArrayList<>();
        cfg.achievementFrameRewards.challenge = new ArrayList<>();
        cfg.save(path);
        return cfg;
    }

    /** The config on disk (defaults, written out, if there is none). Throws if the file cannot be read. */
    public static SanctuaryConfig read(Path path) throws IOException {
        SanctuaryConfig cfg = new SanctuaryConfig();
        if (Files.exists(path)) {
            try {
                cfg = parse(Files.readString(path));
            } catch (IOException | RuntimeException e) {
                fileUnreadable = true;
                throw e;
            }
        }
        fileUnreadable = false;
        String rift = com.k33bz.sanctuary.rift.RiftRenamePlan.upgradeConfiguredId(
                cfg.riftDimension, cfg.riftDimensionLegacyIds, new SanctuaryConfig().riftDimension);
        if (rift != null && !rift.equals(cfg.riftDimension)) {
            Sanctuary.LOGGER.warn("[sanctuary] riftDimension {} is a legacy id; using {} so the"
                    + " gathering world's folder migrates", cfg.riftDimension, rift);
            cfg.riftDimension = rift;
        }
        int letters = GuideMailLogic.offerNewDefaults(cfg.guideMail, cfg.guideMailDefaultsOffered,
                GuideMailLogic.defaults());
        if (letters > 0) {
            Sanctuary.LOGGER.info("[sanctuary] guide mail: added {} new default letter(s) to {}", letters, path);
        }
        cfg.save(path); // re-write so newly added keys appear with defaults
        return cfg;
    }

    /** Throws on broken or empty JSON. Anything the file sets to null gets its default. */
    static SanctuaryConfig parse(String json) {
        SanctuaryConfig cfg = GSON.fromJson(json, SanctuaryConfig.class);
        if (cfg == null) {
            throw new com.google.gson.JsonSyntaxException("the file is empty");
        }
        fillNulls(cfg, new SanctuaryConfig());
        GSON.toJson(cfg); // throws on Infinity and NaN, which Gson reads but cannot write back
        return cfg;
    }

    private static void fillNulls(Object target, Object defaults) {
        try {
            for (java.lang.reflect.Field f : target.getClass().getFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Object value = f.get(target);
                if (value == null) {
                    f.set(target, f.get(defaults));
                } else if (value instanceof List<?> list) {
                    list.removeIf(java.util.Objects::isNull); // Gson reads a trailing comma as a null entry
                } else if (value.getClass().getName().startsWith(SanctuaryConfig.class.getName() + "$")) {
                    fillNulls(value, f.get(defaults)); // a section: danger, mobScaling, nightEvents.*
                }
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    public void save(Path path) {
        try {
            if (fileUnreadable) {
                Path kept = StoreIO.quarantine(path);
                if (kept == null && Files.exists(path)) {
                    Sanctuary.LOGGER.error("[sanctuary] {} is unreadable and could not be set aside;"
                            + " config NOT saved", path);
                    return;
                }
                fileUnreadable = false;
                if (kept != null) {
                    Sanctuary.LOGGER.warn("[sanctuary] The unreadable config was kept as {}; fix it, copy it back"
                            + " to {} and run /sanctuary reload", kept, path);
                }
            }
            StoreIO.writeAtomic(path, GSON.toJson(this));
        } catch (IOException e) {
            Sanctuary.LOGGER.warn("[sanctuary] Failed to write config", e);
        }
    }
}
