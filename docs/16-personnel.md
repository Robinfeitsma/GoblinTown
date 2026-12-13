---
title: Personnel
status: approved
updated: 2026-12-13
placeholders: true
supersedes:
---

# Personnel

## Summary

Today a role is just a number ("4 gatherers") and helpers are unlimited.
This doc makes every member of the tribe an **individual**: a record in
the game state with its own species, class, rank, renown, marks, home and
job. Production stays summed per role; each individual only changes its
role's rate through multipliers that are constant between events, so
offline catch-up stays closed-form and byte-exact (H1/H2). The doc also
defines where members come from (founding, recruitment), how they are
assigned, and how old saves migrate. It is the base the approved docs/09
(housing, rank demands, homeless burrows, maintenance), docs/12 (ranks,
renown), docs/13 (species), docs/14 (classes) and docs/15 (binding flags)
build on.

## Links

- Depends on: [Core Game Loop](02-core-loop.md) (wipe layers),
  [Idle Loop](03-idle-loop.md) (assignments), [Economy Balance](08-economy-balance.md)
  (role pools, rates), [Buildings](09-buildings-construction.md) (housing,
  maintenance, builders/helpers), [Character Ranks](12-character-ranks.md),
  [Species & Factions](13-species-factions.md), [Classes](14-classes.md),
  [Natural Forces](15-natural-forces.md) (binding flags),
  [Technical Requirements](01-technical-requirements.md) (H1, H2, H4)
- Related: [Return Report](11-return-report.md) (new events),
  [Run System](04-run-system.md) (squads, deaths — later)

## Player-facing behavior

| Trigger (what the player does) | State change | Observable outcome |
|---|---|---|
| Founds a new town | only the hero exists | the hero starts building alone |
| Assigns "2 gatherers" | the two idle members first in roster order become gatherers | role panel shows who works where |
| Assigns a named member to a role / site | that member's job changes | portrait moves to the role/site |
| Recruits a goblin | cost paid; after the recruit time a new member spawns | `MemberJoined` row in the return report |
| A member works for an hour | renown +1 (docs/12 OQ-7) | promotion when a threshold is reached: `Promoted` row |
| A member has no home | it digs its own burrow before working again (docs/09 OQ-10) | "digging a burrow" status |
| A member dies (later: runs) | record removed; its job and home free up | `MemberDied` row |

## Design

### The member record

| Field | Meaning | Source |
|---|---|---|
| `id` | stable serial, `m-000001` | assigned at spawn |
| `name` | display name, picked with the seeded RNG from `data/names.json` per species (OQ-8) | spawn |
| `species` | goblin / orc / troll (docs/13) | spawn |
| `classId`, `secondClassId` | class and rare multiclass (docs/14) | spawn roll |
| `rank` | 1–15 (docs/12) | spawn roll, promotions |
| `renown` | whole points toward the next rank (docs/12) | work and runs |
| `marks` | drawn marks, one per promotion (docs/12) | promotions |
| `job` | idle / role id / building (site, helper or maintenance) | commands, auto rules |
| `homeId` | building id of its home, or none | housing rules |
| `binding` | binding flags (docs/15) | later |
| `alignment` | loyalty toward your faction, −100…+100 (docs/17) | spawn roll per route; behaviour after ranks |
| `leaderId` | the higher-ranked character it follows (docs/17) | stored in step 1; rules after ranks |
| `jobSinceTick` | tick its current job began (renown accrual) | engine |

Role **XP and level stay per role** (docs/08, docs/12: members share the
role level, each has its own rank). Fields whose systems are not built yet
(marks content, binding, wounds) are added empty and filled by those
phases.

### Production with individuals

```
roleRate = Σ over members working the role:
           baseRatePerTick × rankEffect(rank, role) × classBonus × housingFactor × maintenanceBuff
```

- `rankEffect` per docs/12 OQ-6: `100 % + (multiplier − 100 %) × weight`,
  workers' production weight 20 %.
- Each factor changes only at an **event** (promotion, job/home change,
  completion, maintenance change). Between events `roleRate` is constant ⇒
  production stays linear ⇒ the existing closed-form segments still work.
- Rates are Q32.32, multipliers integer percent applied in a fixed order,
  truncated once per factor (DR-0003) **(proposal)**.

### Catch-up with individuals (H2)

- Every member's **next promotion tick** is computable: renown grows by a
  constant amount per tick while it works. Catch-up keeps a queue of the
  next event per member and splits the window at the earliest one, like
  building completions and level-ups today.
- Worst case estimate: 300 members × 15 ranks ≈ 4,500 split points in a
  week's absence, each O(members) ⇒ ~1.4 M small steps, far below H2's
  budget (8 h < 1 s). Rule: `CatchUpEquivalenceTest` extends to rosters.
- Same-tick events order by member id (serial), never by name.

### Population: where members come from

- **Founding (OQ-1):** a new founding starts with **the hero alone** — no
  goblins, no stock. The hero builds up from scratch: the hero is a member
  that works and builds like any other (as a builder at full speed if one
  of its chosen classes is a builder class, docs/14 OQ-5; otherwise as a
  helper on basic buildings). The first goblins must therefore be
  obtainable **without resources** (OQ-2).
- **Joining — a mix of three routes (OQ-2):**

  | Route | How | Cost | Numbers `PLACEHOLDER` |
  |---|---|---|---|
  | **Drawn by homes** | every free home slot attracts a wandering goblin after a fixed time | free — makes the start from zero possible | one goblin per free slot after 3 min |
  | **Hall recruitment** | the goblin hall recruits on command, faster | food | 50 food, 1 min, one at a time |
  | **Rescue** | special goblins found on runs (docs/13 rescue route) | — | with the run system |

  - Arrival ticks are computable (a slot freed at tick t fills at
    t + attract time), so arrivals are catch-up events like promotions.
  - Hall recruitment needs food: **Forager** gatherers (docs/14 class)
    produce food from this phase on, 18 food/min `PLACEHOLDER` (same as a
    gatherer's wood; docs/08 gains the row). Members do **not eat** yet —
    upkeep comes with morale (OQ-7). This brings docs/14 OQ-6 forward on
    approval.
  - Orcs and trolls follow docs/13 (×3 / ×8 cost, their own buildings).
- **Housing (OQ-3):** hall recruits and rescued members may arrive
  **homeless**; they dig their own burrow first (docs/09 OQ-10). Housing
  is not a hard cap; it matters through home-drawn arrivals, rest and rank
  demands.
- **Helpers become real:** helpers are idle members put on a basic site;
  the unbounded helper pool ends.
- **Births (OQ-4):** later, with the morale system — a happy town grows by
  itself.

### Assignment

- Commands by **count** stay (`AssignWorkers(role, n)`): the engine picks
  idle members in roster order (lowest id first) — deterministic.
- New commands by **member**: `AssignMember(memberId, job)`,
  `UnassignMember(memberId)`. The UI uses them; the CLI gets both forms.
- Capacity rules unchanged (slots, builder pool); maintenance auto-assigns
  idle builders (docs/09 §Maintenance), now per member.

### Wipe (OQ-5)

docs/02 L4 deletes the town; its members are not simply lost:

- **Killed** members are gone: those who die in the run or event that
  caused the wipe, and those killed **off screen** — a seeded roll per
  surviving town member at the wipe, death chance 50 % `PLACEHOLDER`.
- Every other member **scatters**: it joins a persistent **scattered pool**
  with its rank, class, renown and marks (job and home are cleared).
- In later foundings scattered members come back **first**: a free home
  slot draws a scattered member before a new wanderer (oldest first,
  deterministic), and some appear as rescues on runs (run system).
- The hero and earned warband members persist as before.
- Consequence: docs/02's persistent layer gains "scattered members" on
  approval.

### Save

- `GameState` gains `members` (list in id order) and `nextMemberSerial`.
- Migration v5 → v6 (OQ-6): each counted worker becomes a member with
  seeded rolls from the save's own `rngState`; builders on sites become
  builder-role members; helpers on sites become idle members on those
  sites; the hero is added. The founding size is not back-filled.
- Canonical JSON keeps its sorted keys; members serialize in id order.

### Edge cases

- **Offline:** promotions, auto-burrows, recruit arrivals and maintenance
  changes are events at computable ticks; catch-up splits at them (exact).
- **Zero idle members:** count commands fail like a full workplace today
  ("only n idle members").
- **Member removed while on a site:** the site keeps its progress, loses
  that worker.
- **Rank effects with no ranks yet implemented:** with rank 3 (Grunt,
  100 %) for everyone production equals today's numbers exactly — a
  regression check for the migration.

### Implementation notes — step 1 (user-approved 2026-12-12)

Step 1 landed 2026-12-12 with no behaviour change. Choices the doc did not
fix:

1. **Stand-in goblins:** joining comes with step 2, so a count command
   that finds too few idle members draws new goblin Grunts (today's
   unbounded pool, now as records).
2. **No rolls yet:** every member is a goblin Grunt without name or
   class; stand-ins get alignment +50 (middle of docs/17's home-drawn
   band). Step 2 rolls names, classes and alignment, also for members
   that lack them.
3. **The hero is assigned only by name,** never picked by a count
   command.
4. **Counts stay in the save** as derived data; on load the engine
   rebuilds them from the members.
5. **Migration runs in the engine** at load (it needs the role table);
   pre-v5 builders that held no role stay role-less, so no builder XP
   starts.
6. **Order:** count commands take idle members lowest id first and
   release highest id first.
7. **By-member commands:** `AssignMember(member, role)` and
   `UnassignMember(member)`; putting a named member on a site comes with
   the construction screen.
8. **`binding` is not stored yet;** it lands with the docs/15 phase.

### Implementation notes — step 2 (user-approved 2026-12-12)

Step 2 landed 2026-12-12. User decisions taken into it: homeless members
dig automatically; the hero's home is the hero's burrow, stage 0 of the
hall ladder (docs/09); the hero's classes are chosen once and a builder
class makes it a full-speed builder; class odds per docs/14 with an equal
split elsewhere, hybrids ⅓. Choices the docs did not fix:

1. **Homeless order:** a homeless member first takes the oldest free slot
   of a finished common home (lowest building first), else digs a burrow.
   A member that is already digging keeps digging when a slot opens.
2. **Digging speed** is the member's own building speed: full for
   builder-role members and a builder-class hero, half otherwise. Other
   members may be put on a dig site to speed it up.
3. **Diggers are locked:** they can't be reassigned by name and their
   site can't be cancelled; unassigning their role by count takes the
   role but they keep digging; they are never picked as idle.
4. **Free slots:** each free slot of a common home keeps the tick it fell
   free (`vacantSince`); a wanderer arrives when the wait is over. Slots
   open when a home completes or upgrades; a move-in uses the oldest one.
5. **Hall recruitment** needs any complete hall step that recruits (goblin
   hall and up), pays the food up front, and is refused while a recruit is
   on the way. The hall ladder is unique (one per town).
6. **Arrival order in a tick:** roles → construction → arrivals
   (wanderers by building and slot, then the hall recruit); same-tick
   `MemberJoined` events sort by member id.
7. **Forager** food comes from the **main** class only, and only while the
   member works its calling's role (gatherer); a second class has no town
   effect yet.
8. **Rolls** (seeded): name, class (calling → class), rare second class
   (re-rolled until different), spawn rank (docs/13 goblin odds), starting
   loyalty in the route's band. Old members get a name and class at load;
   their rank and alignment stay.
9. **Count commands** fail with "only n idle members" when too few are
   idle; tests without people tables keep the step-1 stand-ins.
10. **Return report:** a `MemberJoined` row and a headline part "N goblins
    joined" (docs/11 change).
11. **Pacing:** from the hero alone, one sensible order affords the goblin
    hall at about tick 81,000 and finishes it at about 88,500 (≈ 25 min);
    docs/08 P4 aims at 10–20 min. Numbers stay `PLACEHOLDER`.

### Implementation notes — step 3 (user-approved 2026-12-12)

Step 3 landed 2026-12-12. User decisions taken into it: any job earns the
renown trickle (a role, building, helping, digging); rank does not change
building speed for now; no marks until the run system has mark pools
(the row reads `<name> rose to <rank>`); housing rank demands come later
with housing effects. Choices the docs did not fix:

1. **Data:** the ladder lives in `data/ranks.json` (names, multipliers,
   cumulative renown, behaviour and loot tiers, caps, renown per hour);
   the production weight per role in `data/economy.json`
   (`rankWeightProduction`: gatherer and miner 20 %, absent = 0).
2. **Arithmetic:** a member's rate is the role's Q32.32 rate × the
   effective percent, truncated once; a Grunt gets exactly the role's
   rate. Renown is Q32.32; the per-tick gain (1 per hour) is truncated
   once, so a promotion lands a few ticks after the exact hour.
3. **Tick order:** roles → renown → construction → arrivals. A tick's
   renown counts the job held at the tick's start; a promotion changes
   output from the next tick. Same-tick promotions sort by member id.
4. **Thresholds are cumulative from zero** (docs/12): a member spawned as
   Marked starts at 0 renown and needs 260 to become Seasoned.
5. **The hero** earns renown and is promoted like anyone, up to Mythic.
6. **Return report:** `CharacterPromoted` row `<name> rose to <rank>` and
   headline part "N promotions" (docs/12 §Return report, without marks).
7. **Pacing:** three-quarters of goblins spawn as Wretch or Rabble (88 % /
   92 % output), so the early game is a little slower: in the test build
   order the goblin hall is affordable around tick 81,000 on some seeds,
   later on others (or with a Forager rolled). Numbers stay
   `PLACEHOLDER`.

### Implementation notes — step 4 (user-approved 2026-12-12)

Step 4 landed 2026-12-12 with the docs/17 town rules. Choices those rules
did not fix:

1. **Loyalty is stored in Q32.32** (save v8 scales old whole counters);
   the counter shown and compared is its floor.
2. **Desertion rolls happen on the full hours of the game clock** (tick 0,
   1 h, 2 h …), not counted from when a member dropped below +20.
3. **Tick order:** roles → renown → drift → promotions → desertion rolls
   → construction → arrivals. A tick's drift uses the war-boss and job at
   the tick's start; a promotion or desertion changes drift from the next
   tick.
4. **"Idle"** means no job at all (the renown rule's opposite); the idle
   clock is the tick its last job ended.
5. **Deserters** leave with job and home cleared but keep rank, class,
   renown, loyalty and war-boss links; a dig site they leave stays
   unfinished. Freed homes open a free slot at once.
6. **War-bosses are reassigned on every change** of ranks or membership, so
   a warband member can switch war-bosses when a higher one appears.

## Open questions

- **OQ-1 (founding size):** RESOLVED 2026-12-12 — **zero**: the hero
  starts alone and builds up from scratch.
- **OQ-2 (goblin recruitment):** RESOLVED 2026-12-12 — a **mix**: free
  homes draw goblins slowly, the hall recruits faster for food, runs rescue
  special ones.
- **OQ-3 (housing limit):** RESOLVED 2026-12-12 — recruits may arrive
  homeless and dig a burrow first.
- **OQ-4 (births):** RESOLVED 2026-12-12 — later, together with morale.
- **OQ-5 (wipe):** RESOLVED 2026-12-12 — members not killed (in the run
  or off screen) scatter and return as wanderers or rescues in later
  foundings, keeping rank and class.
- **OQ-6 (migration):** RESOLVED 2026-12-12 — counts become members with
  seeded rolls; the hero is added.
- **OQ-7 (upkeep):** RESOLVED 2026-12-12 — Foragers produce food now;
  members don't eat yet (upkeep with morale).
- **OQ-8 (names):** RESOLVED 2026-12-12 — yes, seeded names from a name
  table (`data/names.json`, per species); names may repeat; display only,
  ids stay the key.
- **OQ-9 (order of work):** RESOLVED 2026-12-12 — personnel in steps,
  each green and pushed: (1) member records, assignment and migration with
  no behaviour change; (2) hero alone, joining by homes and hall, Foragers,
  names; (3) ranks, renown and promotions; then (4) maintenance
  (docs/09).

## Changelog

- 2026-12-13 — docs/26: members can die in runs (`MemberDied`); the wipe's off-screen death roll is implemented (`boons.wipeDeathPercent`).
- 2026-12-13 — The scattered pool is implemented with the stay migration (docs/25 step B): a migration kills no one; scattered members return through the wanderer queue before new wanderers, and wait in the pool at the member cap.
- 2026-12-13 — Wanderers now come one at a time per species, town-wide, slowed by town size, and the town caps at 60 members (docs/24 §3–§4, approved). The per-slot 3-min draw described here is the *base* wait of that queue.
- 2026-12-13 — Term rename (user-approved, docs/23 §5): a docs/17 "leader" is a **war-boss**, its followers its **warband**; "follower" now means only the hero's run retinue. Rules unchanged; code keeps `leaderId`.
- 2026-12-12 — Step 4 implementation notes 1–6 approved.
- 2026-12-12 — Step 4 implemented (allegiance: leaders, drift, desertion; save v8);
  implementation notes 1–6 await approval.
- 2026-12-12 — Step 3 implementation notes 1–7 approved.
- 2026-12-12 — Step 3 implemented (rank-scaled output, renown trickle, promotions);
  implementation notes 1–7 await approval.
- 2026-12-12 — Step 2 implementation notes 1–11 approved.
- 2026-12-12 — Step 2 implemented (hero alone, joining, digging, Foragers, names,
  save v7); implementation notes 1–11 await approval.
- 2026-12-12 — Step 1 implementation notes 1–8 approved.
- 2026-12-12 — Step 1 implemented (members, assignment, save v6); implementation
  notes 1–8 await approval.
- 2026-12-12 — Member record gains `alignment` and `leaderId` (docs/17 OQ-6, user-approved).
- 2026-12-12 — **Approved** (OQ-1–OQ-9 resolved); docs/02, docs/08, docs/14 and the
  glossary updated.
- 2026-12-12 — OQ-9 resolved: personnel in four steps, maintenance last.
- 2026-12-12 — OQ-8 resolved: seeded names from data/names.json.
- 2026-12-12 — OQ-7 resolved: Forager food now, no upkeep yet.
- 2026-12-12 — OQ-6 resolved: v5 counts migrate to members (seeded rolls) + hero.
- 2026-12-12 — OQ-5 resolved: wipe scatters members; they return as wanderers/rescues.
- 2026-12-12 — OQ-4 resolved: births come later with morale.
- 2026-12-12 — OQ-3 resolved: recruits may arrive homeless.
- 2026-12-12 — OQ-2 resolved: joining by homes (free), hall (food), rescue (runs).
- 2026-12-12 — OQ-1 resolved: the hero starts alone (zero goblins).
- 2026-12-12 — Initial draft: member record, production as a sum of
  individual multipliers, catch-up event queue, population sources,
  assignment by count and by member, wipe, save v6 migration; OQ-1–OQ-9.
