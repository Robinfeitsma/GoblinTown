---
title: Return Report
status: draft
updated: 2026-12-12
placeholders: true
supersedes:
---

# Return Report

## Summary

When the player comes back to the game after being away, the sim catches up
the missed time in closed form (H2) and the game shows a **return report**:
one headline line, the full ordered timeline of every event that happened
while away, and one call to action (docs/03 §Return report). This doc defines
the report's data model (derived in `:sim` from two game states, so it is
deterministic and testable without a window), its screen in `:core`, its
text form in `:headless`, and the minimum desktop plumbing it needs: a save
on exit that records the wall-clock time, and a load-plus-catch-up on start.
That plumbing does not exist yet — today the desktop build starts a fresh
state every launch — so it is part of this doc's scope (see OQ-1).

## Links

- Depends on: [Idle Loop](03-idle-loop.md) (§Return report, §Edge cases),
  [Technical Requirements](01-technical-requirements.md) (H1, H2, H4),
  [Economy Balance](08-economy-balance.md) (caps, rates),
  [Buildings & Construction](09-buildings-construction.md) (events, tiers),
  [UI Shell & Plan Overlay](10-ui-shell-plan-overlay.md) (screen graph, render/input boundary)
- Related: [Architecture & Modularity](06-architecture-modularity.md),
  [DR-0003 fixed point](../decisions/0003-fixed-point-convention.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Starts the game with a save whose absence ≥ report threshold | absence → ticks; `catchUp(ticks)`; report derived from before/after states | Return-report screen: headline, timeline page 1, call-to-action button |
| Starts the game with a save whose absence < report threshold | same catch-up, no report | Town screen directly; stockpile already includes the missed production |
| Starts the game with no save | new game (`SimEngine.newGame`, seed per launch) | Founding view, as today |
| Clicks next / previous page, first / last | none (presentation only) | Timeline shows the adjacent / first / last page; page indicator "page p of P" |
| Clicks the call-to-action button | none in this phase (CTA is navigation only) | Report closes; town screen opens |
| Quits the game (window close) | state + wall-clock timestamp saved | Save file written; next start reports the absence |
| `:headless` run with `--report` before a `--catch-up`/`--ticks` step | report derived between the marker and the final state | Headline + every timeline row printed as text (no pagination) |

## Design

### Absence → ticks (platform side, `:core`)

The sim never reads a clock (rules/02 §10). The desktop host converts:

```
awayMillis   = nowEpochMillis − savedAtEpochMillis
awayClamped  = min(max(awayMillis, 0), ABSENCE_CAP_MILLIS)
catchUpTicks = floorDiv(awayClamped × TICKS_PER_SECOND, 1000)   // long arithmetic
```

`TICKS_PER_SECOND` = 60 (`Balance.TICKS_PER_SECOND`). `catchUpTicks` is fed
to `SimEngine.catchUp` in chunks of at most `Integer.MAX_VALUE` ticks (the
cap below keeps it to one chunk; chunking is a guard, not a feature).

| Constant | Value | Unit | Source |
|---|---|---|---|
| `REPORT_THRESHOLD` | 5 `PLACEHOLDER` | minutes of absence | docs/03 |
| `ABSENCE_CAP` | 7 `PLACEHOLDER` | days (= 36,288,000 ticks) | OQ-3 |
| `TIMELINE_PAGE_SIZE` | 20 `PLACEHOLDER` | rows per page | this doc |
| `AUTOSAVE_INTERVAL` | 60 `PLACEHOLDER` | seconds of wall time | OQ-1 |

Absence beyond the cap is not simulated; the headline states it (see Edge
cases).

### Save timestamp (OQ-2)

The save envelope gains a platform field `savedAtEpochMillis` (int64,
milliseconds since the Unix epoch, written by the host at save time). It sits
**beside** `state`, not inside it: `SaveCodec.stateHash` hashes `state` only,
so the determinism hash and every golden seed are unchanged. The envelope
shape change bumps `SAVE_VERSION` 2 → 3; a v2 save migrates with
`savedAtEpochMillis` absent, which the host treats as "no absence known" (no
catch-up, no report).

### Report model (`:sim`, pure)

`ReturnReport.between(GameState before, GameState after, Buildings table)` — a
pure function; `before` is the state loaded from the save, `after` the state
after catch-up, `table` the buildings table (needed for the tier, which is
derived, never stored — `SimEngine.townTier()`).
Fields:

| Field | Type | Derivation |
|---|---|---|
| `elapsedTicks` | long | `after.tick − before.tick` |
| `stockpileDelta` | map resourceId → long units | `unitsFloor(after) − unitsFloor(before)` per resource, every resource listed |
| `events` | ordered list of `SimEvent` | every event in `after.events` with `tick > before.tick`, in stored order (already chronological, docs/09 tie-break) |
| `buildingsFinished` | int | count of `BuildingFinished` in `events` |
| `levelUps` | int | count of `RoleLevelUp` in `events` |
| `storageFull` | map resourceId → `FullSince` | for each resource at cap in `after`: `FullSince.tick(t)` = tick of its last `StockpileFull` in `events`; `FullSince.wholeAbsence` if none in `events` (it was already full when the player left) |
| `tierBefore`, `tierAfter` | int | town tier derived from completed buildings (`grantsTier`, docs/09); "tier reached" is shown when they differ (OQ-4) |

The report holds no strings and no wall-clock values — text and clock times
are presentation (`:core`, `:headless`). Because it is derived from two
states that are themselves byte-identical between live play and catch-up
(`CatchUpEquivalenceTest`), the report is too.

### Headline

One line, parts joined with " · ", parts with nothing to say omitted:

| Part | Shown when | Text form |
|---|---|---|
| Time away | always | `Away 8h 12m` (minutes floor; `Away 7d+ (capped)` beyond the cap) |
| Stockpile delta | any resource changed | `+1,440 wood, +960 stone` (only non-zero, data-table order) |
| Buildings | `buildingsFinished > 0` | `2 buildings finished` |
| Level-ups | `levelUps > 0` | `3 level-ups` |
| Tier | `tierAfter > tierBefore` | `Town tier 2 reached` |
| Storage | `storageFull` not empty | `wood full since 03:12` per resource; `wood full all along` for `wholeAbsence` |

`HH:MM` = local wall-clock time of `savedAtEpochMillis + (t − before.tick) × 1000 / 60`
(desktop). `:headless` has no save timestamp and prints `+HH:MM:SS` relative
to the start of the reported span instead.

### Timeline

- One row per event in `events`, oldest first; nothing summarized away
  (docs/03). Row = time column (same rule as the headline) + text:

| Event | Row text |
|---|---|
| `BuildingFinished` | `<buildingType> finished (<buildingId>)` |
| `RoleLevelUp` | `<roleId> reached level <newLevel>` |
| `StockpileFull` | `<resourceId> storage full` |
| `SiteCancelled` | `construction cancelled (<buildingId>)` — command-time only, cannot occur while away; rendered for completeness |

- Paginated, `TIMELINE_PAGE_SIZE` rows per page; only the visible page's rows
  are built as widgets (virtualized). Zero events → the timeline area shows
  `Nothing happened while you were away.` and no pager.
- Event types added later (tier, run, recruitment) must add a row-text entry
  here before they ship; an unknown type is a build/test failure, not a blank
  row (the renderer switches over the sealed hierarchy).

### Call to action

| Condition (first match wins) | Button | Effect |
|---|---|---|
| a run is paused in progress (docs/03 edge case) | `The run is waiting` | not applicable until the run system exists |
| a run can be prepared | `Prepare a run` | not applicable until the run system exists |
| otherwise (only case reachable now) | `Back to town` | close report, open town screen |

### Screens and plumbing (`:core`, `:lwjgl3`, `:headless`)

```
GoblinTownGame.create()
├── save exists? ── no ──> newGame → FoundingView (as today)
└── yes ─> load → before; catchUp(ticks) → after
          ├── absence ≥ REPORT_THRESHOLD ──> ReturnReportView(report) ── CTA ──> TownHudView
          └── otherwise ──────────────────> TownHudView
```

- `ReturnReportView`: scene2d (docs/10 OQ-3), reads only the `ReturnReport`
  record and the save timestamp; issues no `Command`.
- Live ticking: the host runs `engine.tick(n)` per frame from accumulated
  frame time (fixed timestep, rules/02 libGDX rules) so that time spent in the
  game also advances the town — needed for the next save's state to be the
  real state.
- Save: on `pause()`/`dispose()` and every `AUTOSAVE_INTERVAL`, gzipped,
  one slot at a platform-local path (`PLACEHOLDER`: `Gdx.files.local("save.json.gz")`),
  written to a temp file then renamed (a crash mid-write keeps the old save).
- `:headless`: new option `--report`, executed in argument order like the
  others: it snapshots the current state as `before`; after the last step the
  runner prints the headline and every timeline row (relative times), then
  the state hash as today.

### Edge cases

- **Offline:** this whole doc is the offline case. Catch-up is closed form
  (H2: 8h < 1s); the report adds O(events) work.
- **Absence beyond the cap:** only `ABSENCE_CAP` is simulated; headline says
  `Away 7d+ (capped)`. No partial credit, no penalty.
- **Clock moved backwards / timestamp in the future:** `awayMillis < 0` → 0
  ticks, no report, the save is overwritten with the current time on next save.
- **Storage full:** production is clamped at cap during catch-up (docs/08);
  the report shows "full since HH:MM" or "full all along"; the delta shows
  only what fit.
- **Zero assignments / nothing happened:** headline is just `Away 3h 05m`;
  timeline shows the empty message; CTA `Back to town`.
- **Max level:** only the engine guard (1,000,000, docs/08 OQ-3) exists; a
  role at the guard emits no further `RoleLevelUp`, so the report shows none.
- **Corrupt or unreadable save:** start fails loudly with the parse error
  (no silent new game that would overwrite the player's save); the file is
  left untouched.
- **v2 save (no timestamp):** loads, no catch-up, no report; next save is v3.
- **Interaction with runs:** no run sim yet; the CTA table reserves the run
  rows (docs/03: offline during a run pauses the run).

### Test obligations (rules/03)

- `:sim` `ReturnReportTest`: report derived after `catchUp(n)` equals the
  report derived after `tick(n)` from the same start (structural equality),
  across all golden seeds; storage `FullSince` both variants; empty span;
  tier change (once OQ-4 is decided).
- `:sim` save round-trip: v3 envelope with timestamp; v2 → v3 migration;
  `stateHash` unchanged by the timestamp.
- `:core` headless (GL shim): report view boots, pages through ≥ 2 pages,
  empty-timeline message, CTA switches to the town screen.
- `:core` absence math: negative, zero, threshold boundary, cap boundary.
- `:headless` `--report` output asserted against expected text built from
  real `data/*.json` tables.

## Open questions

- **OQ-1 (scope):** desktop save/load, live ticking and autosave do not exist
  yet. Proposal: include the minimum here (one slot, save on exit + interval,
  load + catch-up on start) because a return report without a real absence
  can only be tested headless. Alternative: ship `:sim` report + `:headless`
  `--report` + a dev fixture screen (`--fixture report`) now, and land the
  desktop persistence in its own save-format doc first.
- **OQ-2 (timestamp location):** proposal: `savedAtEpochMillis` in the save
  envelope beside `state` (hash unchanged, save v3). Alternative: a separate
  sidecar file (no format bump, but two files can disagree).
- **OQ-3 (absence cap):** 7 days `PLACEHOLDER`. Event count per absence is
  small (events mark transitions, not production), so save size does not
  force a cap; the cap is a design choice about how much idle credit a long
  break earns. docs/00 sets the expectation at "up to overnight".
- **OQ-4 (tier reached):** docs/03 lists "tier reached" as a notable event,
  but no tier event exists. Proposal: derive it in the report from
  before/after tier (no sim change). Alternative: add a `TierReached` event to
  the sim so it also appears as a timeline row (sim + save change).
- **OQ-5 (event history retention):** `GameState.events` grows forever; the
  report only reads the tail. Trimming old events is a save-format concern,
  deferred to the save-format doc.

## Changelog

- 2026-12-12 — Initial draft: report model in `:sim`, headline/timeline/CTA
  rules, desktop absence math and save timestamp, `:headless --report`;
  OQ-1–OQ-5 opened.
