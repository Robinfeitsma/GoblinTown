---
title: Character Ranks
status: superseded
updated: 2026-12-12
placeholders: true
supersedes:
---

# Character Ranks

> **Superseded** on 2026-12-12 by [revision 2](../docs/12-character-ranks.md)
> (15 ranks, spawn odds per species). Its resolved OQ-1–OQ-7 still apply and
> are referenced from revision 2. Kept for history (never deleted).

## Summary

Every character — hero, followers, squad goblins and enemies — carries a
**rank** next to its level: a seven-step ladder from Rabble to Dread that
says what kind of threat or asset the character is, while the level says how
experienced it is. A character's rank is set when it spawns and can rise
very slowly by earning **renown** in runs. Each promotion also grants a
**mark**: a unique, permanent trait. A character that climbed to a rank
therefore carries more marks than one that spawned there, so the long, risky
road ends stronger and more distinct than the short one. Rank also changes
combat behaviour, loot, rewards and what the return report tells the player.

## Links

- Depends on: [Run System](../docs/04-run-system.md) (squad, followers, outcome
  ladder, combat resolution), [Core Loop](../docs/02-core-loop.md) (what persists
  through a wipe), [Game Concept](../docs/00-game-concept.md) (glossary)
- Related: [Return Report](../docs/11-return-report.md) (new event rows),
  [Economy Balance](../docs/08-economy-balance.md) (scale chain style),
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
| 1 | Rabble | fodder in packs, fresh recruits | 50 % `PLACEHOLDER` | B1 | L0 |
| 2 | Grunt | ordinary enemies and goblins | 100 % | B2 | L1 |
| 3 | Marked | named zone enemies, promising goblins | 150 % `PLACEHOLDER` | B3 | L2 |
| 4 | Elite | dangerous enemies, veteran followers | 250 % `PLACEHOLDER` | B4 | L3 |
| 5 | Champion | zone bosses | 400 % `PLACEHOLDER` | B5 | L4 |
| 6 | Warlord | stratum bosses | 650 % `PLACEHOLDER` | B6 | L5 |
| 7 | Dread | depth-end bosses (planning required) | 1 000 % `PLACEHOLDER` | B7 | L6 |

- **Stats:** `stat = base(level) × multiplier(rank) × (100 % + Σ mark bonuses)`,
  integer percent, floor (DR-0003). The combat stat model itself is part of
  the run-system phase; ranks scale whatever stats it defines.
- **Role weighting (OQ-6):** rank counts for both production and combat,
  but each role weighs the two differently. Every role carries a rank weight
  per domain (`data/economy.json`, per role):

  `effective multiplier = 100 % + (multiplier(rank) − 100 %) × weight(role, domain)`

  | Role | Production weight | Combat weight | Elite (250 %) gives |
  |---|---|---|---|
  | gatherer, miner (workers) | 20 % `PLACEHOLDER` | 50 % `PLACEHOLDER` | output 130 %, combat 175 % |
  | warrior (combat role, future) | 0 % `PLACEHOLDER` | 100 % | output —, combat 250 % |

  docs/08 pacing assumes Grunt workers (100 %), so its targets are unchanged;
  higher-ranked workers speed it up modestly. A work-trickle promotion
  (OQ-7) changes a worker's output mid-absence, so offline catch-up must
  re-segment at promotion ticks — the same technique as level-ups and
  capacity bonuses (docs/09), keeping catch-up exact (H2).
- **Badge:** a frame around the portrait whose **shape and colour** both
  change per rank (shape for colour-blind readability).

### Spawn rank

Rolled once, from the seeded RNG (H1), when the character first exists.

| Source | Rabble | Grunt | Marked | Elite | Champion+ |
|---|---|---|---|---|---|
| Goblin recruit (town) | 60 % | 35 % | 5 % | — | — |
| Follower (ordinary) | — | 70 % | 25 % | 5 % | — |
| Earned follower (docs/04) | — | — | 60 % | 35 % | 5 % |
| Hero | — | fixed: Grunt at the first founding | — | — | — |
| Enemy | per zone table (dungeon data, run-system phase) | | | | |

All percentages `PLACEHOLDER`.

### Promotion (slow by design)

A character holds a **renown** pool (whole points, never reset by promotion).
At run end, if renown ≥ the threshold of the next rank, the character is
promoted one rank (at most one per run). Renown from town work (OQ-7)
promotes at the tick the threshold is crossed — online or during offline
catch-up.

| Promotion to | Renown threshold (cumulative) | Target pace for a squad goblin |
|---|---|---|
| Grunt | 30 `PLACEHOLDER` | ~3 successful runs |
| Marked | 150 `PLACEHOLDER` | ~12 runs |
| Elite | 500 `PLACEHOLDER` | ~35 runs |
| Champion | 1 500 `PLACEHOLDER` | ~90 runs |
| Warlord | 4 000 `PLACEHOLDER` | the cap for every player character except the hero |
| Dread | 10 000 `PLACEHOLDER` | **hero only** — the long endgame goal (OQ-4) |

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

| Elite character | Promotions | Marks | Power vs. a born Elite (marks +10 % each `PLACEHOLDER`) |
|---|---|---|---|
| Spawned Elite | 0 | 0 | 100 % |
| Marked → Elite | 1 | 1 | 110 % + 1 unique effect |
| Grunt → Elite | 2 | 2 | 120 % + 2 unique effects |
| Rabble → Elite | 3 | 3 | 130 % + 3 unique effects |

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

- Loot tier L0–L6 sets the loot table an enemy draws from (dungeon data).
- Defeating a Champion or higher is the trigger for an earned follower
  (docs/04 "boss-clear" reward, OQ-2).
- Carried loot is still only safe on success (docs/04 R3).

### Return report (docs/11)

New `SimEvent` types, each with a timeline row text (docs/11 §Timeline
requires one before shipping):

| Event | Row text |
|---|---|
| `CharacterPromoted` | `<name> rose to <rank> (mark: <mark>)` |
| `NotableDefeated` (enemy rank ≥ Elite) | `an <rank> was defeated: <enemy>` |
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
- **Max rank:** Warlord for goblins and followers, Dread for the hero
  (OQ-4); renown keeps accruing past the cap, nothing further happens.
- **Enough renown for two ranks in one run:** promoted once; the next
  promotion happens at the next run end.
- **Mark pool exhausted:** a character never draws the same mark twice; if a
  pool is empty, it draws from the pool one rank lower.

## Open questions

- **OQ-1 (role goblins vs. individuals):** RESOLVED 2026-12-12 — **every
  goblin is an individual with its own rank**, town workers included.
  Consequences: the glossary's "units are interchangeable within a role"
  (docs/00) must change, and the town layer stops being a pure pool —
  per-goblin state in the sim and the save (its own design step, with the
  recruitment/personnel phase). Opens OQ-6 and OQ-7.
- **OQ-2 ("high-rank follower"):** RESOLVED 2026-12-12 — renamed to
  **earned follower** in docs/00 (glossary), docs/02, docs/04, docs/05 and
  data/README; "rank" now only means this ladder.
- **OQ-3 (enemy promotion):** RESOLVED 2026-12-12 — **yes in principle**:
  enemies can earn renown (e.g. by wiping a squad), be promoted with a mark,
  and return in later runs. Which enemies persist, how they return and any
  limits are designed in the run-system phase.
- **OQ-4 (top of the ladder):** RESOLVED 2026-12-12 — player characters
  cap at **Warlord**, except the **hero**, who can reach **Dread** as a long
  endgame goal (the hero never resets, so it walks the longest road).
- **OQ-5 (rank names):** RESOLVED 2026-12-12 — kept: Rabble, Grunt, Marked,
  Elite, Champion, Warlord, Dread.
- **OQ-6 (rank in town work):** RESOLVED 2026-12-12 — rank affects
  **production and combat**, weighted per role: a worker gains less combat
  power from its rank than a warrior would (§Role weighting). Needs a
  docs/08 balance row for the production weights when implemented.
- **OQ-7 (renown outside runs):** RESOLVED 2026-12-12 — a **slow trickle
  from town work** (+1 renown per hour worked, `PLACEHOLDER`), also offline;
  runs stay the fast road.
- **Phase:** nothing here can be implemented before the run-system sim
  (combat, enemies, squad) exists; this doc fixes the structure so that phase
  builds it in from the start.

## Changelog

- 2026-12-12 — **Superseded** by revision 2; moved to `archive/`.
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
