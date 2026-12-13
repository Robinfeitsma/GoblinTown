---
title: Classes
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Classes

## Summary

A **role** says broadly what a character does (gatherer, miner, builder,
warrior, hauler, healer, mystic); a **class** says how it does it. Every role splits into
2–4 classes — a Woodcutter and a Forager are both gatherers, a Shieldbearer
and a Berserker are both warriors. A character's class is **rolled at
spawn** (seeded, odds per species, like its rank), and it shapes town
output, combat abilities and which marks the character can draw when
promoted (docs/12). Some classes are open only to certain species (docs/13).
A class can be changed later by retraining at a cost; holding two classes
at once (**multiclass**) exists but is very rare.

## Links

- Depends on: [Character Ranks](12-character-ranks.md) (spawn roll, marks,
  role weighting), [Species & Factions](13-species-factions.md) (roles per
  species), [Idle Loop](03-idle-loop.md) (persistent assignments),
  [Run System](04-run-system.md) (stances, squad)
- Related: [Economy Balance](08-economy-balance.md) (output bonuses need a
  balance row), [Return Report](11-return-report.md) (class in rows)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| A character spawns (recruit, conquest, rescue, alliance, enemy) | class rolled from its species' class table (seeded RNG) | portrait shows a class icon next to the rank badge |
| Assigns a character to a role | assignment as today; the class bonus applies only in the class's own role (calling, OQ-1) | role panel shows "3 Woodcutters, 1 Forager" |
| Starts a retrain to another class | cost paid; the character is unavailable for the retrain time | timer on the character; `ClassChanged` row when done |
| A character is promoted (docs/12) | its mark is drawn from the pool for its class at the new rank | mark fits the class (a Shieldbearer never draws a pure-damage mark) |
| Sends a squad on a run | each class acts with its own ability kit | run view shows class abilities firing |

## Design

### Classes per role (proposal, names `PLACEHOLDER`)

| Role | Class | Town effect `PLACEHOLDER` | Combat kit (run system) | Species |
|---|---|---|---|---|
| gatherer | **Woodcutter** | wood +25 % | — | goblin |
| gatherer | **Forager** | produces food instead of wood (first food source) | — | goblin |
| gatherer | **Scavenger** | wood −25 %, small trickle of odd finds (loot tier L0) | — | goblin |
| miner | **Digger** | stone +25 % | — | goblin, orc |
| miner | **Prospector** | stone −25 %, rare ores (future resources) | — | goblin, orc |
| miner | **Tunneler** | stone normal, +10 % construction speed on nearby sites | breaches walls/doors | goblin, orc |
| builder | **Carpenter** | wood buildings +25 % progress | — | goblin, orc, troll |
| builder | **Mason** | stone buildings +25 % progress | — | goblin, orc, troll |
| builder | **Sapper** | normal progress; builds traps/defences (future) | sets traps in runs | goblin, orc |
| warrior | **Shieldbearer** | — | holds the line, protects others | goblin, orc, troll |
| warrior | **Berserker** | — | high damage, ignores retreat stance | orc, troll |
| warrior | **Skirmisher** | — | fast, flanks, hits the weakest | goblin |
| warrior | **Slinger** | — | ranged attacks | goblin, orc |
| warrior | **Siegebreaker** | — | smashes structures and large foes | troll |
| warrior (healer) | **Bonesetter** | — | heals wounds in combat, fewer deaths | goblin, orc |
| warrior (leader) | **Warchief** | — | buffs nearby allies' attack; fewer panics | orc, troll |
| warrior (leader) | **Banner-bearer** | — | allies near the banner don't flee, recover faster | goblin, orc |
| warrior (leader) | **Drummer** | — | squad acts faster, abilities last longer | goblin, orc |
| warrior (leader) | **Tactician** | — | +1 standing order or contingency slot in the run plan (docs/04) | goblin |
| warrior (hybrid) | **Warpriest** | — | fighter + healer: fights in the front line, heals neighbours | orc, troll |
| warrior (hybrid) | **Battle-shaman** | — | healer + leader: heals and rallies (morale) | goblin, orc |
| warrior (hybrid) | **Captain** | — | fighter + leader: fights and commands | goblin, orc, troll |
| warrior (binder) | **Beastmaster** | — | binds wild beasts, fights beside one (docs/15) | goblin, orc, human, elf |
| warrior (binder) | **Slaver** | — | binds defeated opposing characters as thralls (docs/15) | goblin, orc, human, dwarf |
| mystic | **Shaman** (moved from warrior) | — | heals, wards; binds spirits (docs/15) | goblin, orc, troll |
| mystic | **Necromancer** | — | binds undead (docs/15) | goblin |
| mystic | **Demonsinger** | — | binds elder entities (docs/15) | goblin, troll |
| healer | **Herbalist** | brews remedies: wounded recover faster in town | — | goblin, orc |
| healer | **Wound-tender** | shortens the gravely-wounded cycle (docs/04) | — | goblin, orc |
| hauler (future) | **Packbearer** | — | carries more loot out of runs | goblin, troll |
| hauler (future) | **Runner** | faster deliveries (future logistics) | carries messages/reinforcement calls | goblin |

Classes without a combat kit still fight with their role's baseline
stance; every species can fight (docs/13).

**Healers** exist twice (user decision): as warrior classes that heal in
combat, and as a new town role, **healer**, that treats wounded characters
between runs. **Leaders** are warrior classes that strengthen the squad
around them. **Hybrid classes** blend two kits into one named class; they
are rarer spawn rolls than single classes (one third of a single class's
odds, `PLACEHOLDER`) and are not multiclassing — a hybrid is one class with
a blended kit, a multiclass holds two full classes.

**Binders** (docs/15) hold one bound creature each. Beastmaster and Slaver
are warrior classes on both sides; the **mystic** role (casters: Shaman,
Necromancer, Demonsinger) exists only among Deepkin. Mystic town work
(rituals, research) is designed later.

### Spawn roll

1. The species' **calling** (one of the roles it can work, docs/13) is
   rolled first, then a class within that role.
2. Odds come from `data/classes.json` per species; example (goblin,
   `PLACEHOLDER`): calling gatherer 35 %, miner 20 %, builder 20 %, warrior
   20 %, hauler 5 %; within gatherer: Woodcutter 50 %, Forager 35 %,
   Scavenger 15 %.
3. Highfolk and enemy classes use the same tables (their own species rows),
   so enemy squads have Shieldbearers and Slingers too.

### Effects

- **Town output:** the class modifies its role's output on top of rank
  weighting (docs/12):
  `output = base × rank effect × (100 % + class bonus)`.
  docs/08 pacing assumes plain output (no class bonus); class bonuses get a
  docs/08 balance row before implementation. **Forager is the first food
  producer** — food has none today (docs/08: "reserved for upkeep").
- **Combat:** each class has an ability kit evaluated in docs/04's stance
  order; kits scale with the behaviour tier of the character's rank
  (docs/12 B1–B7).
- **Marks:** a promotion draws from the mark pool for **(class, new rank)**;
  if that pool is empty, from the class's pool one rank lower, then from the
  general pool (docs/12 rule extended).
- **Species fit:** a class lists the species that can hold it (table); the
  spawn roll never produces an invalid pair, retraining cannot create one.

### Retraining and multiclass

- **Retrain:** the player moves a character to another class of a role its
  species can work. Cost: resources + time (`PLACEHOLDER`: 100 of the role's
  main material, 2 h), the character works and fights for nobody during it;
  there is no class progress to lose — marks already drawn stay, even if
  they fit the old class (OQ-3).
- **Multiclass (very rare):** a character holds two classes at once and gets
  both effects (the second at reduced strength, 50 % `PLACEHOLDER`). Sources:
  a spawn roll (0.5 % `PLACEHOLDER`) or a rare mark that can be drawn at
  Champion (rank 10) or higher (OQ-4).

### The hero's classes (OQ-5)

The hero is the exception to the spawn roll and to multiclass rarity:

| When | Hero gains | Strength |
|---|---|---|
| Start of the game | **main class**, chosen by the player | 100 % |
| Start of the game | a **second class** (multiclass), chosen by the player | 50 % `PLACEHOLDER` |
| Reaching Champion (rank 10) | a third class | 50 % `PLACEHOLDER` |
| Reaching Overlord (rank 12, everyone else's cap) | a fourth class | 50 % `PLACEHOLDER` |
| Reaching Mythic (rank 15, the hero's cap) | a fifth class | 50 % `PLACEHOLDER` |

The player picks every hero class from any class open to goblins; the
hero's calling (OQ-1) is its main class's role. Retraining follows the
normal rule.

### Data and determinism

- `data/classes.json`: classes, role, species, town effect, combat kit id,
  mark pool id, spawn odds per species.
- Class (and second class) is part of each character's saved state
  (per-character state, docs/12 OQ-1).
- All rolls use the seeded RNG (H1). Retrain timers are tick counts, so they
  advance during offline catch-up and finish there (`ClassChanged` row in
  the return report).

### Edge cases

- **Offline:** retraining continues and completes offline.
- **Wipe:** class goes wherever the character goes (lost with squad/town
  goblins, kept by the hero and surviving followers).
- **Retrain cancelled:** cost is not refunded (`PLACEHOLDER`); old class kept.
- **Role without a matching class:** a character assigned outside its
  class's role works as a plain member of that role (calling rule, OQ-1).

## Open questions

- **OQ-1 (class vs. free assignment):** RESOLVED 2026-12-12 — the class is
  the character's **calling**: it can be assigned to any role its species
  can work, but the class bonus applies only in its calling's role.
- **OQ-2 (class names and list):** RESOLVED 2026-12-12 — the list plus
  healer, leadership and hybrid classes (user additions): Bonesetter,
  Shaman, Warchief, Banner-bearer, Drummer, Tactician, Warpriest,
  Battle-shaman, Captain; and a new town role **healer** (Herbalist,
  Wound-tender). On approval, docs/13's roles-per-species table gains the
  healer role (goblin, orc).
- **OQ-3 (class progress):** RESOLVED 2026-12-12 — no class level or
  mastery; a retrain only swaps the class, marks stay.
- **OQ-4 (multiclass source):** RESOLVED 2026-12-12 — a very rare spawn
  roll or a rare mark drawn at Champion or higher.
- **OQ-5 (hero class):** RESOLVED 2026-12-12 — the player chooses the
  hero's main class at the start, the hero is multiclass from the start
  (second class), and gains further classes at rank milestones (§The hero's
  classes; milestone ranks `PLACEHOLDER`).
- **OQ-6 (Forager and food):** RESOLVED 2026-12-12 — Forager stays in the
  class list; its food rate lands together with food upkeep (a consumer) in
  the upkeep phase, so food never piles up unused.
  **Brought forward 2026-12-12 (docs/16 OQ-7):** Foragers produce food from
  the personnel phase on (hall recruitment needs it); upkeep still later.

## Changelog

- 2026-12-13 — docs/27: Warchief and Captain get the Steady leader kit, Banner-bearer Banner, Battle-shaman Rally; Berserker Terrifying blow, Siegebreaker Smash.
- 2026-12-12 — Forager food brought forward by docs/16 OQ-7 (user-approved).
- 2026-12-12 — Hero class milestones fixed to the 15-rank ladder (user-approved):
  Champion, Overlord, Mythic — five classes in total (was Champion, Dread from
  the old 7-rank thinking).
- 2026-12-12 — From docs/15 (user-approved): new role mystic (Shaman moved
  from warrior, Necromancer, Demonsinger); warrior binder classes Beastmaster
  and Slaver, open to Highfolk species too.
- 2026-12-12 — **Approved** (OQ-1–OQ-6 resolved); docs/13 roles table and glossary updated.
- 2026-12-12 — OQ-6 resolved: Forager's food rate lands with the upkeep phase.
- 2026-12-12 — OQ-5 resolved: hero picks main + second class at start, more at
  rank milestones.
- 2026-12-12 — OQ-4 resolved: multiclass from a rare spawn roll or a Champion+ mark.
- 2026-12-12 — OQ-3 resolved: no class progress; retrain swaps the class only.
- 2026-12-12 — OQ-2 resolved: healer, leader and hybrid warrior classes added;
  new town role healer (Herbalist, Wound-tender).
- 2026-12-12 — OQ-1 resolved: class = calling; bonus only in its own role.
- 2026-12-12 — Initial draft: classes under every role, rolled at spawn per
  species, effects on town output, combat kits, mark pools and species fit,
  retraining, rare multiclass; OQ-1–OQ-6 opened.
