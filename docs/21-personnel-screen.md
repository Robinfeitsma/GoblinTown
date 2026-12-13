---
title: Personnel Screen
status: approved
updated: 2026-12-12
placeholders: false
supersedes:
---

# Personnel Screen

## Summary

The personnel screen lists every member of the tribe by name: rank,
class, job, home, loyalty, morale, saturation and war-boss, with warnings when something hurts
them (homeless, housed below rank, idle, hungry, close to deserting). From
it the player puts a named member on a role or a site, or takes it off.
It is a second panel next to the construction screen (docs/18), built the
same way: every number comes from the sim snapshot and the tables, every
button is one existing sim command, and it adds no game rules or numbers.

## Links

- Depends on: [Personnel](16-personnel.md) (member record, by-member
  commands), [Construction Screen](18-construction-screen.md) (panel,
  model, refusals), [Housing](19-housing.md), [Morale](20-morale.md),
  [Allegiance](17-allegiance.md), [Character Ranks](12-character-ranks.md)
- Related: [Classes](14-classes.md), [Return Report](11-return-report.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Opens the personnel panel (HUD button or `P`) | none | the panel replaces the construction panel on the right half; time keeps running |
| Clicks a member row | none | the row expands to the member's details |
| Picks a role for a member | `AssignMember(member, role)` | its job shows the role; role counts in the workers strip update |
| Sends a member to a site | `AssignMemberToSite(member, site)` | its job shows the site |
| Takes a member off its job | `UnassignMember(member)` | its job reads "idle" |
| Switches a gatherer to hunting (docs/20 §6) | hunting command (docs/20) | its job reads "Gatherer (hunting)" |
| Retrains a hunter as a Forager | retrain command (docs/20) | its class reads Forager |
| A command is refused | none | the sim's reason on the message line, as in docs/18 |
| Sorts or filters the list | none | list order changes; the choice is not saved |

## Design

### Layout (proposal)

Same frame as docs/18: right half of the town view, a scroll list, the
workers strip and the message line underneath. Two tabs:

| Tab | Rows |
|---|---|
| **Members** | every member, the hero first, then by the chosen sort |
| **Deserters** | members that left (docs/17), with rank and warband members; read only until diplomacy exists |

**Member row (collapsed):** name · species · rank name · main class (and
second) · job · home · loyalty bar · morale · warning icons.

**Expanded row:**

| Line | Content |
|---|---|
| Rank | rank name, renown toward the next rank (bar + "next in h:mm" at the current job) |
| Loyalty | value −100…+100, the drift per hour now and its parts (war-boss pull, idle, housing, fed, morale) |
| Morale | its morale, band (low / normal / high) and parts (town, saturation, home) |
| Saturation | 0–100 bar; "eats in group of <war-boss>" and its place in the line when food is short |
| War-boss | war-boss's name and rank, or "the hero"; warband members count if it leads |
| Home | home name and whether it suits the rank ("suits up to Seasoned") |
| Job buttons | one button per role (`Gatherer`, `Miner`, `Builder`), `Hunt` (gatherers), `Site…` (list of open sites), `Unassign`; `Retrain as Forager` once offered |

**Warnings** (icon + tooltip text), each derived from existing rules:

| Warning | When | Source |
|---|---|---|
| Homeless | no home, Rabble and up | docs/19 |
| Below rank | home does not suit the rank | docs/19 |
| Idle | no job for more than the idle grace | docs/17 rule 3 |
| Hungry | its saturation is below 50 | docs/20 |
| Low morale | its morale is below 0 | docs/20 |
| Wavering | loyalty below the desertion line (+20) | docs/17 rule 4 |

### Rules

- **Refusals and disabled buttons** use the dry run from docs/18
  (`SimEngine.refusals()`): a button is greyed with the sim's reason
  (digging members, the hero while it digs, full roles).
- **Sorting:** by rank (default, highest first), name, job, loyalty;
  ties by member id. Filter: all / idle / with warnings.
- **The drift breakdown** shows only parts the sim already computes; the
  sim exposes them as a read-only query (like `productionPerTickFixed`).
- **Panels:** `B` opens construction, `P` personnel; one panel at a time;
  the same key again hides it.
- No new commands, numbers or save fields.
- **Not the character sheet:** this screen is the town roster (jobs,
  homes, food, loyalty). The character sheet — stats, marks, equipment,
  skills and wounds for runs (docs/12) — is a separate doc that comes with
  the stats and run systems; the expanded row may link to it then.

### Edge cases

- **Hundreds of members:** the list is a scroll pane; rows rebuild only
  when the member set changes (docs/18 note 9), so it stays cheap.
- **A member deserts while expanded:** its row moves to Deserters on the
  next refresh; the expansion closes.
- **Offline:** nothing; the panel reopens with no expansion.
- **Hero:** always the first row; its loyalty shows "fixed"; no
  `Unassign` while it digs.

### Implementation notes (approved 2026-12-12)

Landed 2026-12-12. Choices the doc did not fix:

1. **Job buttons only on the expanded member:** each button is a dry run
   of the sim, so only the open row gets them — a large roster stays
   cheap. Clicking a member's line opens it; clicking again closes it;
   one open at a time.
2. **Warnings are words, not icons:** an orange line such as
   "! homeless, hungry" under the member (no icon art yet).
3. **Sorts:** rank (highest first), name, job (by its text), loyalty
   (lowest first, so the wavering are on top), group (meal-line order);
   the hero always first. Filters: all, idle, with warnings. Neither is
   saved.
4. **Sites:** one button per open site ("Site: Burrow") instead of a
   pop-up list.
5. **The hero** shows "Loyalty fixed" and never gets warnings.
6. **Numbers shown:** drift per hour with one decimal (display only);
   "next in" for a rank uses the work renown rate at the current job.
7. **Deserters tab:** name, rank, loyalty and warband members who left with it.
8. **The workers strip** stays under both panels.
9. **Sim queries added (read only, no new rules):** drift parts, morale
   parts, meal-line order, idle-too-long.

## Open questions

- **OQ-1 (where):** RESOLVED 2026-12-12 — shares the right half with the
  construction panel, one at a time.
- **OQ-2 (deserters tab):** RESOLVED 2026-12-12 — included, read only.
- **OQ-3 (drift breakdown):** RESOLVED 2026-12-12 — show the parts.
- **OQ-4 (order):** RESOLVED 2026-12-12 — built after housing and morale.
- **OQ-5 (team sort):** RESOLVED 2026-12-12 — extra sort by warband
  in food order.

## Changelog

- 2026-12-13 — Term rename (user-approved, docs/23 §5): a docs/17 "leader" is a **war-boss**, its followers its **warband**; "follower" now means only the hero's run retinue. Rules unchanged; code keeps `leaderId`.
- 2026-12-12 — Initial draft.
- 2026-12-12 — OQ-1–5 resolved per proposals; approved by the user.
- 2026-12-12 — Implemented; implementation notes 1–9 await approval.
- 2026-12-12 — Implementation notes 1–9 approved by the user.
