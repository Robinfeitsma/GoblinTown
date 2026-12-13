---
title: Town Tier Content
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Town Tier Content

## Summary

The hall ladder is the town tier ladder (docs/09 OQ-7): hero's burrow
(tier 0) → goblin hall (1) → chieftain's hall (2) → warlord's keep (3) →
overlord's citadel (4) → dread throne (5). Today only tiers 0–1 exist.
This doc fills tiers 2–5: what each hall step costs and needs, and which
further steps of the existing ladders (homes, workplaces, storage) each
tier unlocks. Gating becomes "town tier N + named buildings" instead of
a single `requires`. Buildings whose effect needs systems that don't
exist yet (warriors, healers, light, raids) are listed but held back
(OQ-3). All numbers are `PLACEHOLDER`.

## Links

- Depends on: [Buildings & Construction](09-buildings-construction.md)
  (catalogue, ladders, hall ladder, progress cost = cost × 10),
  [Economy & Balance](08-economy-balance.md) (caps, rates, P1–P4),
  [Housing](19-housing.md) (rank demand: house, mansion)
- Related: [Core Loop](02-core-loop.md) (tiers unlock roles, L1 role
  knowledge), [Construction Screen](18-construction-screen.md) (locked
  reasons), [Morale](20-morale.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Opens the Build tab | — | buildings of a higher tier are greyed with "needs town tier 2" (or the missing building) |
| Upgrades the hall to the next step | cost paid, hall becomes a site | on completion the town tier rises; new steps unlock; `BuildingUpgraded` and "Town tier 2 reached" in the report |
| Upgrades a hovel to a house | house built | Veterans–Hardened move in by themselves (docs/19) and stop losing loyalty and output |
| Upgrades a workplace or store to step 3 | more slots / capacity | workers strip and caps grow |

## Design

### Gating rule

- Each building step gets a **minimum town tier** (`tier`, default 0)
  and a list of **required buildings** (`requires`, each: a completed
  building of that type or a higher step of its ladder).
- A step can be built or upgraded to only when the town tier ≥ its tier
  and every requirement stands. The sim's refusal names the first thing
  missing ("needs town tier 2", "needs a completed house").
- The town tier is the highest `grantsTier` of a complete building (as
  today). If the hall is lost the tier drops, but buildings already
  standing keep working (OQ-5).

### The hall ladder (tiers 2–5, `PLACEHOLDER`)

| Step | Building | Tier | Cost | Progress cost | Also needs |
|---|---|---|---|---|---|
| 1 | hero's burrow | 0 | free (basic) | 3,600 | — |
| 2 | goblin hall | 1 | 450 wood + 300 stone | 7,500 | — (as today) |
| 3 | chieftain's hall | 2 | 1,200 wood + 800 stone | 20,000 | a house, a wood shed, a stone yard |
| 4 | warlord's keep | 3 | 2,000 wood + 1,400 stone | 34,000 | a lumber camp, a deep quarry, a builder's yard |
| 5 | overlord's citadel | 4 | 3,500 wood + 2,500 stone | 60,000 | a mansion, a masons' guild |
| 6 | dread throne | 5 | 6,000 wood + 4,500 stone | 105,000 | two mansions (OQ-6) |

- Costs fit the caps reachable at the tier before: several storage
  buildings stack their bonuses, so the player builds extra sheds or
  stores to hold a hall's price.
- Every hall step houses the hero only and recruits (goblin hall and up).

### Unlocks per tier (`PLACEHOLDER`)

Existing steps keep their tier-0 status (the approved first set).

| Tier | Unlocks | Cost | Progress cost | Effect |
|---|---|---|---|---|
| 1 | **house** (housing 3) | 400 wood + 200 stone | 6,000 | 4 residents, suits up to Hardened, +5 % output at demand |
| 2 | **lumber camp** (gatherer 3) | 900 wood + 300 stone | 12,000 | 6 gatherer slots |
| 2 | **deep quarry** (miner 3) | 900 wood + 300 stone | 12,000 | 6 miner slots |
| 2 | **lumber store** (wood storage 3) | 600 wood + 200 stone | 8,000 | wood +1,200 |
| 2 | **stone vault** (stone storage 3) | 600 wood + 300 stone | 9,000 | stone +800 |
| 2 | **granary** (food storage 3) | 600 wood + 200 stone | 8,000 | food +800 |
| 3 | **masons' guild** (builder 3) | 800 wood + 800 stone | 16,000 | 6 builder slots |
| 3 | **mansion** (housing 4) | 1,200 wood + 1,000 stone | 22,000 | 6 residents, suits every rank, +10 % output at demand |
| 4–5 | nothing new from the existing ladders | — | — | the higher tiers gate the held-back buildings (OQ-3) and later content |

Progress cost follows the docs/09 rule (cost in units × 10).

### Pacing targets (proposal, OQ-4)

| Reach | Target (active + idle) | Reasoning |
|---|---|---|
| tier 1 | 15–25 min | docs/08 P4 (as today, ≈ 25 min measured) |
| tier 2 | ~2 h | one evening |
| tier 3 | ~8 h | an overnight |
| tier 4 | ~1 day | |
| tier 5 | ~3 days | the long goal of one founding |

These guide the numbers above; a headless pacing check (one sensible
build order from the CLI) is part of the implementation, as for tier 1.

### Data

- `data/buildings.json`: new steps; `tier` (int, default 0) and
  `requires` as a **list** on any step (today a single id: migrated to a
  one-element list). No save change.

### Edge cases

- **Offline:** nothing new; upgrades complete in catch-up as today.
- **Hall upgrading:** the tier stays at the current step until the
  upgrade completes (a site keeps working at its step, docs/09).
- **A requirement is upgraded away** (house → mansion): a higher step of
  the same ladder still counts.
- **Unique:** the hall ladder stays one per town.

### Implementation notes (approved 2026-12-12)

Landed 2026-12-12 with the numbers above. Choices the doc did not fix:

1. **Hall step tiers:** each hall step needs the tier of the step before
   it (chieftain's hall: tier 1, …, dread throne: tier 4).
2. **Refusal order:** the tier first, then each requirement in table
   order; "needs 2 completed mansion" when a type is listed twice.
3. **`requires` in data:** a single id still loads as a one-item list.
4. **Pacing measured (throwaway greedy bot, one build order, seed
   20260211):** tier 1 at 62 min, tier 2 at 95 min, tier 3 at 2 h 34,
   tier 4 at 3 h 52, tier 5 at 4 h 53. Tier 2 meets OQ-4; tiers 3–5 are
   far faster than 8 h / 1 day / 3 days. The cause is that population and
   workplaces are unbounded (free burrows, any number of gathering
   spots), so income grows with the town. **User choice (a):** numbers
   stay; pacing is fixed later in a balance pass that also bounds
   population and workplaces.

## Open questions

All resolved 2026-12-12 per the proposals (user):

- **OQ-1 (gating):** tier + list of required buildings.
- **OQ-2 (house):** unlocks at tier 1.
- **OQ-3 (held-back buildings):** warrior, healer, mystic and hauler
  workplaces, light, lookout/watchtower, stone wall and binder buildings
  stay out of the data until their systems exist; tiers assigned then.
- **OQ-4 (pacing):** tier 2 ≈ 2 h, 3 ≈ 8 h, 4 ≈ 1 day, 5 ≈ 3 days.
- **OQ-5 (losing the hall):** standing buildings keep working; only new
  builds and upgrades need the tier.
- **OQ-6 (dread throne):** two mansions as its extra need.
- **OQ-7 (role unlocks):** set with the run system.
- **OQ-8 (new resources):** none; wood, stone and food.

## Changelog

- 2026-12-13 — OQ-4 pacing targets replaced by docs/24 §2 (tier 1 ≈ 1 h … tier 5 ≈ 6–8 h); hall-recruit time slowed by town size, recruits at the cap join the horde (docs/24, approved).
- 2026-12-12 — Initial draft.
- 2026-12-12 — OQ-1–8 resolved per proposals; approved by the user.
- 2026-12-12 — Implemented; notes 1–4 await approval (pacing choice open).
- 2026-12-12 — Notes 1–4 approved; pacing fix (a): later balance pass.
