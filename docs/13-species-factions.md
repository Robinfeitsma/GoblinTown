---
title: Species & Factions
status: approved
updated: 2026-12-12
placeholders: true
supersedes:
---

# Species & Factions

## Summary

GoblinTown has six species on two sides. The player's side is the
**Deepkin**: goblins (the hero's species and the tribe's core),
orcs and trolls. The other side is the **Highfolk**: dwarves, humans and
elves, who appear more often the higher the tribe climbs. Orcs and trolls
exist in two ways at once: as members of the player's tribe (won by conquest,
recruitment, rescue or alliance) and as independent tribes in the
underworld. A character's species sets its base stats and its spawn-rank
odds (docs/12): goblins mostly spawn low and walk the longest road, trolls
spawn high but are few. This doc defines who exists where and how species
join; combat details come with the run system.

## Links

- Depends on: [World & Environment](05-world-environment.md) (strata, depth,
  rival settlements V2), [Character Ranks](12-character-ranks.md)
  (rank, spawn rank, renown), [Run System](04-run-system.md) (squad,
  followers, event zones)
- Related: [Game Concept](00-game-concept.md) (glossary: new terms below),
  [Core Loop](02-core-loop.md) (wipe rules apply to every species)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Conquers an orc or troll settlement (docs/05 V2) | a share of its survivors joins the tribe | new members arrive in town with their rank; return/run report row |
| Builds the species' recruitment building and recruits | resources spent; a new orc/troll member spawns (seeded rank roll) | recruit panel shows species + rolled rank |
| A run frees or wins over an orc/troll in an event zone (docs/04) | the character joins after a successful run | run report: "a troll joined the tribe" |
| Allies with an independent orc/troll tribe | members arrive over time at an alliance rate | town log + return-report row per arrival |
| Plans a run into a stratum | zone markers show which species hold it | plan overlay shows species + highest rank |

## Design

### The six species

| Side | Species | Base stat profile `PLACEHOLDER` | Typical place | Numbers |
|---|---|---|---|---|
| Deepkin | **Goblin** | weak, fast, cheap; best workers per cost | the hero's species; the tribe's core | many |
| Deepkin | **Orc** | strong all-round fighters | warriors, squad backbone | moderate |
| Deepkin | **Troll** | very strong and tough, slow, costly upkeep | heavy hitters, haulers | few |
| Highfolk | **Dwarf** | very tough, strong defence | holds and mines | by depth (below) |
| Highfolk | **Human** | balanced, numerous | outposts, settlements | by depth (below) |
| Highfolk | **Elf** | fragile but skilled and precise | hidden enclaves | rare (below) |

The hero is always a goblin. Base stats multiply with rank (docs/12):
`stat = species base(level) × rank multiplier × (100 % + marks)`.

### Where the Highfolk appear (by depth)

Depth bands follow docs/05 from the bottom up: **deep** (Underdeep),
**middle** (Deep dark), **upper** (Underworld crust), **surface**. Presence
words are the user's; the spawn weights are `PLACEHOLDER`.

| Species | Deep | Middle | Upper | Surface |
|---|---|---|---|---|
| Dwarf | very sparse | limited | regular | limited |
| Human | — | very sparse | limited | regular |
| Elf | — | very sparse | limited | — |

| Presence | Relative spawn weight `PLACEHOLDER` |
|---|---|
| — (none) | 0 |
| very sparse | 1 |
| limited | 3 |
| regular | 6 |

The weight is the species' share in a stratum's non-beast encounter tables
and settlements, next to fauna, rival goblin tribes and independent
orc/troll tribes (docs/05 §Conquest of a stratum). With endless depths
(docs/05 V1), each generated stratum takes the band it falls in.

### Orcs and trolls: in the tribe and independent

Both species also live as **independent tribes** in the underworld: rival
settlements to raid or conquer, or allies. Presence by depth (OQ-2, same
scale and weights as above):

| Independent tribe | Deep | Middle | Upper | Surface |
|---|---|---|---|---|
| Orc | limited | regular | regular | — |
| Troll | limited | limited | limited | — |

They join the player's tribe in four ways (all user-chosen):

| Route | Trigger | Rule `PLACEHOLDER` |
|---|---|---|
| Conquest | an orc/troll settlement is conquered (docs/05 V2) | 25 % of its survivors join, ranks kept |
| Recruitment | the tribe has the species' building + town tier | recruit costs ×3 (orc) / ×8 (troll) a goblin's; rank rolled from the species table |
| Rescue / encounter | an event zone in a run (docs/04: shrine/room) | one character joins if the run succeeds |
| Alliance | an alliance with an independent tribe | one member per N hours, also offline |

Joined orcs and trolls are full tribe members: they work (if their species
can do the role), fight in squads and earn renown like goblins.

Roles per species (OQ-3, a **starting set** — extended as roles are added):

| Species | gatherer | miner | builder | warrior | hauler (future) | healer (docs/14) | mystic (docs/15) |
|---|---|---|---|---|---|---|---|
| Goblin | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ |
| Orc | — | ✔ | ✔ | ✔ | — | ✔ | ✔ |
| Troll | — | — | ✔ | ✔ | ✔ | — | ✔ |

Highfolk town roles (for thralls, docs/15) are not defined yet; they land
with the thrall implementation.

Every species can fight in a squad regardless of its town role.

**Alliances (OQ-4)** have a level, 1–3 `PLACEHOLDER`; a higher level sends
members more often (one member per 12 h / 6 h / 3 h `PLACEHOLDER`). A wipe
**weakens** every alliance by one level but never ends it (minimum 1), so
alliances belong to the persistent layer alongside the hero, followers and
role knowledge (docs/02). A weakened alliance is raised again the same way
it was first earned (details with the recruitment/personnel phase). Recruitment
and alliance need the recruitment/personnel phase; conquest and rescue need
the run system.

### Spawn-rank odds per species (docs/12 R2)

Ranks 1–8 shown; higher spawn ranks come only from depth scaling and bosses.
All values `PLACEHOLDER`.

| Species | Wretch | Rabble | Grunt | Blooded | Marked | Seasoned | Veteran | Elite |
|---|---|---|---|---|---|---|---|---|
| Goblin | 30 % | 45 % | 20 % | 4 % | 1 % | — | — | — |
| Orc | — | 15 % | 50 % | 25 % | 8 % | 2 % | — | — |
| Troll | — | — | 20 % | 35 % | 30 % | 10 % | 5 % | — |
| Dwarf | — | — | 40 % | 35 % | 15 % | 7 % | 3 % | — |
| Human | 5 % | 30 % | 45 % | 15 % | 5 % | — | — | — |
| Elf | — | — | — | 20 % | 40 % | 25 % | 10 % | 5 % |

This keeps docs/12's intent: goblins spawn lowest and collect the most marks
on their way up; trolls and elves start strong but have little road left to
earn marks.

### Data and determinism

- `data/species.json`: species list, side, base stat profile, spawn-rank
  odds, presence by depth band, recruit cost multipliers, which roles each
  species can work.
- Species is part of each character's saved state (with per-goblin state,
  docs/12 OQ-1).
- Every spawn and join roll uses the sim's seeded RNG (H1).

### Edge cases

- **Offline:** only the alliance route delivers members while offline (a
  linear arrival rate, so catch-up segments at arrival ticks, H2).
- **Wipe:** the existing rules apply to every species — squad members and
  town workers are lost with the town layer, followers per docs/04 R2.
  Every alliance drops one level (minimum 1) and keeps sending members to
  the new founding (OQ-4).
- **Species that cannot work a role:** assigning one is rejected at the
  command boundary (OQ-3 lists which).
- **Zero presence:** a species with weight 0 in a band never spawns there,
  even in endless depths.

## Open questions

- **OQ-1 (side names):** RESOLVED 2026-12-12 — **Deepkin** (goblins, orcs,
  trolls: the player's side) and **Highfolk** (dwarves, humans, elves).
- **OQ-2 (independent orcs/trolls by depth):** RESOLVED 2026-12-12 — as
  proposed: orcs limited deep, regular middle and upper; trolls limited in
  every underground band; neither on the surface.
- **OQ-3 (roles per species):** RESOLVED 2026-12-12 — the proposal as a
  starting set (table in §Orcs and trolls); each new role states which
  species can work it.
- **OQ-4 (alliances and wipes):** RESOLVED 2026-12-12 — a wipe **weakens**
  an alliance by one level but never ends it. Consequence: alliances join
  the persistent layer; docs/02's list of what survives a wipe gains
  "alliances (weakened)" on approval (OQ-6).
- **OQ-5 (Highfolk joining):** RESOLVED 2026-12-12 — not in this phase;
  Highfolk stay the other side. Revisit with the surface endgame (docs/05 V3).
  **Exception (docs/15, 2026-12-12):** Highfolk can serve the tribe as
  bound **thralls** of a Slaver — working and fighting, never free members.
  **Widened (docs/17, 2026-12-12):** Highfolk can also **turn** into free
  members — humans most easily, dwarves very rarely (as **dark dwarves**),
  elves even more rarely (as **dark elves**) — via alignment, a turning
  event and a dice roll.
- **OQ-6 (glossary):** RESOLVED 2026-12-12 — Species, Side, Deepkin,
  Highfolk, Alliance and Independent tribe added to docs/00; docs/02 lists
  alliances (weakened) among what survives a wipe.

## Changelog

- 2026-12-13 — Recruitment route made concrete by docs/23 (user-approved): no recruitment building; the species' own homes (orc den, troll cave) draw wanderers and let the hall recruit them at ×3 / ×8.
- 2026-12-12 — Highfolk can turn (dark dwarves, dark elves) per docs/17 (user-approved).
- 2026-12-12 — From docs/15 (user-approved): mystic role column; Highfolk may
  serve as thralls (exception to OQ-5).
- 2026-12-12 — Roles table gains the healer role (goblin, orc) from docs/14 (user-approved).
- 2026-12-12 — **Approved** (OQ-1–OQ-6 resolved). User plans further refinements.
- 2026-12-12 — OQ-5 resolved: Highfolk do not join (revisit with docs/05 V3).
- 2026-12-12 — OQ-4 resolved: wipes weaken alliances one level, never end them.
- 2026-12-12 — OQ-3 resolved: starting role set per species.
- 2026-12-12 — OQ-2 resolved: independent orc/troll presence by depth.
- 2026-12-12 — OQ-1 resolved: sides named Deepkin and Highfolk.
- 2026-12-12 — Initial draft: six species on two sides, surface-folk
  presence by depth (user-specified), orc/troll join routes (conquest,
  recruitment, rescue, alliance), spawn-rank odds per species; OQ-1–OQ-6
  opened.
