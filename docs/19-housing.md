---
title: Housing and Rank Demands
status: approved
updated: 2026-12-12
placeholders: true
supersedes:
---

# Housing and Rank Demands

## Summary

Every member already has a home or digs one (docs/16 step 2). This doc
gives homes their effect. Each housing step satisfies ranks up to a limit
(the **rank demand**, docs/09 OQ-8). A member housed below its rank's
demand works 10 % slower and slowly loses loyalty. A member housed well
gets the home's output bonus, and when it is also fed its loyalty slowly
rises. The lowest rank (Wretch) may be homeless without penalty. Members move to better homes by themselves when a slot that
satisfies them is free. Rest (wound recovery) waits for the run system.

## Links

- Depends on: [Buildings & Construction](09-buildings-construction.md)
  (housing ladder, OQ-8, OQ-10), [Personnel](16-personnel.md) (`homeId`,
  production formula, homeless digging),
  [Allegiance](17-allegiance.md) (drift from treatment),
  [Character Ranks](12-character-ranks.md) (rank ladder)
- Related: [Construction Screen](18-construction-screen.md),
  [Return Report](11-return-report.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| A member is promoted past what its home satisfies | its housing factor drops to −10 %; its loyalty drifts down | slower production in the workers strip; warning on the member (personnel screen) |
| The player upgrades a burrow to a hovel (or builds a better home) | free slots that satisfy higher ranks open | below-demand members move in by themselves; their old slot draws a wanderer |
| A member lives at or above its demand and is fed | its loyalty drifts up a little | alignment bar rises (personnel screen) |
| A member is homeless | it digs a burrow (docs/09 OQ-10); its loyalty drifts down meanwhile, unless it is a Wretch | digging shows on Sites |

## Design

### Rules and formulas

**1. Rank demand per housing step** (docs/09 OQ-8, numbers `PLACEHOLDER`)

| Step | Residents | Satisfies ranks up to | Output bonus at or above demand |
|---|---|---|---|
| burrow | 1 | Grunt (3) | — |
| hovel | 2 | Seasoned (6) | — |
| house (not built yet) | 4 | Hardened (9) | +5 % |
| mansion (not built yet) | 6 | all (15) | +10 % |
| hero's burrow / hall ladder | hero only | all (OQ-1) | — |

A member is **at demand** when its rank ≤ the home step's limit, else
**below demand**. Only burrow and hovel exist in the first building set,
so Veteran (7) and up are always below demand until houses arrive (OQ-2).

**2. Housing factor in production** (docs/16 `housingFactor`)

```
housingFactor = 100 % + outputBonus(home)   if at demand
              =  90 %                      if below demand      (−10 % PLACEHOLDER)
              = 100 %                      if homeless (it is digging, not producing)
memberRate    = roleRate × rankEffect × housingFactor × maintenanceBuff
```

- Integer percents, applied in that order, truncated once per factor
  (as rank and maintenance today).
- It counts for **production roles only** (gatherer, miner, Forager
  food). Building speed ignores rank for now (docs/16 step 3), so it
  ignores housing too (OQ-3).

**3. Loyalty drift from housing** (extends docs/17 town rule 3;
`PLACEHOLDER`, in `data/personnel.json` → `allegiance`)

| Condition | Drift | Notes |
|---|---|---|
| homeless (digging its burrow), rank Rabble (2) or higher | −1 per hour | same size as idling |
| homeless Wretch (rank 1) | 0 | the lowest rank expects nothing (user, 2026-12-12) |
| housed below demand | −1 per hour | net +0 under a goblin hero's pull |
| housed at demand **and fed** | +0.5 per hour | "fed" comes with food upkeep in the morale doc (OQ-4); until then this row has no effect |
| otherwise | 0 | |

A Wretch counts as at demand in any home, so a housed Wretch that is fed
gains the +0.5 too.

Drift terms add up with the war-boss's pull and the idle loss; the total
still stops at +100. The hero never drifts (fixed at +100).

**4. Moving house (automatic)**

- Whenever a home slot opens (completion, upgrade, a member leaving) or a
  member is promoted, members **below demand** move into a free slot that
  satisfies them: highest rank first, then lowest id; the slot is the
  oldest free one of the lowest home step that satisfies them (so a Grunt
  in a hovel does not take a slot a Seasoned needs — OQ-5).
- The old slot falls free (`vacantSince` = that tick) and draws a
  wanderer as usual.
- Members at demand never move by themselves. No player command for
  moving in this step (OQ-6).

**5. Rest** — the rest multiplier (×1 … ×2, docs/09) is stored but has no
effect until the run system has wounds.

### Data

- `data/buildings.json`, housing steps: `rankDemandUpTo` (rank number),
  `outputBonusPercent` (0 when absent).
- `data/personnel.json` → `allegiance`: `homelessLossPerHour`,
  `belowDemandLossPerHour`, `wellHousedGainPerHour`,
  `homelessFreeUpToRank` (1);
  `housing`: `belowDemandPercent` (−10).
- No save change: at-demand, factor and drift are derived from rank,
  `homeId` and the building table.

### Determinism

Every factor changes only at an event that already splits catch-up
(promotion, completion, move, maintenance change, member leaving), so
production and drift stay linear between events. Moves happen in the
same tick as the event that caused them, after promotions and
construction, before arrivals; same-tick moves sort by rank then id.

### Edge cases

- **Offline:** promotions, moves and drift all happen during catch-up,
  identical to playing (catch-up equivalence extends to housing).
- **Home under upgrade:** residents stay; demand uses the finished step
  until the upgrade completes, then they may be at demand at once.
- **Deserters** free their slots like today.
- **No better home exists:** the member stays where it is, below demand.
- **Return report:** moves are not reported (OQ-7).

### Implementation notes (approved 2026-12-12)

Landed 2026-12-12. Choices the doc did not fix:

1. **One truncation:** rank, housing and maintenance percents multiply
   together and truncate once (that is how rank and maintenance already
   worked); at 100 % housing every old value stays bit-identical.
2. **The +0.5 "housed and fed" gain** is not built yet: "fed" needs
   docs/20, so it lands with eating.
3. **When moves happen:** at load, after promotions, when a home
   completes or upgrades, when members desert, and after arrivals — so a
   Blooded wanderer drawn by a burrow moves on to a free hovel at once.
4. **Homes without a limit** in the table satisfy every rank; the hero's
   home always does.
5. **Digging members** count as homeless (−1/h from Rabble up, no grace
   period) and never move until their burrow is done.
6. **A move keeps the job;** the member takes the target's oldest free
   slot (ties: building order), its old slot falls free that tick.
7. **Visible change in an existing test:** the CLI's seed-99 report now
   fills wood at +25:07 instead of +23:48, because its Marked gatherer
   lives in a burrow (−10 %).
8. **Data:** `rankDemandUpTo` on burrow (3) and hovel (6) in
   `buildings.json`; `housing.belowDemandPercent` (−10) and the three
   allegiance fields in `personnel.json`. No save change.

## Open questions

- **OQ-1 (hero's demand):** RESOLVED 2026-12-12 — the hero is always at
  demand in the hall ladder and gets no output bonus.
- **OQ-2 (Veterans without houses):** RESOLVED 2026-12-12 — accepted:
  Veteran+ stay below demand until houses are built.
- **OQ-3 (building speed):** RESOLVED 2026-12-12 — the housing factor does
  not touch building or helper speed.
- **OQ-4 (well kept):** RESOLVED 2026-12-12 (user) — "half of the
  buildings maintained" counts toward **morale** instead (morale doc). The
  +0.5 loyalty needs a home that suits the rank **and** being fed; "fed"
  is defined with food upkeep in the morale doc.
- **OQ-5 (who takes which slot):** RESOLVED 2026-12-12 — the lowest step
  that satisfies the mover, highest rank first.
- **OQ-6 (player moves):** RESOLVED 2026-12-12 — no command now.
- **OQ-7 (report rows):** RESOLVED 2026-12-12 — no row for moves.
- **Lowest rank** (user, 2026-12-12): a Wretch may be homeless without
  loyalty loss.

## Changelog

- 2026-12-13 — Term rename (user-approved, docs/23 §5): a docs/17 "leader" is a **war-boss**, its followers its **warband**; "follower" now means only the hero's run retinue. Rules unchanged; code keeps `leaderId`.
- 2026-12-12 — Initial draft.
- 2026-12-12 — OQ-1–7 resolved; Wretch homeless without penalty; +0.5
  loyalty needs suitable home and food (morale doc); maintained share
  moves to morale.
- 2026-12-12 — Approved by the user.
- 2026-12-12 — Implemented; implementation notes 1–8 await approval.
- 2026-12-12 — Implementation notes 1–8 approved by the user.
