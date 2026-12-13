---
title: Character Ranks
status: approved
updated: 2026-12-13
placeholders: true
supersedes: ../archive/12-character-ranks-v1.md
---

# Character Ranks — revision 2

## Summary

Every character — of every species (docs/13), on both sides — carries a
**rank** next to its level. Revision 2 widens the ladder from 7 to **15
named ranks**, from Wretch to Mythic, so climbs have more milestones and the
top of the world has room for its strongest foes. A character's rank is set
at spawn (its species sets the odds) and rises very slowly through
**renown**; each promotion grants a **mark**, so the long road from a low
spawn ends stronger and more distinct than a short one. Rank weighs on
production and combat per role, and changes behaviour, loot, rewards and the
return report. Everything not listed under §Changes vs revision 1 is
unchanged from [revision 1](../archive/12-character-ranks-v1.md).

## Changes vs revision 1

| # | Revision 1 | Revision 2 (proposal) |
|---|---|---|
| R1 | 7 ranks, Rabble → Dread | 15 ranks, Wretch → Mythic (user decision 2026-12-12) |
| R2 | Spawn odds per source (recruit, follower, hero) | Spawn odds per **species** and source, defined in docs/13 |
| R3 | Caps: Warlord for all, Dread for the hero | Overlord (12) for all, **Mythic (15) for the hero** (OQ-8) |
| R4 | Mark +10 % each | +5 % each `PLACEHOLDER` — about twice as many promotions per climb |

## Links

- Depends on: [Run System](04-run-system.md) (squad, followers, outcome
  ladder, combat resolution), [Core Loop](02-core-loop.md) (what persists
  through a wipe), [Game Concept](00-game-concept.md) (glossary)
- Related: [Return Report](11-return-report.md) (new event rows),
  [Economy Balance](08-economy-balance.md) (scale chain style),
  [DR-0003 fixed point](../decisions/0003-fixed-point-convention.md)
- Inspiration (genre, not content): a difficulty ladder shown on the target
  portrait, as in several online RPGs. Names, numbers and visuals here are
  GoblinTown's own.

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| A goblin joins the tribe / a follower joins | spawn rank rolled from the recruit table (seeded RNG) | portrait shows the rank badge; recruit panel shows the roll |
| Plans a run | enemy ranks of known zones shown on the plan overlay | zone markers show the highest enemy rank in the zone |
| A run resolves | survivors gain renown (sources table) | run report: renown bars move; promotion banner if a threshold is crossed |
| A character's renown crosses the next rank's threshold at run end | rank +1; one mark drawn and granted | `CharacterPromoted` timeline row; badge changes; mark shown on the character sheet |
| The squad defeats an enemy of rank ≥ Elite | loot from that rank's loot tier; renown to every survivor | `NotableDefeated` row: "an Elite was defeated" |
| A ranked character dies or is scarred | rank and marks lost with the character (permadeath) or kept (scarred, docs/04 R2) | `CharacterFallen` row names its rank and marks |

## Design

### The ladder

One ladder for everyone, friend and foe (one term per concept — rules/01).

| # | Rank | Typical holder | Stat multiplier | Behaviour tier | Loot tier |
|---|---|---|---|---|---|
| 1 | Wretch | the weakest spawn: thralls, runts | 40 % | B1 | L0 |
| 2 | Rabble | fodder in packs, fresh goblin recruits | 60 % | B1 | L0 |
| 3 | Grunt | ordinary fighters and workers (the docs/08 baseline) | 100 % | B2 | L1 |
| 4 | Blooded | survived real fights | 125 % | B2 | L1 |
| 5 | Marked | named zone enemies, promising recruits | 150 % | B3 | L2 |
| 6 | Seasoned | dependable veterans of many runs | 185 % | B3 | L2 |
| 7 | Veteran | squad backbone, patrol leaders | 220 % | B4 | L3 |
| 8 | Elite | dangerous enemies, veteran followers | 260 % | B4 | L3 |
| 9 | Hardened | elite with a reputation | 310 % | B4 | L4 |
| 10 | Champion | zone bosses | 400 % | B5 | L4 |
| 11 | Warlord | stratum bosses, warband leaders | 520 % | B6 | L5 |
| 12 | Overlord | rulers of large settlements (docs/05 V2) | 680 % | B6 | L5 |
| 13 | Dread | depth-end bosses (planning required) | 900 % | B7 | L6 |
| 14 | Ancient | legendary beings of a whole depth band | 1 200 % | B7 | L6 |
| 15 | Mythic | the single strongest beings in the world | 1 600 % | B7 | L7 |

All multipliers except Grunt (100 %) are `PLACEHOLDER`; the curve grows
about ×1.25–1.35 per rank.

- **Stats:** `stat = base(level) × multiplier(rank) × (100 % + Σ mark bonuses)`,
  integer percent, floor (DR-0003). The combat stat model itself is part of
  the run-system phase; ranks scale whatever stats it defines.
- **Role weighting (OQ-6):** rank counts for both production and combat,
  but each role weighs the two differently. Every role carries a rank weight
  per domain (`data/economy.json`, per role):

  `effective multiplier = 100 % + (multiplier(rank) − 100 %) × weight(role, domain)`

  | Role | Production weight | Combat weight | Elite (260 %) gives |
  |---|---|---|---|
  | gatherer, miner (workers) | 20 % `PLACEHOLDER` | 50 % `PLACEHOLDER` | output 132 %, combat 180 % |
  | warrior (combat role, future) | 0 % `PLACEHOLDER` | 100 % | output —, combat 260 % |

  docs/08 pacing assumes Grunt workers (100 %), so its targets are unchanged;
  higher-ranked workers speed it up modestly. A work-trickle promotion
  (OQ-7) changes a worker's output mid-absence, so offline catch-up must
  re-segment at promotion ticks — the same technique as level-ups and
  capacity bonuses (docs/09), keeping catch-up exact (H2).
- **Badge:** a frame around the portrait whose **shape and colour** both
  change per rank (shape for colour-blind readability).

### Spawn rank

Rolled once, from the seeded RNG (H1), when the character first exists. The
odds depend on the character's **species** and how it appears (recruit,
conquest, rescue, alliance, enemy spawn) — the tables live in
[docs/13 Species & Factions](13-species-factions.md). Fixed rules here:

- The **hero** starts at **Grunt** at the first founding.
- **Earned followers** (docs/04) spawn at Marked or higher.
- Enemy spawn ranks also scale with depth (docs/05: deeper = harder).

### Promotion (slow by design)

A character holds a **renown** pool (whole points, never reset by promotion).
At run end, if renown ≥ the threshold of the next rank, the character is
promoted one rank (at most one per run). Renown from town work (OQ-7)
promotes at the tick the threshold is crossed — online or during offline
catch-up.

| Promotion to | Renown threshold (cumulative) | Target pace for a squad goblin |
|---|---|---|
| Rabble | 10 | ~1 successful run |
| Grunt | 30 | ~3 runs |
| Blooded | 80 | ~7 runs |
| Marked | 150 | ~12 runs |
| Seasoned | 260 | ~20 runs |
| Veteran | 380 | ~27 runs |
| Elite | 500 | ~35 runs |
| Hardened | 800 | ~50 runs |
| Champion | 1 500 | ~90 runs |
| Warlord | 4 000 | rare: long-lived followers and the hero |
| Overlord | 6 500 | the cap for every player character except the hero |
| Dread | 10 000 | hero only |
| Ancient | 15 000 | hero only |
| Mythic | 25 000 | hero only — the longest road in the game |

All thresholds `PLACEHOLDER`. Pace per rank stays close to revision 1 for
Grunt, Marked, Elite and Champion; the new ranks add milestones between them.

Renown sources (`PLACEHOLDER`):

| Event | Renown to each surviving participant |
|---|---|
| Run ends in success | +10 |
| Run ends partial | +3 |
| Defeat of an enemy at the character's rank or higher | +2 × 2^(enemy rank − own rank), at most +64 |
| Character is scarred (earned follower) | +0 for that run |
| Town work (OQ-7) | +1 per hour worked `PLACEHOLDER`, per goblin, also offline |

The cost of a climb is built in rather than added: lower ranks have lower
stats, so a Rabble survives fewer runs, and every rank needs more renown
than the last. No extra penalty rule is needed.

### Marks: why the long road ends stronger

Each promotion grants exactly one **mark**, drawn (seeded RNG) from the mark
pool of the rank being entered (`data/marks.json`, run-system phase). A mark
is a permanent trait: a stat bonus **plus** one distinct effect (e.g. "fights
on for 3 ticks at zero health", "+1 squad member protected"). A character
that spawned at its rank has **no** marks.

| Elite character (rank 8) | Promotions | Marks | Power vs. a born Elite (marks +5 % each `PLACEHOLDER`) |
|---|---|---|---|
| Spawned Elite | 0 | 0 | 100 % |
| Veteran → Elite | 1 | 1 | 105 % + 1 unique effect |
| Grunt → Elite | 5 | 5 | 125 % + 5 unique effects |
| Rabble → Elite | 6 | 6 | 130 % + 6 unique effects |
| Wretch → Elite | 7 | 7 | 135 % + 7 unique effects |

**How we find the right size for a mark (proposal):** the value of a mark
should match the expected cost of the step that earned it. Once combat
exists, a headless batch (`:headless`, golden seeds) simulates many squad
careers per spawn rank and measures, per step, the runs it took and the
survival probability. A step's cost = runs needed ÷ survival chance. A mark's
bonus is then tuned so that `power gain ÷ step cost` is similar on every
path; the table above is the starting guess. Until then the numbers stay
`PLACEHOLDER`, and the binding part is the structure: one mark per
promotion, none at spawn.

### Behaviour by rank (combat, docs/04)

| Tier | Behaviour added (cumulative) |
|---|---|
| B1 | acts in packs; flees when its pack is broken |
| B2 | follows stance rules (docs/04 baseline) |
| B3 | one signature ability on a cooldown |
| B4 | target priority (goes for the weakest or the hero); second ability |
| B5 | phase change at 50 % health |
| B6 | multiple phases; calls in Rabble reinforcements |
| B7 | zone-wide mechanic the plan must answer with a standing order |

Behaviours are deterministic stance rules evaluated in the docs/04 order —
no randomness beyond the seeded RNG.

### Loot and rewards

- Loot tier L0–L7 sets the loot table an enemy draws from (dungeon data).
- Defeating a Champion (rank 10) or higher is the trigger for an earned follower
  (docs/04 "boss-clear" reward, OQ-2).
- Carried loot is still only safe on success (docs/04 R3).

### Return report (docs/11)

New `SimEvent` types, each with a timeline row text (docs/11 §Timeline
requires one before shipping):

| Event | Row text |
|---|---|
| `CharacterPromoted` | `<name> rose to <rank> (mark: <mark>)` |
| `NotableDefeated` (enemy rank ≥ Elite, rank 8) | `an <rank> was defeated: <enemy>` |
| `CharacterFallen` | `<name> (<rank>, <n> marks) fell` |

Headline part: `1 promotion` / `2 Elites defeated`. Runs pause while the
player is offline (docs/03), so defeats and falls appear after live runs;
promotions from the town-work trickle (OQ-7) can appear in any return
report.

### Data and determinism

- `data/ranks.json`: the ladder table (multipliers, thresholds, behaviour
  and loot tiers, badge ids). `data/marks.json`: mark pools per rank.
- Rank, renown and marks are part of each character's saved state (save
  format bump when characters land in the sim).
- Spawn rolls and mark draws use the sim's seeded RNG; no floats (H1).

### Edge cases

- **Offline:** runs are paused, but working goblins keep earning the work
  trickle and can be promoted during catch-up (`CharacterPromoted` rows in
  the return report).
- **Wipe:** squad goblins are lost with their rank and marks (docs/04 R4);
  the hero keeps rank and marks forever; earned followers are scarred and
  keep theirs; ordinary followers die with theirs (docs/04 R2).
- **Max rank:** Overlord for goblins, followers and all other player
  characters, Mythic for the hero (OQ-8); renown keeps accruing past the
  cap, nothing further happens.
- **Enough renown for two ranks in one run:** promoted once; the next
  promotion happens at the next run end.
- **Mark pool exhausted:** a character never draws the same mark twice; if a
  pool is empty, it draws from the pool one rank lower.

## Open questions

Revision 1's OQ-1–OQ-7 stay resolved as recorded there (every character
ranked individually, "earned follower", enemies climb, names, role
weighting, renown trickle from work). New:

- **OQ-8 (caps on the 15-rank ladder):** RESOLVED 2026-12-12 — player
  characters cap at **Overlord** (rank 12); the **hero** can reach **Mythic**
  (rank 15). Dread, Ancient and Mythic enemies always outrank the squad.
- **OQ-9 (rank names):** RESOLVED 2026-12-12 — all 15 kept.
- **Phase:** unchanged — implementation waits for the run-system sim.

## Changelog

- 2026-12-13 — docs/27: behaviour tiers set combat breaking points (B1 60 … B6 10, B7 never); in runs the B1 "flees when its pack is broken" rule is replaced by those breaking points.
- 2026-12-13 — docs/26: promotions now draw a mark from `data/marks.json` (v1 pool: Tough, Fierce, Quick); kill renown goes to the unit landing the killing blow (docs/26 OQ-8).
- 2026-12-12 — **Approved** (OQ-8, OQ-9 resolved); revision 1 archived.
  User plans further refinements in a later revision.
- 2026-12-12 — OQ-9 resolved: the 15 names kept.
- 2026-12-12 — OQ-8 resolved: Overlord cap, hero to Mythic.
- 2026-12-12 — Revision 2 draft: 15 named ranks (Wretch → Mythic), spawn odds
  move to docs/13 (per species), mark value halved to +5 %, caps remapped
  (OQ-8), names (OQ-9). Revision 1 stays in force until approval.
- 2026-12-12 — **Approved** by the user (OQ-1–OQ-7 resolved); additions to
  follow in a later revision.
- 2026-12-12 — OQ-7 resolved: slow renown trickle from town work, also
  offline (catch-up re-segments at promotion ticks).
- 2026-12-12 — OQ-6 resolved: rank affects production and combat, weighted
  per role (workers get less combat gain than warriors).
- 2026-12-12 — OQ-5 resolved: draft rank names kept.
- 2026-12-12 — OQ-4 resolved: Warlord cap, hero alone can reach Dread.
- 2026-12-12 — OQ-3 resolved: enemies can climb too (details with the run system).
- 2026-12-12 — OQ-2 resolved: "earned follower" replaces "high-rank follower".
- 2026-12-12 — OQ-1 resolved: every goblin has an individual rank; OQ-6
  (rank in town work) and OQ-7 (renown outside runs) opened.
- 2026-12-12 — Initial draft: seven-rank ladder for all characters, spawn
  rank, slow renown promotion, one mark per promotion (long road ends
  stronger), behaviour/loot tiers, return-report events; OQ-1–OQ-5 opened.
