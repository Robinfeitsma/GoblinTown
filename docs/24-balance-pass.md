---
title: Balance Pass — Town Size, Hoard and Horde
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Balance Pass — Town Size, Hoard and Horde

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
grows**, town-wide, so growth stays slow. (3) Once the town reaches a
**member cap**, growth overspills instead of piling up: new members go
to the **horde** (personnel overflow) and production that no store can
hold goes to the **hoard** (material overflow). The town stays capped,
yet both numbers keep rising, which keeps a feeling of progress at the
cap. What hoard and horde buy (a head start for the next founding,
bonus fodder troops in combat, other buffs) is the next design doc. All
numbers are `PLACEHOLDER`.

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
| Reaches the member cap | the town stops growing; arrivals go to the horde | town panel: "Members 60/60 · Horde 14"; `HordeJoined` rows |
| Fills a store while at the cap | production beyond the store's cap flows into the hoard instead of being lost | "Hoard 12,400" on the town panel; `StockpileFull` row once, as today |
| Recruits at the hall while at the cap | food paid, the recruit joins the horde | horde +1 |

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
| the founding's long goal | tier 5 | the endgame, fed by the hoard and the horde (§4) | — |

The hall prices and building costs of docs/22 stay unchanged.

### 3. Joining slows with town size (docs/23 §7)

- **Town-wide queue:** wanderers no longer arrive per slot. The town
  draws **one wanderer at a time**: the next arrives `wait(N)` after the
  later of (the previous wanderer's arrival, the oldest free slot's
  `vacantSince`), into that oldest slot. If no slot is free any more when
  it would arrive (a recruit or a birth took it), the countdown stops; it
  starts afresh when a slot falls free. This changes docs/16 ("every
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

### 4. Member cap, horde and hoard (user, 2026-12-13)

**Member cap.** A town holds at most **60 members** `PLACEHOLDER`
(the hero included; about the size measured at tier 5, §1). Overspill
starts when the town reaches it (OQ-3 resolved: after a number of
members, not at a tier).

**Horde — personnel overflow.**

- At the cap, every arrival that would join the town — a wanderer, a
  birth, a hall recruit — joins the **horde** instead: one counter per
  species, no individual record (no names, ranks or upkeep, so it costs
  nothing per tick and H2 stays bounded).
- The joining queue keeps running at the cap with N = the cap, so the
  horde grows at a steady pace: at 60 members, one goblin wanderer per
  48 min, one birth per 16 h; recruits as fast as food allows (one per
  16 min). Free home slots are not needed for the horde.
- A recruit ordered at the cap still costs its food: the hall turns food
  into horde.
- When the town drops below the cap (desertion), arrivals join the town
  again; the horde never flows back into the town.

**Hoard — material overflow.**

- At the cap, production a store can no longer hold — today simply lost
  (docs/08) — flows into the **hoard**: one number, 1 point per unit of
  wood, stone or food `PLACEHOLDER`. Food counts what production adds
  beyond eating while the food store is full.
- The hoard rises linearly between events (production and eating are
  constant between them); the tick a store fills is already a split
  point, so catch-up stays exact.

**Shown:** town panel ("Members 60/60 · Horde 14 · Hoard 12,400") and the
return report (headline part and rows).

**What they buy** is the endgame doc (next; OQ-4 resolved): a **head
start** for the next founding, **bonus fodder troops** in combat, and
other buffs like those. Until it lands, hoard and horde only count; on
a wipe they are lost with the town (the endgame doc may change that).

### Data and save

- `data/personnel.json`: `joining.sizeK` (20), `joining.power` (2),
  `joining.memberCap` (60). The cap is data only: it may move to 120 or
  240 later (OQ-7) without code changes.
- `data/economy.json`: `resources[].hoardPoints` (1 each).
- **Save v11:** the state gains the town-wide queue's next due tick per
  species, `horde` (count per species) and `hoard` (Q32.32). Migration:
  queues start at the load tick, horde and hoard empty. A save already
  above the cap keeps its members; arrivals go to the horde.

### Edge cases

- **Offline:** arrivals, births and recruits are known ticks; the hoard
  grows linearly; catch-up stays exact.
- **Wipe:** hoard and horde of the wiped town — lost, kept or partly
  kept is decided with the endgame doc; until then they are lost with
  the town.
- **Tier lost** (hall destroyed): nothing changes for overspill; it
  depends on members, not tiers.
- **Births and recruits at the cap** join the horde; the birth clock and
  recruit countdown run as below the cap.
- **Desertion shrinks the town:** the next countdown uses the smaller N;
  a running countdown keeps its wait.

## Open questions

Resolved 2026-12-13 (user): OQ-1 `((N + 20) / 20)²` town-wide, also for
births and hall-recruit time; OQ-2 the new targets of §2; OQ-3 overspill
starts after a number of members; OQ-4 the endgame buys a head start,
bonus fodder troops in combat and similar buffs (next doc); OQ-5 member
overflow counts too — the main goal is a capped town that still feels
like progress; OQ-6 **hoard** for material, **horde** for personnel.

Resolved 2026-12-13 (user): OQ-7 the cap stays at **60**, hero
included, but stays a data value so it can move to 120 or 240; OQ-8 yes,
wanderers, births and hall recruits at the cap all go to the horde
(counts per species, no records; recruits still cost food); OQ-9 yes,
1 hoard point per unit of wood, stone and food.

## Implementation results (2026-12-13)

Pacing probe after implementation (seed 20260211, greedy bot,
`GT_PACING=1 GT_PACING_HOURS=24 GT_PACING_ON=1`):

| | target (§2) | measured | members |
|---|---|---|---|
| tier 1 | ≈ 1 h | 1h30 | 15 |
| tier 2 | ≈ 2 h | 2h34 | 31 |
| tier 3 | ≈ 4 h | 3h48 | 43 |
| tier 4 | ≈ 6 h | 5h50 | 56 |
| tier 5 | 6–8 h | 6h23 | 59 |
| cap reached | — | ≈ 7 h | 60 |
| 12 h | — | horde 27, hoard ≈ 215 k | 60 |
| 24 h | — | horde 87, hoard ≈ 695 k | 60 |

The horde grows at about 5 an hour because the bot recruits whenever it
has the food; a town that only waits gains about 1.25 an hour (one
wanderer per 48 min). With every store full the hoard grows by roughly
the town's whole production, about 40 k an hour.

## Changelog

- 2026-12-13 — Implementation notes 1–5 approved (user).
- 2026-12-13 — OQ-7–OQ-9 resolved (user); approved; implemented (save
  v11). Clarified that a wanderer countdown stops when no slot is free;
  probe results recorded.

- 2026-12-13 — OQ-1–OQ-6 resolved (user); member cap, horde (personnel
  overflow) and hoard (material overflow) from the cap; OQ-7–OQ-9 opened.
- 2026-12-13 — Initial draft: probe measurements, new pacing targets,
  town-wide joining slowdown, overspill into the hoard; OQ-1–OQ-6 opened.
