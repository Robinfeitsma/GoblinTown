---
title: Materials & Refining — Raw Goods, Refined Goods and the Crafter
status: draft
updated: 2026-12-13
placeholders: true
supersedes:
---

# Materials & Refining — Raw Goods, Refined Goods and the Crafter

## Summary

Today the town knows three resources: food, wood and stone. This doc adds
**raw goods** (ore, crystal, hide) and **refined goods** (metal, leather,
glowstone, tools), plus **relics** as high-strata treasure. Raw goods come
from the town's mines and hunts, richer in the low strata, and from run
loot. A new **crafter** role refines them in refining buildings. Refined
goods pay for higher buildings and the Ascent Camp (docs/28), and later
for gear. High strata loot yields refined goods directly, so climbing
trades raw abundance for refined loot (docs/28 §2).

## Links

- Depends on: [Economy Balance](08-economy-balance.md) (resources, caps,
  roles) · [Buildings & Construction](09-buildings-construction.md) ·
  [World Generation v1](28-world-strata.md) (loot profile, Ascent Camp)
- Related: [Classes](14-classes.md) (Prospector "rare ores", new crafter
  classes) · [Morale](20-morale.md) (hunting) ·
  [Endgame: Hoard & Horde](25-endgame-hoard-horde.md) (hoard points,
  overflow) · [Run System v1](26-run-system-v1.md) (loot)

## Player-facing behavior

| Trigger | State change | Observable outcome |
|---|---|---|
| Miners work | output splits into stone, ore and crystal by the stratum's veins | resource bar shows ore and crystal once the first unit arrives |
| A Prospector mines | more of its output is ore and crystal | per-minute strip: "ore +1.8/min" |
| Gatherers hunt | food, plus hide | hide appears in the bar |
| The player builds a smelter and assigns crafters | ore and wood turn into metal at the recipe rate | strip: "metal +0.5/min (ore −1, wood −0.5)" |
| An input runs out | that workplace stalls until restocked | workplace line: "stalled — no ore" |
| A run returns with loot | raw or refined goods by the stratum profile (docs/28 §2) | run report lists goods |
| A good is at its cap | overflow goes to the hoard (docs/24) | hoard grows; "at cap" tag |
| Building a higher-tier building | refined goods are part of the cost | Build tab shows "metal 40" beside wood/stone |

## Design

### 1. The goods

| Good | Kind | From | For | Hoard points `PLACEHOLDER` |
|---|---|---|---|---|
| food, wood, stone | basic | as today | as today | 1 |
| **ore** | raw | miners (veins), loot | metal | 2 |
| **crystal** | raw | miners (veins), loot | glowstone | 3 |
| **hide** | raw | hunting, loot | leather | 2 |
| **metal** | refined | smelter, loot | buildings, tools, Ascent Camp, gear (later) | 6 |
| **leather** | refined | tannery, loot | buildings, Ascent Camp, gear (later) | 5 |
| **glowstone** | refined | glow-kiln, loot | buildings, Ascent Camp, light (docs/09, later) | 8 |
| **tools** | refined | smithy, loot | buildings, Ascent Camp | 15 |
| **relic** | treasure | loot in strata 5–6 only | hoard only (no use in town) | 100 |

### 2. Raw goods in town

**Veins.** A miner's output, 12 units/min today, splits by its stratum's
vein table. Total output stays the same; only the mix changes. Low
strata are rich in raw goods (docs/28 §2).

| Stratum | stone | ore | crystal |
|---|---|---|---|
| 1 the Floor | 70 % | 20 % | 10 % |
| 2 Elder Halls | 65 % | 15 % | 20 % |
| 3 Blind Warrens | 75 % | 20 % | 5 % |
| 4 Ore Veins | 55 % | 40 % | 5 % |
| 5 Root Caverns | 85 % | 10 % | 5 % |
| 6 the Threshold | 90 % | 5 % | 5 % |

All `PLACEHOLDER`. Until docs/28 is implemented the town counts as
stratum 1.

- **Prospector** (docs/14 "stone −25 %, rare ores"): its ore and crystal
  shares are doubled, taken from stone.
- **Hunting** (docs/20 §6): each hunter yields 1 hide per 5 food it
  brings in `PLACEHOLDER`. Foragers gather plants and yield no hide.

### 3. Refining: the crafter role and its buildings

A new role, **crafter**, works refining buildings. Like every workplace
(docs/09), a building hosts N crafter slots. Each crafter runs the
building's recipe at its rate. All numbers are `PLACEHOLDER`.

| Ladder | Step 1 (tier) | Step 2 (tier) | Recipe per crafter per minute |
|---|---|---|---|
| smelter | clay smelter (1), 2 slots | bloomery (3), 4 slots | 2 ore + 1 wood → 1 metal |
| tannery | tanning pit (1), 2 slots | tannery (3), 4 slots | 2 hide → 1 leather |
| glow-kiln | glow-kiln (2), 2 slots | crystal works (4), 4 slots | 2 crystal + 1 wood → 1 glowstone |
| smithy | forge (2), 2 slots | smithy (4), 4 slots | 2 metal + 1 wood → 1 tools |

- **Inputs** are taken at the recipe's per-tick rates (Q32.32, DR-0003)
  while the output has room. If any input is short, the crafter
  **stalls** that tick: no partial batches.
- **Output at its cap:** the crafter keeps working and the overflow goes
  to the hoard, like every producer (docs/24).
- Crafters earn role XP and levels like other roles. The docs/08 level
  bonus raises the rate.
- **Crafter classes** (docs/14 additions):

  | Class | Effect | Species |
  |---|---|---|
  | Smith | metal and tools +25 % | goblin, orc, troll |
  | Tanner | leather +25 % | goblin, orc |
  | Gemcutter | glowstone +25 % | goblin |

  Weights in recruitment and births are `PLACEHOLDER`. The hero can take
  a crafter class as its second class (docs/14 rules unchanged).

### 4. Storage

Every new good has a base cap, raised by a shared storage ladder:

| Good kind | Base cap | Storehouse (tier 1) | Warehouse (tier 3) |
|---|---|---|---|
| raw (each) | 100 | +200 | +500 |
| refined (each) | 50 | +100 | +250 |
| relic | no cap (straight to the hoard) | — | — |

All `PLACEHOLDER`.

### 5. Where refined goods are spent (v1)

Tier 3 and higher buildings gain refined parts in their cost. The rest of
each cost stays as it is today. All `PLACEHOLDER`:

| Building | Added cost |
|---|---|
| mansion | metal 20 |
| orc-longhouse | leather 20 |
| war-lodge | leather 40, metal 20 |
| troll-cave | leather 20 |
| troll-lair | metal 30 |
| masons-guild | tools 10 |
| warlords-keep | metal 40, tools 10 |
| overlords-citadel | metal 80, tools 20, glowstone 10 |
| dread-throne | metal 150, tools 40, glowstone 20, leather 30 |
| bloomery, tannery, crystal works, smithy (step 2) | tools 5 |

Plus the **Ascent Camp** (docs/28 §5) and, later, gear (docs/04) and
light buildings (docs/09 glowstone).

The tier-5 throne needs refined goods, so refining sits on the path to
migration. The pacing probe (docs/24) is re-run before approval.

### 6. Loot (docs/28 §2, docs/26 §6)

A loot find of `units` splits first into raw and refined by the
stratum's profile, then within each kind by seeded weights:

| Kind | Goods (seeded weights) |
|---|---|
| raw | stone, wood, food, ore, crystal, hide |
| refined | metal, leather, glowstone, tools; relic (strata 5–6) |

Refined goods are worth more, so a refined share counts its units ÷ 3
`PLACEHOLDER`: 30 loot units of the refined share give 10 refined goods.
Until docs/28 lands, all loot is raw (stratum 1 profile 100/0), which
changes today's food, wood and stone loot into the raw mix.

### Data and save

- `data/economy.json`: the new resources (id, kind, capacity, hoard
  points), the `crafter` role (no direct output; it has recipes), vein
  tables per stratum, the hide-per-food rate and the loot split.
- `data/buildings.json`: the refining ladders (`hosts: crafter`, a
  `recipe` of inputs and output per crafter per minute), the storehouse
  ladder, and refined parts in the existing costs.
- `data/classes.json`: Smith, Tanner, Gemcutter. `data/runs.json`: loot
  kinds.
- **Save v16:** the stockpile simply gains the new keys. Older saves load
  with 0 of each. Old costs already paid stay paid.

### Edge cases

- **Offline catch-up:** a recipe consumes and produces at fixed per-tick
  rates. Catch-up splits the time into segments at the ticks where an
  input runs out or an output reaches its cap, as it already does for
  caps and eating. It must equal tick-by-tick exactly (H2).
- **Several workplaces share an input** (the smithy and the bloomery both
  use wood): workplaces draw in building order within a tick. Wood for
  the founders' eating and building is never reserved.
- **Migration and wipe:** new goods reset with the town like the others.
  The supply cache (docs/25 §6) stays food, wood and stone. Hoard points
  of every good carry as before.
- **A building in progress when costs change:** costs are paid upfront,
  so an already-paid site is not charged again.
- **Zero inputs at start:** a new smelter stalls until miners bring ore.

## Open questions

- **OQ-1 (goods):** ore, crystal and hide (raw); metal, leather,
  glowstone and tools (refined); relics as hoard-only treasure?
- **OQ-2 (veins):** miners' output splits by the stratum's vein table;
  Prospectors double the ore and crystal shares; hunting yields hide?
- **OQ-3 (crafter):** one new role, crafter, with refining buildings and
  recipes as in §3, stalling when short?
- **OQ-4 (classes):** Smith, Tanner and Gemcutter as the crafter classes?
- **OQ-5 (costs):** refined parts in tier-3+ building costs as in §5, so
  tier 5 needs refining?
- **OQ-6 (loot):** raw/refined split by the stratum profile, refined at
  one third of the units?
- **OQ-7 (order of work):** implement docs/29 first (save v16), then
  docs/28 (save v17)?

## Changelog

- 2026-12-13 — Initial draft (user: materials and refining now; docs/28
  OQ-11). OQ-1–OQ-7 opened.
