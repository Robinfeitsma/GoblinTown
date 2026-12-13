---
title: Run System v1 — Dungeons, Squads and Auto-Combat
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Run System v1 — Dungeons, Squads and Auto-Combat

## Summary

This doc turns the approved run rules ([Run System](04-run-system.md)) into
a first playable slice. The hero picks a squad, optionally some horde
fodder, and a dungeon depth; the sim generates the dungeon from a seed and
resolves the whole run without input. The run plays out live on its own
clock while the town keeps working, and it pauses while the player is
offline. It ends in success (loot and renown come home), partial (the
squad retreats and the loot is lost) or wipe (the squad falls and the town
is destroyed, docs/02 L4). Gear, followers, shrines, standing orders
beyond retreat, and the full plan screen come in later docs. v1 builds
the parts they will hang on.

## Links

- Depends on: [Run System](04-run-system.md) (approved rules R1–R4) ·
  [Core Game Loop](02-core-loop.md) (wipe L4) ·
  [Idle Loop](03-idle-loop.md) (Q4: runs pause offline) ·
  [Character Ranks](12-character-ranks.md) (stats, combat weight, renown,
  marks, behaviour tiers) · [Species](13-species-factions.md) ·
  [Classes](14-classes.md) (combat kits)
- Related: [Personnel](16-personnel.md) (wipe scatter) ·
  [Morale](20-morale.md) (combat ±10 %) ·
  [Orcs & Trolls](23-orcs-trolls-recruitment.md) (follower slots) ·
  [Endgame](25-endgame-hoard-horde.md) (fodder, wipe carry, head start)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Opens the run panel | — | depth choice 1–5, squad picker, fodder count |
| Launches a run | squad and hero leave their jobs; rations paid; dungeon generated from the run seed | run panel shows the zone map and the run log |
| Plays live | the run advances with the game's speed (1×, fast, skip to end) | log rows: zone entered, fight won, unit fell, loot found |
| Goes offline mid-run | the town catches up; the run does not move (docs/03 Q4) | return report: "the run is waiting" |
| Run reaches the exit | **success**: loot into the stores, renown to survivors, promotions | run report; members back at their jobs |
| A retreat contingency fires | **partial**: survivors come home, carried loot lost | retreat report |
| Every squad unit and fodder falls | **wipe**: the town is destroyed, the hero walks on | wipe report; a new founding starts with the docs/25 head start |

## Design

### 1. Who goes

| Slot | Who | Limit `PLACEHOLDER` |
|---|---|---|
| Hero | always | 1 |
| Squad | any members the player picks (idle or working, not digging) | 6 |
| Followers | the hero's retinue (docs/23 slots by hero rank) | **not in v1** (no earned followers exist yet) |
| Fodder | horde members (docs/25 §4) | 10 |

- Launching needs at least one squad member. A run of the hero alone with
  only fodder is refused, so that a wipe always has a squad to lose.
- While away, squad members and the hero hold no town job and do not eat
  from the town. The run pays **rations** at launch: 10 food per unit,
  fodder included `PLACEHOLDER`.
- Only one run at a time.

### 2. The dungeon

- One dungeon per launch, generated from a run seed drawn from the sim's
  RNG at launch, so it is reproducible from the save (H1).
- The player picks a **depth** from 1 to 5 `PLACEHOLDER`. Deeper means
  more zones, stronger enemies and more loot.

| Depth | Layers | Width per layer | Enemy rank | Enemies per encounter |
|---|---|---|---|---|
| 1 | 4 | 2 | 1–2 | 2–3 |
| 2 | 5 | 2–3 | 2–3 | 3–4 |
| 3 | 6 | 2–3 | 3–4 | 3–5 |
| 4 | 7 | 3 | 4–5 | 4–6 |
| 5 | 8 | 3–4 | 5–6 | 5–7 |

- Zones in a layer link to one or two zones in the next layer. The last
  layer is a single **boss** zone, which is the exit.
- Zone types in v1: **encounter** (fight) 60 %, **room** (loot) 25 %,
  **beacon** (heals 50 % of max health, docs/04) 15 % `PLACEHOLDER`.
  Shrines and hazards come later.
- Route in v1: the sim picks the path automatically. At each fork it takes
  the link with the fewer enemies, and on a tie the lower zone index. A
  hand-drawn route comes with the plan screen.
- Moving between zones takes 30 s `PLACEHOLDER`.

### 3. Units and stats

`stat = species base × combat rank multiplier × (100 % + marks) × morale`,
integer percent, truncated once (docs/12, DR-0003).

| Species | Health | Power (damage per hit) | Act every (ticks) |
|---|---|---|---|
| goblin (also fodder) | 20 | 4 | 60 |
| orc | 40 | 7 | 60 |
| troll | 80 | 10 | 90 |
| cave rat (enemy) | 8 | 2 | 45 |
| giant spider (enemy) | 18 | 5 | 60 |
| rival goblin (enemy) | 20 | 4 | 60 |
| dwarf (enemy, upper strata "regular", docs/13) | 45 | 6 | 75 |

All values `PLACEHOLDER`.

- **Combat rank multiplier:** `100 % + (rank multiplier − 100 %) × combat
  weight` (docs/12 OQ-6). The weight is 100 % for members whose class is
  a warrior class and 50 % for everyone else. Enemies use 100 %.
- **Morale:** high morale +10 %, low morale −10 % on health and power
  (docs/20), fixed at launch.
- **Fodder:** goblin base at rank 1, no class, no marks, morale neutral.

### 4. Combat (deterministic, no player input)

- Two sides, each with a **front row** and a **back row**. Ranged and
  healing classes stand at the back; everyone else, fodder included,
  stands at the front. When a side's front row is empty, its back row
  becomes the front.
- Each unit acts every "act every" ticks, the first time at that offset.
  Units acting on the same tick go in a fixed order: the squad before the
  enemy; within a side, the hero, then members by id, then fodder.
- **Baseline:** hit the first living enemy in the front row (lowest slot)
  for its power. Health at 0 means dead.
- **Class kits in v1** (docs/14; every other class uses the baseline):

  | Kit | Classes | Rule `PLACEHOLDER` |
  |---|---|---|
  | ranged | Slinger | attacks from the back row at any target in the front row |
  | weakest first | Skirmisher | targets the enemy with the least health |
  | guard | Shieldbearer | enemies hit it first; it takes 25 % less damage |
  | frenzy | Berserker | +50 % power; ignores the retreat contingency |
  | heal | Bonesetter, Shaman, Warpriest, Battle-shaman | instead of attacking, heals the most hurt ally below 50 % health by 2 × power |

- Enemies use the baseline plus their rank's behaviour tier B1–B2
  (docs/12): from B1 on, a pack that has lost half its units flees and the
  fight is won. Higher tiers come later.
- Every fight ends when one side has nobody left, or after 3,600 ticks
  `PLACEHOLDER`, which counts as a retreat (partial).
- Health carries over between fights. Beacons heal.

### 5. Plan and contingencies (v1 subset of docs/04 R1)

- **Retreat when the hero's health falls below X %** (default 30 %).
- **Retreat when fewer than N squad members stand** (default off).
- A retreat ends the run as **partial** at once. v1 has no retreat to a
  beacon: that is a contingency for the plan screen.
- If no contingency fires and the last squad member and fodder fall, the
  hero auto-retreats and the run is a **wipe** (docs/04).

### 6. Loot and rewards

| Source | Loot `PLACEHOLDER` |
|---|---|
| encounter won | 20 × depth units |
| room | 60 × depth units |
| boss won | 300 × depth units |

- Loot is wood, stone and food, split by the seeded RNG. It is carried
  and becomes real only on success (R3). On success it goes into the
  stores, and whatever doesn't fit at the member cap goes to the hoard
  (docs/24). Gear and treasure come with a gear doc.
- **Renown** (docs/12 sources table): success +10, partial +3 to every
  surviving member and the hero, plus +2 × 2^(enemy rank − own rank)
  (at most +64) to the unit that lands the killing blow on an enemy of
  its rank or higher. docs/12 says "each surviving participant"; v1 gives
  it to the killer only (OQ-8). Promotions are checked at run end, at
  most one per character (docs/12).
- **Marks:** each promotion draws a mark (docs/12). v1 adds
  `data/marks.json` with three generic marks, Tough (+5 % health),
  Fierce (+5 % power) and Quick (−5 % act time) `PLACEHOLDER`, which apply
  in runs only. Town promotions draw them too from v1 on.
- Fodder gains nothing. Dead fodder leaves the horde.

### 7. Deaths and the wipe

- A squad member at 0 health **dies**: its record is removed
  (`MemberDied`, docs/16), and its job and home fall free.
- **Wipe:** the town layer is destroyed (docs/02 L4), using the same reset
  as the docs/25 migration with the wipe rules:
  - town members not on the run roll docs/16's 50 % off-screen death; the
    survivors scatter;
  - hoard ×50 % and a 50 % survival roll per horde member (docs/25 §5);
  - boons, the hero and the scattered pool persist;
  - the supply cache and vanguard of docs/25 §6 apply to the new founding.
- The hero never dies (docs/04).

### 8. Time, offline and determinism

- The run has its **own clock**, advanced only by live play: the game
  loop calls `advanceRun(n)` beside `tick(n)`. Offline catch-up advances
  the town only, so the run pauses offline (docs/03 Q4). The town's
  catch-up equals tick-by-tick, as before (H2).
- The run's own rule is that advancing n ticks at once equals advancing
  1 tick n times. Skip-to-end resolves the rest at once. The two-run rule
  applies to runs (rules/03).
- The run state (dungeon, positions, health, carried loot, log) is part
  of the save (H4), so a closed game resumes the run exactly.
- Run log rows are run events. The run's summary events (`RunLaunched`,
  `RunEnded`, `MemberDied`, `CharacterPromoted`) go into the town
  timeline and the return report.

### Data and save

- `data/runs.json`: limits, rations, depth table, zone weights, travel
  time, fight guard, loot table, contingency defaults.
- `data/enemies.json`: enemy species stats and the stratum mix.
- `data/personnel.json`: combat base stats per member species.
- `data/marks.json`: the v1 mark pool.
- **Save v14:** `run` (null when none) holding the seed, depth, dungeon
  graph, units with health, position, carried loot, run clock and log.

### UI (v1)

A minimal run panel (R key): depth, squad picker with checkboxes, fodder
count, retreat threshold, a Launch button; while running, a zone list
with the current zone, unit health bars as text, and the log. The
isometric dungeon view and the plan overlay (docs/10) come in a later UI
doc.

### Edge cases

- **A squad member deserts or is wanted for a job while away:** it can't.
  Members on a run are out of the town's reach until the run ends.
- **The town reaches a tier, or the cap, during a run:** no effect on the
  run.
- **Launch while the hero is digging its home:** refused.
- **Migration while a run is out:** refused.
- **Wipe during a migration-eligible town:** the wipe rules win.
- **Save mid-fight:** resumes on the exact tick.

## Open questions

Resolved 2026-12-13 (user): OQ-1–OQ-10 as proposed; OQ-11 the run pauses
offline (option A: the town keeps catching up; only the run waits, and the
squad's town output is lost while it waits).

- **OQ-1 (v1 scope):** sim, CLI and a minimal text run panel now; gear,
  followers, shrines, hazards, hand-drawn routes and the isometric dungeon
  view later?
- **OQ-2 (squad):** any member (not digging) can join, up to 6; at least
  one squad member is needed; 10 food rations per unit at launch?
- **OQ-3 (depth):** the player picks depth 1–5 with the table in §2?
- **OQ-4 (auto route):** the sim picks the safer link at each fork until
  the plan screen exists?
- **OQ-5 (stats):** the species stat table, combat weight 100 % for warrior
  classes and 50 % for others, morale ±10 % fixed at launch?
- **OQ-6 (class kits):** only the five kits in §4 in v1; the others use
  the baseline until later?
- **OQ-7 (retreat):** retreat contingencies end the run as partial at once
  (no retreat to a beacon in v1)?
- **OQ-8 (loot and renown):** v1 loot is wood, stone and food only, with
  the table in §6; kill renown goes to the unit that lands the killing
  blow?
- **OQ-9 (marks):** three generic marks in v1, drawn by every promotion
  (town ones too)?
- **OQ-10 (wipe):** the wipe uses the migration reset with the docs/16 and
  docs/25 wipe rules, as in §7?
- **OQ-11 (offline):** the run has its own clock, advanced only in live
  play, so it pauses offline?

## Implementation notes (2026-12-13, approved 2026-12-13 via docs/27 OQ-8)

1. **Who gets hit:** enemies hit fodder first, then squad members, the
   hero last. §4's "lowest slot" with the hero in slot 1 made the hero
   take every hit, so nearly every run ended as a retreat at 30 % hero
   health.
2. **Balance consequence (settled by docs/27):** with the hero shielded,
   the default hero retreat rarely fires, and a fallen squad means a wipe
   that destroys the town. Probe, 20 seeds each, squad of rank-3
   non-warrior goblins:

   | Depth | Squad 1 | Squad 3 | Squad 6 |
   |---|---|---|---|
   | 1 | 20 wipes | 18 successes, 2 wipes | 20 successes |
   | 2 | 20 wipes | 5 successes, 15 wipes | 19 successes, 1 wipe |
   | 3 | 20 wipes | 20 wipes | 9 successes, 11 wipes |
   | 4–5 | 20 wipes | 20 wipes | 20 wipes |

   With the hero hit first instead, the same table was nearly all
   retreats (no wipes, at most 14/20 successes at depth 1).
3. **Away roster:** the hero and the squad leave the town's member list
   for the run (no work, no eating, no desertion, no orders). Their homes,
   the member cap and the size factor still count them.
4. **Live play:** the game advances the run with each live frame; a
   stall that the game catches up like an absence does not move it. In
   the CLI, `--ticks` moves a run (live play), `--catch-up` does not;
   `--run-to-end` skips to the end.
5. **Fodder** comes from the goblin horde, rank 1 with combat weight
   100 % (8 health, 1 power).
6. **The hero at 0 health** ends the run as a retreat (the hero never
   dies).
7. **Berserker "ignores retreat"** has no effect in v1: a retreat ends the
   whole run.
8. **Wipe numbers in data:** the docs/16 off-screen death chance is
   `economy.json boons.wipeDeathPercent` (50). On a wipe the hero gets
   only its kill renown.
9. **Marks:** a promotion's report row names its mark; marks only change
   run stats. Promotions at run end use the town's promotion rule (one
   rank per threshold crossed).
10. **Run panel:** squad picks show class ids; members away on a run do
    not appear on the personnel screen until they return.
11. **Loot split:** three seeded weights share each find between food,
    wood and stone.

## Changelog

- 2026-12-13 — implementation notes approved (docs/27 OQ-8); note 2 settled by
  docs/27 combat morale: squads break and retreat; the B1 "pack flees at
  half" rule is replaced by enemy breaking points.
- 2026-12-13 — OQ-11 resolved (pause offline); approved; implemented (save v14);
  implementation notes 1–11 await approval.
- 2026-12-13 — OQ-1–OQ-10 resolved as proposed (user); OQ-11 in discussion.
- 2026-12-13 — Initial draft: v1 slice of docs/04 (squad, generated
  dungeon by depth, deterministic auto-combat, retreat contingencies,
  loot, deaths, wipe); OQ-1–OQ-11 opened.
