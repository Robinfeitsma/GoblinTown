---
title: Economy Balance (Phase 1)
status: approved
updated: 2026-12-13
placeholders: true
supersedes: ../archive/08-economy-balance-v1.md
---

# Economy Balance (Phase 1) — revision 2

## Summary

This revision corrects two errors in the approved Phase-1 economy
([revision 1](../archive/08-economy-balance-v1.md)) that the return
report exposed on 2026-12-12. (1) The **fill-time arithmetic** was wrong:
4 gatherers at 3 wood/s fill 900 wood in 75 s, not ~12.5 min, so pacing
target P1 was missed by 10×. (2) The **level curve** as implemented compares
the never-reset XP pool with the *per-level* cost, so every level costs a
constant +50 XP (574 level-ups per hour with 4 gatherers), and XP is pooled
over all workers while the curve check counts *per goblin*. Pacing targets
P1–P4, caps, building costs and the curve parameters stay; what changes is
the rate unit and how XP turns into levels. This doc replaces revision 1
(archived as `archive/08-economy-balance-v1.md`).

## Links

- Supersedes: [Economy Balance rev. 1](../archive/08-economy-balance-v1.md)
- Depends on: [Idle Loop & Town Economy](03-idle-loop.md) ·
  [Core Game Loop](02-core-loop.md) · [DR-0003 fixed-point](../decisions/0003-fixed-point-convention.md)
- Related: [Buildings & Construction](09-buildings-construction.md) (costs
  sized against caps), [Return Report](11-return-report.md) (where the
  errors surfaced)
- Rules: [coding rules](../rules/02-coding.md) §2 (no constants in code),
  [technical requirements](01-technical-requirements.md) H5

## Changes vs revision 1

| # | Rev. 1 | Rev. 2 (proposal) | Why |
|---|---|---|---|
| C1 | Rates in whole **units per second**: gatherer 3, miner 2 | Rates in whole **units per minute**: gatherer 18, miner 12 (OQ-5) | Hits P1 with unchanged caps; whole numbers stay whole (DR-0003) |
| C2 | Level n completes when the XP pool ≥ `base + growth·(n−1)` (implemented reading) | Level n completes when the XP pool ≥ cumulative `S(n) = n·base + growth·n(n−1)/2` | The curve check table in rev. 1 already uses `S(n)`; the implementation deviated |
| C3 | Role XP gain = `workers × xpPerSecond` | Role XP gain = `xpPerSecond` while the role has ≥ 1 worker, else 0 (OQ-6) | The curve check counts time *per goblin*; the role level is the level of its average goblin |
| C4 | `MAX_LEVEL` guard 1 000 000 | Guard = highest level whose `S(n)` fits Q32.32 (≈ 9 270 for base 100 / growth 50), computed at load | `S(n)` grows quadratically: 1 000 000 would overflow (DR-0003 range ≈ 2.1·10⁹ units) |
| C5 | — | Saves: v3 → v4 migration recomputes each role's level from its XP pool (OQ-7) | Pre-revision saves hold inflated levels |

## Pacing targets (binding, unchanged from rev. 1)

| # | Target | Source | Value |
|---|---|---|---|
| P1 | 4 founding workers fill their stockpile cap while unattended | idle feel | **10–12 minutes** (return-from-breakfast scale) |
| P2 | An average role goblin completes 2–3 level-ups during one active burst (10–20 min) | session shape, pillar 2 | 10–20 min |
| P3 | 8 h offline leaves the player measurably richer than staying (pillar 1) | 00-game-concept | = caps full **+ continued XP** (rev. 1 OQ-2) |
| P4 | Early founding cycle ≈ one play burst | 02-core-loop §Wipe pacing | 10–20 min |

## Scale chain (unchanged)

```
P4 (cycle ≈ 1 burst)  →  founding build order needs ≤ 2–3 caps of material
                      →  P1 (caps: 4 workers × per-worker rate × ~700 s)
                      →  role rates (units/min, whole numbers)
                      →  building costs scale: first building ≈ ½ wood cap,
                         tier gate building ≈ ½ wood + ½ stone cap
```

## Numbers — Phase 1

Resources and caps (unchanged; `data/economy.json`, whole units):

| Resource | Capacity |
|---|---|
| food | 800 |
| wood | 900 |
| stone | 600 |

Roles (per assigned goblin):

| Role | Produces | Rate rev. 1 | Rate rev. 2 | XP | Fill check (4 goblins, from empty) |
|---|---|---|---|---|---|
| gatherer | wood | 3 /s (= 180 /min) | **18 /min** (0.3 /s) | 2 XP/s | 900 / (4 × 18) = **12.5 min** ✔ P1 |
| miner | stone | 2 /s (= 120 /min) | **12 /min** (0.2 /s) | 2 XP/s | 600 / (4 × 12) = **12.5 min** ✔ P1 |
| gatherer (Forager class) | food | — | **18 /min** (docs/16 OQ-7) | 2 XP/s (gatherer pool) | — |
| builder | — (builds, docs/09 rev. 2) | — | — | 2 XP/s (gatherer's rate and curve, OQ-9) | — |

Per-tick conversion (DR-0003, once at load, truncated):
`amountPerTickFixed = fromUnits(unitsPerMinute) / (60 × TICKS_PER_SECOND)`.
XP keeps whole XP per second (`xpPerSecond`), unchanged.

Founding check (P4) with these rates: the first wood camp is paid by the
founding supply (450 wood, docs/09); a second 450-wood building needs
450 / 72 per min = 6.25 min of 4 gatherers; the goblin hall (450 wood +
300 stone) another ~6.25 min of wood in parallel with 6.25 min of stone.
Founding through tier 1 therefore lands at roughly 15–20 min ✔ P4.

### Level curve (C2, C3)

- Level n → n+1 completes when the role's XP pool reaches
  `S(n) = n·base + growth·n(n−1)/2` (whole XP; Q32.32 in the sim).
- The pool gains `xpPerSecond` per second while the role has at least one
  worker (any number), 0 otherwise; it is never reset.
- XP continues while the stockpile is full (rev. 1 OQ-2, unchanged).
- Closed-form catch-up stays exact: XP is linear in ticks between level
  boundaries, each boundary tick is `ceil((S(n) − pool) / gainPerTick)`;
  levels are walked one boundary at a time (≈ 30 boundaries for 8 h — O(levels),
  never O(ticks), H2).

### XP curve check (base 100, growth 50, 2 XP/s — unchanged numbers)

| Level reached | Cumulative XP `S(n−1)` | Time at 2 XP/s |
|---|---|---|
| 2 | 100 | 50 s |
| 5 | 700 | ~5.8 min |
| 10 | 2 700 | ~22.5 min |
| 20 | 10 450 | ~87 min |
| 30 | 23 200 | ~3.2 h |

P2: the first 20-min burst is front-loaded (level 1 → ~9, 8 level-ups —
above the 2–3 target, as in rev. 1); from the second burst on it settles at
2–3 (e.g. 22.5 → 42.5 min: level 10 → 13) ✔. P3: overnight (8 h = 57 600 XP)
reaches level 47 — continued growth while caps sit full ✔.

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Assigns goblins to a role | assignment count increases | stockpile gains `count × rate` per minute (fixed-point exact) |
| Stockpile reaches cap | production for that resource stops | `StockpileFull` event row in the timeline |
| A role has ≥ 1 goblin working | role XP pool grows 2 XP/s; crosses `S(level)` | `RoleLevelUp` event; level visible on the role panel |
| Adds more goblins to a role that already has one | production rises; XP gain does not | level pace unchanged (it is the average goblin's level) |

## Edge cases

- Offline: linear rates ⇒ closed-form catch-up exact; caps clamp and emit
  `StockpileFull` once; levels advance boundary by boundary (above).
- Zero assignments: no production, no XP (rev. 1, unchanged).
- Stockpile overflow: clamp + `StockpileFull` (rev. 1 OQ-1, unchanged).
- Max level: the computed Q32.32 guard (C4); XP keeps accruing past it, no
  more level-ups fire. Real gameplay caps remain rev. 1 OQ-3.
- Unassigning the last goblin: XP gain stops from the next tick; pool and
  level are kept.

## Open questions

Resolved 2026-12-12 (user: "go with the proposals for OQ-5 to OQ-7").

- **OQ-5 (rate fix):** RESOLVED — rates per minute (gatherer 18, miner 12);
  caps and building costs unchanged; `unitsPerSecond` → `unitsPerMinute`.
- **OQ-6 (XP per goblin vs pooled):** RESOLVED — per-role XP gain,
  independent of worker count (C3).
- **OQ-7 (old saves):** RESOLVED — save v4; pre-v4 role levels are recomputed
  from their XP pools in the sim's balance-aware load path
  (`SaveCodec.load`).
- Rev. 1 OQ-3 (deep-level soft cap) and OQ-4 (hero aura) carry over unchanged.

## Changelog

- 2026-12-13 — P4 pacing targets replaced by docs/24 §2; at the member cap, production a full store cannot hold goes to the hoard (`hoardPoints`, docs/24 §4, approved).
- 2026-12-12 — Forager food row (docs/16 OQ-7, user-approved, `PLACEHOLDER`).
- 2026-12-12 — Builder row added (docs/09 rev. 2 OQ-9, user-approved): no production,
  XP at the gatherer's rate and curve (`PLACEHOLDER`).
- 2026-12-12 — **Approved** (OQ-5–OQ-7 per proposals); revision 1 archived;
  implemented (`data/economy.json`, `Balance.RoleDef`, `SimEngine`, save v4).
- 2026-12-12 — Initial draft (revision 2): fill-time arithmetic fixed via
  per-minute rates, cumulative level curve, per-role XP gain, computed
  overflow guard, save migration; OQ-5–OQ-7 opened. Revision 1 stays
  approved and in force until this is approved.
