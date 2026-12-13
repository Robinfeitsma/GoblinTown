package dev.goblintown.sim;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The building table (H5, data-driven content): parsed from
 * {@code data/buildings.json} against the loaded economy table — building
 * costs/staffing reference resources and roles, so cross-table validation
 * fails at load, never mid-game (rules/02 §2).
 *
 * <p>Units and semantics (docs/09, approved): {@code cost} in whole units,
 * deducted at build confirmation; {@code progressCost} in progress-points,
 * builders add 1/tick; {@code capacityBonus} in whole units converted to
 * Q32.32 once at load (DR-0003).
 */
public final class Buildings {

    /**
     * Builders' upkeep (docs/09 §Maintenance, user-approved 2026-12-12):
     * buff = {@code basePercent} at builder level 1 + {@code stepPercent}
     * per further {@code levelsPerStep} levels, capped; XP numbers; morale
     * per maintained building without a clear effect. Absent = off.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Maintenance(int basePercent, int levelsPerStep, int stepPercent, int capPercent,
                              int idleXpPercent, int stepXpPercent, int moralePerBuilding) {
        public Maintenance {
            if (basePercent < 0 || levelsPerStep <= 0 || stepPercent < 0 || capPercent < basePercent
                    || idleXpPercent < 0 || stepXpPercent < 0 || moralePerBuilding < 0) {
                throw new IllegalArgumentException("maintenance block invalid");
            }
        }

        /** The buff in percent at builder role level {@code level}. */
        public int buffPercent(int level) {
            long raw = basePercent + (long) (Math.max(1, level) - 1) / levelsPerStep * stepPercent;
            return (int) Math.min(capPercent, raw);
        }

        /** XP multiplier in percent for building or maintaining ladder step {@code step}. */
        public int stepXpPercent(int step) {
            return 100 + (step - 1) * stepXpPercent;
        }
    }

    /** One resource requirement line of a building cost. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CostEntry(String resource, long amount) {
        public CostEntry {
            if (amount < 0) {
                throw new IllegalArgumentException("negative cost amount for " + resource);
            }
        }
    }

    /**
     * A building type definition. Jackson shape: optional fields arrive as
     * null / default to 0 / empty — accessor methods normalize them so the
     * engine never sees optionality.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BuildingDef(
            String id,
            String hosts,
            Integer slots,
            List<CostEntry> cost,
            Long progressCost,
            Boolean startUnlocked,
            @com.fasterxml.jackson.annotation.JsonFormat(
                    with = com.fasterxml.jackson.annotation.JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
            List<String> requires,
            int grantsTier,
            Map<String, Long> capacityBonus,
            String ladder,
            Integer step,
            Boolean basic,
            Integer residents,
            Integer defence,
            Boolean heroHome,
            Boolean unique,
            Boolean recruits,
            Integer rankDemandUpTo,
            Integer outputBonusPercent,
            Integer tier,
            String species) {

        public BuildingDef {
            capacityBonus = capacityBonus == null ? Map.of() : Map.copyOf(capacityBonus);
            cost = cost == null ? List.of() : List.copyOf(cost);
            requires = requires == null ? List.of() : List.copyOf(requires);
        }

        /** docs/22: the lowest town tier this step can be built or
         *  upgraded to at (0 when absent). */
        public int minTier() {
            return tier == null ? 0 : tier;
        }

        /** Ladder id (docs/09 rev. 2); a building without one is its own
         *  ladder of one step. */
        public String ladderId() {
            return ladder == null ? id : ladder;
        }

        /** Position on its ladder, 1-based. */
        public int stepNumber() {
            return step == null ? 1 : step;
        }

        /** Basic buildings are free and helpers may build them. */
        public boolean isBasic() {
            return basic != null && basic;
        }

        public int residentCount() {
            return residents == null ? 0 : residents;
        }

        public int defenceValue() {
            return defence == null ? 0 : defence;
        }

        /** Houses the hero only (hall ladder, docs/09); never draws
         *  wanderers (docs/16). */
        public boolean isHeroHome() {
            return heroHome != null && heroHome;
        }

        /** One instance of this building's ladder per town (docs/09). */
        public boolean isUnique() {
            return unique != null && unique;
        }

        /** The hall can recruit goblins (docs/16 OQ-2). */
        public boolean canRecruit() {
            return recruits != null && recruits;
        }

        /** docs/19: the highest rank this home satisfies; every rank when
         *  absent (and always for the hero's home). */
        public boolean satisfies(int rank) {
            return isHeroHome() || rankDemandUpTo == null || rank <= rankDemandUpTo;
        }

        /** docs/19: production bonus for residents at demand, percent. */
        public int outputBonus() {
            return outputBonusPercent == null ? 0 : outputBonusPercent;
        }

        /** Housing open to ordinary members: residents, not hero-only
         *  (common homes and species homes, docs/23). */
        public boolean isCommonHome() {
            return residentCount() > 0 && !isHeroHome();
        }

        /** docs/23: the species a species home houses, or null for a
         *  common home (goblins only). */
        public String homeSpecies() {
            return species;
        }

        /** docs/23 (user, 2026-12-13): a member of {@code speciesId} may
         *  live here — common homes house goblins only, a species home only
         *  its own species. */
        public boolean houses(String speciesId) {
            return isCommonHome() && (species == null ? Personnel.GOBLIN : species).equals(speciesId);
        }

        /** Progress cost in Q32.32 (progress is fixed-point so helpers can
         *  add fractional points per tick, DR-0003). */
        public long progressCostFixed() {
            return Fixed.fromUnits(progressCostLong());
        }

        public int slotCount() {
            return slots == null ? 0 : slots;
        }

        /** Per-tick progress per builder is 1 whole point (docs/09). */
        public long progressCostLong() {
            if (progressCost == null || progressCost <= 0) {
                throw new IllegalArgumentException("building " + id + ": progressCost must be positive");
            }
            return progressCost;
        }

        public boolean isStartUnlocked() {
            return startUnlocked == null || startUnlocked;
        }

        /** Fixed-point capacity bonus for a resource (0 if none). */
        public long capacityBonusFixed(String resourceId) {
            Long units = capacityBonus.get(resourceId);
            return units == null ? 0L : Fixed.fromUnits(units);
        }
    }

    private final List<BuildingDef> defs;
    private final Map<String, BuildingDef> defsById;
    private final Map<String, BuildingDef> nextStep;
    private final String builderRole;
    private final int helperSpeedPercent;
    private final Maintenance maintenance;

    private Buildings(List<BuildingDef> defs, Balance balance, String builderRole,
                      Integer helperSpeedPercent, Maintenance maintenance) {
        this.maintenance = builderRole == null ? null : maintenance;
        this.defs = List.copyOf(defs);
        this.defsById = index(this.defs);
        for (BuildingDef def : this.defs) {
            validate(def, balance);
        }
        this.nextStep = ladders(this.defs);
        this.builderRole = builderRole;
        this.helperSpeedPercent = helperSpeedPercent == null ? 0 : helperSpeedPercent;
        if (balance != null) {
            if (builderRole != null && !balance.hasRole(builderRole)) {
                throw new IllegalArgumentException("builderRole is not a role: " + builderRole);
            }
            if (this.helperSpeedPercent < 0 || this.helperSpeedPercent > 100) {
                throw new IllegalArgumentException("helperSpeedPercent must be 0..100");
            }
        }
    }

    /** The role whose workers are builders (docs/09 rev. 2), or null in
     *  synthetic tables: then builder allocations are an unbounded pool. */
    public String builderRole() {
        return builderRole;
    }

    /** Builders' upkeep rules (docs/09), or null when off. */
    public Maintenance maintenance() {
        return maintenance;
    }

    /** Progress a helper adds per tick, Q32.32 (builder = {@link Fixed#ONE}). */
    public long helperProgressPerTickFixed() {
        return Fixed.ONE * helperSpeedPercent / 100; // exact for 50 %: ONE/2
    }

    /** The next step of a type's ladder, or null at the top. */
    public BuildingDef nextStepOf(String typeId) {
        type(typeId);
        return nextStep.get(typeId);
    }

    public List<BuildingDef> defs() {
        return defs;
    }

    public BuildingDef type(String id) {
        BuildingDef def = defsById.get(id);
        if (def == null) {
            throw new IllegalArgumentException("unknown building type: " + id);
        }
        return def;
    }

    public boolean hasType(String id) {
        return defsById.containsKey(id);
    }

    /** Same as {@link #hasType}; null-safe. */
    public boolean has(String id) {
        return id != null && defsById.containsKey(id);
    }

    /** The first ladder step of the hero's home (docs/09: the hero's
     *  burrow), or null when the table has none. */
    public BuildingDef heroHomeStart() {
        for (BuildingDef def : defs) {
            if (def.isHeroHome() && def.stepNumber() == 1) {
                return def;
            }
        }
        return null;
    }

    /** True for the {@link #none()} table — role-only engines. */
    public boolean isEmpty() {
        return defs.isEmpty();
    }

    /** Empty table — role-only engines (synthetic tests, pre-data builds). */
    public static Buildings none() {
        return new Buildings(List.of(), null, null, 0, null);
    }

    /** Parses + validates the building table against an economy table. */
    public static Buildings fromJson(InputStream in, Balance balance) {        try {
            ObjectMapper mapper = new ObjectMapper();
            Raw raw = mapper.readValue(in, Raw.class);
            return of(raw, balance);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read building table", e);
        }
    }

    /** Visible for tests: validates and builds from already-parsed parts. */
    public static Buildings of(Raw raw, Balance balance) {
        if (raw == null || raw.buildings == null || raw.buildings.isEmpty()) {
            throw new IllegalArgumentException("building table needs at least one definition");
        }
        return new Buildings(raw.buildings, balance, raw.builderRole, raw.helperSpeedPercent,
                raw.maintenance);
    }

    private void validate(BuildingDef def, Balance balance) {
        if (def.id == null || !def.id.matches("[a-z][a-z0-9_-]*")) {
            throw new IllegalArgumentException("building id missing or not machine-style: " + def.id);
        }
        def.progressCostLong();
        if (def.hosts != null && !balance.hasRole(def.hosts)) {
            throw new IllegalArgumentException("building " + def.id + " hosts unknown role: " + def.hosts);
        }
        if (def.hosts == null && def.slotCount() > 0) {
            throw new IllegalArgumentException("building " + def.id + ": slots without hosts");
        }
        if (def.slotCount() < 0) {
            throw new IllegalArgumentException("building " + def.id + ": negative slots");
        }
        if (def.isBasic() && !def.cost.isEmpty()) {
            throw new IllegalArgumentException("building " + def.id + ": basic buildings are free");
        }
        if (def.stepNumber() < 1 || (def.stepNumber() > 1 && def.ladder == null)) {
            throw new IllegalArgumentException("building " + def.id + ": step needs a ladder, from 1");
        }
        if (def.isHeroHome() && def.residentCount() != 1) {
            throw new IllegalArgumentException("building " + def.id + ": a hero home houses exactly 1");
        }
        if (def.residentCount() < 0 || def.defenceValue() < 0) {
            throw new IllegalArgumentException("building " + def.id + ": negative residents/defence");
        }
        if ((def.rankDemandUpTo != null || def.outputBonusPercent != null) && def.residentCount() == 0) {
            throw new IllegalArgumentException("building " + def.id + ": rank demand on a non-home");
        }
        if ((def.rankDemandUpTo != null && def.rankDemandUpTo < 1)
                || (def.outputBonusPercent != null && def.outputBonusPercent < 0)) {
            throw new IllegalArgumentException("building " + def.id + ": bad rank demand / output bonus");
        }
        for (CostEntry entry : def.cost) {
            if (entry.resource() == null || !balance.hasResource(entry.resource())) {
                throw new IllegalArgumentException("building " + def.id
                        + ": cost references unknown resource " + entry.resource());
            }
            if (entry.amount() <= 0) {
                throw new IllegalArgumentException("building " + def.id
                        + ": cost amounts must be positive (" + entry.resource() + ")");
            }
        }
        if (!def.isStartUnlocked() && def.requires.isEmpty()) {
            throw new IllegalArgumentException("building " + def.id
                    + ": locked buildings must declare a 'requires' type");
        }
        if (def.species != null && (def.residentCount() == 0 || def.isHeroHome())) {
            throw new IllegalArgumentException("building " + def.id + ": species on a non-home");
        }
        if (def.minTier() < 0) {
            throw new IllegalArgumentException("building " + def.id + ": negative tier");
        }
        for (String required : def.requires) {
            if (!hasType(required)) {
                throw new IllegalArgumentException("building " + def.id
                        + " requires unknown building type: " + required);
            }
        }
        for (Map.Entry<String, Long> entry : def.capacityBonus().entrySet()) {
            if (!balance.hasResource(entry.getKey())) {
                throw new IllegalArgumentException("building " + def.id
                        + ": capacityBonus for unknown resource " + entry.getKey());
            }
            if (entry.getValue() < 0) {
                throw new IllegalArgumentException("building " + def.id + ": negative capacityBonus");
            }
        }
    }

    /** Ladder steps must run 1..n without gaps or doubles; returns
     *  type id → next step's def. */
    private static Map<String, BuildingDef> ladders(List<BuildingDef> defs) {
        Map<String, Map<Integer, BuildingDef>> byLadder = new LinkedHashMap<>();
        for (BuildingDef def : defs) {
            BuildingDef prev = byLadder.computeIfAbsent(def.ladderId(), k -> new java.util.TreeMap<>())
                    .put(def.stepNumber(), def);
            if (prev != null) {
                throw new IllegalArgumentException("ladder " + def.ladderId() + ": step "
                        + def.stepNumber() + " defined twice");
            }
        }
        Map<String, BuildingDef> next = new LinkedHashMap<>();
        for (Map.Entry<String, Map<Integer, BuildingDef>> ladder : byLadder.entrySet()) {
            int expected = 1;
            BuildingDef below = null;
            for (Map.Entry<Integer, BuildingDef> step : ladder.getValue().entrySet()) {
                if (step.getKey() != expected) {
                    throw new IllegalArgumentException("ladder " + ladder.getKey()
                            + ": steps must run 1, 2, … without gaps");
                }
                if (below != null) {
                    next.put(below.id(), step.getValue());
                }
                below = step.getValue();
                expected++;
            }
        }
        return Map.copyOf(next);
    }

    private Map<String, BuildingDef> index(List<BuildingDef> defs) {
        Map<String, BuildingDef> map = new LinkedHashMap<>();
        for (BuildingDef def : defs) {
            BuildingDef prev = map.put(def.id(), def);
            if (prev != null) {
                throw new IllegalArgumentException("duplicate building id: " + def.id());
            }
        }
        return Map.copyOf(map);
    }

    /** Raw Jackson shape of buildings.json. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class Raw {
        public List<BuildingDef> buildings;
        public String builderRole;
        public Integer helperSpeedPercent;
        public Maintenance maintenance;
    }
}
