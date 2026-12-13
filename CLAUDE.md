# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

GoblinTown: idle / roguelite / isometric RTS-like RPG, libGDX + Java (DR-0001). Design docs and code live in one repo.

## Mandatory workflow (from AGENTS.md — binding)

@AGENTS.md

- **Read `PROJECT-STATE.md` first** each session and update it at the end (session log line, next steps). It is more current than the "Current phase" section of AGENTS.md.
- Read the matching `rules/*.md` before working; on conflict, stop and ask the user.
- **Doc before code**: no feature is implemented without a design doc in `docs/` with `status: approved`. Never invent behavior or game-affecting numbers; missing info → list it and stop. Draft balance numbers are marked `PLACEHOLDER`.
- New docs come from `docs/templates/`; never silently rewrite an approved doc (draft → approve → archive old in `archive/`). Update the index in `README.md` when docs are added/moved/archived. Consequential decisions become Decision Records in `decisions/`.
- After each commit, push (remote is mandatory). The GitHub token only exists in interactive shells; push with:
  `bash -ic 'cd ~/IdeaProjects/GoblinTown && git -c credential.helper="!f() { echo username=x-access-token; echo password=$GH_API_MIS; }; f" push'`

## Commands

```bash
./gradlew check                          # everything (CI target)
./gradlew test                           # all module tests
./gradlew :sim:test                      # deterministic sim core only (no gdx on classpath)
./gradlew :sim:test --tests 'dev.goblintown.sim.CatchUpEquivalenceTest'          # one class
./gradlew :sim:test --tests 'dev.goblintown.sim.FixedTest.someMethod'            # one method
./gradlew :lwjgl3:run                                   # desktop game
./gradlew :lwjgl3:run --args="--fixture horde|overlay|hud"   # render/UI fixtures
./gradlew :lwjgl3:run --args="--away 60"                  # dev: pretend the save is 60 min older (return report)
./gradlew :headless:run --args="--seed 20260211 --assign gatherer=4 --ticks 60000 --catch-up 1668000 --timeline"
```

Headless CLI options execute **in argument order** (commands interleave with time advances): `--balance`, `--buildings`, `--seed`, `--load`, `--build`, `--build-assign id=n` (builder-role workers), `--build-unassign`, `--build-help id=n` (helpers, basic buildings only), `--build-unhelp`, `--upgrade id`, `--cancel`, `--assign role=n`, `--unassign`, `--assign-member m-000001=role`, `--unassign-member id`, `--hero-classes main,second`, `--assign-site m-000001=buildingId`, `--recruit`, `--recruit-species orc|troll`, `--buy-boon id`, `--migrate`, `--launch-run depth=1,squad=m-000002+m-000003,fodder=0,retreat=30` (`--ticks` also moves a run, `--catch-up` does not), `--run-to-end`, `--hunt id`, `--unhunt id`, `--retrain id`, `--ticks`, `--catch-up`, `--save`, `--report`, `--timeline`. Any reported state should be reproducible from seed + command list.

JDK: Gradle wrapper 9.9.2 is committed; the JDK (Temurin 21) is set via `org.gradle.java.home` in `~/.gradle/gradle.properties`. Compile target is `--release 17`.

## Architecture

Gradle modules (graph enforces the dependency direction; package base `dev.goblintown`):

| Module | Depends on | Role |
|---|---|---|
| `sim` (`dev.goblintown.sim`) | Jackson only — **never libGDX** | Entire deterministic simulation: `SimEngine` (tick / closed-form `catchUp`), `GameState`, `Balance`/`Buildings` (loaded from `data/*.json`), `Command`/`SimEvent` sealed record hierarchies, `SaveCodec` (canonical JSON, gzip, version-stamped, migrations), `Fixed` (Q32.32) |
| `core` (`dev.goblintown.gfx`) | `sim`, gdx | Rendering, input → `Command` translation, scene2d UI, fixtures (`HordeRenderFixture`, `PlanOverlayFixture`, `IsoGrid` iso transform). No game rules or balance numbers here |
| `headless` | `sim` (not `core`) | CLI reproduction / catch-up / save tool (`HeadlessRunner`) |
| `lwjgl3` | `core` | Desktop launcher only |

Key invariants:
- **Determinism (H1/H2)**: ticks are the only time in `sim` (60 ticks/s, `Balance.TICKS_PER_SECOND`); no clock, no float/double (`NoFloatingPointInSimTest` enforces), no I/O outside the save layer, no static mutable singletons. Speed controls only change ticks-per-frame.
- **Fixed point (DR-0003)**: Q32.32 in `long` via `Fixed`. Per-tick rates are truncated once at load — compute expected test values via `amountPerTickFixed()`, not by hand.
- **Catch-up must equal tick-by-tick exactly**, including event timeline byte-identity (`CatchUpEquivalenceTest`).
- **Data tables (H5)**: all game constants live in `data/*.json` (`economy.json`, `buildings.json`; people tables `personnel.json`, `classes.json`, `names.json`, `ranks.json`, read by the CLI from the buildings table's folder). `data/` is on the `sim` and `headless` test classpaths, so tests use the real shipped tables; synthetic tables only for edge cases. Expected values derive from design docs + real tables.
- Canonical save JSON sorts keys alphabetically; `SaveCodec.stateHash` is the determinism hash.
- Engine never owns state: renderers read sim snapshots, input becomes commands, the game loop calls `sim.tick(n)`.

## Java / test conventions

- Java 17 language level: **no pattern-matching `switch`** (rules/02 mentions it but it isn't available at release 17); `instanceof` patterns are fine; sealed hierarchies in one file without `permits`. Records for data carriers, no public mutable fields, no checked exceptions from `sim`.
- JUnit 5 + AssertJ. Determinism tests follow the two-run rule (run twice fresh, compare hashes); a flaky hash diff is a P0 bug, never retried. Every PR extends `sim/src/test/resources/golden-seeds.txt`.
- `core` tests run headless via a GL shim (`HeadlessGl`, `BootSmokeTest`); they check correctness, not frame budget.

## Deliberately deferred (don't "fix" silently)

See `PROJECT-STATE.md` §Deferred — e.g. `DungeonGraphFixture` is throwaway, builder population is unbounded, buildings use abstract slots (no grid placement yet), helpers are an unbounded pool (no population yet).
