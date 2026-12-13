---
title: Recruitment Follow-ups & Population Limits
status: draft
updated: 2026-12-13
placeholders: true
supersedes:
---

# Recruitment Follow-ups & Population Limits

## Summary

Today only goblins join the tribe, and nothing limits how big the town
grows: burrows and gathering spots are free and unlimited (docs/09 OQ-5),
hall recruits may arrive homeless (docs/16 OQ-3). This doc adds three
things. (1) **Orcs and trolls** join through their own recruitment
buildings, at ×3 / ×8 a goblin's cost (docs/13). (2) **Town room**: every
hall step gives a fixed amount of room and every building takes some, so
the number of homes and workplaces is bounded and upgrading in place
becomes the way to grow; the population is bounded by home slots. This is
the slot-phase stand-in for docs/09's "space as a cost" and the
prerequisite for the tier-pacing balance pass (docs/22 note 4). (3) The
**follower limit for runs** is fixed as a rule now and lands with the run
system. All numbers are `PLACEHOLDER`.

## Links

- Depends on: [Species & Factions](13-species-factions.md) (join routes,
  ×3/×8 cost, roles per species, spawn odds),
  [Personnel](16-personnel.md) (joining routes, hall recruitment),
  [Buildings & Construction](09-buildings-construction.md) (basic
  buildings, ladders, OQ-5 "space is the future brake"),
  [Town Tiers](22-town-tiers.md) (hall ladder, pacing note 4)
- Related: [Housing](19-housing.md) (rank demand, moves),
  [Morale](20-morale.md) (orc/troll eating, births),
  [Allegiance](17-allegiance.md) (leaders, starting loyalty),
  [Run System](04-run-system.md) (followers R2),
  [Construction Screen](18-construction-screen.md),
  [Return Report](11-return-report.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Builds an orc longhouse / troll lair | a recruitment building stands | its `Recruit` button appears in the Town tab |
| Recruits an orc or troll | food paid up front; after the recruit time a member of that species joins (seeded rank roll) | countdown on the button; `MemberJoined` row "<name> the orc joined (recruited at the longhouse)" |
| Opens the Build tab | — | a room bar "Room 14 / 20"; a building that does not fit is greyed "needs 2 room" |
| Upgrades a hall step | the town's room grows | room bar total rises |
| Upgrades a burrow to a hovel | more residents in the same room | home slots rise, room used unchanged |
| Tries to recruit with every home slot full | refused | "no free home" on the button |
| Plans a run (run system) | at most N followers can be picked | follower picker shows "2 / 3" |

## Design

### 1. Orc and troll recruitment

Two new single-step buildings (ladders of one, OQ-1):

| Building | Tier | Cost | Progress cost | Recruits | Also needs |
|---|---|---|---|---|---|
| **orc longhouse** | 2 | 800 wood + 400 stone | 12,000 | orcs | — |
| **troll lair** | 3 | 1,200 wood + 1,200 stone | 24,000 | trolls | an orc longhouse |

Recruitment works like the hall's (docs/16 implementation note 5), per
building:

| Species | Food | Recruit time | Spawn rank | Starting loyalty |
|---|---|---|---|---|
| goblin (hall, unchanged) | 50 | 1 min | docs/13 goblin odds | +30 … +50 |
| orc | 150 (×3) | 3 min (×3) | docs/13 orc odds | +30 … +50 |
| troll | 400 (×8) | 8 min (×8) | docs/13 troll odds | +30 … +50 |

- One recruit on the way per recruiting building; the hall and each
  longhouse/lair recruit independently. Unique: one longhouse and one
  lair per town (OQ-1).
- Food is paid up front and refunded in full if the building is lost
  before the recruit arrives (no wipe refund, docs/09).
- **Class roll:** like a goblin's (calling → class, docs/14), but only
  among callings whose role the species can work (docs/13 OQ-3 table:
  orcs no gatherer; trolls no gatherer, miner or healer). The rare second
  class follows the same filter.
- **Names:** own name lists per species in `data/names.json` (OQ-2).
- **Work:** orcs and trolls produce like goblins of the same rank (rank
  multiplier, docs/12); species base stats count in combat only (OQ-3).
  Assigning a role the species cannot work is refused at the command
  boundary ("trolls cannot be miners"), as docs/13 already states.
- **Eating:** 6 / 16 food per minute (docs/20, already approved).
- **Wanderers stay goblins:** free home slots draw only goblins (and
  scattered members of any species, docs/16 §Wipe). Births stay goblins.
- **Housing:** orcs and trolls live in common homes like goblins, with
  the same rank demand (docs/19). Trolls take **2 resident slots** (OQ-4).
- Conquest, rescue and alliance routes (docs/13) still wait for the run
  system and diplomacy.

### 2. Town room

The bound for both population and workplaces (OQ-5). Room is an abstract
number, not a map: it becomes real space with the grid (docs/09
§Placement) and this section is replaced then.

| Hall step | Town tier | Room `PLACEHOLDER` |
|---|---|---|
| none yet / site | — | 8 |
| hero's burrow | 0 | 12 |
| goblin hall | 1 | 20 |
| chieftain's hall | 2 | 30 |
| warlord's keep | 3 | 42 |
| overlord's citadel | 4 | 56 |
| dread throne | 5 | 72 |

| Building | Room it takes `PLACEHOLDER` |
|---|---|
| hall ladder (any step) | 0 |
| every other building, any step | 1 |
| orc longhouse, troll lair | 2 |

- A building takes its room from the moment its site is created; a
  cancelled site gives it back. **Upgrading takes no extra room**, so a
  full town grows by upgrading in place (burrow → hovel → house; spot →
  camp).
- Placing a new building is refused when `used + room > total`
  ("needs 1 room, 0 free").
- **Losing room** (the hall is lost, docs/22 OQ-5): standing buildings
  keep working; only new sites are refused while over the limit. Nothing
  is torn down.
- **No softlock:** the hall ladder takes no room and the hero's burrow is
  basic, so a town at zero can always rebuild its hall; with 12 room
  after the hero's burrow the basic set (burrow, spot ×2, lean-to, three
  piles) fits with room to spare (docs/09 no-softlock rule holds).
- **Room 8 before the hero's burrow** lets the hero place the first few
  basic buildings before the burrow completes.

### 3. Population limit

- **Hard cap:** members (the hero excluded — it lives in the hall) may
  not exceed the town's **home slots** (sum of `residents` of complete
  common homes; trolls count 2). Members that are already over the cap
  (a home was lost) stay; no one is removed.
- **Recruiting** (hall, longhouse, lair) is refused without a free slot
  for the recruit ("no free home"). A recruit on the way has its slot
  reserved. This replaces docs/16 OQ-3 (recruits may arrive homeless)
  for recruits; see OQ-6.
- **Births** (docs/20) wait while there is no free slot; the birth timer
  keeps running and the birth happens on the first tick a slot is free
  (if the conditions still hold).
- **Wanderers** already only come for free slots (docs/16): unchanged.
- A troll recruit needs **2** free slots; one free slot is not enough.
- **Homeless digging** (docs/09 OQ-10) stays for members who lose their
  home; the dug burrow takes room like any burrow and, if no room is
  free, the member stays homeless (−5 morale, docs/20) instead.

### 4. Follower limit for runs

Run "followers" are the hero's persistent retinue (docs/04 R2), not
docs/17 leader-group followers (OQ-7: naming clash).

| Rule | Value `PLACEHOLDER` |
|---|---|
| follower slots on a run | 1 + 1 per 2 hero ranks above Marked (5): Marked 1, Hardened (9) 3, Overlord (15) 6 |
| earned followers | count against the same slots |
| followers kept at home | unlimited (they live in the hall, not in home slots) |

The rule is recorded here so the run-system doc can use it; nothing is
implemented before the run system exists.

### Data and save

- `data/buildings.json`: `room` per building (default 1; hall 0),
  `roomGranted` per hall step (and a `roomBase` for no hall),
  `recruits` becomes a species id (`"goblin"`, `"orc"`, `"troll"`;
  `true` still loads as goblin).
- `data/personnel.json`: `recruit` per species (food, time, loyalty
  band), `homeSlots` per species (troll 2).
- `data/names.json`: orc and troll lists.
- **Save v10:** the single pending hall recruit becomes a pending recruit
  per recruiting building (building id, arrival tick, species); v9 →
  v10 migrates the hall's. Room and home slots are derived.

### Edge cases

- **Offline:** recruit arrivals are computable ticks (as today); births
  waiting for a slot fire at the tick a slot frees (completion, upgrade).
  Catch-up splits there (H2, exact).
- **Same tick:** arrivals order hall → buildings in creation order →
  wanderers; `MemberJoined` events by member id (docs/16 note 6).
- **Zero food:** recruitment refused for lack of food (unchanged).
- **Recruiting building under upgrade:** n/a (single steps); if lost
  with a recruit on the way, the food is refunded and the slot released.
- **Existing saves over the new limits** (more buildings than room, more
  members than slots): nothing is removed; new sites and recruits are
  refused until the town is back under.
- **Wipe:** the town, its room and its recruitment buildings are gone;
  scattered orcs and trolls come back through free home slots like
  scattered goblins (docs/16).

## Open questions

- **OQ-1 (buildings):** one single-step building per species (orc
  longhouse tier 2, troll lair tier 3 needing a longhouse), unique?
  Alternative: ladders (orc camp → longhouse → war lodge) with faster
  recruiting per step.
- **OQ-2 (names):** separate orc and troll name lists — the user supplies
  them, or I draft some in the goblin lists' style?
- **OQ-3 (work output):** orcs and trolls work at goblin rate × rank
  (proposal), or a species work multiplier (e.g. troll builder +50 %)?
- **OQ-4 (troll housing):** a troll takes 2 resident slots (proposal), or
  1 like everyone?
- **OQ-5 (bounding mechanism):** town room from the hall (proposal), or
  per-ladder count limits per tier (e.g. max 4 + 2 × tier burrows), or
  a plain population cap per hall step with workplaces left unbounded?
  Room bounds both, makes upgrades matter and foreshadows the grid's
  space cost. **This changes docs/09 OQ-5 ("no count limit")** — on
  approval docs/09 gets a changelog line pointing here.
- **OQ-6 (homeless recruits):** recruiting needs a free home slot
  (proposal; changes docs/16 OQ-3), or recruits keep arriving homeless
  and only the room limit on burrows bounds them?
- **OQ-7 (follower naming):** "follower" now means two things — the
  hero's run retinue (docs/04) and a member of a leader's group
  (docs/17). Rename one? Proposal: keep "follower" for the run retinue
  (glossary term since docs/00) and call docs/17's a **"henchman"** —
  or leave both and rely on context.
- **OQ-8 (follower slots):** the rank-based run follower limit above,
  or a town-tier-based one (1 + tier)?
- **OQ-9 (numbers):** room per hall step and per building, recruit
  costs and times as above, to be tuned in the balance pass (docs/22
  note 4) together with tier pacing.

## Changelog

- 2026-12-13 — Initial draft: orc longhouse and troll lair recruitment,
  town room bounding homes and workplaces, population cap by home slots,
  run follower limit; OQ-1–OQ-9 opened.
