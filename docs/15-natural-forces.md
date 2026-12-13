---
title: Natural Forces
status: approved
updated: 2026-12-13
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
entities, and a Slaver binds defeated enemies of the other side as thralls.
When a binder falls, its bound creatures roll for loyalty. For now the only force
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

| Binder class | Binds | Side | Species `PLACEHOLDER` | Role |
|---|---|---|---|---|
| **Beastmaster** | wild beasts | both | goblin, orc, human, elf | warrior |
| **Slaver** | defeated characters of the **opposing side** (thralls) | both | goblin, orc, human, dwarf | warrior |
| **Necromancer** | undead (bodies) | Deepkin only | goblin | **mystic** |
| **Shaman** (moves from warrior, docs/14) | spirits (bodiless); keeps healing and wards | Deepkin only | goblin, orc, troll | **mystic** |
| **Demonsinger** | elder entities | Deepkin only | goblin, troll | **mystic** |

- **Binders are Deepkin, with two exceptions (OQ-6):** the mystic binders
  exist only among Deepkin; Highfolk cannot bind spirits, undead or elder
  entities. Beastmasters and Slavers exist on **both** sides — Highfolk
  squads can field beasts, and a Highfolk Slaver can take your goblins as
  thralls in a run.
- **Mystic** is a new role (OQ-3): the casters — Necromancer, Shaman and
  Demonsinger. Mystics fight in squads; their town work (e.g. rituals,
  research) is designed later. Species that can be mystics: goblin, orc,
  troll (per class as in the table).
- **Thralls (Slaver):** a bound character of the opposing side. For the
  player that means Highfolk thralls: they fight in runs and **also work in
  town** in roles their species can work (docs/13 roles table). They are
  bound, never free members: they keep their species, rank and class, count
  against their Slaver's one binding, and do not raise the tribe's
  headcount for joining or alliances. A goblin taken by a Highfolk Slaver is
  lost to the tribe like a death in that run (rescue: run system).
- **Direct binding (docs/17):** a creature whose alignment reaches the
  join threshold is bound directly — without a binder in a run — only if
  the **hero** holds the matching binder class; it is bound to the hero
  (one per binder class the hero holds, `PLACEHOLDER`).
- A binding is attempted when the binder's squad defeats a bindable
  creature in a run; success chance falls with the creature's rank above the
  binder's (`PLACEHOLDER`: 50 % at equal rank, −15 % per rank above).
- A bound creature keeps its rank and can climb (renown, docs/12); it can
  never outrank its binder (it stops one rank below).
- Each binder holds one bound creature at a time (OQ-4).
- Bound beasts can work in town in roles that fit them (e.g. hauler);
  thralls work as above; undead, spirits and elder entities fight only.

### When a binder falls: loyalty roll (OQ-5)

When a binder is downed or killed in a run, **every** bound creature it
holds retaliates. A seeded loyalty roll decides how:

| Roll | Behaviour for the rest of the fight |
|---|---|
| **Loyal** | attacks the opposing force (opfor) |
| **Broken** | turns on **both** sides |

- **Loyalty chance** = base per kind − rank gap penalty ± modifiers:

  | Kind | Base loyalty `PLACEHOLDER` |
  |---|---|
  | wild beast | 80 % |
  | thrall | 60 % |
  | undead | 50 % |
  | spirit | 40 % |
  | elder entity | 20 % |

  Rank gap penalty: −10 % `PLACEHOLDER` for each rank the creature has
  climbed since it was bound (the closer it gets to its binder, the more
  it chafes), capped so loyalty never drops
  below 5 % or rises above 95 %. **Modifiers** — buffs, debuffs and skills
  (e.g. a Banner-bearer nearby, a Shaman ward, a curse) — raise or lower the
  chance; they are defined with the run system's kits.
- **Afterwards:**
  - Loyal, and the binder **survives** (only downed, recovers): the creature
    stays bound.
  - Loyal, and the binder **dies**: the creature is released after the
    fight (it leaves; a thrall flees home).
  - Broken: if it survives the fight it returns to the wild in that stratum
    (where, per docs/12, it can climb as an enemy); a broken thrall rejoins
    its own side.

### Binding flags on the character

Binding is stored on the characters themselves, so that later skills, buffs
and debuffs can target it (e.g. "+10 % loyalty to bound beasts", "a curse
that breaks thralls", "double damage against binders"):

| Flag (on) | Field | Meaning |
|---|---|---|
| bound creature | `boundTo` | id of its binder |
| bound creature | `bindingKind` | beast, thrall, undead, spirit, elder entity |
| bound creature | `boundAtRank` | rank when bound (for the rank gap penalty) |
| bound creature | `loyalty` | `loyal` / `broken` while a fight lasts after its binder falls; empty otherwise |
| binder | `binds` | id of the creature it holds (empty if none) |
| any character | `bindingHistory` | permanent record of past bindings (e.g. "former thrall", "broke free"), kept after release |

Effects select characters by these flags (e.g. `bindingKind = thrall`);
the effect system itself is designed with the run system. The flags are
part of the per-character saved state and follow its determinism rules.

### Data and determinism

- `data/creatures.json`: creature types, kind, stance, depth presence,
  rank range, bindable flag. `data/light.json` (or a block in an existing
  table): light levels and side modifiers.
- Binding and loyalty rolls use the seeded RNG (H1); light modifiers are integer
  percent (DR-0003).

### Edge cases

- **Offline:** only light applies; no creature activity, no events.
- **Wipe:** a bound creature shares its binder's fate (lost with squad
  goblins, kept with surviving followers/hero).
- **Binder dies in a run:** loyalty roll (§When a binder falls).
- **Binder dies outside a run or retrains:** the bound creature is released
  (it leaves; no fight; a thrall flees home).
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
- **OQ-5 (Demonsinger risk):** RESOLVED 2026-12-12, widened by the user
  in OQ-6 — every bound creature retaliates when its binder falls; a loyalty
  roll (base per kind, rank gap, buffs/debuffs/skills) decides loyal or
  broken; loyal creatures stay if the binder survives.
- **OQ-6 (approval consequences):** RESOLVED 2026-12-12 (applied) — user changes — mystic
  binders are Deepkin only; Beastmaster and the new **Slaver** exist on both
  sides; thralls also work in town. On approval:
  - docs/14 gains the mystic role (Necromancer, Demonsinger, Shaman moved
    from warrior with spirit binding) and the warrior classes Beastmaster
    and Slaver, also for Highfolk species;
  - docs/13's roles table gains mystic (goblin, orc, troll); its OQ-5
    ("Highfolk don't join this phase") gains the exception that Highfolk
    can serve as bound thralls, never as free members;
  - the glossary gains Natural forces, Kind, Stance, Light level, Binder,
    Mystic, Thrall, Loyalty roll.

## Changelog

- 2026-12-13 — docs/27 approved and implemented: light moves combat nerve in runs, per species (runs.json `nerve.species`).
- 2026-12-13 — docs/27 (draft) proposes light also moving combat nerve in runs, per species.
- 2026-12-12 — Direct binding by the hero's matching class (docs/17, user-approved).
- 2026-12-12 — **Approved**; docs/14, docs/13 and the glossary updated per OQ-6.
- 2026-12-12 — Binding flags on the character (user request), usable by later
  skills, buffs and debuffs.
- 2026-12-12 — User changes at approval: Slaver and thralls; mystic binders
  Deepkin only; loyalty roll for every bound creature when its binder falls.
- 2026-12-12 — OQ-5 resolved: elder entities break free if their Demonsinger falls.
- 2026-12-12 — OQ-4 resolved: one creature per binder, one rank below it.
- 2026-12-12 — OQ-3 resolved: new mystic role (Necromancer, Shaman, Demonsinger).
- 2026-12-12 — OQ-2 resolved: Shaman binds spirits; Necromancer undead only.
- 2026-12-12 — OQ-1 resolved: tick-based day/night cycle on the surface.
- 2026-12-12 — Initial draft: four kinds (beasts, elder entities,
  spirits/undead, hazards), mixed stances, depth presence, symmetric light
  as the only idle force, binder classes (Beastmaster, Necromancer,
  Demonsinger); OQ-1–OQ-6 opened.
