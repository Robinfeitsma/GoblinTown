---
title: Game Concept — GoblinTown
status: approved
updated: 2026-02-11
placeholders: true
---

# Game Concept — GoblinTown

## Summary

GoblinTown is an isometric grid-tile town-builder crossed with an idle game and
a roguelite, set in a **vertical underworld**. The player **is a goblin** — a
lone survivor deep underground, with a thirst to found his own tribe. The hero
persists skills, gear and powerups across the whole game (roguelite
meta-identity); the rest of the tribe progresses per-role, so tribe goblins are
interchangeable and their losses are cheap. The player directs the tribe in
short active bursts (build, assign, equip), dungeon runs are planned then
watched, everything ticks along while the player is away — and the long arc is
**conquest of the underground realms, ascending stratum by stratum to the
surface world** (prestige + NG+ + endless depths).

## Genre pillars

| # | Pillar | One-line test |
|---|--------|---------------|
| 1 | **The town never sleeps** | Leaving for 8 hours must feel better than staying |
| 2 | **You are the goblin** | The hero's skills/gear carry over everything; he is never reset |
| 3 | **Direct, don't babysit** | No action requires more than ~10 seconds of attention; long-term goals are automated |
| 4 | **Everything is goblins** | Every system is expressed through goblin units, not abstract sliders |
| 5 | **Dig toward the light** | The vertical arc (depth → surface) is the game's spine; every stratum must feel earned |

## Core loops (draft)

```
Idle loop:      Town state → offline tick math → production report → player returns
Active loop:    Player directs goblins (build/assign/expand) → production ticks
Run loop:       Player-herogoblin + followers loadout → plan route/orders →
                watch run resolve → loot/deaths → town + hero upgrades
Meta loop:      Failed/finished run → hero keeps skills & gear →
                role upgrades + hero powerups → next run stronger
```

## Resolved decisions

| Decision | Resolution | Consequence |
|----------|------------|-------------|
| Combat control | **Plan, then watch**: orders/route given up front, run resolves autonomously, watchable/speedable | Idle-friendly; combat design must be mechanical (legible outcomes), not twitch |
| Goblin progression | **Per-role levels** for tribe goblins | Run deaths are cheap — recovery is retraining time/role XP, not item loss |
| Terrain & placement | **Grid tiles**, isometric | Cheaper pathing/saves; classic builder feel; simplifies H6 perf budget |
| Session shape | **Medium bursts** (10–20 min active) between idle stretches | H2 offline expectation stays "up to overnight"; content chunked into burst-sized goals |
| Platforms | **Windows + Linux** | H3 filled; macOS & mobile are non-goals in phase 1 |
| Team / art | **Solo** (+ LLMs), **placeholder art first** | Language familiarity weighs lighter; art pipeline weighs lighter; game logic asset-agnostic from day one |
| Town vs. hero+followers | **Two-layer model**: the town is the roguelite (reset) layer; hero skills/gear/loot and followers are the meta (persist) layer | Core Loop doc (`02-core-loop.md`) is now the authority on the wipe model |
| Wipe pacing | Dynamic: wipes get rarer and more dramatic over time; late-game wipes are mostly voluntary migrations | See core loop "Wipe pacing" |
| Hero idle role | **Aura anchor**: the hero parks at a throne/campfire and boosts nearby buildings; never mandatory for production | Idle loop doc (`03-idle-loop.md`) |
| Assignment automation | Manual early; unlockable "Overseer" tech tiers auto-fill later | Idle loop doc — micromanagement shrinks as the town matures |
| Vertical world | Underground start → conquest of strata → surface = prestige + NG+ + endless depths; migration moves up/stay/down | World doc (`05-world-environment.md`) |
| Conquest model | Small nests = dungeon run targets; large settlements = raids (runs) + warren expansion | World doc, resolved V2 |

### The hero goblin (new, central mechanic)

- The game opens with exactly one goblin: the **hero** (the player character).
- The hero is **per-unit persistent**: skills, gear and powerups are never
  lost between runs or on failure.
- The hero may accumulate **loyalist followers** (persistent personal retinue
  inside runs — persistence scope `PLACEHOLDER`).
- The hero grows through **item/skill/powerup acquisition**, not role levels —
  this is the deliberate contrast to the per-role tribe (see pillar 2).
- Tension flagged: per-role tribe (cheap deaths) + persistent hero (irreplaceable)
  means **run failure must never kill the hero** without an explicit
  roguelite rule. Resolved: wipes destroy the town layer only — see
  [Core Game Loop](02-core-loop.md) (wipe pacing, L1–L4 resolutions).
- Tension flagged: idle (no wipes = no pressure) vs roguelite (wipes = pressure).
  Resolved via dynamic pacing: early game wipes are frequent and cheap,
  late game wipes become chosen migrations — the idle loop finally "wins"
  without ever deleting the tension. See core loop "Wipe pacing".

## Open questions

- [ ] Follower slots cap + recruitment source list (run system R2, partially resolved: two follower tiers)
- [ ] Isometric rendering target number of animated units per grid-tile scene (`PLACEHOLDER` — feeds H6)
- [ ] Authored strata count/theme list, raid & migration balance formulas (world doc follow-ups)

## Glossary

- **Hero** — the player's persistent goblin; never reset, never permanently lost.
- **Follower** — loyalist NPC bound to the hero; part of the persistent (meta) layer, survives wipes.
- **Earned follower** — a follower gained as a reward (e.g. a boss clear); scarred instead of lost on a wipe (docs/04 R2). Ordinary followers face permadeath.
- **Role** — a progression track tribe goblins level (miner, warrior, ...); all goblins in a role share the role's level, but each goblin is an individual with its own rank (docs/12).
- **Rank** — a character's place on the fifteen-step ladder Wretch → Rabble → Grunt → Blooded → Marked → Seasoned → Veteran → Elite → Hardened → Champion → Warlord → Overlord → Dread → Ancient → Mythic (docs/12); separate from level.
- **Species** — what a character is: goblin, orc, troll (Deepkin) or dwarf, human, elf (Highfolk); sets base stats and spawn-rank odds (docs/13).
- **Side** — one of the two groups of species: Deepkin or Highfolk (docs/13).
- **Deepkin** — the player's side: goblins (the hero's species), orcs and trolls.
- **Highfolk** — the other side: dwarves, humans and elves, more common the higher the tribe climbs.
- **Independent tribe** — an orc or troll tribe outside the player's tribe: a rival to raid or conquer, or an ally.
- **Alliance** — a pact with an independent tribe that sends members over time; a wipe weakens it by one level but never ends it.
- **Class** — how a character does its role (e.g. Woodcutter under gatherer, Shieldbearer under warrior); rolled at spawn, retrainable at a cost (docs/14).
- **Calling** — the role a character's class belongs to; the class bonus applies only there.
- **Hybrid class** — one class with a blended kit of two kinds (e.g. Warpriest: fighter + healer).
- **Multiclass** — a very rare character holding two full classes at once (the hero always does).
- **Natural forces** — the third party belonging to neither side: wild beasts, elder entities, spirits & undead, natural hazards (docs/15).
- **Kind** — one of those four groups of natural forces.
- **Stance** — how a creature treats intruders: passive, territorial or hunter; the same toward both sides.
- **Light level** — dark, dim, daylight or sunlight; Deepkin are weakened in daylight/sunlight, Highfolk in dim/dark. The surface has a day/night cycle.
- **Binder** — a character that holds one bound creature: Beastmaster (beasts), Slaver (thralls), Shaman (spirits), Necromancer (undead), Demonsinger (elder entities).
- **Mystic** — the caster role (Shaman, Necromancer, Demonsinger); Deepkin only.
- **Thrall** — a defeated character of the opposing side bound by a Slaver; fights and works, never a free member.
- **Loyalty roll** — the seeded roll a bound creature makes when its binder falls: loyal (fights the enemy) or broken (fights both sides).
- **Basic building** — a free building anyone can build (slowly); guarantees a town can always restart (docs/09).
- **Ladder** — the ordered upgrade steps of a building type, upgraded in place (e.g. burrow → hovel → house → mansion).
- **Rank demand** — the minimum housing a character's rank expects; housed below it, the character works worse.
- **Member** — an individual of the tribe with its own species, class, rank, renown, job and home (docs/16).
- **Wanderer** — a goblin drawn to the town by a free home slot (free, slow growth).
- **Scattered member** — a member who survived a wipe; it returns in later foundings as a wanderer or rescue.
- **Alignment** — every character's counter toward your faction (−100…+100): how close an outsider is to joining, a member's loyalty (docs/17).
- **War-boss** — the higher-ranked character others follow (docs/17; was "leader"); its **warband** joins and deserts with it. Not to be confused with **Follower** (the hero's run retinue).
- **Desertion** — a member leaving when its loyalty drops too low, taking its warband members.
- **Dark dwarf / Dark elf** — a dwarf or elf that turned to your side (very rare).
- **Role knowledge** — meta-permanent record that a role has been unlocked; survives wipes.
- **Town layer** — the reset layer: buildings, layout, stockpile, squad goblins.
- **Wipe** — deletion of the town layer after a failed run or voluntary migration.
- **Run** — one planned dungeon expedition led by the hero, ending in success, partial, or wipe.
- **Tick** — the base unit of simulated time; all rates are per tick.
- **Stockpile** — the town's shared resource pool.
- **Offline tick math** — computing production for a past, unattended period.

## Changelog

- 2026-12-13 — Term rename (user-approved, docs/23 §5): a docs/17 "leader" is a **war-boss**, its followers its **warband**; "follower" now means only the hero's run retinue. Rules unchanged; code keeps `leaderId`.
- 2026-12-12 — Glossary: Alignment, Leader, Desertion, Dark dwarf/elf (docs/17, user-approved).
- 2026-12-12 — Glossary: Member, Wanderer, Scattered member (docs/16, user-approved).
- 2026-12-12 — Glossary: Basic building, Ladder, Rank demand (docs/09 rev. 2, user-approved).
- 2026-12-12 — Glossary: Natural forces, Kind, Stance, Light level, Binder, Mystic, Thrall, Loyalty roll (docs/15, user-approved).
- 2026-12-12 — Glossary: Class, Calling, Hybrid class, Multiclass added (docs/14, user-approved).
- 2026-12-12 — Glossary: Rank lists 15 ranks; Species, Side, Deepkin, Highfolk, Independent tribe, Alliance added (docs/12 rev. 2, docs/13; user-approved).
- 2026-12-12 — Glossary: "Role" no longer says goblins are interchangeable; "Rank" added (docs/12, user-approved).
- 2026-12-12 — Glossary: "Earned follower" added (replaces "high-rank follower", docs/12 OQ-2, user-approved).
- 2026-02-11 — Fourth draft: vertical underworld setting adopted (user
  direction); new pillar 5 ("Dig toward the light"); summary rewritten; world
  decisions synced from world doc.
- 2026-02-11 — Third draft: run system resolutions synced (success-only loot
  banking, tiered followers, squad gear-drop/reclaim), remaining open
  questions slimmed to three.
- 2026-02-11 — Second draft: resolved 6 open decisions from user review (hero
  goblin identity, plan-then-watch combat, per-role progression, grid tiles,
  W+L platforms, solo/placeholder art, medium session bursts). New open
  questions flagged from run-failure consequences.
- 2026-02-11 — Initial draft from concept discussion.
