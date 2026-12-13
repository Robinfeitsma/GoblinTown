---
title: Morale and Food Upkeep
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Morale and Food Upkeep

## Summary

Every member has its own **saturation** (how well fed it is) and its own
**morale**. Members eat once the chief's burrow (the hero's burrow) stands: food from Foragers is
shared out, war-bosses first, and a member that goes without loses
saturation and then morale. A member's morale adds up a town part
(maintained buildings) and its own part (saturation, home). High morale
raises a member's combat stats, low morale lowers them and costs loyalty;
a town whose average morale is high grows by **births**. A town without
Foragers can send gatherers hunting at half rate, and a gatherer that has
hunted for a while may retrain as a Forager. All numbers are
`PLACEHOLDER`.

## Links

- Depends on: [Buildings & Construction](09-buildings-construction.md)
  (maintenance, morale points), [Personnel](16-personnel.md) (OQ-4
  births, OQ-7 upkeep), [Allegiance](17-allegiance.md) (warbands,
  drift), [Housing](19-housing.md) (fed + suitable home → +0.5/h),
  [Economy & Balance](08-economy-balance.md) (Forager food 18/min)
- Related: [Species & Factions](13-species-factions.md) (troll upkeep),
  [Classes](14-classes.md) (Forager, Battle-shaman),
  [Character Ranks](12-character-ranks.md) (stat formula),
  [Return Report](11-return-report.md), [Construction Screen](18-construction-screen.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Puts Foragers (or hunters) to work | food stock grows by production − eating | workers strip shows food per minute net of eating |
| Lets the food run short | the last groups in line go unfed; their saturation falls | "Hungry n" on the strip; `MembersHungry` report row |
| Keeps buildings maintained | every member's morale rises | average morale on the strip; each member's morale on the personnel screen |
| Keeps average morale high | a goblin is born now and then | `MemberBorn` row "<name> was born" |
| Lets a member's morale fall low | its loyalty drifts down; it fights worse | alignment bar falls (personnel screen) |
| Sends a gatherer hunting | it gathers food at half a Forager's rate | food per minute rises |
| A gatherer has hunted long enough | a respec offer appears | `Retrain as Forager` button on that member |

## Design

### Rules and formulas

**1. Eating**

| Eater | Food per minute `PLACEHOLDER` |
|---|---|
| goblin (also the hero) | 2 |
| orc | 6 (×3, docs/13 cost ratio) |
| troll | 16 (×8) |

- One Forager (18/min) feeds 9 goblins.
- Eating **starts when the chief's burrow stands** — the hero's burrow,
  step 1 of the hall ladder (user, 2026-12-12, OQ-1), so a player who
  wants to stay at a low town tier is never pushed into the goblin hall
  by food. Before it stands (the first minutes of a founding) members
  feed themselves and stay full.
- A founding starts with no food, but saturation starts at 100 and takes
  2 h `PLACEHOLDER` to fall to the hungry line, and any gatherer — the
  hero too — can hunt (§6), so the start is never stuck.
- **Share order when food is short** (user, 2026-12-12): food goes by
  **warband** (docs/17 chain), the group of the highest-ranked
  war-boss first. Within a group the war-boss eats first, then its warband members,
  hungriest first (lowest saturation; ties by member id). The hero's
  group is served by the same rule (the hero has the highest rank).
  Intent (user): dominant war-bosses get the first meal; following a
  stronger war-boss is a perk — a shorter route to food.
- While the stock is above 0, everyone eats. When it is 0 and production
  is lower than eating, production feeds members in share order; the
  ones it cannot cover are **unfed**. The set of unfed members only
  changes at events (the stock runs out, a member joins / leaves /
  changes war-boss, production changes), so catch-up stays linear.

**2. Saturation (per member)**

| Rule | Value `PLACEHOLDER` |
|---|---|
| range | 0 … 100 |
| fed | rises 25 per hour, up to 100 |
| unfed | falls 25 per hour, down to 0 (full → empty in 4 h) |
| **hungry** | below 50 |

Saturation is Q32.32 and changes linearly between events; the tick a
member crosses 50 is computed in advance (a catch-up split point).

**3. Morale (per member)** — recomputed at events

| Part | Source | Points `PLACEHOLDER` |
|---|---|---|
| town | each maintained morale building (docs/09) | +1 |
| town | at least half of all complete buildings maintained (docs/19 OQ-4) | +5 |
| own | not hungry (saturation ≥ 50) | +5 |
| own | hungry | −10 |
| own | homeless, Rabble and up (docs/19: Wretches excepted) | −5 |
| own | housed below its rank demand | −3 (milder than homeless; user, 2026-12-12) |

**4. Morale bands (per member)**

| Band `PLACEHOLDER` | Effect on that member |
|---|---|
| low: below 0 | loyalty −0.5 per hour (adds to docs/17 drift); combat −10 % |
| normal: 0 … 9 | none |
| high: 10 and up | combat +10 % |

- **Combat** (user, 2026-12-12): applied like a mark bonus in docs/12's
  stat formula. A member on a run keeps the band it had **at departure**
  for the whole run. Lands with the run system.
- **Stats** (user, 2026-12-12): morale will also buff and debuff stats;
  which stats and how much is decided with the stats system. Production
  is affected **through that stat**, not directly — so no production
  effect in this doc (OQ-4).
- **Fed → loyalty:** a member that is not hungry and lives in a home
  that suits its rank gains +0.5 per hour (docs/19 §3).

**5. Births** (docs/16 OQ-4)

- While the **town average** morale is 10 or more (the high band) and
  nobody is hungry, one goblin is born per full hour `PLACEHOLDER`; the
  timer resets when either condition breaks.
- The newborn is a goblin **Wretch** (rank 1) with loyalty +60 … +80
  (seeded); name and class rolled like a wanderer; it arrives full
  (saturation 100) and **homeless** — as a Wretch it loses nothing for
  that and digs a burrow.

**6. Hunting and retraining** (user, 2026-12-12; softlock rule)

- Any gatherer can be switched to **hunting**: it produces food at
  **half a Forager's rate** (9/min `PLACEHOLDER`) instead of wood. It
  still earns gatherer XP and renown.
- After **2 hours** `PLACEHOLDER` of hunting (counted per member, kept
  when it stops), the member gets a **Retrain as Forager** option: its
  main class becomes Forager. Cost: OQ-9.
- General rule (user): any class whose absence can softlock the town gets
  a similar way out — but each case is decided with the user first.

### Data and save

- `data/personnel.json` → `upkeep`: food per minute per species,
  `startsWithHallStep` (1); `saturation`: rise and fall per hour, hungry line;
  `morale`: points per part, band limits, `lowLossPerHour`,
  `birthEverySeconds`, `birthRank`, `birthLoyalty`; `hunting`:
  `ratePercent` (50), `retrainAfterSeconds`.
- `data/buildings.json` → `maintenance.moralePerBuilding` moves into the
  morale block (same value).
- **Save v9:** per member `saturation` (Q32.32) and `huntedTicks`; the
  gatherer job gains a hunting flag; town `highMoraleSince` (tick or
  none). Morale and the share order are derived, not saved.

### Determinism

Morale, the unfed set and every rate change only at events (maintenance,
completion, joins, leaves, moves, promotions, war-boss changes, the stock
running out or recovering, a saturation crossing 50, the retrain
threshold). Each of these ticks is computable, so catch-up splits there
as for completions. Same-tick order: … construct → eating (stock,
unfed set) → saturation crossings → morale → births → arrivals.

### Edge cases

- **Offline:** eating, hunger, births, hunting and the low-morale drift
  happen during catch-up; the return report lists hunger and births.
- **Food cap full:** extra food is lost as today (`StockpileFull`).
- **Hall ladder lost (no chief's burrow or later step):** eating stops;
  saturation rises back.
- **Hall recruitment** (50 food) competes with eating; refused only for
  lack of food, as today.
- **A war-boss deserts:** its warband members form a group with whoever leads
  them next (docs/17 recompute), and the share order follows.

### Implementation notes (approved 2026-12-12)

Landed 2026-12-12. Choices the doc did not fix:

1. **The meal line is redrawn every full hour** (hungriest first by
   saturation at that moment) and stays fixed in between; redrawing it
   every tick would swap the fed and the unfed every tick. In practice a
   small shortage rotates hourly, so the hungry share it out.
2. **Short food:** the line stops at the first meal that does not fit
   (nobody further down is skipped ahead); what is left of production is
   eaten without effect and the stock stays at 0.
3. **Production and eating net out each tick**, so the larder only
   reports "full" when production beats eating; food shows net of eating
   on the workers strip (it can be negative).
4. **Town morale shown** (strip, CLI) is the members' average, rounded
   down. The docs/09 points per maintained building stay in
   `buildings.json` (`maintenance.moralePerBuilding`) instead of moving.
5. **Half maintained** means maintained × 2 ≥ complete buildings.
6. **Births:** the clock starts on the first tick the average is high and
   nobody is hungry; the first birth comes at the end of that hour. The
   hero counts in the average.
7. **Hunting:** new commands `Hunt(member, on/off)` and `Retrain(member)`
   (CLI `--hunt`, `--unhunt`, `--retrain`); refused for non-gatherers and
   Foragers; hunting stops when the member leaves the role; hunting time
   counts only while working; retraining keeps the second class.
   Buttons for them come with the personnel screen.
8. **Report (docs/11 change):** rows "N goblins went hungry" (members
   crossing the line in one tick) and "<name> was born"; headline parts
   "N went hungry" and "N born". CLI status line gains "hungry N".
9. **Save v9:** per member `saturation`, `lineSaturation`, `hunting`,
   `huntedTicks`; town `highMoraleSince`. Older saves start everyone full.
10. **Changed expectations in existing tests:** loyalty now includes the
    +0.5/h for well-housed fed members; food stocks drop by what is
    eaten; the CLI shows morale 5 for a fed town.
11. **Not built yet:** the combat ±10 % (run system) and the stat buffs
    (stats system).

## Open questions

- **OQ-1 (when eating starts):** RESOLVED 2026-12-12 — once the chief's
  burrow (hall ladder step 1) stands, so food never forces a tier-up.
- **OQ-2 (partial food):** RESOLVED 2026-12-12 — per member: each has its
  own saturation; morale loss when it is too low.
- **OQ-3 (housing in morale):** RESOLVED 2026-12-12 — homeless (Rabble
  and up) −5, housed below rank demand −3 on that member's own morale.
- **OQ-4 (morale and production):** RESOLVED 2026-12-12 — through a stat
  buff, decided with the stats system; no direct effect.
- **OQ-5 (no Forager):** RESOLVED 2026-12-12 — hunting at half rate, then
  a retrain offer.
- **OQ-6 (births without a free home):** RESOLVED 2026-12-12 — allowed;
  newborns arrive homeless as Wretches.
- **OQ-7 (numbers):** RESOLVED 2026-12-12 — all `PLACEHOLDER` as drafted.
- **OQ-8 (share order):** RESOLVED 2026-12-12 — groups by their war-boss's
  rank, highest first; in a group the war-boss, then hungriest first.
- **OQ-9 (retrain cost):** RESOLVED 2026-12-12 — free; the hunting time
  is the cost.
- **OQ-10 (morale scope):** RESOLVED 2026-12-12 — per member; the town
  shows the average.

## Changelog

- 2026-12-13 — The birth interval is slowed by town size (×((N + 20) / 20)², fixed when the countdown starts); births at the member cap join the horde (docs/24 §3–§4, approved).
- 2026-12-13 — Term rename (user-approved, docs/23 §5): a docs/17 "leader" is a **war-boss**, its followers its **warband**; "follower" now means only the hero's run retinue. Rules unchanged; code keeps `leaderId`.
- 2026-12-12 — Initial draft.
- 2026-12-12 — Morale also buffs/debuffs combat (user); OQs still open.
- 2026-12-12 — OQ-1 resolved: eating starts with the chief's burrow.
- 2026-12-12 — User: per-member saturation and morale; share by leader
  group; morale reaches production through a stat later; hunting and
  retraining as the no-Forager way out.
- 2026-12-12 — OQ-3 (below demand −3), OQ-6–9 resolved; all OQs closed.
- 2026-12-12 — Approved by the user.
- 2026-12-12 — Implemented (save v9); implementation notes 1–11 await approval.
- 2026-12-12 — Implementation notes 1–11 approved by the user.
