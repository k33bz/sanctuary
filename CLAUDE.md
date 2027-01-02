# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Sanctuary is a **server-side-only Fabric mod** for Minecraft 26.4.1 (Java 25). Two intertwined
economies: XP is a life force (heals, armors, shields, buys back your life) and distance is
danger (mobs scale with distance from the nearest sanctuary anchor).

Four version lines are kept at FEATURE parity (0.8.12.x on all four; `main` is 0.8.12.3 only
for the 26.4.1 port). Version numbers are allowed to diverge when a fix only applies to one
Minecraft version:

- **`main`** targets **MC 26.4.1** (run dir `run264/`) — this is the line the **live gmc101
  server runs** since 2026-12-24, and a merge to it deploys there. See the deploy notes in memory
  before merging.
- **`26.3`** targets **MC 26.3** (run dir `run263/`), kept for backports.
- **`26.2`** targets **MC 26.2** (run dir `run262/`), kept for backports.
- **`26.1`** targets **MC 26.1.2** (run dir `run/`), kept for backports; gmc101 ran it until 2026-12-24.

Port a change across the lines with `git checkout <otherbranch> -- <paths>` then
`git diff --cached HEAD` to catch API-delta clobbers. Three known 26.1↔26.2 deltas:
`GRAY_STAINED_GLASS_PANE` ↔ `STAINED_GLASS_PANE.gray()`, `getBottomCenter()` ↔
`Vec3.atBottomCenterOf()`, and team color `ChatFormatting` ↔ `Optional<TeamColor>`.
Known 26.2→26.3 deltas: `ServerPlayer.drop(stack, bool)` gained a `Prediction` argument;
`swing(hand)` needs a `SwingAnimation`; `setInvulnerable` → `setPermanentlyInvulnerable`;
`BlockState.blocksMotion()` is gone (test the collision shape); `ConfiguredFeature` folded into a
`Feature` interface (hook `PlacedFeature.place`, type id via `FEATURE_TYPE.getKey(feature.codec())`);
`EnderMan` → `Enderman`; `FarmlandBlock.turnToDirt` → instance `turnToBaseBlock`;
`ChunkGenerator.tryGenerateStructure` lost `SectionPos` and gained `Climate.Sampler`;
`VanillaRegistries.createLookup()` → `createReloadableLookup(createWorldLookup())`;
a block state in NBT/JSON uses `id`/`properties` instead of `Name`/`Properties` (a wrong key only logs
"Serialization errors" and gives air).
Known 26.3→26.4 deltas (26.4 rewrote the command system): a raw Brigadier argument type in
`Commands.argument(...)` compiles but fails when the command tree is built ("Invalid argument type"),
so use Minecraft's wrappers (`StringArgument.word()`, `DoubleArgument.doubleArg()`,
`IntegerArgument.integer()`, `LongArgument.longArg()`, with the matching `getString`/`getDouble`...);
`Commands.LEVEL_*` → `CommandPermissionLevels.LEVEL_*`; `SharedSuggestionProvider` is gone, static
`suggest(...)` helpers are on `SuggestionContext` and a provider must be a `CustomSuggestion`
(`SuggestionProviders.serverOnly((server, ctx, builder) -> ...)`), not a bare lambda; a bare lambda in
`requires(...)` is rejected too ("Unsupported predicate": use `Commands.hasPermission` or Fabric's
`PermissionPredicates`); `ChunkGenerator.tryGenerateStructure` moved to a private static
`StructureSet.tryGenerateStructure` that returns the `StructureStart` (null = no structure);
fabric-permissions-api needs 0.7.2; Loom 1.20 needs Gradle 9.9+.

**Parity does NOT extend to `data/sanctuary/worldgen/`.** Those files are namespaced copies of
vanilla worldgen, and vanilla worldgen types are version-specific, so the two lines must diverge
there and porting between lines breaks the other. Known delta: the density-function type
`minecraft:weird_scaled_sampler` exists in 26.1.2 and was REMOVED in 26.2, replaced by
`minecraft:interval_select`. Copying 26.2 worldgen onto `26.1` (or the reverse) makes registry
loading fail, which is a hard boot crash: the server cannot start with the mod installed at all.
That is exactly how 26.2 was broken between 0.8.7.x and 0.8.11.1. Run `python3
scripts/check_worldgen.py` after touching anything under that directory, and refresh from the
vanilla JSONs inside the matching Minecraft jar rather than from the other branch.

26.3 went further: the overworld settings now point at density functions Sanctuary never copied
(`overworld/final_density`, `preliminary_surface_level`, ...) and a new `material_rule` registry.
`check_worldgen.py --write` therefore copies the whole closure the gathering world's roots reach
(ids are matched against the jar, never blocks, the biome `preset` or seed names) and deletes copies
nothing reaches, because Minecraft still loads unreachable files into its registries. The server
test generates gathering-world chunks, which is the check that actually catches a bad copy.

## Commands

```sh
./gradlew build        # compile + run tests; jar lands in build/libs/ (needs JDK 25)
./gradlew test         # JUnit 5 unit tests only
./gradlew test --tests "com.k33bz.sanctuary.SurvivalLogicTest"                    # one class
./gradlew test --tests "com.k33bz.sanctuary.grave.GraveLifecycleTest.someMethod"  # one method
./gradlew runServer    # dev server on :25565 (run dir: run264/ on main, run263/ on 26.3, run262/ on 26.2, run/ on 26.1)
python3 scripts/check_deps.py   # bump dependency pins in-place (CI runs this weekly)
python3 scripts/check_worldgen.py   # sanctuary worldgen copies vs the MC jar (--write to refresh)
```

- **Never point a dev server at another branch's run dir.** A 26.2 server silently upgrades a
  26.1.2 world the moment it opens one, and that upgrade is irreversible. The run dir comes from
  `devRunDir` at the top of `build.gradle`: `run264/` on `main`, `run263/` on `26.3`, `run262/` on `26.2`, `run/` on `26.1`. That line is
  deliberately branch-specific, so a cross-branch `git checkout <otherbranch> -- build.gradle`
  clobbers it; both lines silently shared `run262/` that way until 2026-08-19. Re-check
  `devRunDir` after every port. As a backstop, `runServer` refuses to boot when the run dir's
  `.sanctuary-mcversion` marker disagrees with `minecraft_version`.
- Local gradle often can't build (the toolchain can't see the portable JDK 25) — **rely on CI**
  and verify the artifact by `headSha` before downloading a CI jar.
- MC 26.x ships **un-obfuscated**: there is no mappings dependency and no mixin refmap; use
  Mojang names directly. CI's build workflow has a `javap` diagnose step for signature hunting
  when a Minecraft API changed under us.
- **26.x renamed gamerules to snake_case** (`keep_inventory`, `advance_time`,
  `players_sleeping_percentage`); the old camelCase names throw "Incorrect argument".
- **26.x `text_display` `text:` needs an SNBT compound** (`text:{text:"",extra:[{text:"Hi",
  color:"gold",bold:1b}]}`), not a single-quoted JSON string (that renders literally). Vanilla
  signs still want plain-string components.

## Hard constraints (from SPEC.md — read it before designing features)

- **Vanilla clients must always work.** No client entrypoint, no required resource pack.
  All UI/feedback goes through vanilla attributes, effects, display entities, actionbar text,
  26.x native dialogs, sgui container GUIs, and textured player heads.
- **Only the Overworld scales** (`scalingDimensions`); Nether/End stay vanilla.
- **Every balance lever is a config knob** in `SanctuaryConfig` (GSON →
  `config/sanctuary.json`), live-tunable via `/sanctuary set <key> <value>` — never hardcode
  a tunable.
- **Admin ≠ player**: creative anchor placement is eternal/cap-free; survival placement (even
  by ops) pays upkeep and progression.
- **No teleport systems** — travel friction is deliberate (decided 2026-07-04).

## Architecture

Entry point is `Sanctuary` (the sole `ModInitializer`, registered in `fabric.mod.json`). It
loads the static `Sanctuary.CONFIG`, registers recipes/event handlers, and wires the
subsystems. Gameplay features are numbered "System N" comments that thread through
`SanctuaryConfig`, `Sanctuary`, and the mixins — grep `System 4` etc. to find all pieces of
one mechanic.

Packages under `com.k33bz.sanctuary`:

- **root** — XP vitality (regen, armor, hearts, shield, lethal save), `SanctuaryConfig`,
  `SanctuaryCommands` (`/sanctuary ...`), `MobDifficulty` (distance-scaled tiers),
  respawn/death toll (`RespawnChoice` + `RespawnLedger` — death sends you to the nearest
  sanctuary, then a native dialog offers paid bed/corpse-run upgrades; `RespawnChoice.safePlace`
  guarantees a non-suffocating landing and grants immunity while the choice dialog is open),
  `DangerClock` (world-danger ages only while players are **online** — an occupied-time clock,
  so idle/pregen no longer ages it), `StartingKit` (first-join traveller's kit), feral eggs,
  `DialogInputs`, stat boards, AFK tracking, `OrbBalls` (an XP orb above the top sprite's 2,477
  points wears an `item_display` ball that grows with it; maths in the pure `OrbBallLogic`).
- **anchor/** — sanctuary anchors: `AnchorState` (persisted to
  `config/sanctuary_anchors.json`), fuel/upkeep, cap progression via Warden kills
  (`AnchorCapRules`), the Wild Essence → Wild Membrane → Sanctuary Crystal crafting chain
  (component-aware special recipes registered before datapacks load), anchor dialogs/menus,
  `FlanIntegration` (admin claim with the anchor owner as Co-Owner, so it costs them no claim
  blocks; only the claim an anchor created is ever deleted), and **System 12 base auto-repair**
  (`BaseRepair` + pure `BaseRepairRules`: non-owner damage is journaled with NO drops and rebuilt on fuel; journal in `config/sanctuary_repairs.json`).
- **grave/** — headstones, graveyard consecration, the Gravekeeper villager + allay couriers,
  patrol/mutter/hover AI, graveyard protection and smite, `OfflineUuid`.
- **rift/** — the "gathering world" resource dimension. Access is via **ruined-portal rifts**
  (crying obsidian → the resource world; `RiftPortals`), NOT the retired `RiftAnchor`.
  `RiftSeal` blocks vanilla Nether/End portals inside the gathering world so it stays a
  dead-end resource dim. Weekly preserved-chunk reset lives in `RiftReset` / `RiftSnapshot` /
  `RiftStore` (reset is OFF by default); `Rifts` is the wiring.
  The dimension generates from `sanctuary:vanilla_overworld`, backed by ~100 namespaced copies of
  the vanilla worldgen tree under `data/sanctuary/worldgen/`. **Do not "simplify" these away by
  pointing at `minecraft:overworld`.** MC seeds each noise from its *id string*
  (`Noises` → `PositionalRandomFactory.fromHashOf`), and all dimensions share one world seed, so
  the `sanctuary:` prefix is the only thing stopping the gathering world from being a
  terrain-identical mirror of the home overworld. The cost is drift: a game bump that retires a
  density-function type is a boot crash (0.8.11.1). Run `python3 scripts/check_worldgen.py` on
  every MC bump, and verify by **generating chunks**, not just booting.
- **event/** — themed **night events** on a deterministic sha256-seeded schedule (~1-in-8
  nights): `NightEvents`, `EventDrivers`, `EventSchedule`, `NightEvent`, `NightEventStore`.
  `EventExport` writes a JSON the mcweb site reads to show the schedule.
- **siege/** — hostile-mob intelligence: door-breakers, rabid wildlife, the Restless.
- **metrics/** — NDJSON event logs (kills, graves) under `config/sanctuary_kill_logs/` etc.
  Anti-farming is *observed*, not nerfed — don't add silent punishments.
- **mixin/** — every mixin must be listed in `src/main/resources/sanctuary.mixins.json`;
  field access is opened via `sanctuary.accesswidener`. Damage mitigation and world-danger
  scaling live in `LivingEntityDamageMixin`; spawn buffs in `MobFinalizeSpawnMixin` /
  `NaturalSpawnerMixin`. XP orbs pass through the blocks in `xpPassThrough` (hoppers and glass) in two
  halves that must both hold: `BlockStateCollisionMixin` (a listed block has no collision shape
  for an orb; it is on the path of every entity collision, so keep it cheap) and
  `ExperienceOrbMixin` (the orb's own is-my-box-clear checks in `tick`). The list is resolved in
  `XpPassThrough` by the pure `XpPassRules`.

Dependencies: sgui and fabric-permissions-api are bundled via `include(...)`. Flan is
`compileOnly` and gated at runtime on `isModLoaded` in `FlanIntegration` — keep it optional.
LuckPerms nodes (`sanctuary.anchor.create/break/admin`) refine permissions when present.

**Vanilla Tweaks is internalized** (0.8.7.0 refactor): the 33-ish external VT datapacks were
cut, so `recipes`, `dragon`/`bat` drops, and `xp_bottling` are now **native code** rather than
bundled packs. `vt_packs.txt` is now **empty** and `VanillaTweaksPacks.register()` consequently
registers nothing — the class + txt are vestigial scaffolding kept only in case a pack is ever
re-added. The one datapack still bundled is `resourcepacks/crafting_tweaks/`. Don't re-introduce
`resourcepacks/vt/`.

## Testing

Tests are **pure-logic JUnit 5** — no game runtime. The convention: extract game-independent
math/state into classes with no Minecraft types (`SurvivalLogic`, `AnchorCapRules`,
`GraveLifecycle`, `OfflineUuid`, ...) and unit-test those. When adding a mechanic, put the
formula in a pure class and test it there. Watch for classes whose static init touches
`BuiltInRegistries` (e.g. `WaystoneRecord`'s CODEC) — loading them under JUnit throws
`ExceptionInInitializerError`, so keep testable logic in a Minecraft-free class.

Lesson written in blood (`docs/coe/2026-07-04-empty-graves.md`): a test that asserts structure
("a grave appears") but not the core value ("the items survive") is a blind spot that once
destroyed player inventories for 19 hours. Assert the behavior that matters, and run
`./gradlew build` before any release.

## Releases & docs

- Version is `mod_version` in `gradle.properties`; the jar is `sanctuary-<modver>+<mcver>.jar`.
  Every release bumps `mod_version` **and** adds a `CHANGELOG.md` entry (detailed,
  root-cause-style — see existing entries). Commit messages typically end with the version,
  e.g. `Fix lambda capture (0.8.6.2)`.
- Keep `main` and `26.1` at parity: ship a feature on one, port it to the other, and confirm
  **both** branches are CI-green before considering it done.
- Tagging `v*` triggers the GitHub release workflow; publishing a release pushes to Modrinth.
  The release notes, and so the Modrinth changelog, are that version's `CHANGELOG.md` entry
  (`scripts/release_notes.py`), so players read the entry as it is written.
- Docs are layered: `SPEC.md` (design intent) → `docs/MECHANICS.md` (every formula, with
  worked examples — update it when you change a formula) → per-feature docs
  (`docs/VITALITY.md`, `WILDS.md`, `ANCHORS.md`, `FERAL-EGGS.md`, `DEATH-AND-GRAVES.md`,
  `SERVER-GUIDE.md`) → `docs/coe/` (incident post-mortems).
