---
title: Construction Screen
status: approved
updated: 2026-12-12
placeholders: false
supersedes:
---

# Construction Screen

## Summary

The first screen where the player gives orders. From the town HUD the
player opens a construction panel that lists what can be built, the sites
under way and the finished buildings. Every button turns into one sim
`Command` (docs/10: input → commands; the screen owns no game truth). It
covers building, upgrading, cancelling, putting builders, helpers and the
hero on sites, and assigning workers to roles. Without it the desktop game
can only be watched; the headless CLI has had all these commands since
docs/09 and docs/16.

## Links

- Depends on: [`docs/09-buildings-construction.md`](09-buildings-construction.md),
  [`docs/16-personnel.md`](16-personnel.md),
  [`docs/10-ui-shell-plan-overlay.md`](10-ui-shell-plan-overlay.md)
- Related: [`docs/11-return-report.md`](11-return-report.md),
  [`docs/17-allegiance.md`](17-allegiance.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Opens the panel from the HUD (button or `B`) | none | the panel slides over the town view; time keeps running |
| Picks a buildable building and confirms | `Build` | cost leaves the stock; a new site row appears |
| Sees a locked building | none | greyed row with the reason (tier, "needs …", unique, cost) |
| `+` / `−` builders or helpers on a site | `AssignBuilders` / `AssignHelpers` (and un-) | site rate and "done in …" update |
| Sends the hero to a site | `AssignMemberToSite` | the hero's row shows the site |
| Upgrades a finished building | `Upgrade` | cost paid; the building becomes a site again |
| Cancels a site | `CancelSite` | refund per docs/09; row disappears |
| `+` / `−` workers on a role | `AssignWorkers` / `UnassignWorkers` | role count, idle count and output per minute update |
| Recruits at the hall | `Recruit` | the pending recruit shows a countdown |
| A command is refused by the sim | none | a one-line message with the sim's reason, for a few seconds |
| Clicks pause / ×1 / ×2 / ×4 on the HUD (or `Space` toggles pause) | none in the sim; the session's tick pace | the town stops or runs faster; the active speed is highlighted |

## Design

### Layout (proposal)

One scene2d panel over the right half of the town view, three tabs:

| Tab | Rows | Row content |
|---|---|---|
| **Build** | every building type at ladder step 1 | name, cost, progress cost (as time for one builder), effect line (slots / storage / defence / residents); locked reason if any; `Build` |
| **Sites** | sites under construction or upgrade, creation order | name, progress bar, builders `− n +`, helpers `− n +` (basic only), "done in mm:ss" at current rate, `Hero` (if idle), `Cancel` |
| **Town** | finished buildings, creation order | name and step, maintained mark, `Upgrade` (with cost) if a next step exists; the hall's `Recruit` |

A **workers strip** stays visible under the tabs: per role `− n/cap +`,
idle members, and morale / defence / maintained count.

### Rules

- **Every number shown is derived from the snapshot and the tables**
  (rates, done-in times, costs); the screen computes nothing the sim
  doesn't already define. Times shown are at the current rate and change
  when assignments change.
- **Refusals:** a button is enabled only when the command would pass the
  sim's checks known to the screen (cost, capacity, idle members); the sim
  still validates, and a refused command shows the sim's message.
- **Hero class choice** (docs/16 OQ-1) is asked once on a new game before
  the town opens, as a small dialog with the hero's classes.
- **No new game rules, no new numbers.** The screen adds no balance values.

### Time controls (OQ-4: now)

- **Speed only changes how many ticks a frame runs** (CLAUDE.md, H1):
  the session runs `due × speed` ticks, where `due` comes from the wall
  clock as today. Pause runs none. The sim never knows the speed.
- **Every speed change re-anchors** the session clock, so switching never
  makes up or loses ticks.
- **Pause only holds while the game is open.** Time after closing the game
  counts as offline as always (docs/11): the save carries the wall-clock
  time, not the pause.
- Speed is not saved: a new launch starts at ×1.
- The ×2 / ×4 multipliers are UI values, not balance numbers; whether they
  stay in the shipped game is a later pacing decision.

### Edge cases

- Offline: nothing; the panel reopens empty of transient messages.
- A site finishes while the panel is open: the row moves from Sites to
  Town on the next frame.
- Zero idle members: `+` buttons are disabled with "nobody idle".
- Runs: none yet.

### Implementation notes (approved 2026-12-12)

Landed 2026-12-12. Choices the design did not fix:

1. **Lock reasons are a dry run:** each button's command is tried on a
   throwaway copy of the sim (`SimEngine.refusals()`), so the greyed
   reason is exactly the sim's message. Two more read-only sim queries:
   production per resource and the classes open to the hero.
2. **Names come from ids** ("gathering-spot" → "Gathering spot", "Heros
   burrow") until the tables carry display names.
3. **New game:** a click or key on the founding view opens the town; the
   class dialog sits over it until both classes are picked (main, then a
   different second; no back button).
4. **The panel starts open**; `B` or the "Construction" button hides it.
5. **Build tab** lists every step-1 type, locked ones greyed with the
   reason under the row.
6. **Upgrades under way are on Sites** ("Burrow -> Hovel"); Town shows
   finished buildings that are not upgrading.
7. **Hero button** shows on every site the hero is not on; while the hero
   digs its home it is disabled with the sim's reason.
8. **`−` buttons** are disabled when nobody is there to remove (the
   screen's own reason; the sim clamps those commands rather than refuse).
9. **Refresh:** rows are re-derived 4× a second and rebuilt only when the
   set of rows changes, so a click is never lost to a rebuild.
10. **The workers strip also shows production per minute** per resource.

## Open questions

- **OQ-1 (form):** RESOLVED 2026-12-12 — a panel over the town view.
- **OQ-2 (scope):** RESOLVED 2026-12-12 — include the workers strip and
  the hall recruit.
- **OQ-3 (members):** RESOLVED 2026-12-12 — counts (`+`/`−`, lowest idle
  id first, as the CLI does); only the hero by name. A named member list
  comes with a personnel screen.
- **OQ-4 (time controls):** RESOLVED 2026-12-12 — now: pause / ×1 / ×2 /
  ×4 on the HUD (see §Time controls).

## Changelog

- 2026-12-12 — Initial draft.
- 2026-12-12 — OQ-1–4 resolved with the user; §Time controls added.
- 2026-12-12 — Approved; implemented; implementation notes 1–10 await approval.
- 2026-12-12 — Implementation notes 1–10 approved by the user.
