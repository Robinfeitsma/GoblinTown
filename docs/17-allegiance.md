---
title: Allegiance
status: approved
updated: 2026-12-12
placeholders: true
supersedes:
---

# Allegiance

## Summary

Every character carries an **alignment** counter: how close it stands to
your faction. Outside the tribe it measures how near a character is to
joining you; inside the tribe it is **loyalty** and can drop — too low and
the member deserts. Allegiance runs in a **chain**: lower ranks follow a
higher-ranked **war-boss**, war-bosses follow theirs, and at the top of your
tribe stands the hero. When a war-boss joins you, its warband members come along;
when a war-boss deserts, its warband members go with it. Alignment rises with the
hero's rank and renown, victories and mercy, gifts and good treatment, and
kinship; some kinds of characters follow special rules.

## Links

- Depends on: [Character Ranks](12-character-ranks.md) (ranks, renown),
  [Species & Factions](13-species-factions.md) (join routes, Highfolk),
  [Natural Forces](15-natural-forces.md) (binding, loyalty roll),
  [Personnel](16-personnel.md) (member record, wipe, scattering),
  [Buildings](09-buildings-construction.md) (housing, rank demands, morale)
- Related: [Run System](04-run-system.md) (victories, mercy, rescue —
  later)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Looks at any character | — | alignment bar toward your faction, and its war-boss |
| Defeats and spares a character in a run | its alignment rises | "+ alignment" popup; may join when over the join threshold |
| Wins over a war-boss | the war-boss joins; its warband members join with it | `MemberJoined` rows for the whole group |
| Gives a gift to a character or tribe | resources spent, alignment rises | bar moves |
| Leaves a member homeless or below its rank demand | its loyalty drifts down | warning on the member; `Deserted` row if it leaves |
| The hero is promoted | pull on everyone rises | faster drift toward you |

## Design

### The counter

- **Alignment** is an integer from −100 (sworn enemy) to +100 (devoted),
  `PLACEHOLDER` scale.

  | Threshold `PLACEHOLDER` | Meaning |
  |---|---|
  | ≥ +60 | a non-member **joins** (by the route that applies, docs/13) |
  | < +20 | a member **deserts** |
  | ≤ −60 | hostile on sight in runs |

- Stored per character with its **war-boss id** (the character it follows).
- **New members' starting loyalty (OQ-4):** a seeded roll within a band
  that depends on the route `PLACEHOLDER`:

  | Route | Band |
  |---|---|
  | home-drawn wanderer | +40 … +60 |
  | hall recruit | +30 … +50 |
  | rescued | +60 … +80 |
  | joined with its war-boss | its own counter (unchanged) |
  | scattered member returning | its own counter (unchanged) |
  | turned Highfolk | +60 … +70 |

### The chain

- Every character except the top of a chain has a **war-boss** of higher
  rank. Your tribe's top is the hero; an independent tribe's top is its
  chief.
- **Warband members drift toward their war-boss's alignment** (a pull per hour
  `PLACEHOLDER`), so winning over a war-boss slowly wins its warband members too.
- **When a war-boss joins, its warband members join with it** (user decision),
  even if their own counter is lower — they come as members with that
  counter as their loyalty.
- **When a member deserts, its warband members desert with it** and form an
  independent group that can be won back.
- **Who leads whom in your tribe** (OQ-2): members of rank
  Veteran (7) or higher can lead (docs/12: "patrol leaders"), up to
  (rank − 6) × 3 warband members `PLACEHOLDER` — Veteran 3, Elite 6, Hardened 9,
  Champion 12 … Mythic 27; the hero has no limit; a member follows the highest-ranked available war-boss of
  its own species, else the hero.

### What moves alignment (`PLACEHOLDER` amounts)

| Source | Effect |
|---|---|
| **Hero rank & renown** | a passive pull toward you on everyone the hero is known to, growing with the hero's rank |
| **Higher-ranked members** | a war-boss's own pull on its warband members, growing with its rank |
| **Victories & mercy** | defeating and sparing a character: +20; rescuing: +30; freeing captives: +30 |
| **Gifts & good treatment** | gifts of resources (per unit, with diminishing returns); members housed at or above their rank demand and in a well-maintained town drift up |
| **Same species / kin** | all pulls ×1.5 between characters of the same species |
| **Bad treatment** (members) | homeless, below rank demand, idle for long, a war-boss's death: drift down |

### Special rules (OQ-1, proposal)

| Character | Rule |
|---|---|
| hero | fixed at +100; never deserts |
| Highfolk | **can turn** (user, 2026-12-12): over their own, higher join threshold they defect as free members. Humans turn most easily (join at +70 `PLACEHOLDER`); dwarves very rarely (+90, gains ×0.5) and turn into **dark dwarves**; elves even more rarely (+95, gains ×0.25) and turn into **dark elves**. Reaching the threshold is **not enough** (OQ-3): the Highfolk becomes *wavering*, and turns only at a **turning event** — spared in a run, rescued, or freed from thralldom — with a seeded roll: human 50 %, dwarf 10 %, elf 5 % `PLACEHOLDER`. Below that they can still be taken as thralls by a Slaver |
| bound creatures (docs/15) | their alignment **is** the loyalty-roll base: the loyalty chance when their binder falls is derived from it |
| wild beasts, spirits, undead, elder entities | join by alignment alone (**directly bound**) only if the **hero** holds the matching binder class (user, 2026-12-12): a Necromancer hero binds undead directly, a Beastmaster hero beasts, a Shaman hero spirits, a Demonsinger hero elder entities. A directly bound creature is bound to the hero. Otherwise only through a binder in a run (docs/15) |
| scattered members (docs/16) | keep their alignment; a high one makes them return sooner |
| alliances (docs/13) | an alliance's level follows the alignment of the allied tribe's chief |

### Town rules for the first implementation (user-approved 2026-12-12)

docs/16 step 4 implements allegiance **inside the tribe only**: outsiders,
runs, gifts and housing demands don't exist in the sim yet. Rules and
numbers (`PLACEHOLDER`, in `data/personnel.json` → `allegiance`):

1. **War-bosses:** recomputed whenever ranks or membership change. Members
   of rank Veteran+ lead up to (rank − 6) × 3 warband members (OQ-2). Members
   are placed highest rank first (then lowest id), each under the
   highest-ranked war-boss of its own species with room and a higher rank
   (then lowest id), else under the hero.
2. **Pull up:** every member's alignment rises at **+1 per hour × its
   war-boss's rank multiplier ÷ 100** (the hero as a Grunt: +1/h; an Elite
   war-boss: +2.6/h), **×1.5 when war-boss and warband member share a species**.
   It stops at +100.
3. **Idle too long** (user, 2026-12-12: slower): a member with no job for
   more than **1 hour** loses **1 per hour** while it stays idle (net
   +0.5/h under a goblin hero: idling slows the pull, it never causes
   desertion by itself). Homelessness and rank demands add their drift
   with the housing effects.
4. **Desertion is rolled** (user, 2026-12-12): a member below **+20** does
   not leave at once. Every full hour it stays below +20 it rolls (seeded):
   chance **5 % per point below +20** (at +19: 5 %, at +10: 50 %, at 0 or
   less: 100 %). On a hit it deserts, taking its warband members (and theirs)
   with it, whatever their own alignment. They
   leave the town: jobs and homes free up (a freed home slot draws a
   wanderer again). They are kept in a **deserters** list so diplomacy
   can win them back later. The hero never deserts.
5. **Report:** `MemberDeserted` row `<name> deserted with <n> of its warband`
   (or `<name> deserted`) and headline part "N deserted".
6. **Determinism:** every rate is constant between events; new catch-up
   boundaries are the tick a member's idle hour runs out, reaches +100,
   drops below +20, or reaches a desertion roll. Alignment drifts in Q32.32 (the stored counter is
   its floor, OQ-3 scale).

### Offline and determinism

- Drift rates are constant between events, so the tick where a counter
  crosses a threshold is computable: joining and desertion become catch-up
  events like promotions (docs/16), and catch-up stays exact (H2).
- Joining cascades are processed in member-id order (deterministic).
- Counters are integers; drift accumulates in Q32.32 and is floored when
  compared with thresholds (DR-0003).

### Edge cases

- **War-boss dies or leaves:** warband members pick a new war-boss by the rule above
  at once (event); without one they follow the hero (members) or their
  chief.
- **Cycles:** impossible — a war-boss always has a higher rank.
- **Wipe:** alignment and war-boss links travel with scattered members.
- **Desertion offline:** happens during catch-up and shows in the return
  report ("Snikkit deserted with 3 of its warband").

## Open questions

- **OQ-1 (special rules):** RESOLVED 2026-12-12 — kept, with two user
  changes: Highfolk can turn (humans easily; dwarves very rarely, as dark
  dwarves; elves even more rarely, as dark elves), and creatures bind
  directly by alignment only if the hero holds the matching binder class.
  Consequences on approval: docs/13 OQ-5's exception widens (turned
  Highfolk are free members; dark dwarf and dark elf as species variants);
  docs/15 gains direct binding by the hero. Open detail: how many
  creatures the hero may hold directly — proposal: one per binder class it
  holds (docs/15 limit), `PLACEHOLDER`.
- **OQ-2 (who leads whom):** RESOLVED 2026-12-12 — kept: Elite+ leads,
  (rank − 7) × 3 warband members (changed 2026-12-12: Veteran+, (rank − 6) × 3,
  to match docs/12's Veteran "patrol leaders"), own species first, else the hero.
- **OQ-3 (scale and thresholds):** RESOLVED 2026-12-12 — scale and
  thresholds kept; Highfolk never join on alignment alone: over their
  threshold they need a turning event plus a dice roll.
- **OQ-4 (new members' starting loyalty):** RESOLVED 2026-12-12 — a
  seeded roll within a band per route (§The counter).
- **OQ-5 (gifts):** RESOLVED 2026-12-12 — later, with diplomacy; for
  members, good treatment covers it.
- **OQ-6 (implementation order):** RESOLVED 2026-12-12 — docs/16 step 1
  stores `alignment` and `leaderId` on every member (no behaviour); drift,
  war-bosses, joining cascades and desertion are their own step after ranks.

## Changelog

- 2026-12-13 — Term rename (user-approved, docs/23 §5): a docs/17 "leader" is a **war-boss**, its followers its **warband**; "follower" now means only the hero's run retinue. Rules unchanged; code keeps `leaderId`.
- 2026-12-12 — Town rules approved and implemented (docs/16 step 4).
- 2026-12-12 — Step-4 proposal: idle drift slowed to −1/h; desertion rolled hourly
  below +20 (user direction; chance proposed).
- 2026-12-12 — Town rules for the first implementation (docs/16 step 4) proposed:
  leaders, pull, idle drift, desertion, report; awaiting approval.
- 2026-12-12 — Leaders from Veteran (7), (rank − 6) × 3 followers (user-approved;
  matches docs/12's Veteran description).
- 2026-12-12 — **Approved** (OQ-1–OQ-6 resolved); docs/13, 15, 16 and glossary updated.
- 2026-12-12 — OQ-5 resolved: gifts later, with diplomacy.
- 2026-12-12 — OQ-4 resolved: starting loyalty rolled within a band per route.
- 2026-12-12 — OQ-3 resolved: scale kept; Highfolk need a turning event + roll.
- 2026-12-12 — OQ-2 resolved: leadership rule kept.
- 2026-12-12 — OQ-1 resolved: Highfolk can turn (dark dwarves/elves); direct binding
  needs the hero's matching class.
- 2026-12-12 — Initial draft (user request): alignment counter on every
  character, loyalty for members (can drop, desertion), allegiance chain
  (followers join and desert with their leader), sources, special rules;
  OQ-1–OQ-6 opened.
