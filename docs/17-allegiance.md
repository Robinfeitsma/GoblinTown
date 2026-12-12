---
title: Allegiance
status: draft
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
higher-ranked **leader**, leaders follow theirs, and at the top of your
tribe stands the hero. When a leader joins you, its followers come along;
when a leader deserts, its followers go with it. Alignment rises with the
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
| Looks at any character | — | alignment bar toward your faction, and its leader |
| Defeats and spares a character in a run | its alignment rises | "+ alignment" popup; may join when over the join threshold |
| Wins over a leader | the leader joins; its followers join with it | `MemberJoined` rows for the whole group |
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

- Stored per character with its **leader id** (the character it follows).

### The chain

- Every character except the top of a chain has a **leader** of higher
  rank. Your tribe's top is the hero; an independent tribe's top is its
  chief.
- **Followers drift toward their leader's alignment** (a pull per hour
  `PLACEHOLDER`), so winning over a leader slowly wins its followers too.
- **When a leader joins, its followers join with it** (user decision),
  even if their own counter is lower — they come as members with that
  counter as their loyalty.
- **When a member deserts, its followers desert with it** and form an
  independent group that can be won back.
- **Who leads whom in your tribe** (OQ-2): proposal — members of rank
  Elite (8) or higher can lead, up to (rank − 7) × 3 followers
  `PLACEHOLDER`; a member follows the highest-ranked available leader of
  its own species, else the hero.

### What moves alignment (`PLACEHOLDER` amounts)

| Source | Effect |
|---|---|
| **Hero rank & renown** | a passive pull toward you on everyone the hero is known to, growing with the hero's rank |
| **Higher-ranked members** | a leader's own pull on its followers, growing with its rank |
| **Victories & mercy** | defeating and sparing a character: +20; rescuing: +30; freeing captives: +30 |
| **Gifts & good treatment** | gifts of resources (per unit, with diminishing returns); members housed at or above their rank demand and in a well-maintained town drift up |
| **Same species / kin** | all pulls ×1.5 between characters of the same species |
| **Bad treatment** (members) | homeless, below rank demand, idle for long, a leader's death: drift down |

### Special rules (OQ-1, proposal)

| Character | Rule |
|---|---|
| hero | fixed at +100; never deserts |
| Highfolk | can rise only to the thrall level (docs/13 OQ-5): over the threshold they become a thrall through a Slaver, never a free member |
| bound creatures (docs/15) | their alignment **is** the loyalty-roll base: the loyalty chance when their binder falls is derived from it |
| wild beasts, spirits, undead, elder entities | cannot join by alignment alone; only through their binder class |
| scattered members (docs/16) | keep their alignment; a high one makes them return sooner |
| alliances (docs/13) | an alliance's level follows the alignment of the allied tribe's chief |

### Offline and determinism

- Drift rates are constant between events, so the tick where a counter
  crosses a threshold is computable: joining and desertion become catch-up
  events like promotions (docs/16), and catch-up stays exact (H2).
- Joining cascades are processed in member-id order (deterministic).
- Counters are integers; drift accumulates in Q32.32 and is floored when
  compared with thresholds (DR-0003).

### Edge cases

- **Leader dies or leaves:** followers pick a new leader by the rule above
  at once (event); without one they follow the hero (members) or their
  chief.
- **Cycles:** impossible — a leader always has a higher rank.
- **Wipe:** alignment and leader links travel with scattered members.
- **Desertion offline:** happens during catch-up and shows in the return
  report ("Snikkit deserted with 3 followers").

## Open questions

- **OQ-1 (special rules):** the table above — keep, change, add?
- **OQ-2 (who leads whom):** rank Elite+ leads, (rank − 7) × 3 followers,
  same species first — keep?
- **OQ-3 (scale and thresholds):** −100…+100, join at +60, desert below +20
  — keep?
- **OQ-4 (new members' starting loyalty):** home-drawn wanderers and hall
  recruits start at +50 (just above desertion, below "devoted")?
- **OQ-5 (gifts):** a gift command now (resources → alignment of a
  character or tribe), or later with diplomacy?
- **OQ-6 (implementation order):** add `alignment` and `leaderId` to the
  member record in docs/16 step 1 (stored, no behaviour), drift and
  desertion as a later step after ranks?

## Changelog

- 2026-12-12 — Initial draft (user request): alignment counter on every
  character, loyalty for members (can drop, desertion), allegiance chain
  (followers join and desert with their leader), sources, special rules;
  OQ-1–OQ-6 opened.
