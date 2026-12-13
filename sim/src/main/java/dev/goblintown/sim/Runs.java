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

    /** Leader kits of docs/27 §4. */
    public static final String LEADER_STEADY = "steady";
    public static final String LEADER_BANNER = "banner";
    public static final String LEADER_RALLY = "rally";
    private static final List<String> LEADERS = List.of(LEADER_STEADY, LEADER_BANNER, LEADER_RALLY);

    /** Frightening moves and debuffs of docs/27 §3. */
    public static final String MOVE_TERRIFYING_BLOW = "terrifying-blow";
    public static final String MOVE_SMASH = "smash";
    public static final String MOVE_WAR_HORN = "war-horn";
    public static final String MOVE_WEB_OF_FEAR = "web-of-fear";
    /** Not a unit move: the boss zone's fear at the start of its fight. */
    public static final String MOVE_DREAD = "dread";
    private static final List<String> MOVES = List.of(MOVE_TERRIFYING_BLOW, MOVE_SMASH, MOVE_WAR_HORN,
            MOVE_WEB_OF_FEAR);

    /** The four light levels of docs/15. */
    public static final String LIGHT_DARK = "dark";
    public static final String LIGHT_DIM = "dim";
    public static final List<String> LIGHTS = List.of(LIGHT_DARK, LIGHT_DIM, "daylight", "sunlight");

    public static final String SIDE_DEEPKIN = "deepkin";
    public static final String SIDE_HIGHFOLK = "highfolk";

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
    public record Enemy(String id, String name, int health, int power, int actTicks, int weight, String species,
                        String move) {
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

    /** A species' nerve row (docs/27 §3a): side, steadiness (added to the
     *  breaking point) and nerve per action by light level. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpeciesNerve(String side, int steadiness, Map<String, Integer> light) {
        public int light(String level) {
            return light == null ? 0 : light.getOrDefault(level, 0);
        }
    }

    /** The nerve block of runs.json (docs/27). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class Nerve {
        public int startHigh;
        public int startNormal;
        public int startLow;
        public int startFodder;
        public int startEnemy;
        public int victoryGain;
        public int beaconGain;
        public List<Integer> breakByTier;
        public int fodderBreak;
        public int hitScale;
        public int allyFalls;
        public int allyFallsOutranked;
        public int heroHalf;
        public int fearPerAction;
        public int fearActions;
        public int terrifyingBlow;
        public int smash;
        public int dread;
        public int warHorn;
        public int warHornEvery;
        public int killGain;
        public int allyKillGain;
        public int foeBreaksGain;
        public int steadyPercent;
        public int bannerGain;
        public int rallyGain;
        public int shakenBelow;
        public int shakenPowerPercent;
        public Map<String, SpeciesNerve> species;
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
        public Nerve nerve;
        public Map<String, String> leaderKits;
        public Map<String, String> classMoves;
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
        validateNerve();
        if (enemies.isEmpty()) {
            throw new IllegalArgumentException("enemies: the list is empty");
        }
        for (Enemy e : enemies) {
            e.stats().validate("enemy " + e.id());
            if (e.weight() < 0) {
                throw new IllegalArgumentException("enemy " + e.id() + ": negative weight");
            }
            speciesNerve(e.species()); // docs/27: every enemy has a nerve row
            if (e.move() != null && !MOVES.contains(e.move())) {
                throw new IllegalArgumentException("enemy " + e.id() + ": unknown move " + e.move());
            }
        }
        for (Mark m : marks) {
            if (m.healthPercent() < 0 || m.powerPercent() < 0 || m.actPercent() < 0 || m.actPercent() >= 100) {
                throw new IllegalArgumentException("mark " + m.id() + ": bad percents");
            }
        }
    }

    private void validateNerve() {
        Nerve n = raw.nerve;
        if (n == null || n.species == null || n.breakByTier == null || n.breakByTier.size() != 7) {
            throw new IllegalArgumentException("runs: the nerve block needs species rows and 7 breaking points");
        }
        for (int v : List.of(n.startHigh, n.startNormal, n.startLow, n.startFodder, n.startEnemy)) {
            if (v < 0 || v > 100) {
                throw new IllegalArgumentException("runs: nerve start values are 0–100");
            }
        }
        if (n.fearActions < 0 || n.warHornEvery < 1 || n.steadyPercent < 0 || n.steadyPercent > 100
                || n.shakenPowerPercent < 0 || n.shakenPowerPercent > 100 || n.hitScale < 0) {
            throw new IllegalArgumentException("runs: nerve settings out of range");
        }
        for (Map.Entry<String, SpeciesNerve> e : n.species.entrySet()) {
            String side = e.getValue().side();
            if (!SIDE_DEEPKIN.equals(side) && !SIDE_HIGHFOLK.equals(side)) {
                throw new IllegalArgumentException("nerve " + e.getKey() + ": side deepkin or highfolk");
            }
            if (e.getValue().light() != null) {
                for (String l : e.getValue().light().keySet()) {
                    if (!LIGHTS.contains(l)) {
                        throw new IllegalArgumentException("nerve " + e.getKey() + ": unknown light " + l);
                    }
                }
            }
        }
        if (raw.leaderKits != null) {
            for (String k : raw.leaderKits.values()) {
                if (!LEADERS.contains(k)) {
                    throw new IllegalArgumentException("runs: unknown leader kit " + k);
                }
            }
        }
        if (raw.classMoves != null) {
            for (String m : raw.classMoves.values()) {
                if (!MOVES.contains(m)) {
                    throw new IllegalArgumentException("runs: unknown move " + m);
                }
            }
        }
    }

    public Nerve nerve() {
        return raw.nerve;
    }

    /** The nerve row of a species (docs/27 §3a). */
    public SpeciesNerve speciesNerve(String species) {
        SpeciesNerve n = raw.nerve.species.get(species);
        if (n == null) {
            throw new IllegalArgumentException("no nerve row for species " + species + " (docs/27)");
        }
        return n;
    }

    /** The leader kit of a class (docs/27 §4), or null. */
    public String leaderOf(String classId) {
        return classId == null || raw.leaderKits == null ? null : raw.leaderKits.get(classId);
    }

    /** The frightening move of a class (docs/27 §3), or null. */
    public String moveOf(String classId) {
        return classId == null || raw.classMoves == null ? null : raw.classMoves.get(classId);
    }

    /** Classes named by the leader and move tables. */
    public java.util.Set<String> nerveClasses() {
        java.util.Set<String> ids = new java.util.TreeSet<>();
        if (raw.leaderKits != null) {
            ids.addAll(raw.leaderKits.keySet());
        }
        if (raw.classMoves != null) {
            ids.addAll(raw.classMoves.keySet());
        }
        return ids;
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
