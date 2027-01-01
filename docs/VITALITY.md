# Vitality — XP as life force

Your XP level is your survivability. Every system below reads it live.

| System | Effect | Math |
|---|---|---|
| XP regen | While hurt, XP points drain to heal you | ~1 heart/s (`regen.healPerInterval`, `regen.xpPerHealth`) |
| Level armor | Real vanilla armor points from levels | `+0.25/level`, cap 20 (= 80% reduction at level 80) |
| Milestone hearts | +1 max heart per milestone reached | milestones: 10, 25, 50, 100, 250, 500, 1000, 2500, 5000 |
| XP shield | Absorption hearts that rebuild out of combat | `(level / lastMilestone − 1) × maxHealth`, capped; cooldown shrinks 1s per milestone |
| Breath | Oxygen bonus per level | level 500 ≈ 2h underwater |
| Lethal save | A killing blow costs levels instead of your life | `ceil(damage × 0.5)` levels, min 1 — you survive at ~1 heart. Not against the void or `/kill` |
| Soul retention | Death keeps part of your levels | `30% + 5%/milestone`, cap 80% — level 1000 keeps 650. With `keep_inventory` on you keep them all |
| XP bottling | Bank XP in a bottle at an enchanting table | right-click with a glass bottle: 12 points into a plain bottle. Sneak + right-click: everything you hold into one Charged Bottle, up to 30,970 points (level 100 from nothing); throw it to get it all back |

**The loop**: XP is simultaneously your health pool, your armor, your death insurance, and the
currency for [respawn choices](DEATH-AND-GRAVES.md) — so the deep-wilds XP goldmine
([the Wilds](WILDS.md)) is always worth the risk, and dying is a setback, never a reset.

Full formulas and config reference: [MECHANICS.md](MECHANICS.md).
