---
title: Endgame — Spending the Hoard and the Horde
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Endgame — Spending the Hoard and the Horde

## Summary

A town that reaches the member cap (docs/24) keeps growing two overflow
pools: the **hoard** (material points) and the **horde** (spare members,
counted per species). This doc decides what they buy. The hoard buys
**boons**, permanent tribe-wide upgrades that survive wipes and make every
later founding faster. The horde **guards the warren** (defence) while the
town stands, becomes **fodder troops** on runs, and follows the hero as a
small **vanguard** into the next founding. When a town ends, a voluntary
migration carries the whole hoard and horde forward. A failed run's wipe
carries only part of them.

## Links

- Depends on: [Balance Pass — Town Size, Hoard and Horde](24-balance-pass.md)
  (cap, horde, hoard) · [Core Game Loop](02-core-loop.md) (founding-wipe
  cycle; the migration bonus formula left open there)
- Related: [Run System](04-run-system.md) (squad, wipe ladder) ·
  [World Environment](05-world-environment.md) (migration up/stay/down) ·
  [Personnel](16-personnel.md) (wipe scatter, 50 % off-screen death) ·
  [Buildings](09-buildings-construction.md) (defence) ·
  [Economy Balance](08-economy-balance.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Town at the cap, stores full | hoard grows (docs/24) | hoard counter rises on the town panel |
| Buys a boon level | hoard − cost; boon level + 1 (tribe layer) | boon row shows the new level and the next cost; the effect applies at once |
| Horde grows | defence + 1 per 10 horde | defence on the town panel rises |
| Launches a run (later, run system) | up to F horde members join as fodder | run view shows fodder units; dead fodder leaves the horde |
| Migrates (later, world/migration) | whole hoard and horde carried to the new founding | new town starts with a vanguard and a supply cache |
| Wiped by a failed run (later) | half the hoard, and every horde member that survives a 50 % roll, carried forward | wipe report lists what survived |

## Design

### 1. Two layers: town pools and tribe boons

| Thing | Layer | Lost on a wipe? |
|---|---|---|
| Hoard (unspent points) | town | partly (§5) |
| Horde (counts per species) | town | partly (§5) |
| Boon levels | **tribe (meta)**, like role knowledge (docs/02 L1) | never |

Spending the hoard on boons is the way to make it safe. The player can
spend it during play, or carry it forward unspent through a migration.

### 2. Boons — what the hoard buys

A boon is a permanent upgrade ladder. Each level is bought with hoard
points and works in every town from then on, the current one included.
There is no level cap; the cost doubles per level.

`cost(L) = base × 2^(L − 1)`, base = 40,000 points `PLACEHOLDER`
(about one hour of a capped town's overflow, docs/24 §Implementation results).

| Boon | Effect per level `PLACEHOLDER` | Limit |
|---|---|---|
| **Industry** | +5 % output of every producing role (wood, stone, food) | none |
| **Storehouses** | +10 % storage cap of every resource | none |
| **Masonry** | +5 % build and maintenance speed | none |
| **Renown** | −5 % joining waits below the cap (wanderers, births, hall-recruit time), multiplying after the size factor | waits never fall below 50 % |

| Level | Cost (points) | Total spent |
|---|---|---|
| 1 | 40,000 | 40,000 |
| 2 | 80,000 | 120,000 |
| 3 | 160,000 | 280,000 |
| 5 | 640,000 | 1,240,000 |
| 10 | 20,480,000 | 40,920,000 |

- Boon bonuses add up with the other percent bonuses (species, rank,
  housing) and use the same once-only rounding (docs/23). They change
  per-tick rates, so a purchase is a command and catch-up stays exact.
- Industry and Storehouses raise overflow too. That feedback is
  deliberate: each boon makes the next one a little cheaper in hours.
- Boons are the "progress at the cap" the user asked for (docs/24 OQ-5).
  They are also the acceleration that docs/02 wants: every later founding
  climbs the ladder faster.

### 3. The horde guards the warren

- While the town stands, every 10 horde members `PLACEHOLDER` (all
  species together) add **+1 defence**, on top of buildings (docs/09).
  Orcs count ×2 and trolls ×4 `PLACEHOLDER`.
- Defence has no effect yet (raids come later, docs/09). The number gives
  the capped town something visible that keeps growing.
- The horde still costs nothing per tick (no eating, docs/24).

### 4. Fodder troops on runs (with the run system)

- A run may take up to **F = 10** `PLACEHOLDER` horde members as
  **fodder**. They use fixed, low, rank-1 statistics for their species,
  carry no gear, gain no XP, and are counted rather than named.
- Fodder that dies leaves the horde. Survivors return to it. On a
  successful run, fallen fodder drops nothing (they carry nothing).
- Combat rules for fodder (target priority, whether stances apply) belong
  to the run-system design doc. This doc only fixes that the horde is the
  consumable pool.

### 5. When a town ends

| Ending | Hoard carried | Horde carried |
|---|---|---|
| **Migration** (voluntary, docs/05 up/stay/down) | 100 % | 100 % |
| **Wipe** (failed run, docs/04) | 50 % `PLACEHOLDER` (rounded down) | each member survives a seeded 50 % roll, the same roll as docs/16 off-screen deaths |

This fills in docs/02's open "migration bonus formula": migration banks
the whole hoard and horde, while a wipe costs half.

### 6. Head start in the next founding

The carried pools are spent automatically at the founding, before the
first tick:

- **Supply cache:** the carried hoard fills the new town's stores at
  1 point per unit `PLACEHOLDER` (food, then wood, then stone, in table
  order), up to the starting caps (food 800, wood 900, stone 600, plus
  Storehouses). Any hoard left over stays as the new town's hoard.
- **Vanguard:** up to **V = 5** `PLACEHOLDER` horde members arrive with
  the hero as rank-1 members (goblins first, then orcs, then trolls, the
  last two only once a home of their species stands). They arrive homeless
  and dig (docs/09 OQ-10). The rest of the horde stays as the new town's
  horde.
- docs/24 says the horde never flows back into a town. The vanguard is the
  one deliberate exception, and it is capped at V so the early game still
  counts.
- Scattered members (docs/16) are separate from the horde and keep their
  own rules: they return first, into free slots.

### Data and save

- `data/economy.json`: `boons` block (base cost, per-level effects and
  limits, horde defence per 10 with species weights, fodder F, vanguard
  V, wipe hoard share, wipe horde survival).
- **Save v12:** state gains `boons` (boon id → level). It is tribe-layer
  data, so a future wipe or migration keeps it. Older saves load with no
  boons.
- Carrying pools across a wipe or migration (§5, §6) needs the founding
  reset, which does not exist in the sim yet (see the phasing below).

### Phasing (what can be built when)

| Step | Content | Needs |
|---|---|---|
| A (now) | boons bought with the hoard (§2), horde defence (§3), town panel boon rows, save v12 | nothing new |
| B | migration in its *stay* form (re-found in the same stratum): town reset, carry (§5), head start (§6) | a founding-reset command; no world generation (OQ-8) |
| C | fodder on runs (§4); the wipe carry (§5) | the run system |

### Edge cases

- **Offline:** buying is a command, so nothing changes during an absence.
  Horde defence is derived from the horde. Catch-up stays exact.
- **Hoard too small for a boon:** the button is disabled and shows the
  cost.
- **Below the cap:** boons stay active; the hoard stops growing but keeps
  what it has.
- **Renown at its limit:** at −50 % (level 10) the button is disabled
  (OQ-2).
- **Very large numbers:** the hoard is a Q32.32 value (docs/24) and holds
  up to about 2.1 billion points. It stops growing there instead of
  overflowing, so level 16 (cost 1.3 billion) is the highest level a boon
  can reach. That is about 33,000 hours at the cap, so the limit only
  guards against arithmetic overflow.
- **Migration with an empty horde:** no vanguard; the hero founds alone,
  as today.

## Open questions

Resolved 2026-12-13 (user): OQ-1 boon levels are tribe-wide and survive
every wipe and migration; OQ-2 Industry, Storehouses, Masonry and Renown
as in §2, Renown disabled at its 50 % limit; OQ-3 40,000 × 2^(L−1), no
level cap beyond the hoard's own limit; OQ-4 +1 defence per 10 horde,
orcs ×2, trolls ×4; OQ-5 up to 10 fodder per run, details in the
run-system doc; OQ-6 migration carries 100 %, a wipe 50 % of the hoard
and a 50 % survival roll per horde member; OQ-7 supply cache up to the
starting caps plus a vanguard of up to 5; OQ-8 step A now, step B next.

## Implementation notes (step A, 2026-12-13)

1. Boon percents multiply with the other bonuses (rank, housing,
   maintenance, species) inside the one truncation, like those bonuses
   already do; §2's "add up" means "stack".
2. Masonry scales each member's build progress and each maintained
   building's buff (and so the defence and storage bonuses that buff
   raises).
3. Renown applies when a countdown starts below the cap; a wait started
   at the cap (horde growth) is not shortened.
4. Storehouses scale the whole cap (base plus building bonuses),
   truncated once.
5. The CLI gains `--buy-boon id` and prints a `horde … hoard … boons …`
   line once any of them exist; the report has a row per boon bought.

## Step B — "stay" migration (approved 2026-12-13)

User, 2026-12-13: step B is the **stay** form of migration (docs/05):
the tribe gives up its town and re-founds in the same stratum. Moving
**up** a stratum will need extra conditions on top of this; those come
with world generation, in a later doc.

Approved by the user 2026-12-13 (with the step A notes 1–5):

- **B-1 (town members):** a migration kills no one (docs/16's 50 % roll
  is for wipes). Every member scatters and comes back first, into free
  home slots of the new town, keeping rank and class.
- **B-2 (what resets):** buildings, stores, roles and their levels, tier,
  deserters and countdowns reset. The hero keeps class, rank, renown and
  marks. Boons stay; the event log and the game clock carry on.
- **B-3 (when):** from town tier 5, with a confirmation.
- **B-4 (scope):** step B also builds docs/16's scattered pool, so a wipe
  can use it later.

Implementation notes (step B, 2026-12-13):

1. `Migrate` is a command; the tier it needs is data
   (`economy.json boons.migrationMinTier`, 5). The town panel's
   "Migrate (stay in this stratum)…" button needs a second click to
   confirm.
2. Scattered members return through the town-wide wanderer queue of
   their species (same wait, docs/24), before any new wanderer, oldest
   scatter first; they keep their ids, so the roster stays in id order.
   At the member cap they wait in the pool and do not join the horde.
3. Scattered members keep alignment and renown; their job, home and
   war-boss are cleared and they come back fed.
4. Role XP and levels reset with the town (role knowledge, docs/02 L1,
   is not in the sim yet).
5. The supply cache fills whole units only. The vanguard rolls name and
   classes like a wanderer but is rank 1. Orcs and trolls in the horde
   wait, because no home of theirs stands at a founding.
6. New event `TownMigrated` (scattered, cache units, vanguard); vanguard
   and returning members join with the routes `vanguard` and `return`.
   CLI: `--migrate`. Save v13 (`scattered`).

## Changelog

- 2026-12-13 — Step B implementation notes 1–6 approved (user).
- 2026-12-13 — Step A notes 1–5 and B-1–B-4 approved (user); step B
  implemented (save v13); step B notes 1–6 await approval.
- 2026-12-13 — Step B scoped to the stay migration (user); moving up needs
  extra conditions, later. B-1–B-4 proposed.
- 2026-12-13 — OQ-1–OQ-8 resolved (user); approved; step A implemented
  (boons, horde defence, save v12); notes 1–5 await approval.
- 2026-12-13 — Initial draft: boons bought with the hoard, horde defence,
  fodder, migration/wipe carry, head start; OQ-1–OQ-8 opened.
