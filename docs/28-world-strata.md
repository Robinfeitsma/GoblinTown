---
title: World Generation v1 — Strata, Gates and Moving Between Strata
status: draft
updated: 2026-12-13
placeholders: true
supersedes:
---

# World Generation v1 — Strata, Gates and Moving Between Strata

## Summary

The tribe lives in one **stratum** at a time, starting in the lowest one.
Version 1 adds an authored ladder of six strata. Each has its own seed,
enemy mix, run difficulty and loot, and the stratum shapes every run's
dungeon. The way up is a physical place: every stratum has a **gate**, a
fortified city or lair built over the shaft, stair or root-way to the next
stratum. The tribe wears its garrison down with gate raids and takes the
gate. Migration (docs/25 step B, today "stay" only) gains **up** and
**down**. Moving up needs extra conditions on top of the stay rules; this
doc proposes a set for the user to choose from. The surface, NG+, endless
depths, the town map and conquest of settlements stay out of scope.

## Links

- Depends on: [World & Environment](05-world-environment.md) (strata, V1–V4) ·
  [Endgame: Hoard & Horde](25-endgame-hoard-horde.md) (migration, step B) ·
  [Run System v1](26-run-system-v1.md) (dungeons by depth)
- Related: [Species & Factions](13-species-factions.md) (presence by depth
  band) · [Natural Forces](15-natural-forces.md) (light) ·
  [Combat Morale](27-combat-morale.md) (light in runs) ·
  [Town Tiers](22-town-tiers.md)

## Player-facing behavior

| Trigger | State change | Observable outcome |
|---|---|---|
| The game starts | the tribe is in stratum 1 with a fresh seed | town panel: "Stratum 1 — the Floor" |
| The player launches a run | the dungeon uses the stratum's enemy mix, rank offset and loot | run panel shows "Stratum 2 · depth 3"; harder foes higher up |
| The player launches a **gate raid** (§4) | a run against the stratum's gate; every defender killed lowers its garrison | run report: "Gnarltooth's garrison: 31 → 24" |
| The garrison regrows over time (also offline) | garrison +N per hour up to full | town panel: gate line "garrison 24 / 40" |
| A gate raid kills the last defenders | the gate is **taken**: the way up is open | run report: "Gnarltooth falls — the way up is open"; Migrate offers "up" |
| The player migrates **up** with every condition met | town reset as stay migration; stratum +1, new seed | founding report: "the tribe climbs to stratum 3 — Blind Warrens" |
| The player migrates **down** | town reset; stratum −1, new seed | "the tribe descends to stratum 1" |
| An up condition is missing | migration up refused | Migrate panel: a checklist with the missing items |
| A run wipes the town | re-founded in the same stratum (docs/05) | wipe report as today |

## Design

### 1. The ladder (OQ-2)

Six authored strata, two per docs/05 / docs/13 depth band, bottom up. The
surface above stratum 6 is the climax and gets its own doc. Names are
`PLACEHOLDER`.

| # | Band (docs/13) | Name | Theme (docs/05) |
|---|---|---|---|
| 1 | deep | the Floor | ground zero: where the hero wakes |
| 2 | deep | Elder Halls | ruins, wards, elderthings |
| 3 | middle | Blind Warrens | blind predators, rival goblin tribes |
| 4 | middle | Ore Veins | rarer ores, orc tribes |
| 5 | upper | Root Caverns | caverns, roots, burrowing beasts |
| 6 | upper | the Threshold | dwarf holds, first human outposts, the way to the light |

### 2. Difficulty and reward by stratum (OQ-1, OQ-3)

docs/05 says "deeper = harder but richer", but the game starts at the very
bottom. v1 proposes **climbing = harder and richer**. The way up is the
game's progress (docs/00 pillar 5), and docs/13 already makes Highfolk more
common higher up. Going down is then the safe re-farm that docs/05 V4
describes.

| Stratum | Enemy rank offset | Run loot | Town output |
|---|---|---|---|
| 1 | +0 | 100 % | 100 % |
| 2 | +1 | 120 % | 105 % |
| 3 | +2 | 140 % | 110 % |
| 4 | +3 | 160 % | 115 % |
| 5 | +4 | 180 % | 120 % |
| 6 | +5 | 200 % | 125 % |

All `PLACEHOLDER`.

- **Enemy rank offset:** added to the docs/26 depth table's rank range,
  so stratum 6 depth 5 fights ranks 10–11 with a rank-12 boss.
- **Run loot:** multiplies the docs/26 loot table.
- **Town output:** multiplies every producer's output, the same way as
  the docs/24 bonuses (OQ-3: or leave the town untouched in v1).

### 3. Enemy mix by stratum

Each stratum has its own encounter weights. They follow the docs/13
presence words: none 0, very sparse 1, limited 3, regular 6. Beasts are
the baseline. All `PLACEHOLDER`.

| Enemy | 1–2 (deep) | 3–4 (middle) | 5–6 (upper) |
|---|---|---|---|
| cave rat | 4 | 3 | 2 |
| giant spider | 4 | 3 | 2 |
| rival goblin | 3 | 6 | 3 |
| orc raider (new) | 3 | 6 | 6 |
| troll brute (new) | 3 | 3 | 3 |
| dwarf | 1 | 3 | 6 |
| human (new) | 0 | 1 | 3 |
| elf (new) | 0 | 1 | 3 |

New enemies (base stats at rank 100 %, `PLACEHOLDER`):

| Enemy | Species row (docs/27) | Health | Power | Act ticks | Move |
|---|---|---|---|---|---|
| orc raider | orc | 40 | 7 | 60 | — |
| troll brute | troll | 80 | 10 | 90 | — |
| human | human | 30 | 5 | 60 | — |
| elf | elf | 20 | 7 | 50 | — |

Human and elf zones are dim (docs/27 §3a: Highfolk carry light).

### 4. The gate: a place, not a boss (user, 2026-12-13)

Every stratum has one **gate**: a fortified site that sits on the
physical way up (a shaft, stair, root-way or bridge). Its people hold
the way. Names and themes are `PLACEHOLDER`:

| Stratum | Gate | Held by | The way up |
|---|---|---|---|
| 1 the Floor | the Brood Shaft | giant spiders (a lair, the Brood Mother) | a web-choked shaft |
| 2 Elder Halls | the Warded Door | elderthing wardens (beast row in v1) | a sealed ruin stair |
| 3 Blind Warrens | Gnarltooth | a rival goblin city | a tunnel city over a chimney |
| 4 Ore Veins | Ironmaw | an orc stronghold | a mine lift |
| 5 Root Caverns | the Rootbridge | a troll toll-hold | a bridge into the root-ways |
| 6 the Threshold | Stonegate | a dwarf hold with human traders | the great stair to the surface |

**Garrison.** A gate has a garrison of defenders, counted in heads:

| Stratum | Garrison (full) | Defender ranks | Regrowth |
|---|---|---|---|
| 1 | 20 | 3–4 | 2 per hour |
| 2 | 25 | 4–5 | 2 per hour |
| 3 | 30 | 5–6 | 3 per hour |
| 4 | 35 | 6–7 | 3 per hour |
| 5 | 40 | 7–8 | 4 per hour |
| 6 | 45 | 8–9 | 4 per hour |

All `PLACEHOLDER`. Ranks get the §2 offset on top. Regrowth is a
closed form in town ticks, so it runs offline too and stays catch-up
exact.

**Gate raid.** A run with the target **gate** instead of a depth:

- The dungeon is the approach: depth-5 layers, with the boss layer
  replaced by **the gate**.
- At the gate the squad fights the defenders in **waves** of up to 6
  `PLACEHOLDER`, drawn from the garrison, until the garrison is gone or
  the squad breaks, retreats or falls.
- Every defender **killed** lowers the garrison for good. A defender that
  **breaks** (docs/27) flees back inside and still counts.
- The gate's own lights make its zone **dim** when Highfolk hold it.

**Outcomes:**

- **The gate falls** (garrison reaches 0): the run is a success, the gate
  is **taken** and the way up is open. Run loot ×3 `PLACEHOLDER` (the
  gate's stores).
- **Retreat or break:** partial, as docs/26/27. The garrison keeps its
  losses and regrows from there.
- **Wipe:** as docs/26 §7.

**After the gate is taken:**

- The way up stays open; nothing regrows. A wipe keeps it: the tribe
  re-founds in the same stratum and knows the way (OQ-6).
- Moving to another stratum leaves the gate behind. A revisited stratum
  has a new seed and a full garrison (OQ-7).
- Gate survivors join when the holders are orcs or trolls: 25 % of the
  defenders that broke join the tribe, ranks kept, under docs/13's
  conquest route (OQ-9).
- Stratum 6's Stonegate opens the great stair. Moving up from 6 waits
  for the surface doc.

This is docs/05 V2's "large settlement" in its first, map-less form:
raids weaken it, and the last raid takes it. Expansion of the warren
toward the site comes with the town map.

### 5. Moving between strata (OQ-4, OQ-5)

All three directions use the docs/25 step B reset and carry: hoard and
horde 100 %, supply cache, vanguard, members scattered. Boons and stats
are kept.

| Direction | Conditions |
|---|---|
| **Stay** | as today: town tier ≥ `boons.migrationMinTier` (5), no run out |
| **Down** (stratum ≥ 2) | as stay |
| **Up** (stratum ≤ 5) | as stay, plus the user's choice from the candidates below |

**Candidate up conditions (OQ-4: the user picks).** All numbers are
`PLACEHOLDER`.

| Id | Condition | Why |
|---|---|---|
| U1 | **The gate is taken** (§4) | the way up is a place you must hold; recommended |
| U2 | **Climb toll**: hoard ≥ 20 000 × target stratum points, paid on leaving | the hoard has a purpose beyond boons |
| U3 | **Horde**: at least 10 × target stratum in the horde | the tribe needs numbers to hold a harder stratum |
| U4 | **Hero rank** ≥ target stratum + 2 | the hero must have grown |
| U5 | **Conquest**: N rival sites of the stratum beaten | needs the sites layer (later); not v1 |

Proposal: **U1 + U2**. U1 ties the climb to runs, U2 gives the hoard a
sink. The Migrate panel lists every condition with a check mark.

### 6. Seeds and state

- `GameState.world` holds:
  - `stratum` (1–6);
  - `seed` (drawn from the sim RNG at each founding);
  - `gate` (garrison left, the town tick of its last count, taken
    true/false);
  - `visited` (the strata reached so far, for reports and later
    revisit costs).
- A run's dungeon seed mixes the stratum seed with the sim RNG, so the
  same stratum gives the same dungeon for the same launch.
- **Save v16:** `world`. Older saves load in stratum 1 with a fresh seed,
  derived from the saved RNG state.

### 7. UI and CLI (v1, minimal)

- **Town panel:** the stratum line, and Migrate with up, stay and down
  plus the condition checklist.
- **Run panel:** "Stratum n · depth d", and a **Gate** choice beside depths
  1–5 that shows the garrison and "taken" once it falls.
- **Town panel:** the gate line, "Gnarltooth — garrison 24 / 40, +3 per
  hour".
- **CLI:** `--migrate stay|up|down` (bare `--migrate` = stay) and
  `--launch-run gate,squad=…`; the status line shows the stratum and the
  garrison.

### Data

- `data/strata.json`: strata (number, band, name, rank offset, loot
  percent, output percent, enemy weights), the gate per stratum (name,
  holder enemies, garrison, defender ranks, regrowth, wave size, loot
  times, join percent), and the up conditions picked in OQ-4 with their
  numbers.
- `data/enemies.json`: the four new enemies. Their per-stratum weights
  move to strata.json; the old `weight` stays as a fallback.

### Edge cases

- **Offline:** nothing changes; strata only change by a command.
- **A run out:** migration refused, as today.
- **Down from stratum 1 / up from stratum 6:** refused ("no stratum below",
  "the surface waits").
- **A wipe:** same stratum, same seed; a taken gate stays taken, and an
  untaken garrison keeps its losses (OQ-6).
- **A gate raid while the gate is taken:** refused ("the gate is
  already yours").
- **Regrowth at full:** stays at full; the count is capped.
- **Revisiting a stratum:** a new seed (docs/05 V4). No revisit discount
  in v1 (OQ-7).
- **Rank caps:** stratum 6 depth-5 bosses are rank 12 and its gate
  defenders ranks 13–14, so ranks stay ≤ 15.

## Out of scope

The surface and its rules, NG+, endless depths, a stratum's town map
(terrain, resource nodes, hazards), conquest sites and raids (docs/05
V2), natural creatures (docs/15), and revisit costs.

## Open questions

- **OQ-1 (direction of difficulty):** climbing = harder and richer, so the
  start (stratum 1) is the easiest? This amends docs/05's "deeper = harder
  but richer" wording.
- **OQ-2 (ladder):** six strata, two per band, with the names in §1?
- **OQ-3 (stratum effects):** rank offset, loot and town output as in §2,
  or leave the town's output out of v1?
- **OQ-4 (up conditions):** which of U1–U4 (proposal U1 + U2), and their
  numbers?
- **OQ-5 (down):** down needs only the stay conditions?
- **OQ-6 (gates):** a gate per stratum as in §4, with a garrison worn
  down by gate raids, regrowth over time (also offline), defenders in
  waves, taken when the garrison reaches 0, and kept through a wipe?
- **OQ-7 (revisits):** a new seed and no discount in v1?
- **OQ-9 (gate survivors):** 25 % of the broken orc or troll defenders
  join the tribe when their gate falls?
- **OQ-10 (gate names and holders):** the six gates in §4?
- **OQ-8 (enemies):** the four new enemies and the stratum weight table in
  §3?

## Changelog

- 2026-12-13 — Initial draft (user: continue with the world generation
  doc; moving up needs extra conditions); OQ-1–OQ-8 opened.
- 2026-12-13 — The gatekeeper boss becomes a **gate**: a fortified place
  over the physical way up, with a garrison worn down by gate raids (user);
  §4 rewritten, U1 = the gate is taken; OQ-6 reworded, OQ-9–OQ-10 opened.
