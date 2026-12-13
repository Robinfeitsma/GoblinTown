# GoblinTown

An idle, roguelite, isometric RTS-like RPG set in a vertical underground
world: start as a lone hero goblin at ground zero, found your tribe, conquer
the strata, ascend to the surface. Built with **libGDX + Java** (DR-0001).

**Start here if you are an LLM:** read [`AGENTS.md`](AGENTS.md) first — it is
loaded automatically by Vibe and links every binding rule in `rules/`. For
current progress, pending user actions and the agreed next steps, read
[`PROJECT-STATE.md`](PROJECT-STATE.md).

## Document index (behavior = these documents)

| Document | Status | What it is |
|---|---|---|
| [`docs/00-game-concept.md`](docs/00-game-concept.md) | approved | Genre pillars, hero-goblin identity, resolved decisions, glossary |
| [`docs/01-technical-requirements.md`](docs/01-technical-requirements.md) | approved | Hard/soft requirements H1–H11 |
| [`docs/02-core-loop.md`](docs/02-core-loop.md) | approved | Founding-wipe cycle, two persistence layers, dynamic wipe pacing |
| [`docs/03-idle-loop.md`](docs/03-idle-loop.md) | approved | Idle production model, persistent assignments, return report |
| [`docs/04-run-system.md`](docs/04-run-system.md) | approved | Dungeons, autonomous plan-then-watch combat, outcome ladder |
| [`docs/05-world-environment.md`](docs/05-world-environment.md) | approved | Vertical underworld strata, conquest arc, surface = prestige/NG+/endless |
| [`docs/06-architecture-modularity.md`](docs/06-architecture-modularity.md) | approved | Three-ring architecture, 8-module map, stack demands |
| [`docs/07-stack-comparison.md`](docs/07-stack-comparison.md) | approved (record) | 6 candidate stacks scored; the input to DR-0001 |
| [`docs/08-economy-balance.md`](docs/08-economy-balance.md) | approved | Phase-1 economy, revision 2: pacing targets P1–P4, caps 800/900/600, per-minute rates (gatherer 18, miner 12), cumulative level curve, per-role XP; rev. 1 archived |
| [`docs/09-buildings-construction.md`](docs/09-buildings-construction.md) | approved | Buildings, revision 2: builder role vs free basic buildings (no softlock), in-place upgrade ladders, housing with rank demands, five-tier hall ladder, workplaces/storage/defence/light/binder buildings; slots until world-gen; rev. 1 archived |
| [`docs/10-ui-shell-plan-overlay.md`](docs/10-ui-shell-plan-overlay.md) | approved | UI screen graph, input→command boundary, shared iso transform, plan-overlay fixture (DR-0001 validation 4); OQ-1–OQ-3 resolved |
| [`docs/11-return-report.md`](docs/11-return-report.md) | approved | Return report: `:sim` report model, headline/timeline/CTA, absence→ticks, save timestamp (v3), desktop save/load, `--report`; OQ-1–OQ-5 resolved |
| [`docs/12-character-ranks.md`](docs/12-character-ranks.md) | approved | Character ranks, revision 2: 15 ranks Wretch → Mythic for every character, spawn odds per species, slow renown promotion (runs + work), one mark per promotion, Overlord cap / hero to Mythic; rev. 1 archived |
| [`docs/13-species-factions.md`](docs/13-species-factions.md) | approved | Deepkin (goblin/orc/troll) vs Highfolk (dwarf/human/elf), presence by depth, independent tribes, join routes, alliances, roles and spawn odds per species |
| [`docs/14-classes.md`](docs/14-classes.md) | approved | 31 classes over 7 roles (incl. healers, leaders, hybrids, binders; town role healer, caster role mystic), rolled at spawn per species, class = calling, retraining, rare multiclass, hero classes |
| [`docs/15-natural-forces.md`](docs/15-natural-forces.md) | approved | Third party: beasts, elder entities, spirits/undead, hazards; stances, depth presence, symmetric light with surface day/night, binders, thralls, loyalty roll, binding flags |
| [`docs/16-personnel.md`](docs/16-personnel.md) | approved | Every member an individual; hero starts alone; joining by homes (free), hall (food), rescue; homeless dig burrows; wipe scatters members; Foragers make food; seeded names; save v6; implemented in four steps |
| [`docs/17-allegiance.md`](docs/17-allegiance.md) | approved | Alignment on every character (joining / loyalty, desertion), allegiance chain (followers join and desert with their leader), Highfolk can turn (dark dwarves/elves) via event + roll, direct binding by the hero's class |
| [`docs/18-construction-screen.md`](docs/18-construction-screen.md) | approved | First order-giving screen: build / sites / town tabs, builders, helpers, hero, upgrades, cancel, workers strip; every button is one sim command |
| [`docs/19-housing.md`](docs/19-housing.md) | approved | Housing effects: rank demands per home step, −10 % below demand, output bonus, loyalty drift from housing, automatic moves |
| [`docs/20-morale.md`](docs/20-morale.md) | approved | Per-member saturation and morale, food upkeep from the chief's burrow (leader groups eat first), combat ±10 % by band, births at high average morale, hunting + retrain as Forager |
| [`docs/21-personnel-screen.md`](docs/21-personnel-screen.md) | approved | Named member list: rank, class, job, home, loyalty and leader, warnings; assign / unassign by member; deserters tab |
| [`docs/22-town-tiers.md`](docs/22-town-tiers.md) | approved | Town tiers 2–5: hall steps (costs, requirements), unlocks per tier (house, mansion, step-3 workplaces and stores), tier + building gating, pacing targets |
| [`docs/23-orcs-trolls-recruitment.md`](docs/23-orcs-trolls-recruitment.md) | approved | Orc and troll homes (draw wanderers, enable hall recruitment ×3/×8), species production bonuses, war-boss/warband rename, run follower slots by hero rank |
| [`docs/24-balance-pass.md`](docs/24-balance-pass.md) | approved | Balance pass: pacing probe results, hour-scale tier targets, town-wide joining slowdown by size, member cap 60, overflow into the horde (members) and hoard (material); endgame next |
| [`docs/25-endgame-hoard-horde.md`](docs/25-endgame-hoard-horde.md) | approved | Endgame: boons bought with the hoard (permanent tribe upgrades), horde defence, fodder troops on runs, migration/wipe carry and the next founding's head start (vanguard, supply cache) |
| [`docs/26-run-system-v1.md`](docs/26-run-system-v1.md) | approved | Run system v1: squad + fodder, generated dungeon by depth, deterministic auto-combat with front/back rows and five class kits, retreat contingencies, loot, deaths, wipe via the migration reset; run clock pauses offline |
| [`docs/27-combat-morale.md`](docs/27-combat-morale.md) | approved | Combat morale (nerve): hits, fallen allies, frightening moves and debuffs cost nerve, kills restore it; units break and flee below a rank- and species-based breaking point; darkness steadies Deepkin, light steadies Highfolk; a broken squad retreats, a wipe only when all fall |
| [`docs/28-world-strata.md`](docs/28-world-strata.md) | draft | World generation v1: six strata (seed, enemy mix, raw→refined loot), settlements raided until the hidden gate city is found and taken, migration up/stay/down, reseed per founding Ascent Camp as the climb toll (OQ-4b, OQ-11 answered) |
| [`docs/29-materials-refining.md`](docs/29-materials-refining.md) | draft | Materials & refining: raw goods (ore, crystal, hide) from veins and hunting, refined goods (metal, leather, glowstone, tools) from the crafter role, relics; refined parts in tier-3+ costs; loot raw/refined by stratum |

### Archive

| Document | Status | Superseded by |
|---|---|---|
| [`archive/08-economy-balance-v1.md`](archive/08-economy-balance-v1.md) | superseded | `docs/08-economy-balance.md` (rev. 2) |
| [`archive/09-buildings-construction-v1.md`](archive/09-buildings-construction-v1.md) | superseded | `docs/09-buildings-construction.md` (rev. 2) |
| [`archive/12-character-ranks-v1.md`](archive/12-character-ranks-v1.md) | superseded | `docs/12-character-ranks.md` (rev. 2) |

### Rules (binding for any LLM working here)

| Rule | Governs |
|---|---|
| [`rules/00-core-principles.md`](rules/00-core-principles.md) | Source-of-truth, explicitness, failure conduct |
| [`rules/01-design-documents.md`](rules/01-design-documents.md) | When and how design documents are written |
| [`rules/02-coding.md`](rules/02-coding.md) | Coding rules — language-specific §10 filled per DR-0001 |
| [`rules/03-testing.md`](rules/03-testing.md) | Testing rules — language-specific §10 filled per DR-0001 |
| [`rules/04-stack-selection.md`](rules/04-stack-selection.md) | The process for choosing language/engine (executed; kept for future selections) |

### Decisions

| Decision | Status | Content |
|---|---|---|
| [`decisions/0001-stack-selection.md`](decisions/0001-stack-selection.md) | approved | Stack = **libGDX + Java** (user selection); first validation tasks |
| [`decisions/0002-repository-migration.md`](decisions/0002-repository-migration.md) | approved | Design workspace migrated into this repo; module layout |
| [`decisions/0003-fixed-point-convention.md`](decisions/0003-fixed-point-convention.md) | approved | Sim arithmetic = Q32.32 in `int64` |

Templates: [`docs/templates/`](docs/templates/) — never write a new document
from scratch.

## Repository layout

```
GoblinTown/
├── AGENTS.md              # LLM entry point (auto-loaded by Vibe)
├── rules/                 # Binding behavioral rules
├── docs/                  # Design documents + templates
├── decisions/             # Decision Records
├── archive/               # Superseded documents (never deleted)
├── data/                  # Content tables: plain JSON (H5)
├── sim/                   # Pure deterministic simulation — NO libGDX (M1/M2)
├── core/                  # libGDX glue: rendering, input→commands, UI
├── headless/              # CLI launcher: headless sim runs
└── lwjgl3/                # Desktop launcher (Windows/Linux)
```

Architecture is compiler-enforced: `sim` has no gdx dependency in the Gradle
graph, so the simulation physically cannot reach the engine (H11, M1–M6).

## Building from scratch (bootstrap on a fresh dev machine)

1. Install **JDK 17+ (LTS)** — `apt install openjdk-17-jdk` (Linux) or a
   Temurin/Adoptium MSI (Windows).
2. The Gradle wrapper (`gradlew`/`gradlew.bat`) is **already committed** at
   Gradle 9.9.2 — `./gradlew` downloads its own Gradle, so no local Gradle
   install is needed. Note: Gradle 8.x cannot run on a JDK 25 runtime; 9.9.2
   can. Gradle needs a JDK with `javac` (a full JDK, not a JRE); if multiple
   JDKs are present, point Gradle at one with `org.gradle.java.home=…` in
   `~/.gradle/gradle.properties` (machine-local, never committed).
3. `./gradlew test` — runs the whole test suite (sim determinism included).
4. `./gradlew :lwjgl3:run` — launches the (skeleton) game window. The game
   keeps one save slot at `~/.goblintown/save.json.gz` (saved on exit, on
   pause and every 60 s); on start it catches up the time you were away
   (docs/11) and shows the return report if you were away ≥ 5 min. Delete
   that file to found a new town. Dev option: `--args="--away 60"` treats
   the save as 60 minutes older, to see the report without waiting.
5. `./gradlew :lwjgl3:run --args="--fixture horde"` — horde render fixture:
   300+ animated sprites, prints frame-budget stats (DR-0001 validation 3).
   A headless boot smoke of the same fixture runs in `./gradlew :core:test`
   (BootSmokeTest: boots + renders 100 headless frames through a GL shim; it
   measures nothing about speed — visual correctness and the 60fps budget
   need this on-GPU run on your hardware).
6. `./gradlew :lwjgl3:run --args="--fixture overlay"` — plan-overlay fixture
   (docs/10, DR-0001 validation 4): clicking zones draws a dungeon route.
   Headless twins run in `./gradlew :core:test` (PlanOverlayFixtureTest +
   IsoGridTest: click→append, re-click→truncate, rejections, transform
   round-trips). **Validation 4 still needs its on-GPU record in DR-0001.**
   `--fixture hud` starts straight on the town-HUD skeleton.
7. `./gradlew :headless:run --args="--seed 20260211 --build wood-camp --build-assign wood-camp-000001=8 --ticks 563 --assign gatherer=4 --ticks 60000 --catch-up 1668000 --timeline"` —
   headless reproduction tool: any state is reproducible from seed +
   command list (H1/H2, rules/03 §10). Options run in ARGUMENT ORDER
   (commands interleave with time advances exactly as written):
   `--balance <file>`, `--buildings <file>`, `--seed <n>`,
   `--load <save.gz>`, `--build <type>`, `--build-assign <id=count>`,
   `--build-unassign <id=count>`, `--cancel <buildingId>`,
   `--assign <role=count>` (repeatable), `--unassign <role=count>`,
   `--ticks <n>`, `--catch-up <n>`, `--save <file>`, `--timeline`,
   `--report` (docs/11: marks where the return report starts; printed at the end).

## Repo housekeeping

- Documents are archived in `archive/`, never deleted; statuses move
  `draft → review → approved → superseded`.
- Design docs and code share one git history from 2026-02-11 (DR-0002).
