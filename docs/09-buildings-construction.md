---
title: Buildings & Construction
status: approved
updated: 2026-12-12
placeholders: true
supersedes: ../archive/09-buildings-construction-v1.md
---

# Buildings & Construction (revision 2)

## Summary

Buildings are the town layer of the founding-wipe cycle: they host role
characters, store material, house the population and gate town tiers.
Revision 2 keeps revision 1's construction core (cost upfront, linear
progress, full refund on cancel, abstract slots, wipe deletes the town) and
adds four things the user asked for on 2026-12-12:

1. **Builder is a real role** that can build everything at full speed;
   **any other character** can build only **basic** buildings, slower.
2. **Basic buildings are free** — together with (1) this means a town that
   lost every builder and every resource can always rebuild from nothing
   (no softlock).
3. **Ladders:** most buildings upgrade in place step by step — a burrow
   becomes a hovel, a house, a mansion; a gathering spot becomes a wood camp,
   then a lumber camp.
4. **More buildings:** housing, role workplaces, storage, defence, light and
   binder buildings (docs/13–15).

Placement stays as abstract slots until world-gen; the layout effects the
user wants then are recorded as intent (§Placement).

## Links

- Supersedes: [revision 1](../archive/09-buildings-construction-v1.md) (approved
  2026-11-22; its resolved OQ-1–OQ-3 still apply unless changed here).
- Depends on: [Idle Loop](03-idle-loop.md), [Economy Balance](08-economy-balance.md),
  [Core Game Loop](02-core-loop.md), [Character Ranks](12-character-ranks.md)
  (rank demands), [Species & Factions](13-species-factions.md),
  [Classes](14-classes.md) (builder classes, healer, mystic, binders),
  [Natural Forces](15-natural-forces.md) (light, bound creatures)
- Feeds: `data/buildings.json` (schema extended below), `town-tiers.json`

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Picks a building to build | validated (unlocked, affordable — basic: always affordable) then site created | site with progress bar; cost deducted upfront (none for basic) |
| Assigns builders to a site | builder-role characters add full progress | progress bar fills at full speed |
| Assigns other characters to a **basic** site | they add progress at reduced speed | slower progress; non-basic sites refuse them |
| Picks **Upgrade** on a complete building | next ladder step's cost deducted; building becomes an upgrade site **and keeps working at its current level** | progress bar on the building; on completion it shows the new level |
| Cancels a site or an upgrade | full refund of the deducted cost (rev. 1 OQ-2) | site removed / building stays at its current level |
| Wipe occurs | whole town layer deleted (L4) | basic buildings can be rebuilt for free at once |

## Design

### Builders and basic buildings

| Who builds | Can build | Speed | XP |
|---|---|---|---|
| **builder role** (any builder class) | every building | 1 progress/tick (rev. 1 rate), class bonuses on top (docs/14: Carpenter, Mason +25 %) | builder XP while building, gatherer's rate (OQ-9) |
| **any other character** | **basic** buildings only | 50 % `PLACEHOLDER` | none |

- Building replaces revision 1's "builder is a labor mode of any goblin"
  for everyone except basic buildings; the docs/09 rev. 1 ↔ docs/13/14
  conflict is resolved in favour of a real builder role.
- A character is either working its role, building, or idle — never two
  at once (rev. 1 worker-accounting rule stands).
- **Basic** is a flag per building type: **free** (no resource cost) and
  buildable by anyone. Basic buildings are the first step of the essential
  ladders — enough to house, feed and produce, and to grow builders again
  (OQ-5).

### Ladders (upgrade in place)

- A **ladder** is an ordered list of building types: step 1, step 2, ….
  Each step has its own cost, `progressCost`, slots and effects.
- **Upgrade:** on a complete building at step n, the player pays step
  n+1's cost; the building becomes an upgrade site with progress 0 and
  **keeps working at step n** until progress reaches step n+1's
  `progressCost`; then it becomes step n+1 (same building id). Builders
  rules as above (upgrading a basic step to a non-basic one needs builders).
- Cancelling an upgrade refunds its cost in full; the building stays at
  step n.
- No skipping steps, no downgrades. Single-level buildings have a ladder
  of one.

### Building catalogue (names and numbers `PLACEHOLDER`)

**Housing** — burrow → hovel → house → mansion

| Step | Basic | Residents | Rest (recovery speed) | Output bonus for residents | Satisfies ranks up to (OQ-8) |
|---|---|---|---|---|---|
| burrow | ✔ free | 1 | ×1 | — | Grunt (3) |
| hovel | — | 2 | ×1.25 | — | Seasoned (6) |
| house | — | 4 | ×1.5 | +5 % | Hardened (9) |
| mansion | — | 6 | ×2 | +10 % | all (15) |

- Every character needs a home slot (population capacity, lands with
  recruitment/personnel). Rest speeds wound recovery between runs (with the
  run system). **Rank demand:** a character housed below what its rank
  satisfies works at −10 % `PLACEHOLDER` instead of getting the bonus.

**Role workplaces** (host the role; slots grow per step)

| Role | Ladder | Basic step |
|---|---|---|
| gatherer | gathering spot (2) → wood camp (4) → lumber camp (6) | gathering spot |
| miner | digging spot (2) → stone quarry (4) → deep quarry (6) | digging spot |
| builder | builder's lean-to (2) → builder's yard (4) → masons' guild (6) | builder's lean-to |
| warrior | training pit (4) → barracks (8) → war hall (12) | — |
| healer | healer's hut (2) → infirmary (4) | — |
| mystic | ritual circle (1) → shrine (2) → temple (4) | — |
| hauler (future) | haul depot (4) → caravan yard (8) | — |

Revision 1's wood camp and stone quarry become step 2 of their ladders
(same costs: 450 wood each).

**Storage** (capacity on top of docs/08 base caps)

| Resource | Ladder | Capacity per step |
|---|---|---|
| wood | woodpile (basic) → wood shed → lumber store | +300 / +600 / +1,200 |
| stone | stone pile (basic) → stone yard → stone vault | +200 / +400 / +800 |
| food | food cache (basic) → food larder → granary | +200 / +400 / +800 |

Revision 1's food larder (300 wood, +400 food) becomes step 2 of the food
ladder.

**Defence** (effects land with raids; built now for later)

| Ladder | Notes |
|---|---|
| palisade → wall → fortification | town defence value per step |
| trap pit (single) | built by Sappers only (docs/14) |
| lookout → watchtower | warns of raids (future) |

**Light** — torch post → fungus lamp → glowstone

- Raises the town's light from **dark** to **dim** (docs/15). In the slot
  phase light is town-wide: one complete light building of any step makes
  the town dim; higher steps are needed for larger towns (`PLACEHOLDER`
  coverage per step; areas arrive with the grid). Deepkin work the same in
  dark and dim; Highfolk thralls lose only −10 % instead of −25 %.
- Comfort/morale buildings: intent only, until a morale system exists.

**Binder buildings** (keep bound creatures between runs, docs/15)

| Building | Keeps | Ladder (capacity) |
|---|---|---|
| beast pen | bound beasts | pen (2) → kennels (4) → menagerie (8) |
| thrall quarters | thralls | quarters (2) → compound (4) |
| bone pit | undead | single (4) |
| spirit totem | spirits | single (4) |
| singing well | elder entities | single (1) |

A bound creature without a free place stays bound and goes on runs with
its binder, but in town it **roams** and causes a debuff until a place is
free (OQ-12, `PLACEHOLDER`, per roaming creature, stacking):

| Kind roaming | Town debuff |
|---|---|
| beast | −5 % output (workers spooked) |
| thrall | −5 % output (unrest), may slip away (with personnel) |
| undead | −10 % rest (housing) |
| spirit | −10 % rest |
| elder entity | −10 % output and −10 % rest |

Debuffs are constant while the count of roaming creatures is unchanged,
so catch-up stays exact (H2); roaming creatures are selected by their
binding flags (docs/15).

**Unique**

- **goblin hall** (tier gate, rev. 1) — its ladder **is** the town tier
  ladder, five tiers (OQ-7; names `PLACEHOLDER`):

  | Step | Building | Town tier |
  |---|---|---|
  | 1 | **hero's burrow** (stage 0, user 2026-12-12) | 0 |
  | 2 | goblin hall | 1 |
  | 3 | chieftain's hall | 2 |
  | 4 | warlord's keep | 3 |
  | 5 | overlord's citadel | 4 |
  | 6 | dread throne | 5 |

  The **hero's burrow** is the hero's home (user, 2026-12-12): the
  homeless hero digs it at the founding (docs/16), it is basic and free
  like a burrow, and it upgrades in place into the goblin hall. Every hall
  step houses the hero only — its slot never draws wanderers.

  Each step may also require other buildings (`requires`, e.g. tier 2
  needs a house and a training pit); requirements and costs are set with
  the town-tiers content.

### First building set (tiers 0–1, user-approved 2026-12-12)

The buildings implemented first; all numbers `PLACEHOLDER`. Basic steps are
free and take 3,600 progress (OQ-11); paid steps take cost × 10. Within a
ladder a higher step **replaces** the lower one's effect (a wood shed gives
+600 in total, not +900).

| Ladder | Step | Building | Basic | Cost | progressCost | Effect |
|---|---|---|---|---|---|---|
| housing | 1 | burrow | ✔ | — | 3,600 | 1 resident |
| housing | 2 | hovel | — | 150 wood | 1,500 | 2 residents |
| gatherer | 1 | gathering spot | ✔ | — | 3,600 | gatherer 2 slots |
| gatherer | 2 | wood camp | — | 450 wood | 4,500 | gatherer 4 slots |
| miner | 1 | digging spot | ✔ | — | 3,600 | miner 2 slots |
| miner | 2 | stone quarry | — | 450 wood | 4,500 | miner 4 slots |
| builder | 1 | builder's lean-to | ✔ | — | 3,600 | builder 2 slots |
| builder | 2 | builder's yard | — | 300 wood + 100 stone | 4,000 | builder 4 slots |
| wood storage | 1 | woodpile | ✔ | — | 3,600 | wood +300 |
| wood storage | 2 | wood shed | — | 300 wood | 3,000 | wood +600 |
| stone storage | 1 | stone pile | ✔ | — | 3,600 | stone +200 |
| stone storage | 2 | stone yard | — | 300 wood | 3,000 | stone +400 |
| food storage | 1 | food cache | ✔ | — | 3,600 | food +200 |
| food storage | 2 | food larder | — | 300 wood | 3,000 | food +400 |
| hall | 1 | hero's burrow | ✔ | — | 3,600 | the hero's home (1 resident, hero only) |
| hall | 2 | goblin hall | — | 450 wood + 300 stone | 7,500 | town tier 1 |
| wall | 1 | rubble wall | ✔ | — | 3,600 | defence 1 |
| wall | 2 | palisade | — | 200 wood | 2,000 | defence 3 |
| gate | 1 | rough gate | — | 150 wood | 1,500 | defence 1 |
| gate | 2 | gatehouse | — | 300 wood + 150 stone | 4,500 | defence 4 |
| rubble heap | 1 | rubble heap | ✔ | — | 3,600 | defence 1 |
| spike barricade | 1 | spike barricade | — | 100 wood | 1,000 | defence 2 |
| trench | 1 | trench | — (builders only) | — | 3,000 | defence 2 |

- The goblin hall now takes 7,500 progress (cost × 10); rev. 1's 5,400
  broke its own rule.
- **Defence** is stored and shown on the town panel only; its effect, and
  how walls, gates and obstacles work spatially (blocking, chokepoints,
  gates for your own squads), come with the raid and grid docs. The stone
  wall (wall step 3) and the Sapper's trap pit wait for those too.
- **Residents** are stored and shown; occupancy, rank demands and homeless
  burrows need per-character state (personnel doc).

### Maintenance (builders' endgame job)

User-approved 2026-12-12 (concept and details); numbers `PLACEHOLDER`.
Morale points: 1 per maintained building without a clear effect.

- **Effect — a pure buff, no decay:** a maintained building works better;
  an unmaintained one is simply normal.

  | Building kind | Maintained buff |
  |---|---|
  | workplace (`hosts`) | output of its workers |
  | storage (`capacityBonus`) | its capacity bonus |
  | wall, gate, obstacle (`defence`) | its defence |
  | housing (`residents`) | rest (effect lands with personnel) |
  | hall and others without a clear effect | **morale** (user, 2026-12-12): town morale points, stored and shown; the morale effect lands with a morale system |

- **Who:** builders not on a site **maintain automatically**, one builder
  per complete building, in building creation order (deterministic). The
  player may later pin a builder to a building (with the construction
  screen). A building under upgrade is a site, not maintained.
- **Strength — one builder per building, scaled:** +10 % at builder role
  level 1, +1 % per further 10 levels, capped at +25 %. The
  class bonus (Mason for stone buildings, Carpenter for wood, docs/14)
  adds on top once classes exist in the sim.
- **XP:** builders earn full builder XP while **building or maintaining**;
  idle builders (no site, nothing left to maintain) earn a small fraction
  so they never go fully stale: 10 %. This replaces
  implementation choice 3 (XP whenever the role has workers).
- **Advanced buildings give more XP** (user, 2026-12-12): building or
  maintaining a higher ladder step pays more — ×1 for step 1, +50 % per
  step above it (step 2 ×1.5, step 3 ×2; hall steps likewise)
 . XP belongs to the role (docs/08: one pool), so the role
  gains at the **highest** multiplier among its current jobs
 .
- **Offline/determinism:** the buff is constant between events; catch-up
  re-segments where it changes — at completions (already), at assignment
  changes (commands) and at builder level-ups that cross a +1 % step. Exact
  (H2).

#### Maintenance — implementation notes (docs/16 step 5, user-approved 2026-12-12)

Landed 2026-12-12; numbers in `data/buildings.json` → `maintenance`
(`PLACEHOLDER`). Choices the section above did not fix:

1. **Who:** members holding the builder role and on no site (the hero
   too, if it holds the role), in id order, take complete buildings in
   creation order; a building under upgrade is skipped. Homes are
   maintained in their turn even though rest has no effect yet.
2. **Which workers get a workplace buff:** a role's workers fill its
   buildings' slots in creation order (id order); only those in a
   maintained building gain the buff. Rank and buff multiply with one
   truncation.
3. **Builders' workplaces** (lean-to, yard) are maintained but give
   nothing yet: builder output is progress, and build speed ignores rank
   and class for now (step 3).
4. **Storage:** a maintained bonus is ×(100 + buff) %. When upkeep stops,
   stock above the lower cap is kept; it just stops growing.
5. **Defence** is summed in percent and floored once, so small walls keep
   their buff (ten rubble heaps: 11).
6. **Morale buildings:** the hall ladder, plus any building that hosts no
   role, stores, defends or houses. Morale and the maintained count are
   derived (no save change) and shown in the CLI; the HUD shows them with
   the morale system.
7. **Builder XP:** the highest step multiplier among builders building
   (a site's target step, own-home digging included) or maintaining;
   helpers don't count. 10 % when builders exist but none of them builds
   or maintains.
8. **The buff follows the builder level at the tick's start:** a level-up
   that raises it applies from the next tick; catch-up splits there
   (exact).
9. **Class bonus deferred:** docs/14 gives Mason/Carpenter +25 % progress,
   but no maintenance number, so maintenance ignores class for now.

### buildings.json schema (extends rev. 1)

```json
{
  "id": "hovel",
  "ladder": "housing",
  "step": 2,
  "basic": false,
  "residents": 2,
  "cost": [{ "resource": "wood", "amount": 150 }],
  "progressCost": 1500,
  "startUnlocked": true,
  "grantsTier": 0
}
```

| New field | Meaning |
|---|---|
| `ladder`, `step` | ladder id and position (1 = first); upgrades go to the same ladder's `step + 1` |
| `basic` | free (empty `cost`) and buildable by anyone at reduced speed |
| `residents` | housing capacity |
| `restMultiplier`, `outputBonusPercent`, `rankDemandUpTo` | housing effects |
| `keeps` | binder buildings: kind + capacity |
| `light` | light building: coverage |

Existing fields (`hosts`, `slots`, `cost`, `progressCost`, `startUnlocked`,
`requires`, `grantsTier`, `capacityBonus`) keep their rev. 1 meaning.
`data/buildings.json` is migrated when this revision is implemented; save
version bumps (a building's `step`, upgrade progress).

### Placement (unchanged for now; intent for world-gen)

Buildings stay **abstract slots** (rev. 1 OQ-1). With world-gen and grid
placement, the user wants:

- **hero aura** — buildings near the hero work better (docs/03);
- **adjacency bonuses** — e.g. sawmill next to the wood camp;
- **light areas** — light buildings light an area, not the whole town;
- **terrain / tunnels** — dug into rock vs open cavern; needs for water,
  depth or a surface opening.
- **space as a cost** — every building takes room; room is limited and a
  sprawling town is harder to defend (the brake on spamming free basic
  buildings, OQ-5).

These get their own design doc with world-gen.

### Town tiers

Rev. 1 mechanic, now five tiers reached by upgrading the hall (OQ-7).

## Edge cases

- **Offline:** construction and upgrades progress linearly ⇒ closed-form
  catch-up stays exact (rev. 1). A completed upgrade changes slots/caps at
  that tick; catch-up splits there like at a building completion.
- **All builders dead / stockpile empty:** basic buildings are free and
  anyone can build them ⇒ the town can always restart (user requirement).
- **Upgrading a building whose workers are assigned:** they keep working at
  the current step; extra slots open at completion.
- **Wipe mid-upgrade:** deleted with the town, no refund (rev. 1 rule).
- **Housing shortfall:** a homeless character digs its own burrow before
  working again (OQ-10); offline this happens during catch-up like any
  other construction.

## Open questions

- **OQ-5 (basic list):** RESOLVED 2026-12-12 — basic = burrow, gathering
  spot, digging spot, builder's lean-to, woodpile, stone pile, food cache;
  no count limit. Intent for the grid phase (user): spamming basic
  buildings costs **space**, which becomes limited and harder to defend.
- **OQ-6 (founding supplies):** RESOLVED 2026-12-12 — every founding
  starts from **zero**; the free basic buildings carry the first minutes.
  On implementation `foundingSupplies` in `data/economy.json` becomes empty
  (wood 0), superseding the rev. 1 changelog's 450-wood ratification.
- **OQ-7 (hall = tier ladder):** RESOLVED 2026-12-12 — yes, with **five**
  tiers (goblin hall → … → dread throne).
- **OQ-8 (rank demands):** RESOLVED 2026-12-12 — kept as proposed (burrow
  ≤ Grunt, hovel ≤ Seasoned, house ≤ Hardened, mansion all; −10 % below
  demand; `PLACEHOLDER`).
- **OQ-9 (builder XP):** RESOLVED 2026-12-12 — builders earn builder XP
  while building at the gatherer's XP rate; docs/08 gains a builder row
  (`PLACEHOLDER`) when this revision is implemented.
- **OQ-10 (homeless):** RESOLVED 2026-12-12 — a homeless character
  **digs its own burrow**: the sim starts a burrow site for it and it builds
  there (basic speed) instead of working until the burrow completes, then
  returns to its assignment. Deterministic (a sim rule, no player command;
  site order by character id). Details with the personnel doc.
- **OQ-11 (upgrade progress costs):** RESOLVED 2026-12-12 — paid steps:
  `progressCost` = cost in units × 10 (rev. 1); basic steps: a fixed
  **3,600** `PLACEHOLDER` (1 min with one builder, 2 min for a non-builder
  at 50 %), so free never means instant.
- **OQ-12 (bound creatures without a place):** RESOLVED 2026-12-12 — it
  **roams the town causing debuffs** (table in §Binder buildings).
- **OQ-4 (repair, rev. 1):** still deferred with combat.

## Changelog

- 2026-12-13 — Species homes added by docs/23 (user-approved): orc den → orc longhouse → war lodge, troll cave → troll lair (`species` field on homes).
- 2026-12-12 — Maintenance implementation notes 1–9 approved.
- 2026-12-12 — Maintenance implemented (docs/16 step 5); implementation notes
  1–9 await approval.
- 2026-12-12 — Hall ladder gains the hero's burrow as stage 0 (user decision):
  the hero's home, dug at the founding, upgrades into the goblin hall.
- 2026-12-12 — Maintenance details approved (buff +10 %/+1 % per 10 levels/cap 25 %,
  idle XP 10 %, upgrades not maintained, XP ×1.5 per step above 1, highest
  multiplier, 1 morale point).
- 2026-12-12 — Maintenance: user adds morale buff for buildings without a clear
  effect, and more XP for advanced buildings (multiplier per ladder step).
- 2026-12-12 — Maintenance section (builders' endgame job): concept user-approved;
  numbers and marked details proposed.
- 2026-12-12 — First building set implemented in the sim (save v5, 117 tests).
  Implementation choices (user-approved 2026-12-12): (1) only step 1 of a
  ladder can be built fresh; higher steps only by upgrading; (2) the builder
  role is assigned like other roles (limited by builder slots) and its
  idle workers are put on sites with `AssignBuilders`; helpers
  (`AssignHelpers`) stay an unlimited pool until personnel exists;
  (3) builder XP accrues while the role has workers, even between sites
  (like gatherers at full storage, docs/08 OQ-2), not only while on a
  site; (4) the builder role id and helper speed (50 %) live in
  `buildings.json` (`builderRole`, `helperSpeedPercent`); (5) progress is
  stored in Q32.32 so a helper's half point is exact (save v5 migrates
  whole points); (6) builders already on pre-v5 sites keep building;
  (7) leaving the builder role pulls builders off the newest site first;
  (8) a new `BuildingUpgraded` event marks finished upgrades. Fixed on the
  way: same-tick construction events now tie-break by serial, not by the id
  string (catch-up could otherwise reorder them). Pacing check: a plain
  build order with 8 helpers reaches tier 1 at ~20.7 min (docs/08 P4: 15–20).
- 2026-12-12 — First building set (22 buildings, tiers 0–1, incl. walls, gates,
  obstacles) added, user-approved; goblin hall 7,500 progress; ladder steps
  replace effects.
- 2026-12-12 — **Approved** (OQ-5–OQ-12 resolved); revision 1 archived.
- 2026-12-12 — OQ-12 resolved: unplaced bound creatures roam and debuff the town.
- 2026-12-12 — OQ-11 resolved: paid steps cost × 10; basic steps 3,600 progress.
- 2026-12-12 — OQ-10 resolved: homeless characters dig their own burrow.
- 2026-12-12 — OQ-9 resolved: builder XP at the gatherer's rate.
- 2026-12-12 — OQ-8 resolved: rank demands kept as proposed.
- 2026-12-12 — OQ-7 resolved: hall ladder = town tiers, five tiers.
- 2026-12-12 — OQ-6 resolved: foundings start from zero (foundingSupplies → 0).
- 2026-12-12 — OQ-5 resolved: 7 basic buildings, no limit; space is the future brake.
- 2026-12-12 — Draft revision 2 (user requests): builder role vs basic
  buildings, free basic buildings (no softlock), in-place ladders,
  housing with rank demands, workplaces/storage/defence/light/binder
  buildings, placement intent for world-gen; OQ-5–OQ-12 opened.
