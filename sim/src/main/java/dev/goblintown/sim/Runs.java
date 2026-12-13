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
 * The run tables of docs/26 (run system v1): {@code data/runs.json},
 * {@code data/enemies.json} and {@code data/marks.json}. Plain data,
 * validated at load; all numbers PLACEHOLDER.
 */
public final class Runs {

    /** Kits of docs/26 §4. */
    public static final String KIT_RANGED = "ranged";
    public static final String KIT_WEAKEST = "weakest";
    public static final String KIT_GUARD = "guard";
    public static final String KIT_FRENZY = "frenzy";
    public static final String KIT_HEAL = "heal";
    private static final List<String> KITS = List.of(KIT_RANGED, KIT_WEAKEST, KIT_GUARD, KIT_FRENZY, KIT_HEAL);

    /** Base combat stats at rank multiplier 100 % (docs/26 §3). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Stats(int health, int power, int actTicks) {
        void validate(String who) {
            if (health < 1 || power < 0 || actTicks < 1) {
                throw new IllegalArgumentException(who + ": combat stats need health ≥ 1, power ≥ 0, actTicks ≥ 1");
            }
        }
    }

    /** One row of the depth table (docs/26 §2). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Depth(int depth, int layers, int widthMin, int widthMax, int rankMin, int rankMax,
                        int foesMin, int foesMax) {
    }

    /** An enemy species (docs/26 §3) and its share of encounters. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Enemy(String id, String name, int health, int power, int actTicks, int weight) {
        public Stats stats() {
            return new Stats(health, power, actTicks);
        }
    }

    /** A mark of the v1 pool (docs/26 §6, docs/12). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Mark(String id, String name, int healthPercent, int powerPercent, int actPercent) {
    }

    /** Renown from runs (docs/12 sources table). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Renown(int success, int partial, int killBase, int killCap) {
    }

    /** Raw shape of runs.json. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class RunsRaw {
        public int squadLimit;
        public int fodderLimit;
        public int rationsPerUnit;
        public List<Depth> depths;
        public Map<String, Integer> zoneWeights;
        public int travelSeconds;
        public int fightGuardTicks;
        public Map<String, Integer> loot;
        public int beaconHealPercent;
        public int retreatHeroPercent;
        public String warriorRole;
        public int nonWarriorWeightPercent;
        public int moraleCombatPercent;
        public int frenzyPowerPercent;
        public int guardDamagePercent;
        public int healPowerTimes;
        public Renown renown;
        public Map<String, String> classKits;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class EnemiesRaw {
        public List<Enemy> enemies;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class MarksRaw {
        public List<Mark> marks;
    }

    private final boolean enabled;
    private final RunsRaw raw;
    private final List<Enemy> enemies;
    private final List<Mark> marks;

    private Runs(boolean enabled, RunsRaw raw, List<Enemy> enemies, List<Mark> marks) {
        this.enabled = enabled;
        this.raw = raw;
        this.enemies = enemies;
        this.marks = marks;
    }

    /** No run tables: runs are refused, promotions draw no marks. */
    public static Runs none() {
        return new Runs(false, null, List.of(), List.of());
    }

    public static Runs fromJson(InputStream runsJson, InputStream enemiesJson, InputStream marksJson) {
        ObjectMapper mapper = new ObjectMapper();
        try {
            RunsRaw r = mapper.readValue(runsJson, RunsRaw.class);
            EnemiesRaw e = mapper.readValue(enemiesJson, EnemiesRaw.class);
            MarksRaw m = mapper.readValue(marksJson, MarksRaw.class);
            Runs runs = new Runs(true, r, e.enemies == null ? List.of() : List.copyOf(e.enemies),
                    m.marks == null ? List.of() : List.copyOf(m.marks));
            runs.validate();
            return runs;
        } catch (IOException ex) {
            throw new UncheckedIOException("run tables unreadable", ex);
        }
    }

    private void validate() {
        if (raw.squadLimit < 1 || raw.fodderLimit < 0 || raw.rationsPerUnit < 0) {
            throw new IllegalArgumentException("runs: squadLimit ≥ 1, fodderLimit and rationsPerUnit ≥ 0");
        }
        if (raw.depths == null || raw.depths.isEmpty()) {
            throw new IllegalArgumentException("runs: the depth table is empty");
        }
        for (int i = 0; i < raw.depths.size(); i++) {
            Depth d = raw.depths.get(i);
            if (d.depth() != i + 1 || d.layers() < 2 || d.widthMin() < 1 || d.widthMax() < d.widthMin()
                    || d.rankMin() < 1 || d.rankMax() < d.rankMin() || d.rankMax() + 1 > 15
                    || d.foesMin() < 1 || d.foesMax() < d.foesMin()) {
                throw new IllegalArgumentException("runs: bad depth row " + (i + 1));
            }
        }
        if (raw.zoneWeights == null || raw.zoneWeights.values().stream().mapToInt(Integer::intValue).sum() <= 0) {
            throw new IllegalArgumentException("runs: zoneWeights must add up to more than 0");
        }
        for (String z : raw.zoneWeights.keySet()) {
            if (!List.of(RunState.ZONE_ENCOUNTER, RunState.ZONE_ROOM, RunState.ZONE_BEACON).contains(z)) {
                throw new IllegalArgumentException("runs: unknown zone type " + z);
            }
        }
        if (raw.travelSeconds < 0 || raw.fightGuardTicks < 1 || raw.loot == null || raw.renown == null
                || raw.warriorRole == null || raw.healPowerTimes < 0 || raw.guardDamagePercent < 0
                || raw.retreatHeroPercent < 0 || raw.retreatHeroPercent > 100) {
            throw new IllegalArgumentException("runs: missing or out-of-range settings");
        }
        if (raw.classKits != null) {
            for (String kit : raw.classKits.values()) {
                if (!KITS.contains(kit)) {
                    throw new IllegalArgumentException("runs: unknown kit " + kit);
                }
            }
        }
        if (enemies.isEmpty()) {
            throw new IllegalArgumentException("enemies: the list is empty");
        }
        for (Enemy e : enemies) {
            e.stats().validate("enemy " + e.id());
            if (e.weight() < 0) {
                throw new IllegalArgumentException("enemy " + e.id() + ": negative weight");
            }
        }
        for (Mark m : marks) {
            if (m.healthPercent() < 0 || m.powerPercent() < 0 || m.actPercent() < 0 || m.actPercent() >= 100) {
                throw new IllegalArgumentException("mark " + m.id() + ": bad percents");
            }
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public RunsRaw settings() {
        return raw;
    }

    public List<Depth> depths() {
        return raw.depths;
    }

    public Depth depth(int depth) {
        if (!enabled || depth < 1 || depth > raw.depths.size()) {
            throw new IllegalArgumentException("no dungeon depth " + depth + " (docs/26 §2: 1–"
                    + (enabled ? raw.depths.size() : 0) + ")");
        }
        return raw.depths.get(depth - 1);
    }

    public List<Enemy> enemies() {
        return enemies;
    }

    public Enemy enemy(String id) {
        for (Enemy e : enemies) {
            if (e.id().equals(id)) {
                return e;
            }
        }
        throw new IllegalArgumentException("unknown enemy: " + id);
    }

    public List<Mark> marks() {
        return marks;
    }

    public Mark mark(String id) {
        for (Mark m : marks) {
            if (m.id().equals(id)) {
                return m;
            }
        }
        throw new IllegalArgumentException("unknown mark: " + id);
    }

    /** class id → kit (absent = baseline). */
    public Map<String, String> classKits() {
        return raw == null || raw.classKits == null ? Map.of() : java.util.Collections.unmodifiableMap(
                new LinkedHashMap<>(raw.classKits));
    }

    /** The kit of a class, or null (baseline). */
    public String kitOf(String classId) {
        return classId == null ? null : classKits().get(classId);
    }
}
