---
title: Orcs, Trolls & Run Follower Limit
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Orcs, Trolls & Run Follower Limit

## Summary

Today only goblins join the tribe. This doc lets **orcs and trolls**
join too. There is no special recruitment building: each species has its
**own kind of home**. A free slot in an orc or troll home draws a
wandering orc or troll, the way a free burrow draws a goblin, and the
hall can recruit either species once one of their homes stands, at ×3 or
×8 a goblin's cost (docs/13). Orcs and trolls work with **production
bonuses** that fit their stats and nature, and they live only in homes
of their own species. The doc also renames docs/17's leader groups (a
**war-boss** and its **warband**), so "follower" means only the hero's
run retinue, and it fixes that retinue's size by hero rank. Bounding the
town's size is left to the balance pass (diminishing returns on births
and wanderers). All numbers are `PLACEHOLDER`, open to change once real
play is possible.

## Links

- Depends on: [Species & Factions](13-species-factions.md) (join routes,
  ×3/×8 cost, roles per species, spawn odds),
  [Personnel](16-personnel.md) (wanderers, hall recruitment, homeless
  recruits), [Housing](19-housing.md) (rank demand, moves),
  [Buildings & Construction](09-buildings-construction.md) (housing
  ladder, basic buildings), [Town Tiers](22-town-tiers.md) (gating)
- Related: [Allegiance](17-allegiance.md) (rename below),
  [Morale](20-morale.md) (orc/troll eating), [Classes](14-classes.md),
  [Run System](04-run-system.md) (followers R2),
  [Construction Screen](18-construction-screen.md),
  [Return Report](11-return-report.md)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Builds an orc den (tier 2) or troll cave (tier 3) | a home that only that species lives in stands | Build tab shows it; its free slots wait for a wanderer |
| Leaves an orc/troll home slot free | after the wait a wandering orc/troll joins (seeded rank roll) | `MemberJoined` "Urzul the orc joined (drawn by a free home)" |
| Picks Recruit → Orc/Troll at the hall | food paid up front; after the recruit time the member joins | species choice on the hall's Recruit button with countdown; `MemberJoined` "(recruited at the hall)" |
| Assigns an orc to the miners | it mines with its species bonus | workers strip / personnel details show "+20 % (orc)" |
| Plans a run (run system) | at most N followers can be picked | follower picker shows "2 / 3" |

## Design

### 1. Species homes

Two new housing ladders, beside the common one (burrow → … → mansion).
Only their own species lives in them, and orcs and trolls live nowhere
else: common homes house goblins only (§3).

| Ladder | Step | Home | Tier | Cost | Progress cost | Residents | Satisfies ranks up to | Output bonus at demand |
|---|---|---|---|---|---|---|---|---|
| orc | 1 | **orc den** | 2 | 300 wood + 100 stone | 4,000 | 2 orcs | Seasoned (6) | — |
| orc | 2 | **orc longhouse** | 3 | 900 wood + 500 stone | 14,000 | 5 orcs | Hardened (9) | +5 % |
| orc | 3 | **war lodge** | 4 | 1,800 wood + 1,200 stone | 30,000 | 8 orcs | all (15) | +10 % |
| troll | 1 | **troll cave** | 3 | 400 wood + 600 stone | 10,000 | 1 troll | Hardened (9) | — |
| troll | 2 | **troll lair** | 4 | 1,000 wood + 1,500 stone | 25,000 | 2 trolls | all (15) | +5 % |

- Not basic: they cost resources and need builders (docs/09). Gating by
  tier as docs/22 (troll cave also needs an orc den, OQ-A).
- Rank demand, moves and housing drift (docs/19) work as in common
  homes; members move only within the homes their species may use.
- Progress cost follows the docs/09 rule (cost in units × 10).

### 2. Joining

| Route | Goblin (today) | Orc | Troll |
|---|---|---|---|
| **Drawn by a free home** | free common slot, 3 min | free **orc** home slot, 9 min (×3) | free **troll** home slot, 24 min (×8) |
| **Hall recruitment** | 50 food, 1 min | 150 food, 3 min (×3) — needs a complete orc home | 400 food, 8 min (×8) — needs a complete troll home |
| Starting loyalty | +40…+60 drawn / +30…+50 hall | same bands | same bands |
| Spawn rank | docs/13 goblin odds | docs/13 orc odds | docs/13 troll odds |

- Common homes keep drawing goblins only; species homes draw only their
  species. Scattered members (docs/16 §Wipe) of any species come back
  through a free slot their species may use, before new wanderers.
- The hall still recruits **one at a time**, whatever the species.
- **Hall recruits may still arrive homeless** (docs/16 OQ-3 unchanged).
  A homeless orc or troll cannot dig a goblin burrow (§3): it stays
  homeless (docs/20 penalties apply) and takes the first slot that
  frees in its species' homes — before any wanderer — then moves up to
  a better one by docs/19's rules.
- **Class roll:** as a goblin's (calling → class, docs/14), but only
  among callings whose role the species can work (docs/13 OQ-3: orcs no
  gatherer; trolls no gatherer, miner or healer). The rare second class
  follows the same filter.
- **Names:** own lists per species (§Appendix, into `data/names.json`).
- Births stay goblins (docs/20). Conquest, rescue and alliance routes
  (docs/13) still wait for the run system and diplomacy.

### 3. Common homes are for goblins (user, 2026-12-13)

Orcs and trolls never live in common homes (burrow, hovel, house,
mansion), and goblins never live in species homes. This replaces the
approved "a troll takes 2 slots in a common home" rule (OQ-4), which no
longer applies. Every resident takes one slot.

### 4. Production bonuses by species

Bonuses follow docs/13's profiles: orcs are strong all-round, trolls are
very strong and tough but slow. Values multiply into a worker's output
with rank, housing and maintenance, with one truncation (as docs/19).

| Species | Role | Bonus `PLACEHOLDER` | Why |
|---|---|---|---|
| goblin | all | — | the baseline |
| orc | miner | +20 % | strength at the rock face |
| orc | builder | +10 % building and maintenance progress | strong, steady labour |
| orc | healer, mystic | −10 % | a warrior's nature, not a scholar's (from the run system on; no town effect yet) |
| troll | builder | +50 % building progress | carries stone and beams alone |
| troll | builder | −20 % maintenance strength | slow, clumsy at fine repair |
| troll | mystic | — | old cave rites (no town effect yet) |
| troll | hauler (future) | +100 % | when the role exists |

- Builder bonuses apply to the member's own speed on a site (helpers
  stay 50 % of that); maintenance strength scales the docs/09 buff.
- Warrior bonuses come from species base stats in combat (docs/13), not
  from this table.

### 5. Rename: war-boss and warband (docs/17)

"Follower" now means two things: the hero's run retinue (docs/04, a
glossary term since docs/00) and a member of a docs/17 leader group.
Per the user, the docs/17 group gets its own words:

| Old (docs/16, 17, 20, 21) | New |
|---|---|
| leader (a Veteran+ that others follow) | **war-boss** |
| its followers / leader group | its **warband** / a **warband member** |
| "deserted with 3 followers" (report) | "deserted with 3 of its warband" |

Rules do not change. Docs get a term-rename changelog line (as docs/12
OQ-2 did); UI and report texts change; code identifiers (`leaderId`)
and the save format stay as they are.

### 6. Follower limit for runs (hero rank)

| Rule | Value `PLACEHOLDER` |
|---|---|
| follower slots on a run | 1 at Marked (5), +1 per 2 hero ranks above: Veteran (7) 2, Hardened (9) 3, … Overlord (15) 6 |
| below Marked | 0 (the hero runs with its squad only) |
| earned followers | count against the same slots |
| followers at home | unlimited (they live in the hall) |

Recorded now for the run-system doc; nothing is implemented before the
run system exists.

### 7. Town size (later)

No hard limit in this doc (user, 2026-12-13). Intent for the balance
pass (docs/22 note 4): **diminishing returns by town size** — the wait
for wanderers and the time between births grow with the number of
members. docs/09 OQ-5 (no count limit on basic buildings) stays.

### Data and save

- `data/buildings.json`: the five species homes; `residents` gains a
  `species` field on homes (absent = common).
- `data/personnel.json`: `wanderer.attractSeconds` and `hallRecruit`
  per species (`joinMultiplier`); roles, work, build and maintenance
  bonuses per species.
- `data/names.json`: `orc` and `troll` lists.
- **Save v10:** the pending hall recruit gains a `species` (v9 → v10:
  goblin). Everything else is derived or already stored (`species`
  since save v6).

### Edge cases

- **Offline:** arrivals in species homes are computable ticks like
  burrow arrivals; catch-up splits there (H2, exact).
- **Same tick:** wanderers by building and slot, then the hall recruit
  (docs/16 note 6); `MemberJoined` events by member id.
- **Species home lost:** goblins would dig burrows (docs/09 OQ-10);
  orcs and trolls stay homeless until a slot of their species frees. Hall recruitment of that species is refused while no
  home of it stands; a recruit already on the way still arrives.
- **Zero food:** recruitment refused for lack of food (unchanged).
- **A role the species cannot work:** refused at the command boundary
  ("trolls cannot be miners"), docs/13.
- **Wipe:** species homes go with the town; scattered orcs and trolls
  return through free slots their species may use.

### Implementation notes (approved 2026-12-13)

Landed 2026-12-13 (save v10, 262 tests green). Choices the doc did not fix:

1. **Callings** (`PLACEHOLDER`, `data/classes.json`): orc — miner 25,
   builder 20, warrior 45, healer 5, mystic 5; troll — builder 30,
   warrior 55, hauler 10, mystic 5.
2. **Where a homeless orc or troll settles** (revised by the user
   2026-12-13): only in its own species' homes, building order; it never
   digs. It takes a slot the moment one opens (a home completes or
   upgrades, a resident deserts or moves up), before a wanderer.
3. **Recruit buttons:** the hall shows Recruit goblin / orc / troll with
   their cost; orc and troll stay greyed ("needs a complete orc home")
   until a home stands. CLI: `--recruit-species orc|troll`.
4. **Bonus math:** the species work bonus multiplies with rank, housing,
   hunting and maintenance with one truncation (exact big-integer
   arithmetic, no overflow). The build bonus also scales helping and
   digging. Maintenance: free builders in id order take buildings in
   creation order; that building's buff = base × (100 + species %),
   whole percent truncated (troll 10 % → 8 %, orc → 11 %). An orc's buff
   may pass the 25 % cap (27 %).
5. **Saves and events:** `MemberJoined` carries a species only for orcs
   and trolls, so goblin timelines and old saves stay byte-identical;
   save v10 only adds the optional `recruitSpecies`.
6. **Rename scope:** UI and report texts ("In the warband of …",
   "war-boss of 3", "deserted with 3 of its warband"); code keeps
   `leaderId` and the `MemberDeserted.followers` field.
7. **Healer, mystic and hauler bonuses** are in the data but do nothing
   yet (those roles have no town work).
8. **Not verified:** the Town tab's recruit buttons on a real display;
   no pacing check (orc homes need tier 2).

## Open questions

- **OQ-A (homes):** two ladders as above (orc den → longhouse → war
  lodge from tier 2; troll cave → lair from tier 3, needing an orc den)?
- **OQ-B (bonuses):** the species bonus table in §4?
- **OQ-C (rename):** war-boss + **warband** for the group (my wording
  for "the war-boss's followers"); code and save keep `leaderId`?
- **OQ-D (names):** the lists in the appendix?

Resolved 2026-12-13 (user): no recruitment building, own homes instead;
names drafted here; species bonuses by stats and nature; troll 2 slots
(superseded 2026-12-13: orcs and trolls live only in their own homes);
no room / population cap now — diminishing returns on births and
wanderers later; homeless recruits stay (docs/16 OQ-3); docs/17 group
renamed to war-boss; run follower slots by hero rank; numbers stay
`PLACEHOLDER` until real play allows tuning.

## Appendix: name lists (draft)

**Orc (40):** Ugrak, Durzog, Brakka, Grushnak, Kragmaw, Urzul, Vorgath,
Dagrul, Throkk, Muzgar, Ghashka, Rukbar, Zogral, Hurgash, Brugor,
Skarnak, Ulvok, Gortha, Drakka, Narzug, Krogga, Bolzag, Ruzdak, Yagrul,
Thudrak, Grikza, Varzuk, Ozgar, Shagrum, Burzag, Kulgrim, Draznak,
Urgha, Gnarrok, Zurga, Hakrug, Lugdak, Murzkha, Raghul, Tazgor.

**Troll (30):** Grumbold, Oggmar, Hrundle, Bolgoth, Mossback,
Boulderjaw, Thrumm, Gorrum, Brokkel, Hulgrim, Drummel, Gronk, Ulmog,
Krundle, Bramvold, Thundrel, Muddock, Gravelgut, Hargrum, Lumbrok,
Skorm, Vorlum, Rumbal, Flintmaw, Hobbulk, Nubbrun, Olgrum, Pebblechin,
Tarnok, Wumbrol.

## Changelog

- 2026-12-13 — §7 town size resolved by docs/24 (approved): one wanderer queue per species, slowed by size; recruit time slowed the same way; member cap 60 with horde overflow.
- 2026-12-13 — Implementation notes 1, 3–8 approved (note 2 as revised).
- 2026-12-13 — User: orcs and trolls cannot live in goblin homes; troll
  2-slot rule dropped; homeless orcs/trolls wait for a slot of their own
  species (note 2 revised).
- 2026-12-13 — Approved by the user (OQ-A–OQ-D as drafted); implemented, notes 1–8 await approval.
- 2026-12-13 — Revised per user answers: species homes replace
  recruitment buildings; town room and the population cap dropped
  (diminishing returns later); species production bonuses; war-boss
  rename; follower slots by hero rank; OQ-A–OQ-D opened. File renamed
  from 23-recruitment-population.md.
- 2026-12-13 — Initial draft: orc longhouse and troll lair recruitment,
  town room bounding homes and workplaces, population cap by home slots,
  run follower limit; OQ-1–OQ-9 opened.
