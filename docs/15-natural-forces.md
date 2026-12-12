---
title: Natural Forces
status: draft
updated: 2026-12-12
placeholders: true
supersedes:
---

# Natural Forces

## Summary

Besides the two sides — Deepkin and Highfolk (docs/13) — the world holds a
third party that belongs to neither: the **natural forces**. They come in
four **kinds**: wild beasts, elder entities (monsters from below), spirits
and undead, and natural hazards. The first three are creatures with ranks
(docs/12); their stance (passive, territorial or hunting) is set per
creature and applies to both sides alike. Some can be **bound** to the
tribe by a matching binder class: a Beastmaster tames beasts, a Necromancer
raises undead, a Shaman binds spirits, a Demonsinger binds elder
entities. For now the only force
that acts on an idle town is **light**: Deepkin are weakened in sunlight,
Highfolk in darkness. Natural events (floods, raids, cave-ins) come later.

## Links

- Depends on: [World & Environment](05-world-environment.md) (strata, fauna &
  hazards, elderthings), [Species & Factions](13-species-factions.md) (sides,
  depth bands), [Character Ranks](12-character-ranks.md) (rank ladder),
  [Classes](14-classes.md) (binder classes extend its list)
- Related: [Run System](04-run-system.md) (encounters, squad),
  [Idle Loop](03-idle-loop.md) (what acts while away)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Plans a run through a zone with creatures | creature stance and rank known for scouted zones | plan overlay marks passive / territorial / hunter creatures |
| The squad enters a territorial creature's zone | the creature engages whichever side is present | fight in the run view; passive creatures don't engage |
| A binder in the squad defeats a bindable creature | binding attempt (seeded roll) | success: the creature joins as a bound companion; run report row |
| The town sits in sunlight (surface) or darkness (underground) | light level applies to each side present | output/combat modifiers shown on the town panel |

## Design

### The four kinds

| Kind | Examples `PLACEHOLDER` | Character? | Ranks (docs/12) | Bindable by |
|---|---|---|---|---|
| Wild beasts | cave spiders, bats, blind stalkers, burrowers, cave wolves | yes | Wretch → Champion (apex beasts) | Beastmaster |
| Elder entities | oozes, deep horrors, things from below | yes | Marked → Mythic | Demonsinger |
| Spirits & undead | restless dead, cave haunts, bound shades | yes | Rabble → Dread | Necromancer (undead), Shaman (spirits) |
| Natural hazards | floods, gas pockets, cave-ins, heat vents, sunlight | no — severity tiers 1–5 `PLACEHOLDER` | — | never |

### Stance (mixed per creature)

Each creature type has one stance, the same toward Deepkin and Highfolk:

| Stance | Behaviour | Typical |
|---|---|---|
| Passive | never engages; flees when attacked | grazing beasts, some spirits |
| Territorial | engages anyone inside its zone; ignores those who leave | most beasts, haunts at ruins |
| Hunter | seeks out and attacks anyone in its stratum's zones it can reach | apex beasts, elder entities |

Stances matter in runs (docs/04). Creatures do not attack an idle town in
this phase (§Light is the only idle force).

### Where they live (by depth, docs/13 bands)

| Kind | Deep | Middle | Upper | Surface |
|---|---|---|---|---|
| Wild beasts | regular (different beasts per band) | regular | regular | regular |
| Elder entities | regular | very sparse | — | — |
| Spirits & undead | at ruins and old battle sites — limited | limited | very sparse | very sparse |
| Hazards (theme) | floods, gas pockets | cave-ins | cave-ins, unstable ground | sunlight |

Presence words and weights as in docs/13 (`PLACEHOLDER`).

### Light: the only idle force for now

Four light levels: **dark** (unlit underground), **dim** (lit underground:
torches, fungus), **daylight**, **sunlight** (open surface by day).

| Light | Deepkin | Highfolk |
|---|---|---|
| dark | 100 % | −25 % `PLACEHOLDER` |
| dim | 100 % | −10 % `PLACEHOLDER` |
| daylight | −10 % `PLACEHOLDER` | 100 % |
| sunlight | −25 % `PLACEHOLDER` | 100 % |

- The modifier applies to output and combat of every member of that side.
- Underground towns are dark or dim, so Deepkin work at full strength;
  Highfolk raiders (later) fight weakened there. On the surface the
  modifiers swap: the climb toward the sun gets harder at the top.
- **Day and night (OQ-1):** the surface alternates **sunlight** (day) and
  **dark** (night), 12 h each `PLACEHOLDER`, counted in ticks from the
  start of the save (never the real clock, H1). Deepkin raid best by night,
  Highfolk by day. Underground light does not cycle.
- Light adds no timeline events. On the surface the modifier changes at
  every day/night boundary, so offline catch-up splits the absence at
  those ticks (periodic boundaries, like level-ups) and stays exact (H2).

### Binding (taming)

| Binder class | Binds | Species `PLACEHOLDER` | Role |
|---|---|---|---|
| **Beastmaster** | wild beasts | goblin, orc | warrior |
| **Necromancer** | undead (bodies) | goblin | **mystic** |
| **Shaman** (moves from warrior, docs/14) | spirits (bodiless); keeps healing and wards | goblin, orc, troll | **mystic** |
| **Demonsinger** | elder entities | goblin, troll | **mystic** |

- **Mystic** is a new role (OQ-3): the casters — Necromancer, Shaman and
  Demonsinger. Mystics fight in squads; their town work (e.g. rituals,
  research) is designed later. Species that can be mystics: goblin, orc,
  troll (per class as in the table).
- A binding is attempted when the binder's squad defeats a bindable
  creature in a run; success chance falls with the creature's rank above the
  binder's (`PLACEHOLDER`: 50 % at equal rank, −15 % per rank above).
- A bound creature keeps its rank and can climb (renown, docs/12); it can
  never outrank its binder (it stops one rank below).
- Each binder holds one bound creature at a time (OQ-4).
- **Elder entities break free (OQ-5):** if a Demonsinger is downed in a
  run, its bound elder entity breaks free at once and fights the squad for
  the rest of that fight. If it survives, it is gone from the tribe and
  returns to the wild in that stratum (where, per docs/12, it can climb as
  an enemy). Other bound creatures are simply released when their binder
  falls.
- Bound beasts can work in town in roles that fit them (e.g. hauler);
  undead and elder entities fight only.

### Data and determinism

- `data/creatures.json`: creature types, kind, stance, depth presence,
  rank range, bindable flag. `data/light.json` (or a block in an existing
  table): light levels and side modifiers.
- Binding rolls use the seeded RNG (H1); light modifiers are integer
  percent (DR-0003).

### Edge cases

- **Offline:** only light applies; no creature activity, no events.
- **Wipe:** a bound creature shares its binder's fate (lost with squad
  goblins, kept with surviving followers/hero).
- **Binder dies or retrains:** the bound creature is released (it leaves;
  no fight).
- **Hazards in runs:** designed with the run system; not in this phase.

## Open questions

- **OQ-1 (day and night):** RESOLVED 2026-12-12 — yes: a tick-based
  day/night cycle on the surface (12 h + 12 h `PLACEHOLDER`).
- **OQ-2 (spirits vs undead):** RESOLVED 2026-12-12 — the existing
  **Shaman** (docs/14) binds spirits; the Necromancer binds undead only.
- **OQ-3 (binder species and role):** RESOLVED 2026-12-12 — a new
  **mystic** role holds Necromancer, Shaman (moved from warrior) and
  Demonsinger; Beastmaster stays a warrior class. Species as in the table.
- **OQ-4 (binding limits):** RESOLVED 2026-12-12 — one bound creature per
  binder; it stays at least one rank below its binder.
- **OQ-5 (Demonsinger risk):** RESOLVED 2026-12-12 — a bound elder entity
  breaks free and turns on the squad if its Demonsinger falls in a run.
- **OQ-6 (approval consequences):** on approval, docs/14 gains the mystic role
  (Necromancer, Demonsinger, Shaman moved from warrior with spirit binding)
  and the Beastmaster warrior class; docs/13's roles table gains mystic
  (goblin, orc, troll); the glossary gains Natural forces, Kind,
  Stance, Light level, Binder.

## Changelog

- 2026-12-12 — OQ-5 resolved: elder entities break free if their Demonsinger falls.
- 2026-12-12 — OQ-4 resolved: one creature per binder, one rank below it.
- 2026-12-12 — OQ-3 resolved: new mystic role (Necromancer, Shaman, Demonsinger).
- 2026-12-12 — OQ-2 resolved: Shaman binds spirits; Necromancer undead only.
- 2026-12-12 — OQ-1 resolved: tick-based day/night cycle on the surface.
- 2026-12-12 — Initial draft: four kinds (beasts, elder entities,
  spirits/undead, hazards), mixed stances, depth presence, symmetric light
  as the only idle force, binder classes (Beastmaster, Necromancer,
  Demonsinger); OQ-1–OQ-6 opened.
