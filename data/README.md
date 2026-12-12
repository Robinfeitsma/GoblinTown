# Data Tables (H5 — data-driven content)

Content lives here as plain, human-readable JSON, loaded and validated at
startup by the `sim` module's data layer. Balance edits must never require a
code change (H5) and must never appear as constants in game logic (rules/02).

Present tables:

- `economy.json` — **landed Phase 1, approved 2026-11-22, rev. 2 2026-12-12 (docs/08)**: resources
  + capacities, roles + per-minute rates, XP/level-up tuning, and
  `foundingSupplies` (the Phase-2a stand-in for founding map-node loot,
  docs/09 — exactly one wood camp's cost, 450 wood ratified by the user
  2026-12-12; retune when world-gen arrives),
  and `offline` (docs/11: `reportThresholdSeconds` 300,
  `absenceCapSeconds` 604800 — PLACEHOLDER).
- `buildings.json` — **landed Phase 2a, approved 2026-11-22 (docs/09)**:
  building costs (deducted upfront), `progressCost` in progress-points
  (builders add 1/tick), `hosts`+`slots` (completed-site worker capacity),
  `requires` gates, `grantsTier`, `capacityBonus`.

Planned (schemas land with their mechanics-doc phase):

- `roles.json` — role definitions, base output/tick, level curves
- `town-tiers.json` — tier thresholds, role unlocks (role knowledge)
- `followers.json` — follower earning/definitions (earned vs ordinary)
- `dungeons.json` — zone/event tables, loot tables, stratum flavor
- `strata.json` — stratum list, biome palettes, hazard/attrition numbers

All numeric values are PLACEHOLDER until their balance doc phase.
