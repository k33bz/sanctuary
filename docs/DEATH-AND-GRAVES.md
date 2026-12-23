# Death, Respawn & Graves — your soul settles

## Respawn choice

Death sends you to the **nearest active sanctuary, free**. A dialog then offers upgrades,
priced as a fraction of the level you died with:

| Option | Cost | Notes |
|---|---|---|
| Rest here | free | beyond normal [soul retention](VITALITY.md), nothing charged |
| Return to bed | 5% | only if you have a bed/respawn point set |
| Resurrect where you fell | 15% | the corpse-run skip — your grave is right there |

**The death toll**: each death adds +25% to those prices. It decays 1% per 10 minutes
*played* (offline time doesn't count) and **clears entirely at your next XP milestone**, the
moment you reach it — climbing is cleansing. The free option never escalates, so a bad streak
can't spiral you out.

- **Where it applies**: only when you respawn in the Overworld (a scaling dimension). If your
  respawn point is a charged anchor in the Nether or a bed in the gathering world, you wake there
  as in vanilla, with no offer. An offer can only be used in the world you woke in.
- **Immunity**: nothing can hurt you while you choose. It ends when you choose, when you walk more
  than 5 blocks away, or at once when you attack. The offer itself stays open until it times out.
- **Safe ground**: a paid option looks for a place to stand within 4 blocks. If there is none (open
  sea, a lava lake) it refuses and charges nothing.

## Graves

Your inventory seals into a grave at the death site: a headstone bearing **your own face**,
despawn-proof, hopper-proof (items live in the mod's ledger, not the world). Right-click to
claim. Timeline in **real hours**:

| Age | State |
|---|---|
| 0–48h | at the death site, owner-only |
| 48h | label turns red — **anyone may rob it** where it fell; robbed stones crack. A wild grave can also be **dug up** at night: some stacks shatter, and the dead may object |
| 14 days | robbed **wild** stones crumble to ash (cemetery stones never decay) |
| 21 days | a still-unlooted grave **drifts** to the nearest sanctuary graveyard (claim fee applies there) |

Loot never decays — timers only ever move it or expose it, never delete it. The same goes for the
limits: with more than 8 unclaimed wild graves (`graveMaxPerOwner`) your oldest moves into the
nearest **keeper's hold**, in another dimension if its own has no graveyard; when the server holds
3000 graves (`graveMaxTotal`) looted stones go first. With no graveyard anywhere, nothing moves.
Items with **Curse of Vanishing** vanish on death, as in vanilla.

Items a server update can no longer read stay in the grave, which then never counts as looted; the
server log names the grave.

**The headstone remembers, then forgets.** Line 1 is your name; line 2 is an epitaph that blurs
with age — exact cause + in-game day when fresh ("Slain by a skeleton · Day 16"), then "some weeks
past", then the cause collapses to a place ("Fell in the wilds, long ago"), and finally "Lost to
time". Nature reclaims the plot too: the ground turns from freshly-turned podzol to grass, and after
a week a flower blooms (rarely a wither rose — mind the thorns). The grave block and its ground are
**unbreakable by anyone, owner included** — only the flower on top can be picked. Out in the wild
that ends once the grave is looted.

## Graveyards & the Gravekeeper

**Consecration ritual** (survival, no commands): inside your *own* living sanctuary (the whole pen
must lie within its radius, and on no one else's Flan claim), fence a pen —
9×9 up to 81×81 inside the fence, gate allowed — and build an iron golem body crowned with a **skeleton or
wither skeleton skull**. The effigy is consumed; the **Gravekeeper** rises, a still cleric
standing vigil over his grounds. One graveyard per sanctuary. (Admins: `/sanctuarygraveyard set`.)
Inside the fence nobody can break or place blocks or empty a bucket (`graveyardYardProtect`).

**A graveyard needs its sanctuary.** If the crystal goes, you have 24 real hours
(`graveyardOrphanHours`, 0 = no limit) to raise one of your own that covers the whole pen: it takes
the graveyard over, graves and all, so moving or re-placing a crystal costs nothing. After that the
graveyard is given up the next time its ground is loaded: unclaimed graves go to the nearest other
keeper's hold, looted stones and the keeper vanish, and the ground is ordinary again. It stays if
there is no other graveyard. Graveyards an admin made by command, and those from before
0.8.17, are never given up.

**The keeper guards the ground.** Once a second (`graveyardSmiteIntervalTicks`), the Gravekeeper
strikes any hostile mob inside the graveyard — the fence plus a `graveyardSmiteMargin` (default
10-block) skirt — and it **vanishes in a black cloud**. Under open sky it's a *visual-only* lightning
bolt with thunder; under a roof it's a dark soul/sculk burst instead (no lightning through a
ceiling). Either way it **drops nothing and gives no XP** — the keeper is a guardian, not a mob farm
(no Wither/Warden harvesting) — and never sets the fence alight or transforms a mob (no charged
creeper, no piglin). Players, animals, and the keeper's own allays are safe. Up to 4 mobs per pass;
the rest wait a beat. The keeper turns to face what it smites (still stationary — no wandering).
Toggle with `/sanctuary set graveyard.smite`.

**Outgrew it?** Re-run the effigy ritual with a *larger* fence around the same yard — as long as
the new pen still encloses every resting grave, the graveyard **resizes** and re-lays its graves
into the wider ground. A smaller pen (or one that would fence a grave out) is refused.

Plots are 1×3 — headstone plus a walkable lane. When the yard fills it makes room: oldest
looted memorial cleared first, else the oldest unlooted grave enters the **keeper's hold** —
loot intact, off the lawn. Plots are never laid over anything you built: columns with a chest, the
crystal, a torch or any other block standing on the ground are skipped, and so is ground more than
3 blocks above or below the graveyard's height (a roof, say). With no free plot at all, graves go
straight to the hold.

**Talk to the keeper** to: reclaim held remains (claim fee), summon your loot-bearing graves
from the wild or rival cemeteries (5% fee — an **allay courier** flies off and delivers the
headstone), or claim anyone's held estate once its 48h public timer lapses. The fee is given back
if the courier cannot deliver, for example because the grave was claimed, robbed or moved while it
flew. Log off, or stop the server, during the flight and the grave is moved (or the fee returned) at
once.

**Search by owner** (`/sanctuarygrave search [name]`, also the keeper's *Filter by owner*) lists up to
20 graves, yours first. You see where a grave is only if it is yours or already public; for the rest
you get the owner and the age. Admins see every location.

**Admins** can sweep the world clean with `/sanctuarygrave clearworld` — every loot-bearing grave's
inventory is moved into the nearest keeper's hold (reclaimable, nothing lost), empty stones
deleted. Add `includegraveyard` to also clear in-yard graves and their ground. It refuses if no
graveyard exists (nowhere to hold the loot).

Never enable the bundled VT `graves` pack — the native system replaces it.
Config knobs: `respawn.*`, `grave.*` — see the [server guide](SERVER-GUIDE.md).
