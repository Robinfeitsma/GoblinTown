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
 * Phase-1 economy table (H5, data-driven content): the balance tables loaded
 * from plain JSON under {@code data/} at the repo root. Balance edits must
 * never require a code change; nothing in this file may hardcode game
 * constants — those live in the JSON.
 *
 * <p>Units and conversions (DR-0003): rates are expressed in the data files
 * as whole units per <em>second</em> (tick-rate independent) and converted to
 * per-tick Q32.32 fixed-point exactly once, here, at load. {@code capacity}
 * and XP thresholds are whole units.
 */
public final class Balance {

    /**
     * TICKS_PER_SECOND is a save-version constant (DR-0001: the tick economy
     * run rate is recorded in saves). Changing it requires a save migration,
     * never a silent edit.
     */
    public static final int TICKS_PER_SECOND = 60;

    /** A stockpile resource: id + storage cap (whole units → fixed at load). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ResourceDef(String id, long capacity, Integer hoardPoints) {

        public ResourceDef {
            if (hoardPoints != null && hoardPoints < 0) {
                throw new IllegalArgumentException("resource " + id + ": hoardPoints must be ≥ 0 (docs/24)");
            }
        }

        /** Without hoard points (synthetic tables): overflow is worth 0. */
        public ResourceDef(String id, long capacity) {
            this(id, capacity, null);
        }

        /** docs/24: hoard points per unit that overflows a full store at
         *  the member cap. */
        public long hoardPointsPerUnit() {
            return hoardPoints == null ? 0 : hoardPoints;
        }

        public long capFixed() {
            return Fixed.fromUnits(capacity);
        }
    }

    /**
     * A worker role. Phase-1 model (docs/03-idle-loop.md §Formulas, all
     * numbers PLACEHOLDER): a role produces one resource at a flat per-tick
     * rate and accrues XP; level-ups are events, output does not scale yet
     * (keeps Phase-1 production linear so closed-form catch-up is exact).
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RoleDef(
            String id,
            String produces,
            long unitsPerMinute,
            long xpPerSecond,
            long levelUpBaseXp,
            long levelUpXpGrowth,
            Integer rankWeightProduction) {

        /** Without a rank weight (synthetic tables): rank never changes
         *  output. */
        public RoleDef(String id, String produces, long unitsPerMinute, long xpPerSecond,
                       long levelUpBaseXp, long levelUpXpGrowth) {
            this(id, produces, unitsPerMinute, xpPerSecond, levelUpBaseXp, levelUpXpGrowth, null);
        }

        /** docs/12 OQ-6: share of a rank's multiplier that reaches this
         *  role's output, integer percent (0 when absent). */
        public int rankWeightPercent() {
            return rankWeightProduction == null ? 0 : rankWeightProduction;
        }

        /** Per-tick production in Q32.32 fixed: rate·ONE/(60·60), truncated
         *  once, identically on every load (DR-0003; docs/08 rev. 2: rates
         *  are whole units per MINUTE per goblin). */
        public long amountPerTickFixed() {
            return Fixed.fromUnits(unitsPerMinute) / (60L * TICKS_PER_SECOND);
        }

        /** Per-tick XP in Q32.32 fixed (same conversion rule). */
        public long xpPerTickFixed() {
            return Fixed.fromUnits(xpPerSecond) / TICKS_PER_SECOND;
        }

        /**
         * XP pool (fixed-point) at which level {@code n} completes: the
         * CUMULATIVE cost {@code S(n) = n·base + growth·n(n−1)/2} (docs/08
         * rev. 2, C2). Strictly increasing in n — required for the
         * closed-form level-up boundaries in {@link SimEngine#catchUp}.
         * Valid for {@code n < maxLevel()}.
         */
        public long levelThresholdFixed(int level) {
            return Fixed.fromUnits(cumulativeXpUnits(level));
        }

        /**
         * Overflow guard (docs/08 rev. 2, C4): the first level whose
         * cumulative cost no longer fits Q32.32 (DR-0003), capped at the
         * engine's absolute guard. Levels stop here; XP keeps accruing.
         */
        public int maxLevel() {
            long limit = Fixed.unitsFloor(Long.MAX_VALUE);
            int lo = 1;
            int hi = SimEngine.MAX_LEVEL;
            if (cumulativeXpUnitsOrMax(hi - 1) <= limit) {
                return hi;
            }
            // invariant: S(lo − 1) fits (S(0) = 0), S(hi − 1) does not
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (cumulativeXpUnitsOrMax(mid - 1) <= limit) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            return lo;
        }

        private long cumulativeXpUnits(int level) {
            long n = level;
            return Math.addExact(Math.multiplyExact(n, levelUpBaseXp),
                    Math.multiplyExact(levelUpXpGrowth, n * (n - 1) / 2));
        }

        private long cumulativeXpUnitsOrMax(int level) {
            try {
                return cumulativeXpUnits(level);
            } catch (ArithmeticException overflow) {
                return Long.MAX_VALUE;
            }
        }
    }

    private final List<ResourceDef> resources;
    private final List<RoleDef> roles;
    private final Map<String, ResourceDef> resourcesById;
    private final Map<String, RoleDef> rolesById;
    private final Map<String, Long> foundingSupplies;
    private final Offline offline;

    /**
     * Offline / return-report tuning (docs/11 §Absence → ticks), whole
     * seconds in the table. The sim never reads a clock: these are plain
     * durations the HOST compares its wall-clock absence against, exposed
     * in ticks.
     */
    public record Offline(long reportThresholdSeconds, long absenceCapSeconds) {
    }

    private Balance(List<ResourceDef> resources, List<RoleDef> roles,
                    Map<String, Long> foundingSupplies, Offline offline) {
        this.offline = offline;
        this.resources = List.copyOf(resources);
        this.roles = List.copyOf(roles);
        this.resourcesById = index(this.resources, ResourceDef::id, "resource");
        this.rolesById = index(this.roles, RoleDef::id, "role");
        this.foundingSupplies = validateSupplies(foundingSupplies, this.resourcesById);
        for (RoleDef role : this.roles) {
            if (role.produces() != null && !resourcesById.containsKey(role.produces())) {
                throw new IllegalArgumentException("role " + role.id()
                        + " produces unknown resource: " + role.produces());
            }
        }
    }

    /**
     * The stockpile a fresh founding starts with, in whole units (docs/09:
     * the Phase-2a stand-in for founding map-node loot; the real founding
     * economy comes with world-gen). Clamped at the resource's cap — a
     * founding supply above capacity would create an instant StockpileFull.
     */
    public long foundingSupply(String resourceId) {
        long units = foundingSupplies.getOrDefault(resourceId, 0L);
        return Math.min(units, resource(resourceId).capacity());
    }

    public List<ResourceDef> resources() {
        return resources;
    }

    /** Minimum absence, in ticks, that shows a return report (docs/11). */
    public long reportThresholdTicks() {
        return requireOffline().reportThresholdSeconds() * TICKS_PER_SECOND;
    }

    /** Longest absence, in ticks, that offline catch-up simulates (docs/11). */
    public long absenceCapTicks() {
        return requireOffline().absenceCapSeconds() * TICKS_PER_SECOND;
    }

    private Offline requireOffline() {
        if (offline == null) {
            throw new IllegalStateException("balance table has no 'offline' block (docs/11)");
        }
        return offline;
    }

    public List<RoleDef> roles() {
        return roles;
    }

    public ResourceDef resource(String id) {
        ResourceDef def = resourcesById.get(id);
        if (def == null) {
            throw new IllegalArgumentException("unknown resource: " + id);
        }
        return def;
    }

    public RoleDef role(String id) {
        RoleDef def = rolesById.get(id);
        if (def == null) {
            throw new IllegalArgumentException("unknown role: " + id);
        }
        return def;
    }

    /** For cross-table validation (e.g. the buildings loader). */
    public boolean hasResource(String id) {
        return resourcesById.containsKey(id);
    }

    /** For cross-table validation (e.g. the buildings loader). */
    public boolean hasRole(String id) {
        return rolesById.containsKey(id);
    }

    /** Parses + validates a balance table from JSON. Throws
     *  {@link IllegalArgumentException} on structural or semantic errors —
     *  invalid data is a load-time validation error (rules/02 §Java). */
    public static Balance fromJson(InputStream in) {
        try {
            ObjectMapper mapper = new ObjectMapper();
            Raw raw = mapper.readValue(in, Raw.class);
            return of(raw);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read balance table", e);
        }
    }

    /** Visible for tests: validates and builds from already-parsed parts. */
    public static Balance of(Raw raw) {
        if (raw.resources == null || raw.resources.isEmpty()) {
            throw new IllegalArgumentException("balance table needs at least one resource");
        }
        if (raw.roles == null || raw.roles.isEmpty()) {
            throw new IllegalArgumentException("balance table needs at least one role");
        }
        for (ResourceDef r : raw.resources) {
            requireId(r.id(), "resource");
            if (r.capacity() < 0 || r.capacity() > Fixed.unitsFloor(Long.MAX_VALUE)) {
                throw new IllegalArgumentException("resource " + r.id() + ": capacity out of range");
            }
        }
        for (RoleDef role : raw.roles) {
            requireId(role.id(), "role");
            if (role.unitsPerMinute() < 0 || role.xpPerSecond() < 0
                    || role.levelUpBaseXp() <= 0 || role.levelUpXpGrowth() < 0) {
                throw new IllegalArgumentException("role " + role.id() + ": rates/thresholds out of range");
            }
        }
        if (raw.offline != null) {
            Offline o = raw.offline;
            // cap in ticks must fit an int catch-up chunk loop comfortably and
            // never undercut the threshold (a reported absence is simulated)
            if (o.reportThresholdSeconds() < 0 || o.absenceCapSeconds() <= 0
                    || o.absenceCapSeconds() < o.reportThresholdSeconds()
                    || o.absenceCapSeconds() > 365L * 24 * 3600) {
                throw new IllegalArgumentException("offline: need 0 <= reportThresholdSeconds"
                        + " <= absenceCapSeconds <= 1 year");
            }
        }
        Balance balance = new Balance(raw.resources, raw.roles, raw.foundingSupplies == null
                ? Map.of() : raw.foundingSupplies, raw.offline);
        balance.boons = raw.boons == null ? Boons.NONE : raw.boons.validated();
        return balance;
    }

    private Boons boons = Boons.NONE;

    /** docs/25: the boon ladder table (empty without a boons block). */
    public Boons boons() {
        return boons;
    }

    /** docs/25: one boon ladder. {@code effect} is production, storage,
     *  building or joining; {@code maxPercent} null = no limit. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BoonDef(String id, String effect, int percentPerLevel, Integer maxPercent) {
        public static final String PRODUCTION = "production";
        public static final String STORAGE = "storage";
        public static final String BUILDING = "building";
        public static final String JOINING = "joining";

        /** Highest level whose effect still changes anything. */
        public int maxLevel() {
            return maxPercent == null ? Integer.MAX_VALUE : maxPercent / percentPerLevel;
        }
    }

    /** docs/25: horde members per +1 defence, species weights (default 1). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HordeDefence(int membersPerDefence, Map<String, Integer> speciesWeight) {
        public HordeDefence {
            speciesWeight = speciesWeight == null ? Map.of() : Map.copyOf(speciesWeight);
        }
    }

    /** docs/25: the boons block of economy.json. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Boons(long baseCost, List<BoonDef> list, HordeDefence hordeDefence,
                        int fodderPerRun, int vanguard, int wipeHoardPercent, int wipeHordeSurvivalPercent,
                        Integer migrationMinTier, int wipeDeathPercent) {
        public static final Boons NONE = new Boons(0, List.of(), null, 0, 0, 0, 0, null, 0);

        public Boons {
            list = list == null ? List.of() : List.copyOf(list);
        }

        Boons validated() {
            if (baseCost <= 0 && !list.isEmpty()) {
                throw new IllegalArgumentException("boons: baseCost must be > 0");
            }
            java.util.Set<String> ids = new java.util.HashSet<>();
            java.util.Set<String> effects = new java.util.HashSet<>();
            for (BoonDef b : list) {
                requireId(b.id(), "boon");
                if (!ids.add(b.id())) {
                    throw new IllegalArgumentException("duplicate boon id: " + b.id());
                }
                if (!List.of(BoonDef.PRODUCTION, BoonDef.STORAGE, BoonDef.BUILDING, BoonDef.JOINING)
                        .contains(b.effect()) || !effects.add(b.effect())) {
                    throw new IllegalArgumentException("boon " + b.id() + ": unknown or repeated effect " + b.effect());
                }
                if (b.percentPerLevel() <= 0 || (b.maxPercent() != null && b.maxPercent() < b.percentPerLevel())) {
                    throw new IllegalArgumentException("boon " + b.id() + ": bad percents");
                }
                if (BoonDef.JOINING.equals(b.effect()) && (b.maxPercent() == null || b.maxPercent() >= 100)) {
                    throw new IllegalArgumentException("boon " + b.id() + ": joining needs maxPercent < 100");
                }
            }
            if (vanguard < 0 || (migrationMinTier != null && migrationMinTier < 0)) {
                throw new IllegalArgumentException("boons: vanguard and migrationMinTier must be ≥ 0");
            }
            if (hordeDefence != null && hordeDefence.membersPerDefence() < 1) {
                throw new IllegalArgumentException("boons: hordeDefence.membersPerDefence must be ≥ 1");
            }
            return this;
        }

        public BoonDef boon(String id) {
            for (BoonDef b : list) {
                if (b.id().equals(id)) {
                    return b;
                }
            }
            throw new IllegalArgumentException("unknown boon: " + id + " (docs/25)");
        }

        /** The boon with {@code effect}, or null. */
        public BoonDef byEffect(String effect) {
            for (BoonDef b : list) {
                if (b.effect().equals(effect)) {
                    return b;
                }
            }
            return null;
        }

        /** Hoard points level {@code level} costs: baseCost × 2^(level − 1),
         *  or −1 when it does not fit the hoard (Q32.32). */
        public long costPoints(int level) {
            if (level < 1 || level > 62) {
                return -1;
            }
            long cost = baseCost << (level - 1);
            if ((cost >> (level - 1)) != baseCost || cost > Fixed.unitsFloor(Long.MAX_VALUE)) {
                return -1;
            }
            return cost;
        }
    }

    private static Map<String, Long> validateSupplies(Map<String, Long> supplies,
                                                      Map<String, ResourceDef> resourcesById) {
        for (Map.Entry<String, Long> entry : supplies.entrySet()) {
            if (!resourcesById.containsKey(entry.getKey())) {
                throw new IllegalArgumentException("founding supply for unknown resource: " + entry.getKey());
            }
            if (entry.getValue() < 0) {
                throw new IllegalArgumentException("negative founding supply: " + entry.getKey());
            }
        }
        return Map.copyOf(supplies);
    }

    private static void requireId(String id, String kind) {
        if (id == null || !id.matches("[a-z][a-z0-9_-]*")) {
            throw new IllegalArgumentException(kind + " id missing or not machine-style: " + id);
        }
    }

    private static <T> Map<String, T> index(List<T> defs, java.util.function.Function<T, String> id,
                                            String kind) {
        Map<String, T> map = new LinkedHashMap<>();
        for (T def : defs) {
            String key = id.apply(def);
            T prev = map.put(key, def);
            if (prev != null) {
                throw new IllegalArgumentException("duplicate " + kind + " id: " + key);
            }
        }
        return Map.copyOf(map);
    }

    /** Raw Jackson shape of economy.json. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class Raw {
        public Boons boons;
        public List<ResourceDef> resources;
        public List<RoleDef> roles;
        public Map<String, Long> foundingSupplies;
        public Offline offline;
    }
}
