---
title: Combat Morale — Nerve, Breaking and Rank
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Combat Morale — Nerve, Breaking and Rank

## Summary

Every unit in a run gets a combat-morale value, **nerve**, that falls when
the unit is hurt, when allies fall around it, and when frightening moves,
debuffs or kills hit its side. When a unit's nerve drops below its
**breaking point** it flees the fight. The breaking point depends on rank:
a Wretch breaks early, a Champion almost never. Species matter too: each
species has its own steadiness and its own feel for **light**. Darkness
steadies Deepkin and unsettles Highfolk; light does the reverse. Enemies
follow the same
rules, replacing docs/12's flat "a pack that lost half flees". A squad
whose last fighters flee instead of dying **retreats** (partial), so the
town is only wiped when the squad fights to the last and falls. That makes
wipes rare and legible, and it settles docs/26 note 2.

## Links

- Depends on: [Run System v1](26-run-system-v1.md) (combat, outcomes) ·
  [Character Ranks](12-character-ranks.md) (behaviour tiers B1–B7) ·
  [Classes](14-classes.md) (leader kits: Warchief, Banner-bearer,
  Battle-shaman, Captain)
- Related: [Natural Forces](15-natural-forces.md) (light levels, Deepkin
  vs Highfolk) · [Species & Factions](13-species-factions.md) ·
  [Morale](20-morale.md) (town morale; it sets the starting
  nerve) · [Run System](04-run-system.md) (outcome ladder)

## Player-facing behavior

| Trigger | State change | Observable outcome |
|---|---|---|
| A unit is hit | its nerve falls with the share of health lost | nerve bar shrinks; "shaken" tag below 50 |
| An ally falls | every ally loses nerve, more if the fallen one outranked it | log: "Snikkit falls — the squad wavers" |
| A frightening move or debuff lands | the targets lose nerve | log: "the dwarf's war-horn: −10 nerve" |
| A unit kills a foe | its nerve and its side's rise | log: "Grub kills the spider — the squad rallies" |
| Nerve drops below the unit's breaking point | the unit flees: out of this fight and the rest of the run, but alive | log: "Nix breaks and flees"; unit greyed out |
| Every fighter of the squad has fallen or fled, and at least one fled | the run ends as **partial** | retreat report: "the squad broke and ran" |
| Every fighter has fallen, none fled | **wipe** (as docs/26) | wipe report |
| Enemies break | they flee; a fight is won when no enemy still fights | log: "the rats scatter" |
| The squad fights in a dark zone | Deepkin gain nerve each action, Highfolk lose it | zone line shows the light; log: "the dark steadies the goblins" |
| The squad fights in a lit zone | the reverse | log: "the torchlight unnerves the trolls" |

## Design

### 1. Nerve

- Every unit has **nerve**, an integer from 0 to 100.
- **Start of a run:** 100 for every unit; town morale (docs/20) moves it:
  high morale 100, normal 90, low 75 `PLACEHOLDER`. Fodder starts at 70.
  Enemies start at 100.
- Nerve carries over between fights. Winning a fight restores +10, and a
  beacon restores +30 (both capped at 100) `PLACEHOLDER`.

### 2. Breaking point by rank

A unit flees when its nerve drops **below** its breaking point. The
breaking point follows the docs/12 behaviour tiers:

| Ranks | Tier | Breaking point `PLACEHOLDER` |
|---|---|---|
| Wretch, Rabble (1–2) | B1 | 60 |
| Grunt, Blooded (3–4) | B2 | 45 |
| Marked, Seasoned (5–6) | B3 | 35 |
| Veteran, Elite, Hardened (7–9) | B4 | 25 |
| Champion (10) | B5 | 15 |
| Warlord, Overlord (11–12) | B6 | 10 |
| Dread and above (13–15) | B7 | never breaks |

- **The hero never breaks.** Its own retreat contingency (docs/26 §5)
  still applies.
- **Fodder** breaks at 60, like rank 1.
- The unit's **species steadiness** (§3a) is added to this number.

### 3a. Species: steadiness and light

Every species gets two nerve attributes in `data/personnel.json`
(`species.*.nerve`):

- **Steadiness:** added to the breaking point from §2 (negative = steadier).
- **Light:** nerve gained or lost **each time the unit acts**, by the light
  level of the zone. The four light levels are the docs/15 ones.

The defaults come from the side (docs/15): Deepkin are steadied by
darkness and shaken by light; Highfolk are the mirror image. Single
species deviate from their side. All numbers are `PLACEHOLDER`:

| Species | Side | Steadiness | dark | dim | daylight | sunlight |
|---|---|---|---|---|---|---|
| Goblin | Deepkin | +5 (jumpy) | +2 | +1 | −1 | −2 |
| Orc | Deepkin | 0 | +2 | +1 | −1 | −2 |
| Troll | Deepkin | −5 (stolid) | +2 | +1 | −2 | −4 (sun-dread) |
| Dwarf | Highfolk | −10 (stubborn) | −1 (holds are dark) | 0 | +1 | +2 |
| Human | Highfolk | 0 | −2 | −1 | +1 | +2 |
| Elf | Highfolk | +5 | −3 | −1 | +1 | +2 |

Enemies use their species' row; beasts get a row in `data/enemies.json`
(cave rat and giant spider: steadiness 0, the Deepkin light row).

**Zone light in runs (v1):** runs go down, so every zone is **dark** or
**dim**. A zone is **dim** when any Highfolk foe holds it (they carry
light) or it is a beacon (fire); otherwise it is **dark**. Daylight and
sunlight arrive with surface runs. The run panel shows each zone's light.

So a goblin squad fighting rats in the dark slowly gains nerve, while
dwarves in a dark tunnel slowly lose theirs. In a dim dwarf-held hall,
the goblins still gain a little and the dwarves hold steady.

### 3. What costs nerve

| Source | Nerve lost `PLACEHOLDER` |
|---|---|
| Taking a hit | health lost × 50 ÷ max health (a hit for 20 % of health costs 10) |
| An ally falls (same side) | 10 to every ally; 20 if the fallen one outranked the ally |
| The hero falls below half health | 10 to every squad member |
| A frightening move (below) | as listed |
| A fear debuff | 3 every time the unit acts, for 4 actions |

**Frightening moves and debuffs (v1):**

| Who | Move | Effect `PLACEHOLDER` |
|---|---|---|
| Berserker (frenzy kit) | **Terrifying blow** | a kill by a Berserker costs every enemy 10 extra |
| Siegebreaker | **Smash** | each hit costs the target 10 extra |
| Boss (any enemy in a boss zone) | **Dread** | when the fight starts, every squad unit loses 15 |
| Dwarf (enemy) | **War-horn** | every 4th action: every squad unit loses 5 instead of an attack |
| Giant spider (enemy) | **Web of fear** | its hits put the fear debuff on the target |

### 4. What restores nerve

| Source | Nerve gained `PLACEHOLDER` |
|---|---|
| The unit kills a foe | +10 |
| An ally kills a foe | +3 to every ally |
| A foe breaks and flees | +5 to every unit of the other side |
| Winning a fight / a beacon | +10 / +30 (§1) |

**Leader kits (docs/14):**

| Kit | Classes | Effect `PLACEHOLDER` |
|---|---|---|
| **Steady** | Warchief, Captain | allies lose 25 % less nerve while it stands |
| **Banner** | Banner-bearer | allies do not break while it stands (nerve still falls); +5 to every ally when it acts |
| **Rally** | Battle-shaman | when nobody needs healing, gives +15 nerve to the ally with the least instead |

Two leaders don't stack: the strongest effect counts.

### 5. Shaken and breaking

- **Shaken:** below 50 nerve, a unit's power drops by 20 % `PLACEHOLDER`.
- **Breaking:** below its breaking point, the unit flees at once. It
  leaves the fight and takes no further part in the run. A fled member
  comes home alive whatever the outcome (on a wipe it scatters with the
  town, docs/25 §5). Fled fodder returns to the horde.
- A fled unit gets the **partial** renown (+3) even when the run succeeds;
  it keeps the kill renown it earned before fleeing.

### 6. Outcomes (changes docs/26 §4 and §7)

- **A fight is won** when no enemy still fights (all fallen or fled). This
  replaces docs/12's B1 rule "a pack that lost half flees"; enemy
  breaking points now do that job, by rank.
- **The squad breaks:** when every squad member and fodder has fallen or
  fled, and at least one fled, the run ends as **partial**. The hero
  retreats with them.
- **Wipe:** only when every squad member and fodder has **fallen**, none
  fled.
- The docs/26 retreat contingencies stay as they are (hero health,
  squad size).

### 7. Effect on docs/26 note 2

docs/26 note 2 (shielded hero, wipes common) becomes moot. Squads now
break before they die out, so a failed run usually ends as a retreat. A
wipe needs high-rank fighters, or a Banner-bearer, holding to the end and
falling. Targeting stays fodder → members → hero (docs/26 note 1). The
balance is re-measured with the run probe before approval.

### Data and save

- `data/runs.json`: `nerve` block (start values, breaking points by tier,
  costs, gains, shaken threshold and penalty, beacon and victory gains),
  leader kits added to `classKits` (`steady`, `banner`, `rally`).
- `data/enemies.json`: per enemy an optional `move` (`war-horn`,
  `web-of-fear`) and a `species` (an id from personnel.json) or, for
  beasts, its own `nerve` row; bosses get Dread by zone.
- `data/personnel.json`: `species.*.side` (`deepkin`/`highfolk`) and
  `species.*.nerve` {steadiness, light {dark, dim, daylight, sunlight}};
  the three Highfolk species get table rows (combat stats only as needed
  by enemies).
- **Save v15:** each run unit gains `nerve`, `fled` and `fear` (actions
  left); each zone gains `light`; the run log gains `RunUnitBroke` rows. Older saves load with
  full nerve.

### Edge cases

- **Nerve and health both hit 0 in one hit:** the unit falls (dead
  beats fled).
- **Several units break in the same tick:** in act order; each breaking
  ally costs the others nothing extra (breaking does not cascade, so a
  fight never collapses in one tick) `PLACEHOLDER`.
- **The Banner-bearer falls:** its allies can break from the next action
  on.
- **Offline:** unchanged; the run pauses (docs/26 §8).
- **Light drift** is a nerve loss or gain like any other: when it pushes
  nerve below the breaking point, the unit breaks on that action.
- **Town light** (docs/15 light buildings) does not change nerve; it
  stays a town output modifier.

## Open questions

Resolved 2026-12-13 (user): OQ-1–OQ-11 as proposed (OQ-11: torches wait
for the gear doc; OQ-8: docs/26 notes approved, note 2 settled here).

- **OQ-1 (term):** call it **nerve**, so it isn't confused with town morale
  (docs/20)?
- **OQ-2 (breaking points):** by behaviour tier as in §2, with the hero
  never breaking and Dread and above never breaking?
- **OQ-3 (costs and gains):** the tables in §3 and §4?
- **OQ-4 (moves and debuffs v1):** Terrifying blow, Smash, Dread,
  War-horn and Web of fear as the first set?
- **OQ-5 (leader kits):** Steady, Banner and Rally as in §4?
- **OQ-6 (fleeing):** a fled unit is out for the rest of the run but
  always comes home alive, with partial renown?
- **OQ-7 (outcomes):** a broken squad retreats (partial); a wipe only when
  everyone fell and nobody fled; fights are won when no enemy still
  fights?
- **OQ-9 (species nerve):** steadiness and the light row per species as
  in §3a, defaults by side, applied each time the unit acts?
- **OQ-10 (zone light):** in v1 zones are dark, or dim where Highfolk
  hold them or at a beacon?
- **OQ-11 (later):** carried light (torches) as squad gear, to fight
  Highfolk on their terms — leave for the gear doc?
- **OQ-8 (docs/26 notes):** with this, drop the docs/26 note 2 options
  and approve docs/26 notes 1, 3–11 as they are?

## Implementation notes (2026-12-13, approved 2026-12-13)

1. **Where the species rows live:** in `data/runs.json` (`nerve.species`),
   not `personnel.json`: dwarves, humans and elves are not recruitable
   species yet. Cave rats and giant spiders share a `beast` row; each
   enemy in `enemies.json` names its row with `species`.
2. **Leader kits and moves are their own tables** (`leaderKits`,
   `classMoves`), so a Battle-shaman keeps its heal kit and adds Rally.
   Terrifying blow belongs to the Berserker class, not to every frenzy
   kit.
3. **Rally** goes to the ally (not the shaman itself) with the least
   nerve, only when nobody needs healing; when everyone is at 100 the
   shaman attacks.
4. **Banner** also holds the bearer itself; its +5 goes to the others.
   **Steady** cuts every nerve loss, light and fear included.
5. **Log rows:** only breaking (`RunUnitBroke`) and the side-wide moves
   (Dread, War-horn, Terrifying blow). The flavour lines of the table
   ("the squad wavers", "the dark steadies…") are not logged, so the log
   stays readable; the run panel shows each unit's nerve, the
   shaken/afraid/fled tags and the zone's light.
6. **Order:** fear and light apply at the start of a unit's action; if
   they break it, it flees instead of acting. After every action, breaks
   are checked for both sides (squad first). "The hero falls below half"
   costs every other unit of the squad, fodder included.
7. **"At least one fled" counts the whole run:** a member who fled in an
   earlier fight turns a later total loss into a retreat.
8. **Starting nerve with town morale off** (old tables): the normal value
   (90).
9. **Save v15:** a v14 run loads with full nerve, dark zones, dim beacons
   and no leader kits or moves.
10. **Probe** (20 seeds each, rank-3 non-warrior goblins, hero retreat at
    30 %; was: docs/26 note 2):

    | Depth | Squad 1 | Squad 3 | Squad 6 |
    |---|---|---|---|
    | 1 | 5 retreats, 15 wipes | 14 successes, 6 retreats | 20 successes |
    | 2 | 5 retreats, 15 wipes | 1 success, 15 retreats, 4 wipes | 14 successes, 6 retreats |
    | 3 | 5 retreats, 15 wipes | 17 retreats, 3 wipes | 2 successes, 18 retreats |
    | 4 | 4 retreats, 16 wipes | 15 retreats, 5 wipes | 18 retreats, 2 wipes |
    | 5 | 4 retreats, 16 wipes | 17 retreats, 3 wipes | 20 retreats |

    A lone squad member still usually dies before it breaks (one or two
    hits); bigger squads mostly break and come home.

## Changelog

- 2026-12-13 — implementation notes 1–10 approved (user).
- 2026-12-13 — OQ-1–OQ-11 resolved as proposed; approved; implemented (save
  v15); implementation notes 1–10 await approval.
- 2026-12-13 — Initial draft (user request: combat morale from moves,
  debuffs and kills, retreats by rank); OQ-1–OQ-8 opened.
- 2026-12-13 — §3a species steadiness and light (user request: darkness
  raises Deepkin nerve and lowers Highfolk nerve, light the reverse, per
  species); OQ-9–OQ-11 opened.
