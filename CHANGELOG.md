## 0.8.12.3 (Minecraft 26.4.1 port, `main` only)

**`main` moves to Minecraft 26.4.1; 26.3 continues on a new `26.3` branch.** No gameplay change. Built
against loader 0.20.1, fabric-api 0.170.0+26.4.1, sgui 2.3.0+26.4, fabric-permissions-api 0.7.2, with
Loom 1.20 on Gradle 9.9.4.

- **Commands follow the 26.4 command rewrite.** 26.4 serialises the command tree with its own argument
  types: a raw Brigadier `StringArgumentType`/`DoubleArgumentType`/... still compiles but the server fails
  while building the tree ("Invalid argument type"). All arguments now use Minecraft's wrappers
  (`StringArgument`, `DoubleArgument`, `IntegerArgument`, `LongArgument`), the op level comes from
  `CommandPermissionLevels`, and the tab-completion providers are server-only custom suggestions.
- **Structure suppression in the gathering world moved seams.** `ChunkGenerator.tryGenerateStructure` no
  longer exists; per-structure generation is now the static `StructureSet.tryGenerateStructure`, which
  returns the `StructureStart` (null when nothing generates). `StructureSetSuppressMixin` injects there;
  `StructureSuppressMixin` keeps only the `findNearestMapStructure` hang fix. With `required` mixins the
  old target was a hard boot crash on 26.4.1.
- **Worldgen copies refreshed from the 26.4.1 jar** (`scripts/check_worldgen.py --write`): 10 files
  drifted and 3 are new (26.4 adds ice caves: `material_rule/overworld/biome_surface/ice_caves`,
  `material_rule/overworld/ice_cave_bands`, `noise/ice_cave_gradient`). 116 copies, none dangling.
- CI: `26.3` joins the release lines (mirror, badges, parity check).
- Verified on 26.4.1: 199 unit tests; real-server test 17/17 (boot, base repair, the Drowned crash fix,
  gathering-world chunk generation, heal report, no mixin/tick/entrypoint errors). Flan has no 26.4.1
  build, so that integration was not exercised.

## 0.8.24.0

**XP orbs pass through hoppers and glass.**

An orb that landed on a hopper dropped into its bowl and stayed there. Hoppers take items only, and the
bowl's rim stands 5/16 of a block above the orb's feet: an orb cannot step up, and the pull toward a
player beside it is weaker than gravity. Over a farm with a hopper floor the XP sat in the bowls, out of
reach from beside or below. Glass did the same from the side: an orb behind it pressed against the pane.

The blocks in the new `xpPassThrough` config section have no collision shape for an XP orb. Two entries
ship, each with its own switch:

- **`hopper`** (live toggle `xpPassThrough.hopper`): the orb falls through to whatever is under the
  hopper. Over a chest it comes to rest on the chest, inside the hopper, and leaves sideways toward a
  player within 8 blocks.
- **`glass`** (live toggle `xpPassThrough.glass`): glass, stained glass and their panes. **Not tinted
  glass**, which is left as the glass that holds XP. An orb flies through a glass wall to a player within
  8 blocks, and falls through a glass floor.

```json
"xpPassThrough": {
  "hopper": { "enabled": true, "blocks": ["minecraft:hopper"], "except": [] },
  "glass": { "enabled": true, "blocks": ["#c:glass_blocks", "#c:glass_panes"], "except": ["minecraft:tinted_glass"] }
}
```

- **More blocks are a file edit.** `blocks` and `except` take block ids and block tags (`#` first). Add a
  block to an entry, or add an entry of your own, then `/sanctuary reload`. An id or tag that cannot be
  used is named in the log and skipped. An existing `sanctuary.json` gains the section as shipped.
- **Only orbs pass.** Items are still collected by a hopper, players and mobs still stand on hoppers and
  glass, and a hopper minecart stops an orb as before.
- **Two places had to agree.** Every entity collision asks a block state for its shape and says who is
  asking; for an orb and a listed block the answer is now "nothing". The orb also asks twice a tick
  whether its box is clear of blocks, without saying who is asking. Overlapping a block it gets no gravity
  and is pushed out sideways or up, so with the first change alone an orb would hang inside a hopper.
  When vanilla answers "not clear", the question is now asked again for the orb itself. Vanilla's "clear"
  is never changed.
- **An orb already resting on a listed block drops through** when its entry is switched on: collision is
  worked out every tick.
- **What a client draws.** The client moves orbs itself between the server's position updates (one a
  second) and still treats these blocks as solid, so an orb can be drawn pausing on one before it shows
  on the other side. Not seen in a real client: the checks below run on the server and through a bot.
- **Checked on a real server.** `scripts/server_test.py` drops orbs onto a hopper, glass, a stained pane
  and tinted glass, drops an item onto the hopper and flips a switch. A bot run on Minecraft 26.4.1 passes 27 of 27 checks (orbs fall through a hopper, glass and a stained pane; a player beside a hopper on a chest and one behind a glass wall collect theirs; tinted glass and an unlisted block hold; items and players meet the blocks as before; each switch turned off gives vanilla, and turned on again lets a resting orb through; a block added to the file passes after a reload), and 28 of 28 beside Lithium 0.27.1, Clumps 26.4.1.1, ServerCore 1.6.2 and FerriteCore 9.0.0, which gmc101 runs.

## 0.8.23.0

**A big XP orb looks big: it wears a ball that grows with what it holds.**

The client draws every orb in the same 0.3-block square and only swaps between eleven sprites, the last
from 2,477 points up. Clumps merges orbs into one and a thrown Charged Bottle leaves up to 30,970 points,
and such an orb looked exactly like one of 2,477. Nothing server-side can make the orb itself larger: the
renderer takes no size, and orbs have no `scale` attribute.

An orb holding `bigOrbMinPoints` (2,477) or more now carries an `item_display` as a passenger: a slime
ball with the enchantment glint, camera-facing, full bright. Its scale is
`bigOrbBallScale × (points / bigOrbMinPoints) ^ bigOrbBallGrowth`, capped at `bigOrbBallMaxScale`:
as wide as the largest vanilla orb at 2,477 points, 2.3 times that for a full Charged Bottle, so the
ball's volume follows the points. Cosmetic only: the orb, what it pays and how it merges are untouched.

- **It rides the orb.** The server sends an orb's position once a second and the client moves it in
  between, so a display teleported to the server's position would drift off the orb the player sees. A
  passenger is moved by the client with the orb it draws, and costs no packets.
- **A merge is seen as the ball swelling.** The orb's points are looked at every 5 ticks and the ball
  is resized over 10. A merge removes one of the two orbs, usually the older one, the one wearing the
  ball: an orb looks for others on its first tick. On the first test run that ball vanished and a new
  one appeared a moment later on the other orb. The ball is now handed to the orb that absorbed the
  other, and swells there.
- **No ball outlives its orb.** Collected, expired, killed or merged away: the ball goes in the same tick.
  A ball is saved with its orb and comes back with it after a restart. One found without an orb is
  removed. Only if the mod is taken out while balls exist do they stay: `kill @e[tag=sanctuary_orb_ball]`.
- **Points are counted both ways.** Clumps folds a merge into the orb's value. Vanilla keeps equal orbs
  in one entity as value × count, so without Clumps the count is multiplied in (`count` is opened in the
  access widener). Vanilla merges few orbs, so without Clumps a broken full bottle leaves a dozen
  2,477-point orbs, each with its own small ball.
- **The ball sits on the orb's sprite only approximately.** A rider sits half a block above the orb's
  feet and the sprite is lower, so the ball is slid down by `bigOrbBallOffsetY` (−0.27). That offset
  turns with the camera: centred from about 30° above, up to 0.06 blocks off between level and 45°.
- **Knobs.** `/sanctuary toggle bigOrbBall`, `/sanctuary toggle bigOrbBall.glint`, and
  `/sanctuary set bigOrbBall.minPoints | .scale | .growth | .maxScale | .offsetY`; size and offset changes
  redraw the balls already out. The item is `bigOrbBallItem` in the file; an id the game does not have
  draws the slime ball. Formula and size table: `docs/MECHANICS.md` §7.3.
- Verified on 26.4.1: 369 unit tests (12 new: sizes, points, knob mistakes, and the two commands read
  back through Minecraft's own NBT parser). On a real server with a bot, 43/43 with the Clumps build
  gmc101 runs and 39/39 without it: no ball at 2,476 points and one at 2,477; the bot is sent the
  display and told it rides the orb; a merge hands the same ball over and it swells, never gone and
  never two; a thrown 30,970-point bottle leaves one orb with a ball at 0.92; the orb still pays in
  full; no ball left after collection, expiry or a kill; the pair survives a restart; the Nether; every
  knob. `scripts/server_test.py`, which gains four checks for the ball: 36/36. How it looks in a real
  client was not seen: the bot has no renderer.

## 0.8.22.1

**A milestone heart arrives filled.** Reaching level 10, 25, 50 and so on raises maximum health by one heart.
That heart came empty, so regen healed it within a second and charged 4 XP. Anyone who had crossed the
milestone by less than that, mining coal for instance, fell back a level, lost the heart and started over,
which looked like a level cap at 9. The bonus health is now granted together with the heart, at no XP cost.
Healing real damage costs what it did, and can still take a player back below a milestone.

## 0.8.22.0

**Players are told how to bottle XP: a new guide letter.** Needs Postbox, like all guide mail.

0.8.21.0 added Charged Bottles but nothing in the game said so, and the gesture (sneak and right-click an
enchanting table with a glass bottle) is not one a player finds by accident. A letter, **Bottling Your
XP**, is now mailed once a player has **reached level 10 and crafted a brewing stand**: XP worth saving,
and glass bottles to hand. Four short pages: a right-click turns 12 XP into a plain bottle; sneak and
right-click puts all your XP into one Charged Bottle, up to 100 levels' worth; do it again with that
bottle to add more; throw it to get the XP back, after Mending; a bottle in a chest keeps that XP safe
through a death.

- **A letter can wait for more than one thing.** A trigger may join conditions with `&` and is true when
  all of them are, in any order: `level:10 & crafted:minecraft:brewing_stand`. Only the statistic,
  dimension and level triggers can be joined; `join` and `block:` are moments, not conditions, and a
  letter that joins one to anything is ignored.
- **New trigger `level:<n>`, and it is a milestone.** Levels are spent, bottled and lost on death, so a
  plain "is at level 10" would take the letter away from a player who enchanted before making the stand.
  The level a player has stood at is remembered (`reached` in `config/sanctuary_guidemail.json`): level
  10 counts once reached, however far the player falls back. It is recorded at the moment the level is
  reached (`PlayerLevelMixin`, on `ServerPlayer.giveExperienceLevels` and `setExperienceLevels`), not by
  the five-second sweep: on a test server a player put at exactly level 10 was back at 9 within a second,
  because XP healing filled the heart that level 10 adds, and a once-a-second look never saw the 10.
- **Players who already qualify are mailed too.** A statistic trigger that is already true when a player
  is first seen is normally recorded without mailing, so a veteran gets no tip for something done months
  ago. Bottling is new to everyone, so a letter can now set `sendIfAlreadyTrue`, and this one does: a
  player at level 10 or more who has crafted a brewing stand gets it at their next join. A player who
  was at level 10 only in the past is not known to have been: they get it the next time they are there.
- **New default letters now reach a server that already has a config.** `config/sanctuary.json` keeps its
  own copy of `guideMail`, so until now a letter added by an update existed only on servers installed
  after it. The new key `guideMailDefaultsOffered` lists the default letters a file has been offered; a
  default that is not listed is appended to `guideMail` once, at boot or `/sanctuary reload`, and the file
  is written back. A file from before this version counts as offered the five first letters, so it gains
  this one and nothing else. Letters an admin rewrote are untouched, a letter an admin deleted is never
  added again, and an emptied `guideMail` stays empty.
- **The text describes the defaults.** Edit the letter if `xpBottleMaxPoints` is changed; delete it if
  bottling or charging is switched off.
- Verified on 26.4.1: 355 unit tests, 17 of them new (joined triggers and what cannot be joined; the level
  milestone through a fall-back, in both orders; who is mailed at join; a config from before the letter
  gains it once, on disk, and never twice). On a real server with Postbox 0.2.0 and bots, 26 of 26 checks:
  level 10 alone mailed nothing; a bot that fell back to level 3 and then crafted a brewing stand at a
  crafting table got the letter, once; a bot that already qualified was mailed at its next join, while an
  unflagged letter was only recorded; a stand at level 9 mailed nothing and level 10 did. The same run
  drove the gesture the letter describes with a survival bot, which 0.8.21.0 had left untested: sneak and
  right-click charged one bottle with everything held, a use-item packet sent straight after did not
  throw it, a second sneak-click topped it up, and a throw gave the XP back.

## 0.8.21.0

**A Bottle o' Enchanting can hold up to 100 levels.** Vanilla clients.

Sneak and right-click an enchanting table with a glass bottle and everything you hold goes into one
**Charged Bottle o' Enchanting**. Do it again with that bottle in hand to top it up. Throw it and it gives
back exactly what it holds. Without sneaking nothing changes: a glass bottle still becomes a plain bottle
for 12 points. (Sneaking used to do the same as not sneaking.)

- **The cap is in XP points, not levels.** `xpBottleMaxPoints` defaults to 30,970, the cost of levels 0 to
  100. A level costs more the higher it is, so "100 levels" taken from level 400 would be a far larger
  number; points mean the same for everyone. The tooltip shows the points and the level they buy from
  nothing.
- **It pays out as ordinary orbs**, from a hand or from a dispenser, so Mending repairs first and whoever
  stands there collects. A full bottle is about 16 orbs.
- **A charged bottle is a bank that death does not tax.** Soul retention keeps a share of the levels a
  player dies with; XP in a bottle in an ender chest is untouched. `xpBottleChargeEnabled=false` switches
  charging off, and bottles that already exist keep paying out.
- **Charged bottles do not stack, and the Sanctuary Crystal recipe refuses one.** It takes three plain
  bottles and would otherwise have eaten up to 100 levels as a reagent.
- **A sneak-use at the table cannot throw the bottle.** A vanilla client predicts a sneak-use as "the block
  ignored it" and sends a plain use-item right behind it, which would have thrown the bottle the moment it
  was filled. For a quarter of a second after the gesture that throw is refused and the inventory re-sent.
- The bottle is an `experience_bottle` with a `sanctuary_xp` custom-data tag. The name and tooltip are
  decoration, and an anvil rename changes nothing. `ThrownXpBottleMixin` swaps the amount where vanilla
  hands its 3-11 roll to `ExperienceOrb.awardWithDirection`.
- Verified on 26.4.1: 338 unit tests, 11 of them new (the point math against vanilla's curve; what goes in
  is what is read back and paid out through a top-up, a copy and a rename; the recipe refusal). Real-server
  test 32/32 with two new checks: a broken charged bottle leaves its stored XP as orbs, and a plain bottle
  keeps the small roll. Breaking a bottle there also loads the mixin's target, so a missed injection fails
  the test and not the first throw on a live server. The sneak gesture itself needs a client and was not
  exercised.

## 0.8.20.0

**Gathering-world portals show when the world resets.** Vanilla clients.

With the reset on (`riftReset`), each portal inside the gathering world carries a floating countdown over
its frame: `Resets in ~6d 4h`. It is green, turns yellow in the last hour and red in the last five minutes,
where it counts the seconds, and reads `Being remade now` while a reset runs. It counts to the moment
players are moved out, so it keeps running through the warning. The overworld ends show nothing, and with
the reset off (the default) nothing is shown anywhere.

- **Above an hour it is an estimate, hence the `~`.** The schedule counts game ticks, not the clock: a week
  is 12,096,000 ticks, and lag or downtime stretches it.
- **Portals that already stand get theirs when a player next comes near.** Nothing is migrated and nothing
  is stored per rift. The display is a `text_display` tagged `sanctuary_rift_countdown`; one that is killed
  by hand is back within a second.
- **A removed rift loses its countdown.** The gathering-world end is rarely loaded when an op runs
  `/sanctuaryrift remove` at the overworld end, and an unloaded display cannot be killed. The spot is kept
  in `sanctuary_rifts.json` (`staleCountdowns`) and the display is taken down when its chunk next loads.
- **Off switch:** `/sanctuary toggle riftResetCountdown`. The displays go as players pass them.

New setting: `riftResetCountdown` (true).

## 0.8.19.0

**Every achievement mails a reward.** Vanilla clients. Needs Postbox 0.1.6 or newer; 0.2.0 is recommended.

Only the nine advancements listed in `achievementRewards` paid anything, so on most achievements a player
got a toast and no mail. Now every advancement that is announced in chat, vanilla or from a datapack, pays by
its frame: a task 2 emeralds, a goal 1 diamond, a challenge 3 diamonds. Recipe unlocks and the silent roots
of the tabs pay nothing. Your entries in `achievementRewards` are unchanged and win over the frame.

**Before you update:**

- **It is on by default and it looks back.** Players are paid for everything they completed before the
  update, on their next join (once they have played `achievementMinPlayMinutes`). A saved config without the
  new keys gets the defaults, also if you emptied `achievementRewards` to pay nothing. To pay nothing, empty
  the three lists in `achievementFrameRewards` or set `achievementsEnabled` to false.
- **Datapacks with hundreds of advancements pay for each one.** Leave a pack out with
  `"achievementNoReward": ["somepack:*"]`.

What changed besides:

- **Many rewards at once come as one parcel.** With more than `achievementCombineAbove` (3) due, a veteran
  gets a single "Past Achievements" parcel with everything added up instead of dozens of letters. Postbox
  packs at most 26 stacks and silently leaves out the rest, so a larger total is sent as several parcels.
- **Rewards wait for a Postbox that can carry them.** Postbox before 0.1.6 ignores the items of a request.
  The reward arrived as a letter without its gift and was recorded as paid. Sanctuary now checks the version,
  logs one warning and keeps the rewards pending until Postbox is updated.
- **A gift that is not an item is not counted as paid.** A typo in `achievementFrameRewards` or
  `achievementRewards` is named in the log at server start and left out. If nothing is left the reward stays
  pending; an entry with a typo used to be recorded as paid.
- **A config or record that cannot be read pays nothing.** With a syntax error in `sanctuary.json` the server
  starts on default settings, and those would have paid rewards the file had switched off; they now stay off
  until the file is fixed. An empty `sanctuary_rewards.json` (a power loss can leave one) counted as "nobody
  was paid yet" and paid everybody again. Now it stops the rewards with a warning.

New settings: `achievementFrameRewards`, `achievementNoReward`, `achievementCombineAbove` (also
`/sanctuary set achievements.combineAbove`).

Postbox 0.2.0 mails every player a "How to Send Mail" letter and has Castle, a pen pal who writes back. Its
Pen Pal achievement is a goal, so it pays a diamond here, on top of the gift in Castle's letter.

## 0.8.18.0

**Defaults that only fitted gmc101, and the minimum loader.** Vanilla clients. Settings already saved in
your config files are kept, so a server that ran an earlier version keeps the old values until you
change them (see below).

- **The minimum Fabric loader is the right one.** The jar said it accepts 0.19.3, but it is built against
  0.20.1. It now asks for 0.20.1, and always for the loader it was built against.
- **No names are reserved by default.** The login guard came with gmc101's owner, bots and LAN, so any
  server running the mod refused those names from outside, real accounts included. `protectedNames` is now
  empty and `allowedCidrs` is loopback only.
- **A broken or missing guard file does not open your reserved names.** After a restart the mod used to
  fall back to that built-in list. It now keeps a copy of the newest version it could read
  (`sanctuary_login_guard.json.last-good`), uses it while the file is broken and restores the file from it
  when it is gone. To go back to the defaults, delete both. The file is now read at server start, so a
  mistake shows up in the log at once instead of at the first login.
- **No rift is opened by default.** `riftDefaultPortal` was a ruined portal in gmc101's world
  (-490 63 276), and every other server got a gateway to the gathering world at that spot, whatever stood
  there. It is now empty.

**If your server ran 0.8.17.0 or older and is not gmc101:**

- Remove the names and networks that are not yours from `config/sanctuary_login_guard.json`.
- Run `/execute in minecraft:overworld positioned -490 63 276 run sanctuaryrift remove` once. The rift
  stays closed after that.

## 0.8.17.0

**The medium and low findings of the 2026-12-23 audit.** Vanilla clients.

**Before you update:**

- **Bedrock players through Floodgate need a setting.** Names that are not 1-16 letters, digits or `_`
  are now refused at login. Add your prefix to `config/sanctuary_login_guard.json`, e.g.
  `"allowedNamePrefixes": ["."]` (read again at the next login).
- **Ranged mobs hit harder.** Arrows, fireballs, potions, fangs and creeper blasts now carry the same
  distance bonus as melee, as the docs always said. A skeleton arrow about 1,200 blocks out does about
  twice what it did. `/sanctuary set mobscaling.indirectDamageFactor 0` restores the old behaviour, `0.5`
  gives half the bonus.

New settings: `mobScaling.indirectDamageFactor` (1.0), `graveyardOrphanHours` (24),
`achievementMinPlayMinutes` (30); in the login guard file `rejectUnsafeNames` (true) and
`allowedNamePrefixes` (empty).

**Minecraft 26.2 and later only**

- **Beds are left alone again.** Minecraft 26.2 took the block entity away from beds, and the mod told
  "never touch this block" by exactly that. A mob breaking one half got it rebuilt as half a bed, with
  the bed item on the ground as well when the foot went first, and a graveyard plot could be laid over a
  bed. Base repair, the door-frame smashers and the graveyard now check for beds themselves.
- **Empty buckets scoop in a graveyard without a refusal.** The game now runs the pouring step for an
  empty bucket too, so "You cannot pour that" showed up although the scoop worked.
- **Headstones show their stone slab again (26.3 and later).** Minecraft 26.3 renamed the keys of a stored
  block state (`Name` is now `id`), and the headstone still used the old one. The game logs that and shows
  air, so only the head and the label were left. A grave from before this update gets its slab back the
  next time its headstone is redrawn, for instance when the epitaph ages. The server test now checks it.
- **Repairs still waiting when you upgrade from 26.2 or older are done (26.3 and later).** The repair
  journal stores block states under the same renamed keys. Entries from before the upgrade had no readable
  block, so the first pass threw them away and the holes stayed. They are now converted when the journal
  is loaded.

**Death and respawn**

- **Respawn offers are tied to their dimension.** "Return to bed", "Resurrect" and "Wake at" moved the
  player inside whatever dimension they stood in, so walking into the Nether first made a cheap shortcut.
  Respawning outside a scaling dimension is now plain vanilla: anchor coordinates mean nothing there.
- **Respawn immunity ends when you use it.** It lasted about two minutes even with the dialog closed. It
  now ends on the first attack, or with a 3 s grace on moving more than 5 blocks. (During the respawn
  event the connection still holds the dead player, so the new body is moved as well; otherwise its
  distance was measured from the bed and the immunity ended after a second.)
- **Paid options check the landing first.** They charged and could then drop the player on lava or open
  water, or in a cave when the chunk was not loaded. No safe footing within 4 blocks means no charge.
- **The lethal save ignores the void and `/kill`.** It burned every level, and the share soul retention
  keeps, just before the same death. Retention no longer overwrites levels that vanilla keeps anyway.
- **The death toll clears when the milestone is reached**, not only if it is still held at the next death.
- **XP is counted from level and progress.** Vanilla's `totalExperience` does not follow level changes, so
  players with levels could not bottle or heal, and players with none could do both for free.
- **Bonus hearts survive a relog.** The modifier is saved with the player; health above 20 was cut before.

**Graves and graveyards**

- **Loot is never deleted to make room.** The 9th unclaimed grave of a player, and the server-wide cap,
  deleted graves with items in them. The oldest now moves into the nearest Gravekeeper's hold; only looted
  stones are dropped. Estates of one player in the same hold are joined (up to 200 stacks each), so
  repeated deaths do not fill the store or the dialog.
- **A hard kill no longer loses or duplicates an inventory.** The grave file was written within a second,
  the player file every few minutes. Death, claim and rob now write both, the receiving side first.
- **Items the server cannot read stay in the grave** instead of vanishing on claim. Curse of Vanishing
  destroys its item again. Grave ids are random, so two deaths in one tick no longer share one.
- **Wild graves are the owner's until they are public.** They could be dug up from 24 h although 48 h were
  promised. A looted wild grave no longer locks its blocks for two weeks.
- **Graveyard plots go only on free ground.** They were laid over chests and even the crystal.
- **A graveyard ends 24 real hours after its sanctuary** (`graveyardOrphanHours`, 0 = never); one crystal
  could leave any number of locked, mob-free yards behind. Loot goes to the nearest other keeper, and a
  new anchor of the same owner that covers the pen takes the yard over. Only yards raised by ritual from
  this version on are ever given up; admin yards and existing ones stay.
- **Nothing can be poured or placed on a grave.** Buckets bypassed the yard protection, and a block put
  where a grave's flower had stood became unbreakable.
- **Summoning a grave works at a distance.** The keeper took the fee and delivered nothing when the
  grave's chunk was not loaded. It is loaded for the flight now, and any failure, restart or logout during
  a flight delivers the grave or gives the fee back.
- **The Gravekeeper stays put.** Boats, minecarts and portals could carry him off, and another unkillable
  one was raised. Off-hand clicks from modified clients no longer reach his trades.
- **Search is private.** `/sanctuarygrave search` showed every grave's position and contents to anyone. It
  now does so only for your own and for public graves, 20 lines at most.
- Pens up to 81x81 inside the fence are accepted with the effigy anywhere in them, enlarging a yard takes
  its new floor height, moved graves restore the ground they leave, and upgrading the default keeper's
  yard grants "Hallowed Ground". Graves saved under an old gathering-world id are moved to the new one.
- A headstone far from where its grave now lies (left behind by a move) can no longer be used to claim it.
- **Headstones no longer double.** Entities load a little after their chunk. A label redrawn in between, or a
  grave drifting to its graveyard, missed the old stone and put up a second one. Both now wait. Claiming the
  grave clears a pair that already stands in one place.

**Anchors and base repair**

- **Re-placing a crystal does not refuel it.** Every break and place gave a fresh 24 h and revived a
  dormant sanctuary without an egg. The fuel left is noted for the owner's next crystal
  (`leftoverFuel`). An anchor that lost its crystal before this update leaves no note.
- **The record follows the crystal's height.** Up to 0.8.15 a column was one anchor, so a crystal moved
  up or down (creative, WorldEdit) kept its old recorded height; 0.8.16.0 would have ended it. The label
  and shell are only cleared once the chunk's entities are loaded, so none stays behind.
- **Villager harvests are not mob damage**, so farms inside a sanctuary give crops again. Doors broken by
  zombies are rebuilt without also dropping an item.
- **Blocks that hang on others wait for them.** A torch or the upper half of a door was dropped from the
  journal when its base had not been visited for a week; time nobody tried no longer counts.
- Queued repairs follow the repair speed chosen now, and at most 256 of them are checked per second.
- Crystal recipes count slots, not stack sizes. A Raw Wild Membrane can no longer be placed (it lost its
  fire resistance and burned). Fuel put into the menu of a broken anchor is refused, not lost. With
  `anchorUpkeepEnabled=false` existing anchors really are eternal. Spinning shells no longer stack up.

**Gathering world**

- **Rifts can be removed:** `/sanctuaryrift remove` (op) closes the nearest rift within 8 blocks and its
  far end for good. None opens in someone else's Flan claim or dormant sanctuary any more.
- **Resets finish and are safe to be caught in.** Ender pearls kept the world loaded, so the reset evicted
  everyone again and again. The way out stays open during the warning, evacuated players land beside the
  rift, a partly completed reset counts as one, and a first login is not mistaken for a missed reset.
- **A re-seed gives graves their headstone back.** The items were kept, but the stone was deleted with the
  old world and not raised again. It now goes up at the same coordinates in the new terrain.
- Withers cannot be started there (the skulls were used up for nothing), and slimes, ghasts, phantoms and
  shulkers are refused like every other hostile.

**Mobs and events**

- **Rabies is rolled once per animal**, not on every chunk load, which turned whole herds in the end.
- Scaled mobs keep their XP across a restart, titles no longer stack ("Nightmare Nightmare Slime"), and
  names given by players are left alone. Only chicks hatched from a Feral Egg get its bloodline, and brown
  and blue eggs count. Hunt zombies stop breaking doors after their night. The Hunt no longer searches the
  whole world for mobs, and the Meteor Shower no longer promises loot it does not have.

**Files and settings**

- **A typo no longer wipes a file.** An unreadable `sanctuary.json` was replaced with defaults, and
  `reload` reported success. `reload` now says what is wrong and changes nothing; at boot the file is kept
  as `.corrupt-<time>`. The data files are handled the same way (exceptions in `docs/SERVER-GUIDE.md`),
  and all of them are written atomically.
- **Names like `@a` are refused** on offline-mode servers: night-event commands then hit everyone.
- **Achievement parcels wait for 30 minutes of play**, or throwaway names could farm them.
- The kill ledger and the door registry are written at most once a minute instead of on every change.
- A `v*` tag now reaches Modrinth: GitHub starts no workflow for a release made with the built-in token,
  so `release.yml` starts `publish.yml` itself.

## 0.8.16.0

**Exploit and crash fixes from the 2026-12-23 audit (critical and high).** Vanilla clients, no config
changes needed.

- **An anchor is one block, not a column.** Anchors were matched by X and Z only, so breaking any mob
  head or beacon at the same X/Z in the Nether, the End, the gathering world or at another height
  unregistered someone else's sanctuary, eternal ones included. Lookups now need the scaling dimension
  and the exact height (`AnchorRules.isAnchorBlock`). Feeding, renaming and repair settings use the same
  dimension and measure the distance in 3D.
- **No more free dragon eggs.** Breaking a beacon in a crystal's column paid out the "legacy beacon
  anchor" egg every time. Only an ownerless pre-crystal anchor pays it now.
- **A crystal that leaves the world ends its sanctuary.** Water, pistons and blasts pop a head off
  without a block-break event, which left a sanctuary running with no block while the crystal was free
  to found another. The 5-second sweep now checks the block (only where the chunk is loaded), and
  placing anything on an anchor's spot ends the leftover at once. `AnchorUpkeep.dissolve` is the single
  way an anchor ends. **On the first start this also ends sanctuaries that already lost their crystal**
  this way, once their chunk loads (logged as "lost its crystal"). Sweep state is keyed by anchor id, so a crystal re-placed on the same block gets
  its Flan claim and shell back right away.
- **One bad character no longer stops all anchor saves.** Names were cut at 24 chars, which could split
  an emoji; `Files.writeString` then refused the whole file, for everyone, until the restart rolled fuel
  and new anchors back. Names are cut on whole characters, and `StoreIO.writeAtomic` writes a `?` for
  anything unencodable and never leaves a half-written file.
- **Totems of Undying work.** The lethal save and the grave ran before vanilla looked at the player's
  hands, so levels were spent or the totem was buried. Both now step aside when a held totem will fire,
  as `docs/MECHANICS.md` always said.
- **Server crash fixed.** An old grave drifting into a full graveyard removed a looted stone from the
  list the sweep was walking (`ConcurrentModificationException`). It walks a copy now.
- **Headstones rise where the player died.** Console commands run in the overworld, so Nether, End and
  gathering-world graves got their headstone and hitbox in the overworld at the same coordinates, where
  others could open them after 48 hours. On the first start old strays are flagged and cleared once
  their chunk loads (right-clicking one removes it too), and the real headstone goes up at the grave. A
  gathering-world reset re-raises headstones in cleared chunks.
- **One Gravekeeper per yard, however large.** The search box was fixed at 24 blocks while the keeper
  patrols the whole pen, so in pens over about 55 wide he was "lost" and another invulnerable one was
  raised every pass. The box follows the fence (`KeeperReach`); extras are removed on the next pass.
  Keeper dialogs measure to the fence and use the nearest yard.
- **Wind charges and Wind Burst no longer delete blocks** in active sanctuaries. Base repair only acts on
  explosions that break blocks.
- **Repairs can't empty a fuel bank.** Unbreakable blocks (nether portals: top price, but any TNT
  removes them) are never journaled, and one anchor spends at most `baseRepairDailyFuelHours` (new, 24)
  on repairs per day (`/sanctuary set repair.dailyFuelHours`).
- **Graveyards only on your own ground.** The ritual accepted the nearest anchor at any distance, so an
  anchor owner could wall off spawn or a neighbour's base for good. In survival the whole pen must lie
  inside the player's own active sanctuary and on no one else's Flan claim. Creative is unchanged.
- **Anchor claims keep their size.** Co-Owner includes Flan's `edit_claim`, which on an admin claim
  means free, unlimited `/flan expand`. The mod now answers no to that permission inside anchor claims
  through Flan's own check event. Trusting friends still works; admins can still resize. A claim that
  was already expanded keeps its size until its anchor goes dormant or is broken.

## 0.8.15.0

**The gathering world can have its own seed, and a re-seed remakes it as a different world.** Until now
`sanctuary:rssworld` was a second copy of the overworld's terrain: a datapack dimension has no seed of its
own, so `ServerLevel.getSeed()` answered with the one world seed and both dimensions generated the same
land (minus the suppressed structures). Every reset therefore handed players the same caves and the same
ore they had already mapped.

- **A stored rift seed.** `config/sanctuary_rifts.json` gains `seed` (0 = follow the world seed, the old
  behaviour). `ServerLevelSeedMixin` answers `getSeed()` with it for the gathering world only. The chunk
  map reads that value once, while the level is constructed, to build the noise state and the structure
  placement state, and worldgen regions take it from the level for decoration, so terrain, ores and
  features all follow the rift seed. Every other dimension is untouched.
- **`/sanctuaryrift reseed [seed]`** (gamemasters) marks the gathering world to be deleted and re-seeded
  at the next server start: a random seed by default, or the one given. `/sanctuaryrift reseed cancel`
  withdraws it. `/sanctuaryrift status` now shows the seed and a pending re-seed.
- **Why it needs a restart.** The seed is fixed when the level is constructed, so it cannot change under a
  running server. At the next start, before any world is opened (the same window the 0.8.12 rename
  migration uses), the mod deletes `dimensions/<rift dimension>`, deletes the pristine snapshot
  (`riftSnapshotDir`: it holds the old seed's terrain and would be restored into the new world), drops
  every rift record inside the old world, unlinks the overworld ends so the next crossing builds a fresh
  return rift, and bumps the reset epoch so anyone who logged out in there is placed on the new surface.
- **What it will not delete.** The folder is removed only when it resolves to
  `dimensions/<namespace>/<path>` of a non-`minecraft` id without leaving `dimensions/`
  (`RiftReseedPlan.deletable`, unit tested). If the delete fails, the old seed is kept and the request
  stays pending for the next start.
- The live reset (`/sanctuaryrift reset`, `riftResetEnabled`) is unchanged: it keeps the seed and the
  pads around rifts. A re-seed is the heavier tool: nothing in the gathering world survives it.
- On Minecraft 26.4.1 `reseed <seed>` uses the game's own long argument: the server refuses brigadier's
  at command registration and would not start.

## 0.8.14.0

**Achievements, with rewards by mail.** Sanctuary now ships its own advancement tab ("Sanctuary") and
mails a reward parcel for each one a player completes. Nothing is needed on the client: the server sends
the tab, the toast and the chat line.

| Achievement | Earned by | Default reward |
|---|---|---|
| Staked a Claim | getting a golden hoe | 4 emeralds, 16 torches |
| A Light in the Wild | raising a sanctuary anchor in survival | 16 emeralds |
| Unfinished Business | reclaiming your own grave | 4 emeralds, 8 cooked beef |
| Borrowed Time | surviving a lethal blow on levels | 8 emeralds, 8 bottles o' enchanting |
| Through the Rift | entering the gathering world | 8 emeralds, an iron pickaxe |
| Hallowed Ground | consecrating a graveyard | 24 emeralds, 4 lanterns |
| Silence the Deep | killing a Warden | 48 emeralds, 4 diamonds |

- **How they are earned.** Three use vanilla triggers in the data files (`inventory_changed`,
  `changed_dimension`, `player_killed_entity`). The other four cannot be detected by vanilla, so they use
  `minecraft:impossible` and are granted from the code path that already handles the event
  (`Achievements.grant`). An admin's eternal anchor (creative mode or `sanctuary.anchor.admin`) does not
  count as "A Light in the Wild".
- **Rewards are config, and not limited to these.** `achievementRewards` in `config/sanctuary.json` maps
  an advancement id to a title, a note and a list of items. Any advancement id works, so vanilla ones can
  pay too: the defaults add `minecraft:story/enter_the_nether` (8 emeralds, 8 golden carrots) and
  `minecraft:end/kill_dragon` (64 emeralds, 8 diamonds). `achievementsEnabled: false` switches off both
  the code grants and the rewards.
- **Delivery.** A sweep every 5 seconds mails the reward once the advancement is done, as a Postbox
  parcel: a bundle holding the letter and the items. This needs **Postbox 0.1.6 or newer**; an older
  Postbox delivers the letter without the items. Without Postbox nothing is sent or recorded, so rewards
  are paid once it is installed. The sender is `guideMailFrom` and names matching `guideMailSkipNames`
  (bots) are neither granted the code achievements nor paid.
- **Paid once.** What each player has been sent is kept in `sanctuary_rewards.json` in the world folder,
  so it resets with the world exactly as advancement progress does. The reward is recorded on disk before
  it is posted, and if the record cannot be read no rewards are sent at all: an empty record would pay
  everyone again. Revoking and re-granting an advancement does not pay twice.
- **A file the game cannot read is reported.** Advancement JSON differs between Minecraft versions
  (the entity condition of "Silence the Deep" has three shapes across 26.1.2, 26.2 and 26.3+). 26.3 and
  later refuse to boot on a bad file, but 26.1.2 and 26.2 only log it and skip the advancement. At
  server start the mod now logs `achievements: 8/8 loaded`, or an error naming the missing ones, and
  warns about any `achievementRewards` entry whose advancement does not exist. The server test requires
  the full count.
- Unit tested (`AchievementLogicTest`, which also checks every shipped advancement file against the
  default rewards). Bot tested on 26.1.2 with Postbox 0.1.6: a code-granted achievement, a vanilla-trigger
  one, a vanilla advancement and a real lethal save each mailed the right parcel, and the parcels were
  collected at a public mailbox with their contents intact.

## 0.8.13.0

**Guide mail: a welcome letter and first-use tips, delivered through Postbox.** New players had no
in-game explanation of the rules or of how this world differs from vanilla beyond the panel in the spawn
hall. Sanctuary now posts letters to a player's mail:

- **Welcome** on join: the rules and a short account of how the world works (XP as life force, anchors,
  claims, the gathering world and its monthly reset, graves, mail). Players who joined before this release
  have no record yet, so they receive it on their next join too.
- **Tips, once each, the first time a player does something:** crafts a golden hoe (claiming land), right-
  clicks a waystone, enters the gathering world, dies (graves).

Everything is config (`guideMail` in `config/sanctuary.json`): each letter has an `id`, a `trigger`
(`join`, `crafted:<item>`, `used:<item>`, `custom:<stat>`, `dimension:<id>`, `block:<id>`; a trailing `*`
matches a prefix), a `title` and its `pages`. `guideMailFrom` is the sender shown on the letter (default
`Admin`), `guideMailSkipNames` lists player-name patterns that get nothing (default `bf_*`), and
`guideMailEnabled` turns it all off. What each player has had is recorded in
`config/sanctuary_guidemail.json`, written before the letter is posted so a failure can never mail twice.

Design notes:
- **No dependency on Postbox.** Letters are dropped into Postbox's `config/postbox_outbox/` spool; without
  Postbox loaded the feature does nothing and records nothing, so installing Postbox later still welcomes
  everyone. Letters carry their own page breaks, which needs Postbox 0.1.4; an older Postbox still delivers
  them but folds the text every 640 characters, more than a book page shows.
- **Veterans are not lectured.** A stat or dimension trigger that is already true the first time a player
  is seen (they crafted a golden hoe months ago) is recorded without sending. `block:` triggers have no
  history to read, so an existing player gets that tip on their next first use.
- **Stat triggers are polled** every 5 seconds for online players; no crafting mixin.
- An unreadable record file stops guide mail rather than starting from empty, which would re-mail everyone.

Unit tested (`GuideMailLogicTest`: trigger parsing, name filter, and that every default page fits a book
page). Tested end to end on 26.1.2 with a bot through the mineflayer harness: welcome on join, rift and
grave tips, nothing on rejoin, nothing for a `bf_*` name.

## Unreleased (CI only, no mod change)

**Three release lines.** `main` moves to Minecraft 26.3, a new `26.2` branch keeps the 26.2 build, and
`26.1` stays the live gmc101 line, so fixes can still be backported to older versions. CI now treats
`26.2` like the others: Forgejo mirrors it to GitHub after the compat gate (`forgejo-ci.yml`
push-upstream), its GitHub build publishes version badges (`build.yml`), and `forgejo-parity.yml` checks
its head carries Forgejo's verification (a line not yet on GitHub is reported, not failed).

**"Can gmc101 upgrade yet?" now answers itself weekly.** `scripts/check_modpack.py` existed but nothing
ran it. `.github/workflows/modpack.yml` runs it every Monday (and on demand, with any target version)
against the gmc101 mod list and publishes a README badge, `gmc101 → 26.3: N blockers` or `ready`; the
full per-mod table lands in the run summary. 26.3 is the target: every mod ready for 26.2 is also ready
for 26.3, so there is no reason to stop at 26.2. First answer (2026-10-01): 27 of 35 third-party mods
ready; blocked on YUNG's API (+ the five YUNG's structure mods that follow it), Cobweb, and Server Sided
Portals. The manifest now notes that Server Sided Portals is datapack-defined custom portals that
Sanctuary's rifts never used, and that Cobweb is only its library, so dropping it clears two blockers.

**Version badges.** The README shows, per release line (`main` = 26.2, `26.1` = 26.1.2), the mod and
Minecraft versions, the Fabric loader, fabric-api (the version the real-server CI test booted with,
next to the one we compile against when they differ), the Flan it booted with, and the server-test
pass count, plus the mod version currently live on gmc101. Shields.io can't read `gradle.properties`,
so `build.yml` has `scripts/server_test.py` write `versions.json`, `scripts/publish_badges.py` turn it
into shields "endpoint" JSON, and `scripts/commit_badges.sh` commit that to an orphan `badges` branch
on GitHub (pushes to `main`/`26.1` only, never from PRs, retried if two lines finish at once; it never
touches the mirrored branches). The gmc101 badge comes from `badges-deploy.yml`, which reacts to the
deployment Forgejo records on each deploy and reads the deployed commit's own `gradle.properties`.
CI artifacts are now named `sanctuary-<mod>+<minecraft>` and each run summary starts with that version.

**README badges readable on mobile.** The per-line version table scrolled sideways on a phone and
shrank every badge to unreadable size. Each release line is now a short heading plus one wrapping row of
flat badges (build, sanctuary, loader, fabric-api, flan, server test), with the branch in the heading
instead of repeated in every badge label. The two identical "build passing" badges are folded into their
lines, and the Minecraft version moved into the heading.

**Server test: no more flaky wall checks.** A TNT blast's rays are randomized, so the one fixed wall
block the repair checks looked at (the middle one) sometimes survived. "Outside: not rebuilt" then failed
on a block that had never been removed (seen once on a README-only commit). The checks now record which
wall blocks the blast actually took (`holes()`) and assert on exactly those: rebuilt inside a sanctuary,
still missing with repairs OFF or outside every sanctuary. A blast that takes nothing still fails.

**gmc101 badge fix.** The first deploy after landing this (26.1 @ 6987e11) published no gmc101 badge:
GitHub reads a `deployment_status` workflow from the *deployed commit*, not the default branch, and
`badges-deploy.yml` only existed on `main`. It now lives on both `main` and `26.1` (identical copies)
and uses the deployed commit's own badge scripts, falling back to `main`'s.

## 0.8.12.2

**Minecraft 26.3 on `main`.** `main` now builds for 26.3; the 26.2 build continues on a new `26.2` branch and
`26.1` stays the live gmc101 line, so fixes can still be backported. No gameplay change: same features as
0.8.12.1, the number moves only because this jar is a different game version.

*What 26.3 broke, and the fixes.* `ServerPlayer.drop` takes a `Prediction` (we pass `SERVER_ONLY`: every drop
is server-originated), `swing` takes a `SwingAnimation`, permanent invulnerability is its own setter,
`BlockState.blocksMotion()` is gone (rift landing spots now test the collision shape, which is the same
question), and `EnderMan` became `Enderman`. Two hooks moved: farmland trampling is now the instance method
`turnToBaseBlock`, and since farmland can revert to something other than dirt, the base-repair journal records
the block it actually becomes; and `ConfiguredFeature` was folded into a `Feature` interface whose `place` is
abstract, so the monster-room suppressor hooks `PlacedFeature.place` and matches the feature TYPE via its codec
(the `riftSuppressedFeatures` default, `minecraft:monster_room`, is unchanged). The structure suppressor
follows `tryGenerateStructure`'s new signature.

*The gathering world's worldgen.* 26.3 restructured overworld generation: the noise router names new
density functions (`overworld/final_density`, `temperature`, `vegetation`, `preliminary_surface_level`,
`chunk_surface_level`), surface rules moved into a new `material_rule` registry, and noise parameters changed
format (`base_octave`/`octave_count`/`base_amplitude`). Refreshing only the files we already had would have
left `sanctuary:` ids pointing at nothing (a crash on chunk generation) and the rest still on `minecraft:`
ids (the gathering world silently mirroring the home world's terrain). `scripts/check_worldgen.py` now
copies the whole closure reachable from the dimension's two roots, matching ids against the jar rather than a
fixed key list, and never renaming blocks (calcite, gravel, ice, packed ice and powder snow are also noise
names), the built-in biome `preset`, or seed strings; it deletes copies nothing reaches, since unreachable
files still load into registries and can crash a future boot. 112 copies, all matching vanilla 26.3.

*Tests.* The real-server CI test gained a worldgen check: it generates fresh gathering-world chunks and
requires the bedrock floor laid by the copied material rules, and registry or chunk-generation errors in the
log fail the run. 17/17 on 26.3.

**Worldgen guarded the same way on every line.** The gathering world generates from namespaced copies of
vanilla worldgen, and a bad copy boots fine and only fails when a chunk is generated (0.8.11.1 broke 26.2
exactly this way). Two gaps closed:
- The real-server CI test now generates fresh gathering-world chunks and requires the bedrock floor the
  copied surface rules lay; registry or chunk-generation errors in the log fail the run.
- `scripts/check_worldgen.py` is now the same file on 26.3, 26.2 and 26.1: it checks the whole closure the
  gathering world's dimension reaches against this line's own Minecraft jar (drifted, missing, dangling,
  or unreachable copies all fail), matching ids against the jar and never renaming blocks, the biome
  preset or seed names.

**36 unused worldgen copies removed** (End, Nether, amplified and large-biomes density functions and the
noises only they used). Nothing in the gathering world referenced them, so its terrain is unchanged, but
Minecraft still loads every file into its registries, so a leftover is a boot crash waiting for the next
game version. Checked before deleting: no JSON or Java in the mod references any of them, and the
strict check reports 0 drifted and 0 missing on this line.

## 0.8.12.1

**Anchor claims no longer eat the owner's claim blocks.** 0.8.12.0 fixed owners being locked out of their
own sanctuary core by transferring the anchor's Flan claim to them, but Flan charges every owned claim
against its owner's claim-block budget. An r=16 anchor claim is 33x33 = 1089 blocks, so one anchor used
up a new player's whole allowance and two put the bot-harness owner at -1667 blocks, unable to claim any
land of their own. The claim now stays an admin claim, which costs nobody blocks, and the owner is added
to its Co-Owner group (`flanAnchorOwnerGroup`). Co-Owner can build, open containers and edit permissions,
so the owner can still trust friends with `/flan group players add Co-Owner <player>`. Ops keep access
to anchor claims without `/flan bypass`, as before 0.8.12.0. Claims 0.8.12.0 already transferred stay
owned; 0.8.12.0 was never released, so only test servers have any.

**The gathering-world rename now migrates on upgrade.** 0.8.11.0 renamed `sanctuary:resource_world` to
`sanctuary:rssworld` and moves the save folder at boot, but an existing `sanctuary.json` keeps the id it
was written with. On gmc101 the config still said `resource_world`, so nothing moved: the game registered
`rssworld` as a new empty world, rifts pointed at a dimension that no longer existed, and the empty stub
that first boot created then blocked every later move (the migration never overwrites an existing
folder). A configured id that the config itself lists in `riftDimensionLegacyIds` is now upgraded to the
current default when the config loads, before any world opens. A server that already booted 0.8.11.0
this way needs a one-time fix: stop it, delete the stub `world/dimensions/sanctuary/rssworld` (it holds
only a `data/` folder), and start it.

## 0.8.12.0

**Sanctuaries repair themselves (System 12).** A base raided by mobs while its owner is away used to
stay raided: a creeper-breached door, a ravager's path through the wall, trampled farmland and burned
roofs all waited for someone to notice. Now an ACTIVE sanctuary journals damage that isn't its owner's
doing and rebuilds it later, paying for every block out of its fuel bank. Covered: explosions (unless the
owner lit them), mobs breaking blocks through `Level.destroyBlock` (withers, ravagers, our own siege
frame-smashers), zombies breaking doors, farmland trampled by anything but the owner, fire, and enderman
theft when `endermanCloneNotSteal` is off. Cheap blocks come back fast and nearly free, precious ones
slowly and dearly: four tiers by hardness (`baseRepairTierHardness`), with `baseRepairPreciousBlocks`
(diamond/netherite/iron/gold blocks, beacons...) forced to the top. At the default Normal speed a stone
wall is back in 5 minutes for 0.005 h of fuel per block; a netherite block waits 4 hours and costs half an
hour. The owner picks **Off / Slow / Normal / Fast / Turbo**, trading fuel for speed, from a dialog button,
a click on the furnace-menu clock, or `/sanctuaryrepair`. Repairs never spend a sanctuary below
`baseRepairFuelReserveHours`, so they can't tip it into dormancy on their own.

*The dupe it had to avoid.* "Build a netherite wall, let a creeper blow it up, pocket the drops, let the
base rebuild it" is a free-netherite machine. A journaled block therefore drops **nothing**: it is removed
without loot and only the rebuild brings it back. Blast removals skip neighbour updates, so a torch on a
blasted wall doesn't pop off as an item and then get rebuilt too. Blocks with block entities (chests,
shulkers, signs, beds, heads) are never journaled at all: they break exactly as vanilla, contents
included, because suppressing a shulker's drop would delete its contents and rebuilding a chest would
duplicate them. TNT is never journaled (a rebuilt TNT beside lingering fire is a bomb loop). Blocks
broken by *other players* are not rebuilt, since the raider keeps the drop; each one is written to
`config/sanctuary_repair_logs/` (`player_break`: who, whose base, what, where) so raids and owner-plus-alt
dupe attempts are visible. The same log records every journaled burst, rebuild pass (with fuel spent)
and superseded entry.

*Where it hooks, and why there.* The explosion hook sits at the HEAD of `ServerExplosion.interactWithBlocks`,
not in `calculateExplodedPositions` where the creeper-mercy filter lives: Flan filters the blast list in
between (a `@ModifyVariable` before `hurtEntities`), so hooking earlier would have journaled and removed
blocks Flan was about to protect. A rebuild only lands if the spot still holds what the damage left (air,
dirt, or anything replaceable such as water); if someone built over it or already fixed it by hand, the
entry is dropped, because the newest choice always wins. Leaf decay and ice melt are deliberately not
repaired: player-placed leaves never decay, so restoring decayed leaves would regrow chopped trees in
mid-air, and ice beside a torch would melt, rebuild and melt forever on the owner's fuel. `/sanctuary heal
report` (ops) lists the damage-related gamerules, Flan's global protection flags and each anchor's repair
speed, backlog and claim instead. Rebuilds need the chunk loaded; overdue ones land when someone comes
near. The journal persists in `config/sanctuary_repairs.json`. Rules are Minecraft-free in
`BaseRepairRules` with 18 tests in `BaseRepairRulesTest`.

**Fixed — a drowned door-breaker crashed the server (gmc101 went down 2026-09-03 19:07 and 2026-09-06
11:36).** Both outages were `Exception ticking world` ← `IllegalArgumentException: Unsupported mob type for
DoorInteractGoal` at `MobDifficulty.attachDoorBreakGoalIfMarked` ← `onSpawn` ← the entity-load event.
Vanilla's `DoorInteractGoal` constructor throws unless the mob has ground navigation. A Drowned *is* a
`Zombie` (so it passed our `instanceof Zombie` check), swaps to water navigation while swimming, and a
tagged wildlands door-breaker that drowns converts to a Drowned carrying its tags along. Reloading that
chunk with the Drowned in water re-attached the goals on load, threw, and the exception escaped the world
tick. The attach now checks `GoalUtils.hasGroundPathNavigation` first and skips (the next load on dry
ground attaches as usual), and any `IllegalArgumentException` from goal construction is logged instead
of propagated. **This fix matters most on `26.1`, the line gmc101 runs.**

**Fixed — hoppers could drain a claimed core from below.** The anchor claim was a 2D Flan claim whose
floor sat `defaultClaimDepth` below the crystal, and the bot harness (B13) emptied a chest on the claim
floor with a hopper and a hopper minecart parked one block beneath it. The claim now reaches the bottom
of the world. A crystal that sits inside someone else's claim (so no anchor claim is made) is now logged
too; that case was silent (B15).

**Flan: three claim bugs, found by reading Flan's `Claim.canInteract`.** (1) The anchor's claim was an
ownerless *admin* claim. Flan lets only the owner, trusted group members and ops act inside a claim, and an
admin claim has no owner, so a non-op player who paid for a sanctuary could not build, break or open a
chest in its core. Ops were unaffected, which is why it went unnoticed. The claim is now transferred to the
anchor's owner, which also gives them Flan's per-claim trust groups (build, doors, containers, redstone...)
for granular access. `flanClaimOwnedByAnchorOwner=false` restores the old behaviour; server/admin anchors
stay admin claims. (2) Flan refuses any claim that overlaps another and returns null, but we logged "Flan
admin claim raised" regardless, so an unprotected base looked protected in the log. It now warns that the
core is NOT protected. (3) Going dormant deleted *whatever* admin claim covered the crystal, so an anchor
placed inside a spawn claim would delete the spawn claim when its fuel ran out. The id of the claim an
anchor creates is now stored on it (`flanClaimId`) and removal deletes only that id. Pre-0.8.12 claims of
exactly the anchor's footprint are adopted on the next boot and handed to their owner.

## 0.8.11.1

**MC 26.2 retired the `minecraft:weird_scaled_sampler` density function, and the gathering world ships
namespaced copies of the vanilla worldgen tree that still used it, so `main` could not boot at all.**
Registry loading died with `Unbound values in registry [minecraft:worldgen/density_function]:
[sanctuary:overworld/caves/entrances, sanctuary:overworld/caves/spaghetti_2d]`, caused by
`Unknown registry key in [minecraft:worldgen/density_function_type]: minecraft:weird_scaled_sampler`.
26.1.2 still ships that type, so the live 26.1 line was never affected and this was a 26.2-only blocker.
26.2 replaced the type with `minecraft:interval_select`, wrapped in `minecraft:abs`.

*Why the copies exist at all*, because "just point `rssworld` at `minecraft:overworld` and delete the
duplicated tree" is the obvious fix and it is wrong. Minecraft seeds every noise field from the **id
string** of its noise parameters (`Noises` hands `ResourceKey.identifier()` to
`PositionalRandomFactory.fromHashOf`), so `sanctuary:cave_entrance` and `minecraft:cave_entrance` are
different noise. Every dimension shares one world seed, so a gathering world generated from
`minecraft:overworld` noise settings would be a terrain-identical, biome-identical mirror of the home
overworld: scout one, you have scouted the other. The `sanctuary:` namespace **is** the de-correlation,
and that is the whole reason commit 430e258 copied the tree. Confirmed on a dev server at one seed:
nearest plains sits at `[288, 67, 0]` in the overworld and `[608, 67, 128]` in `rssworld`. The copies stay.

*Six files were stale, not the two that crashed.* Diffing all 99 copies against the 26.2 jar found four
more that had silently drifted since 26.1.2, none of which announced themselves: the three
`sloped_cheese` variants (overworld, amplified, large biomes) were missing a `minecraft:flat_cache`
around the jaggedness term, and `vanilla_overworld.json` was missing an `interpolated` wrapper on the
final density, `cache_once` on three `sloped_cheese` references, a surface-rule schema change
(`biome_is` went from a list to a string), and **the entire `minecraft:sulfur_caves` surface rule**, so
26.2's new sulfur caves were generating in the gathering world without their surface blocks. All six are
now refreshed from the 26.2 jar and the full tree matches vanilla exactly, modulo the namespace.

*A seventh problem only real chunk generation could find.* Booting clean is not the same as generating,
and the refreshed surface rule referenced `sanctuary:sulfur_cave_gradient`, a noise 26.2 added and the
26.1.2-era copies therefore never had. That is not a boot failure. It throws per chunk, on a worker
thread, as `Missing element ResourceKey[minecraft:worldgen/noise / sanctuary:sulfur_cave_gradient]`
during `buildSurface`, and it took the server down only once terrain was actually requested. The missing
noise is now copied in. Verification is 256 force-loaded chunks in `rssworld` with a clean log, not just
a successful boot.

*`scripts/check_worldgen.py` turns the next game bump into a one-command check.* It diffs every copy
against the vanilla files inside the loom-cached Minecraft jar (structurally, since key order is not
meaningful to Minecraft) and separately verifies that every `sanctuary:` id the tree references actually
resolves to a file in the tree, which is the check that catches the `sulfur_cave_gradient` class
statically instead of on a worker thread five minutes into a world. `--write` refreshes the drifted
files in place, preserving existing key order so the diff stays reviewable. Both failure modes were
tested by reintroducing them.

## 0.8.11.0

**The gathering world is now a true dead end: renamed to `sanctuary:rssworld`, no Nether gates, no
structures, no dungeons.** Three separate leaks, all from the same root cause: the resource dimension was
built as "the overworld preset, elsewhere", so it inherited the overworld's entire content set even though
it is wiped weekly and nothing inside it is meant to persist.

*Renamed `sanctuary:resource_world` to `sanctuary:rssworld`* to sit alongside `minecraft:overworld` rather
than reading like an internal variable. Minecraft derives a dimension's save folder from its id, so a naive
rename would abandon the generated world and silently start an empty one, taking every base that survives
inside a weekly-reset pad with it. `RiftWorldgen.migrateLegacyWorldFolder` therefore runs at **mod init**,
before any world is opened, and moves `dimensions/sanctuary/resource_world` onto the new id; `RiftStore`
rewrites stored rift ends to match on load. Both are driven by the new `riftDimensionLegacyIds` list, so
this stays a one-line change the next time the id moves. Every step is conditional: an existing target
folder, a missing source, or an unreadable save directory all leave the disk untouched and log loudly
rather than guessing. The save directory is read from `server.properties` (`level-name`) because no
`MinecraftServer` exists that early, which is sound here since the mod is server-side only.

*Nether portals no longer light.* `RiftSeal` only refused the flint-and-steel and fire-charge **interactions**,
which left every other ignition path open: a dispenser, fire spreading off lava, a ghast fireball. A working
gate to the persistent Nether is a full progression leak out of a world that gets deleted weekly. The new
`PortalIgnitionMixin` refuses the portal shape itself at `PortalShape.findEmptyPortalShape`, verified against
the 26.2 jar to be the sole chokepoint (`BaseFireBlock` is its only caller), so **no** ignition path forms a
gate. The frame can still be built; it stays inert. `RiftSeal` remains as the player-facing explanation (the
mixin alone would fail silently), the eye-of-ender refusal, and the stray-portal-block sweep.

*No structures, no monster rooms.* Ruined portals were the sharpest edge, since a crying-obsidian cluster is
exactly what `RiftPortals` reads as a rift gateway, but strongholds (an End portal), villages, swamp huts,
trail ruins and trial chambers are all either loot leaks or generation spent on content nobody explores.
`StructureSuppressMixin` hooks `ChunkGenerator.tryGenerateStructure`, which is handed both the candidate
structure and the dimension key, so suppression is exact and strictly per-dimension: the home world
generates precisely what it always did, and datapack structures (Terralith) are covered without naming them.
Monster rooms are a placed **feature**, not a structure, so they get their own hook at
`ConfiguredFeature.place` (`FeatureSuppressMixin`), matched on feature-type id so one entry retires both the
shallow and deep dungeon placements. Ore, cave and terrain generation are untouched.

*Suppressing generation alone hung the server.* Caught by the dev-server verification, where a single
`/locate` inside the gathering world killed the process: `findNearestMapStructure` runs on the SERVER
THREAD and walks outward chunk by chunk, blocking on storage reads, and when nothing can ever generate
it never finds a hit and never exits early, so it burned the full search radius and tripped the
60-second watchdog. `/locate` is the least of it, since the same path backs an eye of ender, explorer
maps and the dolphin treasure goal, meaning any player (or any passive dolphin spawning near water)
could have crashed the server. `StructureSuppressMixin` now also answers `findNearestMapStructure` with
vanilla's own not-found signal when EVERY requested structure is suppressed, which is instant and also
truthful; an allowlisted structure stays locatable.

Config: `riftDimensionLegacyIds`, `riftSuppressStructures` (default on), `riftAllowedStructures` (ids or
`#tags`, default empty), `riftSuppressedFeatures` (default `minecraft:monster_room`). Policy lives in the new
`rift/RiftWorldgen` so the three mixins stay a few lines each. Already-generated chunks keep what they have;
the weekly reset regenerates them clean.

Verified on a 26.1.2 dev server, each check differential against the overworld so over-blocking would
show up too: an obsidian frame still lights in the overworld and refuses in the gathering world while
remaining buildable; `/locate` returns instantly there instead of hanging; and force-generating the same
192x192 region in both dimensions (same seed, same preset) leaves the overworld with mineshafts, trial
chambers and a plains village and the gathering world with none across 337 chunks, terrain and ore intact.
The rename was exercised by staging a world under the old id: the folder, its seven region files and a
marker file all survived the move, and the stored rift end was rewritten.

## 0.8.10.0

**Login guard — reserved names, allowed IPs (offline-mode identity hardening).** gmc101 runs
`online-mode=false` so the native bot fleet can connect, but that means a player's identity is only
its name: anyone joining as `k33bz` derives k33bz's offline UUID and is handed k33bz's inventory,
ender chest and session (and kicks the real one). With 25565 WAN-exposed for the open playtest and
the whitelist off, that's anyone on the internet who guesses the name. The new `LoginGuardMixin`
hooks vanilla's `PlayerList.canPlayerLogin` (the same seam the whitelist/ban checks use) and
**refuses a protected name unless the connection's source IP is in an allowed network** — verified
that the server logs the *real* client IP (192.168.11.183 for the bots), not a docker-gateway
rewrite, so the IP test is meaningful. Unprotected names pass straight through, so the open playtest
is untouched. Config is a dedicated, **hot-reloaded** file `config/sanctuary_login_guard.json`
(`enabled`, `protectedNames`, `allowedCidrs`, `kickMessage`) — edit it and the next login picks it
up, no restart; a broken edit fails safe to the last good config. Defaults: protect `k33bz` + the
bot roster; allow loopback + the `192.168.11.0/24` LAN (add your WireGuard/WAN for remote owner
access — deliberately **not** any docker bridge range, which would reopen the hole). Dependency-free
IPv4/IPv6 CIDR matcher (`guard/Cidr`), 10 pure-logic checks in `LoginGuardTest` covering prefix
boundaries, v4-vs-v6 isolation, and fail-closed parsing. The real long-term fix remains
`online-mode=true` with paid accounts; this closes the hole for now at zero playtest friction.

## 0.8.9.0

**Sleep-progress broadcast.** Vanilla skips the night once enough overworld players are in bed
(`players_sleeping_percentage`, 50% here) but tells no one how close they are. Now, when the set of
sleepers changes, the overworld gets a line like `k33bz is resting (1/2) — 1 more sleeper needed to
pass the night.` (or `k33bz, Doc are resting (2/2) — the night passes.`). The required count `R`
mirrors vanilla's `max(1, ceil(activePlayers × pct / 100))`, so `N/R` matches when the night
actually skips. Only the **overworld** is tracked and only its players see it — the resource world
never darkens, so its sleep can't advance the day. Change-detected (no per-tick spam), spectators
excluded (as in vanilla's math). Config: `sleepBroadcastEnabled` (default on).

## 0.8.8.2

**Grave-rob owner mail (issue #7, Phase 2 — completes the feature).** When a grave is robbed, the
owner now also gets a **postbox letter** from "The Gravekeeper" (in addition to the chat line,
which they miss if offline) — "your grave near (x, y, z) was dug up and robbed by <name>, N stacks
taken, M lost to ruin." Delivered via a new one-way `PostboxBridge` that drops a request into
postbox's `config/postbox_outbox/` spool (needs postbox 0.1.1+); no compile-time dependency on
postbox, atomic write, best-effort (skipped silently if postbox isn't installed). Gated by the
existing `graveRobMailOwner` knob.

## 0.8.8.1

**Grave protection no longer locks terrain outside the overworld.** Deaths in the resource world
(`sanctuary:resource_world`) were creating protected grave plots that blocked mining — and with
bots dying constantly down there, the gathering world filled with "This rests on consecrated
ground" walls (dozens of graves). Graves still **form** in every dimension (a death always keeps
your loot, claimable by right-click), but the unbreakable-plot / yard-region **protection** now
applies only in `graveProtectDimensions` (new config, default `["minecraft:overworld"]`). A
transient gathering world stays fully mineable. Set the list to add dimensions or empty it to
protect nowhere.

## 0.8.8.0

**Grave robbing (issue #7).** The "dig up graves" mechanic held back in 0.8.2 is now live. A
NON-owner who breaks a **wild** grave's plot block **at night**, once it has sat public past
`graveRobbableAfterHours` (default 24h), **digs it up** instead of being blocked — the grave's
0.8.2 unbreakable-block gate makes an exception for exactly this path. Robbing is a lossy,
risky gamble:
- **Soul XP** — the robber gains a flat `graveRobXpPoints` (30) reward. Graves don't store the
  victim's XP (soul-retention keeps that on the player), so this is residue drawn up with the goods.
- **Goods** — each stack has a `graveRobItemYieldFraction` (0.60) chance to transfer; the rest
  **shatter**. Of those that transfer, `graveRobItemDamageFraction` (0.25) come up **damaged**.
- **The disturbed dead** — `graveRobWraithChance` (0.35) to raise `graveRobWraithCount` (2)
  "Restless Wraith" hostiles and curse the robber with Wither + Weakness for `graveRobCurseSeconds`.
- The headstone **crumbles** (displays + record removed), the owner is notified (chat now; postbox
  mail is a follow-up), and the rob is recorded as a `"robbed"` grave event.

**Never robbable:** graveyard graves (the keeper's ground stays sacrosanct), fresh graves inside
the public window, held-by-keeper graves, or your own. All levers are `grave.rob*` config knobs,
live-tunable via `/sanctuary set`. Disable entirely with `graveRobbingEnabled=false`.

## 0.8.7.3

**Native xp-bottling on 26.1 (issue #6, VT migration finished).** 26.1 was still shipping
`xp_bottling` as a bundled Vanilla Tweaks datapack while `main` had gone native; ported
`Sanctuary.registerXpBottling` (+ config `xpBottlingEnabled`) here and removed the datapack, so
both lines now bottle XP in code (right-click an enchanting table with a glass bottle → 12 XP
becomes a Bottle o' Enchanting) and `vt_packs.txt` is empty on both.

**Gravekeeper spectral aura (issue #5, completes 0.8.4).** The keeper's 0.8.4 patrol shipped, but
the paired soul/sculk aura hadn't — added now. A faint, low-count `soul` + `sculk_soul` shimmer
rises from the keeper: an open-sky keeper shows it **at night only**, an underground (roofed) keeper
shows it **always**, echoing the smite's surface/underground theming without needing a villager
reskin. No `force` on the particles, so it's a subtle near-field effect. Config: `keeperAura`
(default on), `keeperAuraIntervalTicks` (15 ≈ 0.75s, staggered per keeper).

**Hardening (issue #9).** Short-id display is now null/short-safe: the three `id.substring(0, 8)`
call sites (`AnchorDialog`, `AnchorMenu`, `/sanctuary list`) route through a shared
`AnchorState.shortId(...)`. Anchor ids are UUIDs so the short case was only theoretical, but the
guard lives at the sink now rather than trusting the id's shape. Closes the last of the mod-review
low findings (the `ALLAY_TYPE.create` null-guard and `Locale.ROOT` formats had already landed).

## Unreleased

**Rift-world** — a resource-gathering dimension reached by sanctuary-gated Rift Anchors.
- `sanctuary:resource_world`: an overworld-preset dimension (Terralith terrain, full ores) so
  players gather there instead of strip-mining the home world.
- **Sealed against escape** (`sealResourcePortals`, default on): Nether portals won't light and
  stronghold End portals won't open inside the gathering world, and any portal block that slips in
  is swept away. Because the world is wiped weekly, a working gate would let a player stash items and
  progress outside the reset. Rift travel (a command teleport) is unaffected. See `rift.RiftSeal`.
- **Rift Anchor** (craftable player-head marker: 1 ender pearl + 4 obsidian + 4 amethyst shard):
  used on open ground OUTSIDE a sanctuary it tears a persistent rift; refused inside one — so you
  must explore into the wild. Stepping on a rift crosses to the resource world and a return rift
  auto-opens on the far side.
- Config: `riftsEnabled` / `riftDimension` / `riftTravelCooldownTicks` / `riftTriggerRadius`;
  rifts persist in `config/sanctuary_rifts.json`.
- Cross-dim landing force-generates the destination column before reading its heightmap (prevents
  a void-drop into an ungenerated chunk).

**Rift-world weekly reset** — the gathering world (`sanctuary:resource_world`) can regenerate on a
schedule (or `/sanctuaryrift reset`), preserving a small pad around each rift so nearby bases survive.
Live, no restart; OFF by default (`riftResetEnabled`). It evacuates players, fully unloads the dimension,
clears block/entity/POI region data for non-pad chunks, then restores saves + force-loads. Commands:
`/sanctuaryrift status|reset|reset cancel|reset dryrun`; tuning via `/sanctuary set rift.reset*`.

## 0.8.7.0

Security hardening, Vanilla Tweaks internalization, and native feature migration.

**Security**
- Full RFC-8259 / SNBT escaping of player-controlled strings at every `/summon` and NDJSON sink (defense-in-depth, independent of upstream name validation).
- `/sanctuarygrave claim <id>` now honours the same keeper-held + dimension + 6-block reach gates as the headstone right-click (no remote grave robbery or fee bypass).
- Off-thread, coalesced, atomic grave-store persistence — removes the per-death full-file rewrite (death-spam tick DoS) and the crash-mid-write wipe; adds a grave-store cap.

**Native features** (were opt-in Vanilla Tweaks datapacks; now ship in code, config-toggled)
- `dragon_drops`: the ender dragon drops a renewable dragon egg + elytra each kill — the Sanctuary Crystal recipe needs renewable eggs, so this no longer depends on a datapack that can be silently disabled.
- `bat_membranes`: bats drop a phantom membrane.
- `xp_bottling`: right-click an enchanting table with a glass bottle to store 12 XP as a Bottle o' Enchanting.

**Internal**
- The Vanilla Tweaks crafting tweaks are internalized into one Sanctuary-owned datapack (`sanctuary:crafting_tweaks`); unused bundled datapacks removed.

## 0.8.6.3

Deep-review fixes: guard the stat-board tick against a malformed board (crash), recover grave/kill metrics logs after a write error + JSON-escape player names, and null-safety hardening (Objects.equals on persisted fields, AnchorState deref guards, Locale.ROOT). Published to Modrinth (first 0.8-line release).

# Changelog

All notable changes to Sanctuary (formerly XP Vitality).

## [0.8.3.2] — 2026-07-05

### Fixed — keeper self-heal was unreliable (dup/no-op) and smite missed off-center keepers
Two bugs in the 0.8.3.1 self-heal found in live gmc101 RCON testing.

**Bug A — no exactly-one invariant.** `ensureKeepers` only spawned when it read ZERO keepers and
never removed extras, and its `getEntitiesOfClass` read raced with async chunk-entity loading — so
it both **over-spawned** (a stale-empty read right after a cold-chunk load spawned a keeper on top of
existing ones → 2–3 keepers) and **no-op'd** (a stale-present read right after a kill spawned
nothing → 0 keepers). Fixed to a hard **exactly-one-per-yard** invariant: count keepers within
`Gravekeeper.KEEPER_REACH` (24) of the yard center over the full Y column; if it isn't exactly one,
run `spawnKeeper` — which now **kills EVERY keeper in reach first, then summons one** (idempotent),
so 0→1 and N→1 deterministically, and a lone keeper is left alone (no flicker). Racy reads
self-correct (stale-0 spawns one, stale-N resets to one) and the next pass settles.

**Bug B — smite didn't recognise an off-center keeper.** `smiteYard`'s keeper-presence check reused
the exact smite zone (fence bounds/center + margin, tight Y band), so a keeper a few blocks past the
margin — or a hand-spawned one at a slightly-off spot — wasn't found and the grounds went unguarded
(gmc101: a hand-placed keeper near the yard didn't smite). Fixed by decoupling: keeper presence now
matches any keeper within `KEEPER_REACH` of the yard center (full Y column); the tight zone still
governs which MOBS are struck. A keeper is a keeper wherever it stands near the yard.

`spawnKeeper` and the checks use a Y-explicit `dx/dy/dz` volume / full-column AABB so they don't
depend on the command source's Y. mod_version 0.8.3.1 → 0.8.3.2.

## [0.8.3.1] — 2026-07-05

### Fixed — the Gravekeeper could be lost, and smite depended on the keeper being at the yard
Two issues found on gmc101 during smite verification.

**Keeper loss + self-heal.** A keeper struck by NATURAL weather lightning was converted to a WITCH
(`Villager.thunderHit` → `convertTo(WITCH)`, which does NOT check invulnerability), silently losing
the `sanctuary_gravekeeper` tag — the keeper vanished and nothing re-raised it (`ensureDefaultKeeper`
only acts when there are ZERO yards).
- **`GravekeeperThunderMixin`** cancels `Villager.thunderHit` for keeper-tagged villagers: a keeper
  never converts, burns, or takes lightning damage. (Its own smite bolts are visual-only and never
  call `thunderHit`, so this only guards NATURAL lightning.)
- **`Graves.ensureKeepers` self-heal**: for EVERY yard, if no keeper stands within reach of the yard
  center, re-raise one via `spawnKeeper`. Runs on `SERVER_STARTED` and periodically (~30s). ADOPTS
  an existing keeper in the yard zone rather than double-spawning (and `spawnKeeper` kills any
  near-center keeper before re-summoning, so there is always exactly one). A keeper can no longer be
  permanently lost.

**Smite is NOT player-gated (was a keeper-position issue).** Investigation: the smite sweep runs on
`END_SERVER_TICK` every tick regardless of players, and fires correctly with zero players online as
long as the yard chunk is loaded (force-loaded or player-loaded) — confirmed by a no-player probe
(3 zombies smited with `@a` empty). The gmc101 no-fire was because the (manually replaced) keeper
stood far from the yard center, outside the smite's keeper-search AABB, so `keepers.isEmpty()`
short-circuited. The self-heal re-raising the keeper AT the yard center resolves it. Documented: the
smite requires a keeper standing in the guarded zone (grounds are guarded only while tended); it is
loaded-chunk-scoped, not player-scoped.

mod_version 0.8.3 → 0.8.3.1.

## [0.8.3] — 2026-07-05

### Added — the Gravekeeper smites hostile mobs
Every `graveyardSmiteIntervalTicks` (default 20 = ~1s), each keeper strikes hostile mobs inside its
yard — the fence bounds (auto/default radius-0 yards use a small square around the keeper) expanded
by `graveyardSmiteMargin` (default 10) horizontally, within a ±8-block Y band.

- **No loot, no XP, no transforms (anti-farm).** The kill is `entity.discard()` — a silent removal,
  not a death — so there is NO loot-table roll, NO XP orbs, and no charged-creeper/piglin/witch
  transform. The keeper can't be turned into a Wither/Warden farm. The strike + effects sell it.
- **Sky-dependent strike.** Under **open sky** (per-target sky check): a **visual-only lightning
  bolt** (`setVisualOnly(true)` — no fire, no transform) plus explicit `entity.lightning_bolt.thunder`
  + `.impact` sounds (visual-only bolts don't reliably emit sound). Under a **roof/underground**: no
  lightning (it would clip a ceiling) — instead a dark **soul/sculk burst** (`soul_fire_flame` /
  `soul` / `sculk_soul` particles + `sculk_shrieker.shriek` / `warden.nearby_closer`). Both paths
  finish with a **black smoke cloud** as the mob vanishes.
- **Only hostiles** (`Enemy`/monster category). Players (not mobs), passive/neutral mobs, the
  courier allays (`sanctuary_courier`), and the keepers themselves (`sanctuary_gravekeeper`) are
  never touched.
- **Capped at 4 per keeper per sweep** so a horde isn't a flashing storm — survivors die next sweep.
- **The keeper faces its target**: server-side yaw/head/body rotation only. It stays NoAI /
  stationary / grounded (0.8.1) — no villager AI re-enabled, no pathfinding, no floating.

New config: `graveyardSmiteEnabled` (true), `graveyardSmiteMargin` (10), `graveyardSmiteIntervalTicks`
(20); gated on `gravesEnabled`. Live-tunable via `/sanctuary set graveyard.smite|smiteMargin|smiteInterval`.
The zone predicate is a pure helper (`GraveyardSmite.inZone`, unit-tested). mod_version 0.8.2.1 → 0.8.3.

## [0.8.2.1] — 2026-07-05

### Fixed — the nature-reclaims flora was applied to WILD graves too (should be graveyard-only)
The 0.8.2 podzol → grass → flower aging ran for every grave, including wild ones at the death site,
replacing whatever block was already underneath (k33bz saw podzol appear under wild graves on
gmc101). Flora is now **graveyard-only**: a grave with `inGraveyard == false` gets no
podzol/grass/flower and no `floraStage` — its headstone renders on the untouched original ground.
The gate is `GraveFlora.appliesTo(inGraveyard)` (unit-tested, red-proven).

- Graves record the plot's **`originalGround`** block (optional codec) before the first flora
  replacement, so it can be restored. `Graves.restoreGround` puts it back and clears the flower when
  a graveyard grave is looted, evicted, relocated (resize re-layout), or force-cleared.
- **Migration on `SERVER_STARTED`** (`migrateWildFlora`): for any wild grave (`inGraveyard == false`)
  with a `floraStage`, clear the stage and restore the ground — `originalGround` if recorded, else a
  best-effort restore by sampling the most common solid non-podzol/grass surface among the plot's 8
  horizontal neighbours; if nothing sensible, the flora is left and the coord logged for manual fix.
  This reverts the known gmc101 wild-podzol at (16.5, 2.5) and (8.5, -10.5) on the first fixed boot.

New Grave field `originalGround` (optional, legacy default null). mod_version 0.8.2 → 0.8.2.1.

## [0.8.2] — 2026-07-05

### Graveyard visual + protection overhaul

**(a) Age-fuzzy headstone epitaph.** Line 1 is now just the player NAME (dropped "Here lies").
Line 2 is an epitaph that blurs BOTH cause and time as the grave ages. At death, `capture()` records
the cause category (named-mob killer, fall, fire/lava burn, drown, wither, void, or generic) from
the `DamageSource` plus the in-game death day. Rendered by REAL age (config-tunable):
`< epitaphExactDays` (7) exact — "Slain by a skeleton · Day 16"; `< epitaphVagueDays` (28) — "Slain
by a skeleton, some weeks past"; `< epitaphGenericDays` (90) cause collapses — "Fell in the wilds,
long ago"; beyond — "Lost to time". The sweep re-renders as the tier changes.

**(b) Nature reclaims the plot.** The ground under each grave ages podzol → grass → grass+flower
(`graveFloraGrassDays` 3, `graveFloraFlowerDays` 7). Flora is weighted — common lily-of-the-valley /
oxeye daisy / white tulip, rare wither rose (`graveWitherRoseChance` 0.05, keeps its real wither
hazard). Driven by the grave sweep, save-on-mutation.

**(c) Grave protection.** `PlayerBlockBreakEvents.BEFORE` now cancels breaking a grave's plot
ground (podzol/grass) and the grave block for EVERYONE incl. the owner (Flan only stopped
non-owners — the reason the gravel under a grave could be dug out). Applies to graveyard and wild
markers. The FLORA on top stays harvestable by anyone. The fence is left editable (needed to
resize); a clean seam remains for the 0.9.0 night-only dig-up exception.

**(d) Resizable graveyard.** Re-running the effigy ritual as the SAME owner now RESIZES the yard
if the new flood-filled bounds are strictly larger and still contain every resting grave: the yard
bounds/center/radius update and its graves are re-laid into fresh plots. A smaller pen, or one that
would strand a grave, is rejected. Still one yard per sanctuary.

**(e) Admin force-clear.** `/sanctuarygrave clearworld [includegraveyard]` (op level 2): every
loot-bearing grave's headstone is removed and its inventory moved into the nearest gravekeeper's
hold (`heldByKeeper`, reclaimable via the keeper dialog — nothing lost); empty/looted graves have
their marker + entry deleted. Default = wild graves only; `includegraveyard` also clears in-yard
graves and their plot ground. Refuses if no graveyard exists (nowhere to hold loot). Also added a
debug `/sanctuarygrave setage <days> [id]` (op level 2) to drive the epitaph/flora aging in tests.

**(f) Default gravekeeper.** On `SERVER_STARTED`, if no graveyard has been consecrated yet but at
least one sanctuary anchor exists, a stationary keeper (NoAI, per 0.8.1) is raised beside the OLDEST
anchor as a HOLD-ONLY yard (`radius 0`, no physical plots — a pure reclaim/hold hub). So drift,
`clearworld`, and "nearest keeper hold" always have a target even before anyone builds a graveyard;
`clearworld` no longer hits its "no graveyard" path in practice (the guard stays for
`graveDefaultKeeper=false`). Consecrating a real graveyard UPGRADES the default in place — the
keeper moves to the consecrated ground, held graves carry over, and the "already has a graveyard"
check excludes the auto/default yard. Gated by `graveDefaultKeeper` (default true). Yards gain an
`auto` flag (legacy default false). Also added debug `/sanctuarygrave defaultkeeper` (op level 2)
to drive the check without a restart.

The public-grave status no longer HIDES the epitaph — a public grave keeps its fuzzy epitaph and
shows its status via the red label color instead.

Grave records gain `deathCause` / `killerName` / `deathDay` (optional, legacy defaults) plus
rendered-stage markers. New config: `epitaphExactDays`, `epitaphVagueDays`, `epitaphGenericDays`,
`graveFloraGrassDays`, `graveFloraFlowerDays`, `graveWitherRoseChance`, `graveDefaultKeeper`.
mod_version 0.8.1 → 0.8.2.

## [0.8.1] — 2026-07-05

### Fixed — Gravekeeper wandered out of its pen
Ritual-consecrated keepers were spawned with full villager AI (`NoAI:0b`), so they constantly
pathfound toward the fence and looked broken — contradicting the "still cleric" intent. ALL keepers
now spawn stationary (`NoAI:1b`); the `wander` code path is removed. A NoAI villager still fires the
right-click use handler, so the summon dialog opens unchanged. (`GraveyardRitual` now calls the
plain `spawnKeeper`.)

### Fixed — allay courier never flew; grave "returned" with no visible courier
`spawnCourier` command-summoned the allay, then re-found it with
`getEntitiesOfClass(..., m -> m.entityTags().contains(COURIER_TAG))`. That lookup raced (the freshly
command-summoned entity wasn't reliably in the entity index in the same call), so it returned null:
`run.allay` was null → the outbound/inbound lerp was skipped (no fly-away) and `discard()` was
skipped (the allay stood orphaned in the yard) while only the grave-move completed.

NOTE on the root cause: `entityTags()` is NOT the entity-type registry tags — in 26.x it reads the
same `tags` field `addTag()` writes (the command/scoreboard `Tags:[...]` set), so the tag match
itself was correct. The failure was the command-summon-then-search race, not the accessor. Fixed by
spawning the courier through the entity API (`EntityType<Allay>` from the registry →
`create(level, COMMAND)` → `addFreshEntity`) so the animation holds a DIRECT reference — no lookup.
The courier is now also `NoGravity` (won't sink between teleports) plus NoAI/Invulnerable/
PersistenceRequired/Silent/`COURIER_TAG`.

Added `Gravekeeper.sweepOrphanCouriers`, run at courier-run start, at completion, and on
`SERVER_STARTED` — the last reaps couriers already orphaned in gmc101 yards by the buggy build the
first time 0.8.1 boots.

## [0.8.0] — 2026-07-05

### Changed — the Sanctuary Crystal is now a crafting chain, not a placed altar
The old placed-altar ritual (`SanctuaryRitual` — beacon + conduit + dragon egg + 2 sponge +
inventory reagents, fired by a block-place) is **retired**. The crystal is now made at a crafting
table through two **component-aware special recipes** plus a lava temper. The recipes are
`CustomRecipe` subclasses with registered `RecipeSerializer`s (the mechanism vanilla uses for
map-cloning / firework crafting) so `matches()` inspects stack *components* — a vanilla JSON recipe
would accept any player head, which is wrong. Results are computed server-side, so vanilla clients
craft everything unmodified.

- **New items** (textured player heads, profile-identified, anvil-proof — the `WildEssence`
  pattern): **Wild Membrane (Raw)** (`WildMembraneRaw`, fire-resistant via the vanilla
  `minecraft:damage_resistant` / `is_fire` component so it survives lava) and **Wild Membrane**
  (`WildMembrane`).
- **Raw Wild Membrane** (shapeless): 1 Wild Essence + 2 Phantom Membrane + 2 Sponge → Wild
  Membrane (Raw).
- **Lava temper** (server-side, no mixin, no furnace): a Raw Wild Membrane item entity resting in a
  `lava_cauldron` (strictly lava) is tempered after ~4s of bubbling into a Wild Membrane; the lava
  cauldron empties to a plain cauldron (`beaconLavaConsumed`, default true).
- **Sanctuary Crystal** (shapeless, full 3×3): 1 Wild Membrane + 1 Conduit + 1 Dragon Egg +
  3 Bottle o' Enchanting + 1 Ominous Bottle + 1 Rabbit's Foot + 1 Poisonous Potato → the unchanged
  Sanctuary Crystal. (The crystal item, its profile identity, and all anchor behavior are
  untouched.)

### Changed — Wild Essence drops simplified; crystal mob-drop removed
Wild Essence now drops only from **player-attributed** kills of a **Warden** (guaranteed,
`wardenEssenceChance` = 1.0) or the top scaling tier **Nightmare** (tier 4, `nightmareEssenceChance`
= 3%); nothing below Nightmare drops it. The old **Sanctuary Crystal mob-drop** (`crystalDropMinTier`
/ `crystalDropChance`, 3% from Ferocious+ kills) is **removed** — the crystal is craft-only now.

### Added — debug command backends for the bot harness
`/sanctuary membrane give raw|cooked` and `/sanctuary testcook <x> <y> <z>` (force-temper a raw
membrane over a lava cauldron), alongside the existing `/sanctuary crystal give` and
`/sanctuary essence give`.

## [0.7.1] — 2026-07-04

### Fixed — CRITICAL: graves no longer destroy your inventory
`Graves.capture()` cleared the dying player.s inventory and created the grave but never
assigned the captured items to `grave.items` — the items were orphaned and lost, and the grave
came up empty (you were told "Your belongings rest in a grave" but claiming it gave nothing).
Present since graves shipped. One-line fix: the captured items are now stored on the grave.
Deaths preserve your inventory as intended. (Caught by the multi-bot faction test harness.)

### Testing — expanded pure-logic unit coverage (no behavior change)
Extracted the game-independent time/string/int math still trapped in Minecraft-coupled classes
into standalone, testable helpers (same pattern as `SurvivalLogic`), then had the coupled classes
call the helpers. Pure refactor + tests — the jar behaves identically; each extraction is a
call-through verified to return exactly what the inline code did.

- **`grave/GraveLifecycle`** — the grave-timing predicates lifted out of `Graves`: `isPublic`,
  memorial-decay eligibility, and drift eligibility (millis + config-value in, boolean out).
- **`FeralEggNames`** — Feral Egg name/star-lore parsing lifted out of `FeralEgg`: `parseStars`,
  the star-glyph line detector, and the lore-line star counter.
- **`anchor/AnchorCapRules`** — the Warden-tier → anchor-cap progression lifted out of
  `PlayerProgress`: required-tier-for-next-raise and the bounded one-step raise decision.
- **`anchor/AnchorFuel`** — the fuel/upkeep math lifted out of `AnchorUpkeep` and
  `AnchorState.PlacedAnchor`: exempt/active/hours-left, the bank cap, fed-expiry, and accepted-item
  count.
- **`RespawnLedger`** — the remaining death-ledger update rule lifted out of `RespawnChoice`:
  decay (via `SurvivalLogic`) → milestone reset → accumulate the per-death surcharge.

32 new boundary-focused JUnit tests across `GraveLifecycleTest`, `FeralEggNamesTest`,
`AnchorCapRulesTest`, `AnchorFuelTest`, and `RespawnLedgerTest`.

## [0.7.0] — 2026-07-04

### Added — The crafted sanctuary
A **build-it ritual** alternative to lucky Sanctuary Crystal drops, in the mod's established
ritual idiom (structure + trigger block + validity check + consumed components + dramatic
effect + spawned result). It feeds the existing anchor system — the result is a normal Sanctuary
Crystal, so both paths converge.

- **Wild Essence** — a new textured player head (a glowing ender-eye), anvil-proof by profile
  name exactly like the Sanctuary Crystal. A **ritual reagent**, not an anchor. Give with
  `/sanctuary essence give`.
- **Drops.** A **Warden** kill now *guarantees* 1 Wild Essence (pairs with the existing
  Warden→anchor-cap attunement — one fight, both rewards). Other hostiles drop it by a
  tier-scaled chance, tier 2+ (Savage+) only: `wildEssenceChanceSavage` / `Ferocious` /
  `Nightmare` (defaults **0.005 / 0.02 / 0.08**). Toggle `wildEssence`; disable all of it with
  the same toggle.
- **The ritual.** Place a **conduit on a beacon**, a **dragon egg on the conduit**, and **2
  sponges** within 2 blocks — while holding **1 Wild Essence + 2 phantom membranes** in your
  inventory. Placing the conduit *or* the capstone dragon egg fires the check. On success the
  beacon, conduit, dragon egg, and 2 sponges vanish, the reagents are consumed, a flash +
  end-rod + beacon/conduit sound plays, and you receive a **Sanctuary Crystal**. Missing a piece
  shows an actionbar hint and touches nothing.
- **Crafting-only servers.** The drop path stays (`crystalDropChance`); set `crystalDropChance=0`
  to make the ritual the **only** route to new sanctuaries.

New config: `wildEssenceEnabled`, `wildEssenceChanceSavage/Ferocious/Nightmare`
(live-tunable: `essence.chanceSavage` etc.). Docs: ANCHORS.md gains "Crafting a sanctuary";
MECHANICS.md gains Wild Essence, the ritual recipe, and the drop tables.

## [0.6.1] — 2026-07-04

### Added — Dialog input controls (26.x native)
The anchor, respawn, and Gravekeeper dialogs gain **text fields and pickers**, built on the
26.x server-dialog INPUT system (`net.minecraft.server.dialog.input.*`) — values submit into
permission-0 backend commands via `$(key)` template substitution. No client mod.

- **Name your sanctuary.** The anchor menu gains a *Name this sanctuary* button (owner or
  creative only) opening a text input (up to 24 chars). The name shows on the floating anchor
  label — above the fuzzy upkeep timer — and in `/sanctuary anchor list`. Backed by the new
  permission-0 `/sanctuaryrename` command, acting on the nearest owned anchor within 6 blocks.
  Section signs are stripped so names can't inject colour codes.
- **Choose where you wake.** A player who owns **two or more active sanctuaries** gets a
  single-option picker on the respawn dialog to choose which one to wake at (free — it just
  redirects the free respawn); the nearest-to-death is pre-selected as the default. Single-anchor
  players are unaffected. Backed by permission-0 `/sanctuarywake`.
- **Search the Gravekeeper's ledger.** When the keeper holds or can summon many estates, a
  *Search owner* text field + *Filter by owner* button re-opens his dialog filtered to matching
  owner names (case-insensitive substring), with a *Show all* reset. Backed by
  `/sanctuarygrave search`.

Feral-egg wager sliders (a `number_range` use) are **deferred** — see `SPEC.md`: they need a
betting/market mechanic that does not exist yet.

## [0.6.0] — 2026-07-03

### Added — Graves & Graveyards (System 10)
Grave lifecycle events stream to `config/sanctuary_grave_logs/*.ndjson` (created / drifted /
held / claimed / summoned / decayed, with actor + `robbery:true` on non-owner claims), and two
new scoreboard objectives feed the stat boards and external dashboards: `sanct_graves` (made)
and `sanct_robbed` (robbed, credited to the robber). `/sanctuarydanger status|reset` (ops)
finally exists — reset re-zeroes the persisted world-age epoch, which dashboards can watch to
lap leaderboard seasons.
Death seals your inventory into a **grave** at the death site — JSON-backed (despawn/hopper
proof), headstone of block-display stone with your own shrunk head affixed on top, owner-only.
After `grave.driftHours` (24h real time) it **drifts** to the nearest sanctuary graveyard;
after `grave.publicHours` (48h) the label turns red and anyone may rob it. Looted stones crack.
Ops consecrate yards with `/sanctuarygraveyard set [radius]` — grid plots, plus the
**Gravekeeper**: a still cleric whose dialog summons your loot-bearing graves from the wild or
rival cemeteries (for a fee) — delivered by an **allay courier** that flies off, vanishes, and
returns to settle the stone into the next open plot. Claiming from a yard costs a small toll;
the free option is the walk. Plots are **1x3** -- headstone plus two open blocks fronting a
walkable lane, stones shoulder-to-shoulder (display slabs never connect). A **full yard makes
room**: oldest looted memorial cleared first; failing that the oldest unlooted grave enters the
**Gravekeeper's hold** -- off the lawn, loot intact, reclaimable via his menu with fees and the
48h public timer still applying. Overflow abuse is visual, never a broken mechanic.
**Wild** looted memorials crumble to ash after `grave.memorialDecayDays` (14 real days, 0 =
never); cemetery stones never decay — eviction is the yard's only groundskeeper. Unlooted
wild graves stand where they fell (public after 48h) and drift to the nearest graveyard only
after `grave.driftHours` (default 21 days). Loot never decays.
**Survival consecration ritual**: no command needed — inside your own sanctuary, fence a pen
(9x9 up to 81x81, gate allowed), build an iron-golem body and crown it with a skeleton or
wither skeleton skull. The effigy is consumed and the Gravekeeper rises — wandering his
grounds freely, never past the fence. One graveyard per sanctuary, owner-bound.

### Added — Native [AFK] tag
Idle players (no movement or camera turn for `afk.minutes`, default 5) get a gray **[AFK]**
prefix in the tab list and a quiet chat notice; any input clears it. No scoreboard teams
touched, so it stacks cleanly with the bundled *name colors* pack — the reason VT's own afk
display pack couldn't be used. Toggle `afkTag`.

### Added — Mob-griefing refinements
- **Creeper terrain mercy** (`creeperTerrainProtection`, on): creeper blasts hurt entities at
  full strength, but the only blocks that ever break are **player-placed doors and their
  threshold** (`frameRadius`) — same registry as frame smashing. The world never craters;
  your doorstep still breaches. TNT/ghasts/beds/crystals untouched.
- **Endermen clone, don't steal** (`endermanCloneNotSteal`, on): the world keeps its block;
  the enderman carries away a copy (worst case it plants a stray mundane block later).
  Both replace the blunt VT anti-grief packs with siege-aware versions — the VT packs remain
  bundled for servers that want total protection instead.

### Added — Stat boards (holographic leaderboards)
`/sanctuaryboard add <objective> [title]` (ops) mounts a fixed text-display leaderboard facing
you — top 10 of ANY scoreboard objective, refreshed every 5s, persisted across restarts
(`/sanctuaryboard remove` deletes the nearest). Pairs with the bundled VT stat packs: enable
`track_raw_statistics` and any vanilla stat becomes wall art. Sanctuary maintains its own
objectives: `sanct_hatched` (destined chicks hatched), `sanct_gen_best` (deepest bloodline
generation — the server's breeding crown), `sanct_toll` (levels paid to the death toll).

### Added — Respawn choice: your soul settles (System 9)
Death sends you to the **nearest active sanctuary, free** — then a native dialog offers paid
upgrades: **return to bed** (5% of the level you died with) or **resurrect where you fell**
(15% — the corpse-run skip). No sanctuary anywhere? Vanilla's spot stands and only resurrect
is offered. Costs come on top of normal soul retention; the free option never charges, so a
bad streak can't spiral you to zero.

**The death toll**: every death raises your personal surcharge (+25% of the base price,
configurable). It decays with time *played* (default 1% per 10 minutes — the PLAY_TIME stat,
so it can't be waited out offline) and **clears completely when you reach a new XP milestone**.
Config: `respawnChoice` toggle, `respawn.bedCost` / `respawn.backCost` /
`respawn.escalationPerDeath` / `respawn.escalationDecayPer10Min` / `respawn.minCostLevels`.
Ledger persists in `config/sanctuary_deaths.json`. Vanilla clients get the full dialog —
same 26.x server-dialog system as the anchor menu.

### Added — Bundled Vanilla Tweaks (all opt-in)
59 [Vanilla Tweaks](https://vanillatweaks.net/) datapacks + crafting tweaks now ship inside the
jar as built-in datapacks — **all disabled by default**, enabled individually and per world with
vanilla `/datapack enable "sanctuary:vt/<name>"` (list them with `/datapack list available`).
No separate downloads, no extra jars to keep updated.

Datapacks: anti creeper/enderman grief, armor statues, coordinates hud, double shulker shells,
dragon drops, fast leaf decay, more mob heads, multiplayer sleep, player head drops, silence
mobs, xp bottling, track statistics + track raw statistics (all vanilla stats as scoreboards). Crafting tweaks: back to blocks, craftable gravel, double slabs, dropper to
dispenser, universal dyeing, unpackable ice.

Notable synergies: **dragon drops** makes the dragon egg renewable (each respawned dragon drops
one), and **xp bottling** lets veterans bottle their life force — both deliberate fits for the
sanctuary economy. Attribution in `credits.txt`; bundled per the Vanilla Tweaks terms.

### Added — Feral Eggs (breed your way to Nightmare poultry)

Feature concept by **Zugzuggin'** — every Feral Egg carries the credit in its lore.

- **Contaminated clutches**: an egg appearing within a block of a living feral (rabid) hen
  becomes a **Feral Egg** at her tier — still a vanilla egg, always named plainly "Feral Egg";
  the tier lives in the name's *color* (Savage gold, Ferocious red, Nightmare dark red), which
  an anvil cannot forge. Grades stack separately and trade cleanly.
- **Star quality = generations**: every Feral Egg carries 0–5 stars as a gold line atop its
  tooltip — the bloodline's depth. A wild-turned hen lays 0★; each destined generation lays one star deeper
  (cap 5★). The hen herself never shows stars — the lineage hides in her blood (an invisible
  tag) and only reveals itself on her eggs.
- **The hatch gamble** (odds by stars — normal chick / tier down / same / tier up):
  0★ 90/–/9/1 · 1★ 75/5/19/1 · 2★ 66/8/24/2 · 3★ 50/10/35/5 · 4★ 33/10/47/10 ·
  5★ 25/10/45/20, clamped Savage..Nightmare. Most eggs hatch ordinary chickens — five lucky
  generations stand between a wild Savage hen and true 5★ Nightmare stock.
- **The turn**: a destined bird goes feral the moment it loads as an adult — anywhere, no zone
  or chance roll (the gamble already happened). Sanctuaries still pacify it while it stands
  inside (the revert holds); the destiny survives, and the wilds wake it again. Turned animals all read **Feral <name>** — color alone tells the tier. Arena fights,
  wilderness ambushes, and gift-wrapped livestock are all now on the table.
- **Frontier ranching (by design)**: a pacified bloodline hen inside a sanctuary lays *plain*
  eggs — starred eggs only come from a hen that is actively feral, which only happens outside
  sanctuary ground. Store your prize stock safely at home; to harvest, run a coop in the wilds
  and defend it. Sanctuaries are literally that — safe. Risk is the price of Nightmare poultry.
- **Feral eggs smolder**: a dropped feral egg emits a subtle red dust mote — still a plain
  vanilla egg item, the aura sells it.
- Config: `feralEggsEnabled` under `mobscaling`; the star table lives in code.
- No new mixins — laying, hatching, and turning all ride the existing entity-load hooks, so the
  feature is identical on every supported Minecraft version.

## [0.5.1] — 2026-07-03

First multi-version release: jars for **Minecraft 26.2** (`main`) and **26.1.x** (branch
`26.1`), named `sanctuary-0.5.1+<mcversion>.jar`.

### Added
- **Native-dialog anchor menu** alongside the sgui furnace menu (A/B), with polish pass:
  text-first dialog, Owner label, compact 8-char anchor id.
- **Per-anchor UUIDs**: precise admin targeting and a filterable
  `/sanctuary anchor list [selector]` (full/8-char id, owner name, `wild*cards`).
- **Admin anchor time commands**: `/sanctuary anchor time add|set <hours> [selector]` —
  nearest anchor by default, or every anchor matching the selector.

### Changed
- Two-line anchor label: name over timer.
- Init log reports the actual running Minecraft version; the Warden anchor-cap check is
  version-stable (`instanceof`) so the same source compiles on 26.1.x and 26.2.

### 26.2 port notes
- Pins: fabric-api 0.154.0+26.2, sgui 2.1.0+26.2. **Flan integration is inert on 26.2**
  (no Flan build published yet; it activates automatically once Flan ports, no update needed).

## [0.5.0] — 2026-07-02

### Renamed
- **xpvitality → Sanctuary** (`com.k33bz.sanctuary`, `/sanctuary`, `config/sanctuary.json`).

### Anchors reimagined
- **Sanctuary Crystal replaces beacon + dragon egg**: a textured player head IS the anchor.
  Drops from tier-3+ (Ferocious+) mobs killed by players (3%); place to raise a sanctuary,
  break to recover it. `/sanctuary crystal give` for admins.
- **Upkeep & decay**: fresh crystals carry 24 h; emeralds add 2.5 h, emerald **blocks 24 h
  (1 block = 1 day, ~6.7% more efficient than loose)**, bank cap 1536 h (= one stack of
  blocks). Dry anchors go **dormant** (no safety, claim released, raidable) and only a
  **dragon egg** (+7 days) rekindles them. Decay runs on real server time — offline players'
  anchors need banked fuel, and ANY player may refuel.
- **Visual state language**: spinning shell = alive, still = dormant, campfire smoke = final
  24 h; label "Sanctuary Anchor (fuzzy timer)" in purple (heats to red), gold for eternal.
- **Furnace-style menu** (empty-hand click): fuel input (left = stack, right = one), live
  per-second countdown with owner + UUID, flame gauge = banked fraction.
- **Anchor cap progression**: start at 1; Warden kills of rising tiers raise it (any → 2,
  Feral+ → 3, … Nightmare), max 3 unless admins `/sanctuary cap set`. Min spacing 192 blocks.
- **Flan integration** (soft dep): active anchors auto-carry an admin claim (r16); released on
  dormancy/break. **fabric-permissions-api** bundled: `sanctuary.anchor.create/break/admin`.
- **Spawn suppression**: no natural hostile spawns inside active sanctuaries.
- **Sanctuary revert**: buffed mobs (and their scaled XP) revert to vanilla inside safe zones.

### World & combat
- **Dimension gating**: scaling/anchors Overworld-only (`scalingDimensions`); Nether/End vanilla.
- **Danger rebalance**: `perDayWeight` 0.02→0.0005 (was capping in ~2.5 real days),
  `perBlockWeight` →0 (double-dipped with mob attributes); `/sanctuary danger status|reset`
  re-zeroes the age pressure via a persisted epoch.
- **Enemy-wide scaling**: slimes, phantoms, ghasts now scale (were Monster-gated).
- **Indirect damage scaled**: projectiles/explosions from buffed mobs (arrows, creepers, ghast
  fireballs) now carry the attacker's multiplier; PvP excluded from world-danger scaling.
- **Fuzzy zone edges** (σ=12% per spawn) and an optional `damageCurveExponent` (damage+XP).
- **Hunters** (follow-range up to 3×), **door-breakers** (any difficulty past 1000 blocks,
  distance-scaled chance), **frame smashing** (soft blocks around player-placed doors when the
  path is blocked), **rabid wildlife** (25% of Savage+ animals hunt players).
- **Threat readout**: boundary + login actionbar messages with a personalized 5-skull scale.
- **Soul retention**: death keeps 30% of levels +5%/milestone (cap 80%) — veterans lose
  proportionally less. Vanilla recovery orb unchanged.

### Observability
- **Spawn-source tags** (invisible) on every mob; **kill-metrics ledger** (64-block cells,
  `/sanctuary metrics top`) and **NDJSON kill event log** (per-day files, SQLite-convertible).

## [0.4.0] — 2026-07-01 (in progress)
### Added
- **System 7 — spawn-based wild-mob difficulty.** When a hostile spawns, it's buffed by its distance
  from the nearest sanctuary anchor: health/damage/speed scale up (`mobscaling.*PerBlock`, capped at
  `mobscaling.maxMultiplier`, default 8×). Buffs are **permanent attribute modifiers baked into the mob's
  NBT** at spawn — so a wildlands monster stays strong even if it chases a player into a safe zone.
  Mobs inside a safe zone stay vanilla-strength.
- **Tiered threat names + particles**: buffed mobs get a coloured title by tier
  (Feral → Savage → Ferocious → Nightmare) and emit an escalating particle aura near players
  (smoke → angry → flame → soul-fire). Config: `mobscaling.*` knobs + toggle `mobscaling`.
- Verified live via console: a zombie at 2000 blocks = 76 HP "Savage Zombie", at 8000 = 160 HP (capped)
  "Nightmare Zombie", at spawn = vanilla 20 HP.
- **Sanctuary anchor = beacon + seated dragon egg** — right-click a real vanilla beacon while holding a
  dragon egg to seat the egg inside it and form a safe anchor (protects a 128-block region; wildlands stay
  lethal). The egg shows as a **shrunk `block_display`** floating in the beacon (`anchor.eggScale`/
  `anchor.eggHeight`, live-tunable). Anchor beacons suppress the vanilla beacon UI; breaking the beacon
  pops the egg back out and deactivates. Persists in `config/xpvitality_anchors.json`. Both the
  world-danger mixin and wild-mob spawn scaling use the nearest of config + placed anchors.
  **All vanilla blocks/entities → renders natively on every client (vanilla or modded), no custom content.**
- **Wild-mob XP reward** — deeper mobs drop proportionally more XP (`mobscaling.xpPerBlock`, cap
  `mobscaling.xpMax`, default 20×), via an access-widened `Mob.xpReward` set at spawn. Braving the death
  zone is a high-risk XP goldmine (and XP is the mod's survivability currency).
- **Balance:** linear frontier curve, damage **+1×/1000 blocks**. Split the single cap into
  independent caps — `damageMax` **60×** (deep wildlands one-shot fresh AND geared players),
  `speedMax` **1.4×** (fast but controllable), `healthMax` **12×**. The ≤~8k playable zone stays
  balanced (under the caps); beyond it becomes a true death zone. Verified: a Nightmare mob at
  (40000,40000) = ~172 damage, 1.4× speed, ~20× XP.

### Changed
- **Dropped Polymer.** The anchor was briefly a Polymer custom block/item, but Polymer's vanilla-disguise
  does not apply to clients that run Polymer themselves without this mod (they get raw magenta/missing-
  texture) — common on modpacks. The beacon+dragon-egg approach is bulletproof on all clients.

### Verified (server-side, via console)
- Beacon+egg → `Sanctuary anchor formed`; remove egg → `removed`; JSON updates correctly.
- Mob scaling, split caps, and XP reward all confirmed on summoned mobs at distance.

## [0.3.0] — 2026-06-30
### Added
- **Bonus max-health hearts** at level milestones (default 10, 25, 50, 100, 250, 500, …) — one heart
  each, via a transient `max_health` attribute modifier. Vanilla clients render the extra hearts.
- **Absorption "XP shield"** (yellow hearts): `(level/milestone − 1) × maxHealth`, e.g. level 15 → 50%,
  level 40 → 60%, resetting each milestone. Clamped by `shieldMaxFraction`; topped up each interval.
- **Underwater breath** (System 6): the `OXYGEN_BONUS` attribute scaled by level (`oxygen.perLevel`,
  cap `oxygen.max`) — air lasts ~`(bonus+1)×15s`, so a level-500 player is ~2 hours (effectively can't drown).
- **Shield out-of-combat cooldown**: the shield only refills after you've been clear of damage for
  `max(shield.cooldownMin, shield.cooldownBase − milestones × shield.cooldownPerMilestone)` seconds
  (default 10s, −1s/milestone) — so it no longer regenerates mid-fight.
- New config + `/xpvitality` knobs: `armor.perLevel`, `armor.max`, `hearts.hpPerMilestone`,
  `shield.maxFraction`, `oxygen.perLevel`, `oxygen.max`, `shield.cooldown{Base,PerMilestone,Min}`,
  and toggles `armor`, `hearts`, `shield`, `breath`.

### Changed
- **Damage mitigation is now real vanilla armor** (`armor.perLevel`, capped at `armor.max`), shown as
  armor icons. Replaces the flat "%-per-level" mixin math; the world-danger mixin still scales damage up
  first, so vanilla armor reduces afterward. Removed `mitigation.*` config keys.
- **Faster emergency heal**: `regenHealPerInterval` 1.0 → 2.0 (~1 heart/sec while hurt and holding XP).
- Player tick loop now refreshes attributes/shield every interval regardless of whether regen is enabled,
  and tracks a per-player last-damage time (via the damage mixin) for the shield cooldown.

### Fixed
- **Shield no longer refills mid-combat.** Vanilla deletes the absorption effect the instant it hits 0,
  which the code mistook for a first-time grant and re-applied immediately. Refills are now strictly gated
  by the out-of-combat cooldown; a depleted shield stays gone until you break contact. (Verified live via
  server-console telemetry.)

### Verified
- Compiles and unit-tested against real 26.1.2 jars; all attribute/effect API symbols confirmed via `javap`
  (note: the class is `net.minecraft.resources.Identifier`, not `ResourceLocation`, in un-obfuscated 26.x).
- Runtime-verified on a live 26.1.2 client: hearts, armor icons, shield + cooldown, breath, and the
  full damage cascade (shield → lethal save) all confirmed via server-side entity-data sampling.

## [0.2.1] — 2026-06-30
### Added
- **In-game config commands** (`/xpvitality`, op / level 2+): `list`, `get`, `set`, `toggle`,
  `save`, `reload`, and `anchor list|add|clear`. Changes apply live (the tick handler and damage
  mixin read config fresh each tick/hit); `save` persists to the json, `reload` reads it back.
- All command handlers wrapped so failures log a full stack trace instead of a bare dispatcher message.

### Verified
- Runtime-tested on a real 26.1.2 dedicated server: `set mitigation.max 0.55` applied instantly,
  `toggle danger` disabled the system live, and `save` persisted both to `config/xpvitality.json`.

## [0.2.0] — 2026-06-29
### Added
- **System 4 — world-danger damage scaling**: mob damage scales with world difficulty, world age, and
  distance from configurable safe anchors; out-paces mitigation so high-level players still face rising pressure.
- Folded world scaling into `LivingEntityDamageMixin` ahead of mitigation (no new hook).

### Changed
- Spec bumped to four systems.

### Verified
- Compiles and tests green against real Minecraft 26.1.2 jars (Loom 1.17.13, Loader 0.19.3,
  Fabric API 0.153.0+26.1.2, Java 25). All `VERIFY` placeholders from the original draft resolved against
  the actual un-obfuscated symbols.

### Known / parked for 0.3.0
- Lethal save scales on hit magnitude, not true overkill-beyond-remaining-HP.
- Danger anchors are a manual config list; no village/structure auto-detection yet.

## [0.1.0] — initial design
- System 1 (passive regen), System 2 (level mitigation), System 3 (XP-funded lethal save).
- Server-authoritative; vanilla clients can connect.
