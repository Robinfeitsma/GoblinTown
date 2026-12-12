---
title: Construction Screen
status: draft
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

### Edge cases

- Offline: nothing; the panel reopens empty of transient messages.
- A site finishes while the panel is open: the row moves from Sites to
  Town on the next frame.
- Zero idle members: `+` buttons are disabled with "nobody idle".
- Runs: none yet.

## Open questions

- **OQ-1 (form):** a panel over the town view (proposal), or a separate
  full screen?
- **OQ-2 (scope):** include the workers strip (role assignment) and the
  hall recruit here (proposal), or keep this screen to buildings only and
  do workers in a later personnel screen?
- **OQ-3 (members):** assign by counts only (`+`/`−`, lowest idle id
  first, as the CLI does) with only the hero by name (proposal), or show a
  list of named members to pick from now?
- **OQ-4 (time controls):** add pause / ×1 / ×2 / ×4 to the HUD now, or
  later?

## Changelog

- 2026-12-12 — Initial draft.
