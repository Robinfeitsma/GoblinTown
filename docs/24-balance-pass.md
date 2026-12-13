---
title: Balance Pass — Town Size and Overspill
status: draft
updated: 2026-12-13
placeholders: true
supersedes:
---

# Balance Pass — Town Size and Overspill

## Summary

A pacing probe (a greedy bot playing through the command boundary) shows
that today a town reaches tier 5 in under 4 hours and keeps growing
without limit: about 1,600 members after a day, because every free home
slot draws its own wanderer every 3 minutes. The user decided
(2026-12-13) that the hall ladder **may stay fast**. The long goal of a
founding moves to an **endgame**, fed by what the town produces beyond
its needs (**overspill**). This doc does three things. (1) It replaces
docs/22's day-scale tier targets with measured hour-scale ones, and
docs/08 P4 with ≈ 1 h to tier 1. (2) It **slows joining as the town
grows**, town-wide, so a town stays in the hundreds, not the thousands.
(3) It starts collecting overspill in one number, the **hoard**; what
the hoard buys is the next design doc. All numbers are `PLACEHOLDER`.

## Links

- Depends on: [Town Tiers](22-town-tiers.md) (OQ-4 targets, note 4),
  [Economy & Balance](08-economy-balance.md) (P4, caps, StockpileFull),
  [Personnel](16-personnel.md) (wanderers, hall recruits),
  [Morale](20-morale.md) (births), [Orcs & Trolls](23-orcs-trolls-recruitment.md) (§7 intent)
- Related: [World & Environment](05-world-environment.md) (migration,
  stratum conquest — endgame candidates), [Core Loop](02-core-loop.md)
  (what persists), [Return Report](11-return-report.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Keeps homes free in a small town | a wanderer arrives every few minutes | `MemberJoined` rows as today |
| Grows the town large | the wait between wanderers (and births, hall recruits) grows with the town's size | town panel: "next wanderer in ~40 min"; fewer join rows per hour |
| Fills a store to its cap | production of that resource beyond the cap flows into the hoard instead of being lost | hoard counter on the town panel rises; `StockpileFull` row once, as today |
| Reaches tier 5 | nothing new yet | the hoard is the number to watch; the endgame doc decides what it buys |

## Design

### 1. Measurement (pacing probe)

`GT_PACING=1 ./gradlew :sim:test --tests 'dev.goblintown.sim.PacingProbe'`
(`GT_PACING_ON=1` to keep playing after tier 5). One greedy build order,
seed 20260211; the prototype rules of §3 were measured, not shipped.

| Rule | Tier 1 | 2 | 3 | 4 | 5 | Members at 24 h | at 3 days |
|---|---|---|---|---|---|---|---|
| today | 0h55 | 1h22 | 1h50 | 2h42 | 3h44 | 1,624 | — |
| per slot, wait × (N+20)/20 | 1h01 | 1h36 | 2h09 | 2h46 | 3h19 | — | — |
| town-wide, × (N+40)/40, recruits too | 1h10 | 1h38 | 2h32 | 5h15 | 5h46 | 312 | 594 |
| **town-wide, × ((N+20)/20)², recruits and births too** | 1h30 | 2h30 | 3h49 | 5h46 | 6h22 | **109** | **163** |

A per-slot wait does not bound a town (more slots in houses and
mansions draw in parallel); only a **town-wide** queue does.

### 2. Pacing targets (replace docs/22 OQ-4 and docs/08 P4)

| Reach | Old target | New target `PLACEHOLDER` | Measured (§3 rule) |
|---|---|---|---|
| tier 1 | 15–25 min (P4) | ≈ 1 h (user, 2026-12-13: hero-alone start) | 1h30 |
| tier 2 | ~2 h | ~2 h | 2h30 |
| tier 3 | ~8 h | ~4 h | 3h49 |
| tier 4 | ~1 day | ~6 h | 5h46 |
| tier 5 | ~3 days | ~6–8 h: one long session plus an evening | 6h22 |
| the founding's long goal | tier 5 | the endgame, fed by the hoard (§4) | — |

The hall prices and building costs of docs/22 stay unchanged.

### 3. Joining slows with town size (docs/23 §7)

- **Town-wide queue:** wanderers no longer arrive per slot. The town
  draws **one wanderer at a time**: the next arrives `wait(N)` after the
  later of (the previous wanderer's arrival, the oldest free slot's
  `vacantSince`), into that oldest slot. This changes docs/16 ("every
  free slot draws a wanderer after 3 min") on approval.
- **Size factor:** `factor(N) = ((N + K) / K)²`, N = members now (hero
  included), K = 20 `PLACEHOLDER`, computed in integers:
  `wait = base × (N + K)² / K²`, truncated to whole ticks.

  | Members N | factor | goblin wanderer (base 3 min) | birth (base 1 h) | hall recruit (base 1 min) |
  |---|---|---|---|---|
  | 1 | 1.1 | 3.3 min | 1.1 h | 1.1 min |
  | 20 | 4 | 12 min | 4 h | 4 min |
  | 50 | 12.3 | 37 min | 12.3 h | 12 min |
  | 100 | 36 | 1.8 h | 36 h | 36 min |
  | 200 | 121 | 6 h | 5 days | 2 h |

- **Applies to:** wanderers of every species (on their ×3 / ×8 base,
  docs/23; one queue per species), **births** (docs/20 interval), and
  the **hall recruit's time** (its food cost stays). Without the recruit
  the hall refills what the queue holds back (measured: 54 → 168 members
  in one tier).
- The wait is fixed when the countdown starts (an arrival, a slot falling
  free, a recruit ordered, the birth clock starting) from N at that
  moment; it is not recomputed while N changes. Every due tick is
  therefore known in advance and catch-up stays exact (H2).
- Worst case for H2: ~160 members after 3 days of greedy play, inside
  docs/16's 300-member estimate.

### 4. Overspill and the hoard

- From **tier 5** (`PLACEHOLDER`, OQ-3), production a store can no longer
  hold — today simply lost at the cap (docs/08) — flows into the
  **hoard**: one number per founding, 1 point per unit of wood, stone or
  food (`PLACEHOLDER`).
- Food overspill is what production adds beyond eating while the food
  store is full.
- The hoard rises linearly between events (production and eating are
  constant between them), so catch-up stays exact; the tick a store
  fills is already a split point.
- The town panel and the return report show it ("Hoard +12,400").
- **What the hoard is for** is the next doc (OQ-4). Candidates already in
  the design: voluntary migration to a deeper stratum with a head start
  (docs/05), conquest of the stratum, a prestige carried into the next
  founding (docs/02 persistent layer), tribute that raises alliances
  (docs/13).
- Members beyond a size as overspill (settlers leaving to found
  outposts) — OQ-5; not in this doc unless approved.

### Data and save

- `data/personnel.json`: `joining.sizeK` (20), `joining.power` (2),
  `joining.appliesTo` (wanderer, birth, hallRecruit).
- `data/economy.json`: `overspill.fromTier` (5), points per unit per
  resource.
- **Save v11:** the state gains `nextWandererTick` per species (the
  town-wide queue) and `hoard` (Q32.32). Migration: queues start at the
  load tick (the oldest free slot waits again from there), hoard 0.

### Edge cases

- **Offline:** arrivals, births and recruits are known ticks; the hoard
  grows linearly; catch-up stays exact.
- **Wipe:** the hoard of the wiped town — lost, kept or partly kept is
  decided with the endgame doc (OQ-4); until then it is lost with the
  town.
- **Tier lost** (hall destroyed): overspill stops; the hoard stays.
- **Desertion shrinks the town:** the next countdown uses the smaller N;
  a running countdown keeps its wait.

## Open questions

- **OQ-1 (size factor):** `((N + 20) / 20)²`, town-wide, also for births
  and hall-recruit time (measured best of four)? Or the milder
  `(N + 40) / 40` (~600 members after 3 days)?
- **OQ-2 (targets):** the new pacing table of §2 (tier 5 ≈ 6–8 h)?
- **OQ-3 (overspill start):** from tier 5 only, or from the start of a
  founding?
- **OQ-4 (endgame):** draft the endgame doc next — what the hoard buys.
  Which candidate(s) to start from: migration with a head start,
  stratum conquest, prestige for the next founding, tribute for
  alliances?
- **OQ-5 (member overspill):** also count members beyond a size (e.g.
  settlers who leave when the queue is very long), or resources only?
- **OQ-6 (name):** "hoard"?

## Changelog

- 2026-12-13 — Initial draft: probe measurements, new pacing targets,
  town-wide joining slowdown, overspill into the hoard; OQ-1–OQ-6 opened.
