---
title: Project State (session-to-session continuity)
updated: 2026-12-13
status: living document
---

# PROJECT-STATE.md

This file is the resumption point for any LLM session (or human) picking the
project up. **Read it first**, then `AGENTS.md` → the rules → the docs index.
Update it at the END of every working session (and after every approved
decision). Everything durable is git-committed; this file only names facts
and pointers, never replaces the docs themselves.

## Where the project stands (as of 2026-11-22, commit 995eba9)

| Phase | Status |
|---|---|
| Design docs 00–07 (concept, requirements, loops, runs, world, architecture, stack) | approved |
| docs/08 economy balance rev. 2 (caps 800/900/600, gatherer 18 wood/min, miner 12 stone/min, cumulative XP curve 100/50 + 120/60, per-role XP; rev. 1 archived) | approved + implemented (save v4) |
| docs/09 buildings & construction (abstract slots Phase 2a, upfront cost, full refund on cancel) | approved + implemented in `:sim` |
| docs/10 UI shell & plan overlay (screens, input→command boundary, `IsoGrid`, plan-overlay fixture) | approved + implemented in `:core` |
| docs/11 return report (report model, absence→ticks, save v3 timestamp, desktop persistence) | approved; steps 1–3 DONE (ReturnReport, save v3, `--report`, desktop save/load/live ticking); step 4 ReturnReportView pending |
| Stack (DR-0001): libGDX + Java 17 release target, Q32.32 sim math (DR-0003) | approved; validations 1–4 PASS (recorded in decisions/0001; v4 frame budget not measured) |
| GitHub | https://github.com/Robinfeitsma/GoblinTown (public), branch `main`, REMOTE MANDATORY: push after every commit |

Tests: 262 green repo-wide (2026-12-13) (`./gradlew check`). Golden seeds in
`sim/src/test/resources/golden-seeds.txt` (8 seeds; every PR extends it).

## Awaiting user action (NOT agent work)


## Environment (dev machine: robin-MS-7C56, Linux)

- Desktop save slot: `~/.goblintown/save.json.gz` (delete it to found anew).

- Project now lives at **`/home/robin/IdeaProjects/GoblinTown`** (moved from
  Documents 2026-11-22; IntelliJ: File → Open → that dir, Gradle import).
- JDK: Temurin 21 at `~/jdks/jdk-21.0.13.1+2`; wired to Gradle via
  `~/.gradle/gradle.properties` `org.gradle.java.home`. `javap`/`jar` need
  the full JDK bin path (not on PATH).
- Gradle wrapper 9.9.2 is committed; `./gradlew` self-provisions.
- GitHub auth: token is `export GH_API_MIS=…` in `~/.bashrc` (classic PAT,
  user `Robinfeitsma`). It is set only in INTERACTIVE shells — pushes must
  go through a one-shot credential helper, nothing persisted on disk:
  `bash -ic 'cd ~/IdeaProjects/GoblinTown && git -c credential.helper="!f() { echo username=x-access-token; echo password=$GH_API_MIS; }; f" push'`

## Sim conventions that must not need re-learning (see rules/02, DR-0003)

- No float/double in `:sim`; Q32.32 in `Fixed`; per-tick rates truncate ONCE
  at load, so expected values in tests compute via `amountPerTickFixed()`.
- Canonical save JSON sorts keys alphabetically (state before version).
- Java 17: no pattern-matching switch; sealed same-file hierarchies without
  `permits`; `instanceof` patterns are fine.
- Expected test values derive from design docs + the real `data/*.json`
  tables on the test classpath — synthetic tables only for edge cases.
- Two-run determinism rule (rules/03): a flaky hash diff is a P0 bug, never
  retried.
- dates in doc frontmatter/changelogs: "now" per user context = 2026-11-22.

## Deferred (deliberately, per resolved docs — do not "fix" silently)

- DR-0001 validation 4 frame budget (60 fps during cursor stress) — measured
  with the real plan UI in the run-system phase (user decision 2026-12-12).
- Town size bound (docs/23 §7, user 2026-12-13): diminishing returns on
  births and wanderers by town size — in the balance pass, no hard cap.
- Tier 3–5 pacing (docs/22 note 4, user choice a, 2026-12-12): the whole
  hall ladder takes ≈ 5 h instead of ≈ 3 days because free burrows and
  any number of workplaces keep raising income. Fixed in a later balance
  pass that bounds population and workplaces, not by raising hall prices.
- Builder population is unbounded — bounded by the recruitment phase
  (one-goblin-one-job cross-check also deferred there, docs/09).
- Grid placement of buildings — world-gen phase (docs/09 Phase 2a abstract
  slots were the approved resolution).
- Run-system sim (docs/04 plan data model, combat) — its own doc phase;
  `DungeonGraphFixture` in `:core` is THROWAWAY (docs/10 OQ-1) and gets
  replaced by real plan data.
- Real art pass — current screens use procedural Pixmap glyphs.

## Next steps (agreed order; each starts with a design doc per rules/01)

1. **Return-report implementation** — `docs/11-return-report.md` DONE
   2026-12-12 (steps 1–4, clarifications approved, verified on desktop).
2. **docs/09 rev. 2 in the sim** — first building set (22 buildings) DONE
   2026-12-12 (save v5; 8 implementation choices approved). Next: the construction/building screen (build menu,
   sites, upgrades, builders/helpers). Housing occupancy, rank demands,
   homeless burrows and roaming creatures wait for per-character state
   (personnel doc).
2b. **docs/16 personnel** APPROVED 2026-12-12 — implement in steps:
   (1) member records + assignment + v6 migration, no behaviour change;
   (2) hero alone, joining (homes/hall), Foragers, names; (3) ranks,
   renown, promotions; (3b) allegiance behaviour (docs/17, approved:
   drift, leaders, cascades, desertion); (4) maintenance (docs/09). Then
   the construction screen. Step 1 stores alignment + leaderId.
   **Step 1 DONE 2026-12-12** (members, by-member commands, save v6;
   128 tests green; notes approved).
   **Step 2 DONE 2026-12-12** (hero alone, joining, digging, Foragers,
   names, save v7; 167 tests green; notes approved). **Step 3 DONE 2026-12-12** (ranks, renown,
   promotions; 172 tests green; notes approved). **Step 4 DONE 2026-12-12**
   (allegiance town rules; save v8; notes approved). **Step 5 DONE 2026-12-12**
   (maintenance, docs/09; notes approved). **Construction screen DONE
   2026-12-12** (docs/18 approved; panel, time controls, class dialog);
   notes 1–10 approved; user checked it on the desktop and liked it. **docs/19 housing, docs/20 morale & food upkeep and docs/21 personnel
   screen APPROVED 2026-12-12.** Build in that order (docs/21 OQ-4):
   housing effects → saturation/eating/morale/births/hunting (save v9) →
   personnel screen. **Housing DONE 2026-12-12** (docs/19; rank demand,
   −10 % below demand, housing drift, automatic moves; no save change);
   notes 1–8 approved. **Morale & food DONE 2026-12-12** (docs/20;
   eating from the chief's burrow, meal line by leader group, saturation,
   per-member morale, births, hunting/retrain; save v9; 230 tests green);
   notes 1–11 approved. **Personnel screen DONE 2026-12-12** (docs/21;
   P key, members/deserters, sort/filter, expanded details and job
   buttons incl. Hunt/Retrain; 234 tests green); notes 1–9
   approved; not yet tried on a real display. **docs/22 town tiers
   APPROVED and implemented 2026-12-12** (tiers 2–5, tier + building
   gating; 243 tests green); notes 1–4 approved; pacing of tiers 3–5
   misses OQ-4 (whole ladder ≈ 5 h): deferred to a balance pass that
   bounds population and workplaces (user choice a).
3. **docs/23 orcs, trolls & run follower limit** APPROVED and implemented
   2026-12-13 (species homes, species recruits ×3/×8, orcs/trolls only in their own homes,
   species work/build/maintenance bonuses, war-boss/warband rename,
   save v10; 262 tests green). Notes 1–8 approved (note 2 revised by the user).
4. **docs/24 balance pass APPROVED and implemented 2026-12-13** (town-wide
   joining queue per species, wait × ((N+20)/20)² for wanderers, births and
   hall-recruit time; member cap 60 in `personnel.json joining.memberCap`,
   may move to 120/240; horde = personnel overflow, hoard = material
   overflow at the cap; save v11; 272 tests green). Probe: tiers at
   1h30 / 2h34 / 3h48 / 5h50 / 6h23, cap at ≈ 7 h. Implementation notes
   1–5 approved. Pacing probe:
   `GT_PACING=1 GT_PACING_ON=1 ./gradlew :sim:test --tests 'dev.goblintown.sim.PacingProbe' -i --rerun`.
   **docs/25 endgame APPROVED 2026-12-13** (OQ-1–8 yes): boons (tribe-wide,
   Industry/Storehouses/Masonry/Renown, 40k × 2^(L−1)), horde defence,
   fodder (runs), migration 100 % / wipe 50 % carry, head start (cache +
   vanguard 5). **Step A DONE** (boons + horde defence, save v12; notes
   approved). **Step B DONE** (stay migration from tier 5, scattered pool,
   supply cache, vanguard; save v13; notes 1–6 approved). Moving
   *up* a stratum needs extra conditions (user) — with world generation.
   **docs/26 run system v1 APPROVED and implemented 2026-12-13** (runs
   pause offline; RunSim with its own clock, away roster, auto-route,
   front/back rows, five kits, retreat, resource loot, deaths, wipe via
   refound(wipe), marks on promotion, R-key run panel, save v14; 327
   tests; notes approved via docs/27 OQ-8). Probe: `GT_RUNPROBE=1 ./gradlew
   :sim:test --tests 'dev.goblintown.sim.RunSmokeProbe' -i --rerun`.
   **docs/27 combat morale (nerve) APPROVED and implemented 2026-12-13**
   (breaking points by tier + species steadiness, light drift per
   species, hits/falls/moves/debuffs/kills, leader kits, shaken, broken
   squad retreats, wipe only when all fell; save v15; 336 tests; notes
   1–10 approved).
   **RESUME HERE (next session): docs/29 materials & refining is DRAFTED
   and waits for the user's answers to OQ-1–7** (goods list; miner veins +
   Prospector + hide from hunting; crafter role with smelter / tannery /
   glow-kiln / smithy recipes, stalling; Smith / Tanner / Gemcutter
   classes; refined parts in tier-3+ costs; raw/refined loot split, refined
   at 1/3 units; order of work). Start by asking for those answers, then
   approve and implement docs/29 (save v16; re-run the docs/24 pacing
   probe, tier 5 now needs refining).
   **Then docs/28 world generation v1 (DRAFT)**: user answered OQ-1–10,
   OQ-4b (toll = Ascent Camp building paid in refined goods) and OQ-11
   (materials doc first). Remaining before approval: settlement/garrison
   numbers (user unsure, PLACEHOLDER), then approve and implement
   (save v17): six strata, settlements raided until the hidden gate city
   is found, gate raids, up = settlements + gate taken + Ascent Camp,
   down/stay as stay migration, every founding reseeds, deeper strata
   later as endgame (user).
   Later: gear doc (torches = carried light, docs/27 OQ-11), followers,
   the surface doc.
5. Untested on a real display: the personnel screen (P key), the new
   tier buildings in the Build tab, the hall's Recruit goblin/orc/troll
   buttons, the members/horde/hoard line, the boon rows, the Migrate
   button and the run panel (R) — ask the user to try them.

## Session log (one line per session, newest first)

- 2026-12-13 (session 7): docs/23 drafted; OQ-1–9 answered by the user,
  doc revised (orc/troll homes, bonuses, war-boss rename); approved and
  implemented (save v10, 262 tests); user revised note 2 (orcs/trolls
  only in their own homes); all notes approved; pacing probe added;
  docs/24 balance pass drafted, OQ-1–9 answered, approved and implemented
  (save v11, 272 tests; probe tier 5 at 6h23, cap 60 at ≈ 7 h);
  implementation notes 1–5 approved; docs/25 endgame drafted, approved,
  step A implemented (boons, horde defence, save v12, 283 tests); step B
  stay migration implemented (save v13); docs/26 run system v1 drafted,
  approved (runs pause offline) and implemented (save v14, 327 tests).; docs/26 implemented (save v14);
  docs/27 combat morale drafted (with species light/steadiness), approved
  and implemented (save v15, 336 tests); all notes approved; docs/28 world
  generation drafted and revised with the user (gates as places,
  settlements before the gate, raw→refined loot, reseed per founding,
  Ascent Camp toll); docs/29 materials & refining drafted (OQ-1–7 open).
  Ended here.
- 2026-12-12 (session 6): construction notes 1–10 approved, screen checked
  on desktop; docs/19 housing, docs/20 morale (per-member saturation and
  morale, leader-group food order, hunting/retrain) and docs/21 personnel
  screen drafted and approved; docs/19 housing, docs/20 morale & food and docs/21 personnel screen
  implemented; 234 tests green; docs/22 town tiers drafted, approved and
  implemented (243 tests; tier 3–5 pacing
  deferred, choice a). Stopped at the user's request before docs/23.
- 2026-12-12 (session 5): docs/09 maintenance approved; docs/16 personnel and
  docs/17 allegiance drafted and approved (leaders from Veteran); docs/16
  steps 1–5 implemented (members, save v6/v7, joining, digging, ranks, allegiance, maintenance);
  docs/18 construction screen drafted, approved and implemented (notes
  approved); 209 tests green.
- 2026-12-12 (session 4): CLAUDE.md added; DR-0001 validation 4 recorded
  (user confirmed overlay fixture on GPU; frame budget not measured);
  docs/11 return report drafted + approved (OQs per proposals);
  `:sim` ReturnReport + save v3 envelope timestamp + `:headless --report`
  + desktop persistence (docs/11 step 3); README cmd 7 fixed; docs/08 rev. 2
  drafted, approved + implemented (save v4; 99 tests); docs/12 character
  ranks drafted, OQ-1–OQ-7 resolved with the user; foundingSupplies ratified;
  validation-4 frame budget deferred; docs/12 approved, rev. 2 (15 ranks)
  and docs/13 species & factions drafted and approved (Deepkin/Highfolk);
  docs/14 classes drafted + approved (now 31 classes, healer + mystic roles);
  docs/15 natural forces approved (light, binders, thralls, loyalty roll);
  docs/11 step 4 ReturnReportView landed; docs/09 rev. 2 (buildings:
  basic/free, ladders, housing, 5 tiers) approved and its first 22
  buildings implemented (save v5, 117 tests).
- 2026-11-22 (session 3): repo → GitHub (Robinfeitsma/GoblinTown), repo moved
  to ~/IdeaProjects/GoblinTown; docs/10 drafted + approved (synthetic-first,
  click-to-append, scene2d) + implemented (Phase-UI-1, 57 tests green).
- 2026-11-22 (session 2): docs/08+09 approved + buildings implemented in sim,
  save v2 + migration, headless CLI buildings support, 48 tests.
- 2026-11-22 (session 1): repo created (docs+rules+Gradle sim skeleton),
  docs 00–07 approved, DR-0001/2/3, horde fixture, Phase-1 economy.
