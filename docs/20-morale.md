---
title: Morale and Food Upkeep
status: draft
updated: 2026-12-12
placeholders: true
supersedes:
---

# Morale and Food Upkeep

## Summary

Morale is one whole number for the whole town. It already counts
maintained hall and comfort buildings (docs/09); this doc adds the other
sources — a well-kept town, food, homes — and gives morale its effects.
Members now **eat**: food that Foragers gather is consumed per minute, and
a member is **fed** while the town has food. A town in high morale grows
by itself through **births**; a town in low morale loses loyalty. All
numbers are `PLACEHOLDER`.

## Links

- Depends on: [Buildings & Construction](09-buildings-construction.md)
  (maintenance, morale points), [Personnel](16-personnel.md) (OQ-4
  births, OQ-7 upkeep), [Allegiance](17-allegiance.md) (drift),
  [Housing](19-housing.md) (fed + suitable home → +0.5/h, OQ-4),
  [Economy & Balance](08-economy-balance.md) (Forager food 18/min)
- Related: [Species & Factions](13-species-factions.md) (troll upkeep),
  [Classes](14-classes.md) (Forager, Battle-shaman),
  [Return Report](11-return-report.md), [Construction Screen](18-construction-screen.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Puts Foragers to work | food stock grows by production − upkeep | workers strip shows food per minute net of eating |
| Lets the food run out | members are unfed; morale drops | "Hungry" warning on the strip; `TownHungry` report row |
| Keeps buildings maintained | morale rises | morale number on the strip |
| Holds high morale long enough | a goblin is born | `MemberBorn` row "<name> was born" |
| Lets morale fall low | every member's loyalty drifts down | alignment bars fall (personnel screen) |

## Design

### Rules and formulas

**1. Food upkeep**

| Eater | Food per minute `PLACEHOLDER` |
|---|---|
| goblin (also the hero) | 2 |
| orc | 6 (×3, docs/13 cost ratio) |
| troll | 16 (×8) |

- One Forager (18/min) feeds 9 goblins.
- Upkeep **starts when the goblin hall stands** (town tier 1, OQ-1).
  Before that, members feed themselves (no upkeep, always fed): a new
  founding starts from zero food and may have no Forager.
- `net food per tick = Forager production − Σ upkeep` (Q32.32, constant
  between events). Stock rises to its cap or falls to 0.
- **Fed:** the whole town is fed while the food stock is above 0, or
  while production ≥ upkeep. When the stock hits 0 and production is
  lower, the town is **hungry**: everyone is unfed, production is eaten
  as it comes and the stock stays at 0 (OQ-2). The tick the stock runs
  out is computed in advance, so catch-up splits there.

**2. Morale score** (town-wide integer, recomputed at events)

| Source | Points `PLACEHOLDER` |
|---|---|
| each maintained morale building (docs/09, exists) | +1 |
| at least half of all complete buildings maintained (user, docs/19 OQ-4) | +5 |
| town fed (with upkeep running) | +5 |
| town hungry | −10 |
| homeless members, Rabble and up (docs/19: Wretches excepted) | −1 each |
| members housed below demand | −1 each (OQ-3) |

**3. Morale bands and effects**

| Band `PLACEHOLDER` | Effect |
|---|---|
| low: below 0 | every member's loyalty −0.5 per hour (adds to docs/17 drift) |
| normal: 0 … 9 | none |
| high: 10 and up | **births**: one goblin per hour of unbroken high morale while the town is fed |

- **Births** (docs/16 OQ-4): the newborn is a goblin of rank **Wretch**
  (1) with loyalty +60 … +80 (seeded roll); name and class rolled like a
  wanderer. It arrives **homeless** — as a Wretch it loses nothing for it
  (docs/19) and digs a burrow like any homeless member. The birth timer
  restarts at each birth and resets when morale leaves the band.
- **Fed → loyalty:** a fed member in a home that suits its rank gains
  +0.5 per hour (docs/19 §3).
- Morale does not change production in this doc (OQ-4).

### Data and save

- `data/personnel.json` → `upkeep`: food per minute per species,
  `startsAtTier` (1); `morale`: points per source, band limits,
  `lowLossPerHour`, `birthEverySeconds`, `birthRank`, `birthLoyalty`.
- `data/buildings.json` → `maintenance.moralePerBuilding` moves into the
  morale block (same value).
- **Save v9:** `highMoraleSince` (tick, or none) for the birth timer.
  Hunger and morale are derived, not saved.

### Determinism

Morale changes only at events (maintenance change, completion, member
joins / leaves / moves / promoted, food runs out or recovers). Food runs
out at a computable tick, births at `highMoraleSince + birthEvery`, so
both are catch-up split points like completions. Same-tick order:
… construct → food (hunger start/stop) → morale → births → arrivals.

### Edge cases

- **Offline:** eating, hunger, births and the low-morale drift all happen
  during catch-up; the return report lists them.
- **Food cap full:** extra food is lost as today (`StockpileFull`).
- **Hall lost / downgraded below tier 1:** upkeep stops; members feed
  themselves again.
- **Hall recruitment** (50 food) competes with eating; it is refused only
  for lack of food, as today.
- **No Forager at all:** after the hall stands the town turns hungry once
  its food is gone (OQ-5).

## Open questions

- **OQ-1 (when eating starts):** proposal: with the goblin hall.
  Alternative: from the first goblin.
- **OQ-2 (partial food):** proposal: all-or-nothing (the whole town is
  fed or hungry). Alternative: the hungry share is counted per member
  (lowest rank first goes hungry).
- **OQ-3 (housing in morale):** proposal: homeless and below-demand
  members each cost 1 morale. Alternative: housing only works through
  loyalty (docs/19), not morale.
- **OQ-4 (morale and production):** proposal: none for now; births and
  loyalty are the effects. Alternative: high morale +5 % production, low
  −5 %.
- **OQ-5 (no Forager):** Foragers come only from class rolls. Proposal:
  accept the risk for now (the hall recruit and wanderers roll new
  classes). Alternative: any gatherer may be put on food at half the
  Forager rate.
- **OQ-6 (births need a free home?):** proposal: no — newborns arrive
  homeless as Wretches. Alternative: births only while a home slot is
  free.
- **OQ-7 (numbers):** eating 2 food/min, +5/+5/−10 points, bands 0 and 10,
  one birth per hour, low −0.5/h — all `PLACEHOLDER`.

## Changelog

- 2026-12-12 — Initial draft.
