package dev.goblintown.sim;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The people tables (H5): {@code data/personnel.json} (joining, starting
 * loyalty, spawn-rank odds — docs/16, docs/17, docs/13),
 * {@code data/classes.json} (classes and spawn odds — docs/14) and
 * {@code data/names.json} (names — docs/16 OQ-8), {@code data/ranks.json}
 * (the rank ladder — docs/12). Validated against the
 * economy and building tables at load (rules/02 §2).
 *
 * <p>{@link #none()} is the role-only stand-in for synthetic tests: no
 * joining, no rolls.
 */
public final class People {

    /** One class (docs/14). {@code produces}: resource made instead of the
     *  role's own (Forager), or {@code null}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ClassDef(String id, String role, List<String> species, int weight, String produces) {
        public ClassDef {
            species = species == null ? List.of() : List.copyOf(species);
        }

        public boolean openTo(String speciesId) {
            return species.contains(speciesId);
        }
    }

    /** Joining route numbers: seconds until arrival, starting loyalty band
     *  (inclusive), cost (hall only). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Route(long attractSeconds, long seconds, List<Buildings.CostEntry> cost,
                        List<Integer> alignment) {
        public Route {
            cost = cost == null ? List.of() : List.copyOf(cost);
            alignment = alignment == null ? List.of() : List.copyOf(alignment);
        }
    }

    /** One rung of the ladder (docs/12): multiplier in percent, cumulative
     *  renown to be promoted into it. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RankDef(int rank, String name, int multiplier, long renown, String behaviour, String loot) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class RanksRaw {
        public int memberCap;
        public int heroCap;
        public long workRenownPerHour;
        public List<RankDef> ranks;
    }

    /** docs/17 town rules (user-approved 2026-12-12). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Allegiance(long pullPerHour, int kinPercent, long idleGraceSeconds, long idleLossPerHour,
                             int desertBelow, int desertChancePerPointPercent, long rollEverySeconds,
                             long homelessLossPerHour, long belowDemandLossPerHour, int homelessFreeUpToRank,
                             int wellHousedGainPerHourPercent) {
    }

    /** docs/20 eating. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Upkeep(String resource, int startsWithHallStep, Map<String, Integer> foodPerMinute) {
    }

    /** docs/20 saturation, whole points per hour; hungry below the line. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Saturation(int risePerHour, int fallPerHour, int hungryBelow) {
    }

    /** docs/20 morale points, bands and births. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Morale(int halfMaintained, int fed, int hungry, int homeless, int belowDemand,
                         int lowBelow, int highFrom, int lowLossPerHourPercent, long birthEverySeconds,
                         int birthRank, List<Integer> birthLoyalty) {
    }

    /** docs/20 §6 hunting and the retrain offer. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Hunting(String role, String resource, int ratePercent, long retrainAfterSeconds,
                          String retrainClass) {
    }

    /** docs/19 housing effects (user-approved 2026-12-12). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Housing(int belowDemandPercent) {
    }

    /**
     * docs/23 species rules: roles it can work (docs/13 OQ-3; empty = all),
     * the joining multiplier (wanderer
     * wait, hall recruit cost and time) and its work bonuses in percent.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpeciesDef(List<String> roles, int joinMultiplier,
                             Map<String, Integer> workPercent, int buildPercent, int maintenancePercent,
                             Runs.Stats combat) {

        public SpeciesDef(List<String> roles, int joinMultiplier, Map<String, Integer> workPercent,
                          int buildPercent, int maintenancePercent) {
            this(roles, joinMultiplier, workPercent, buildPercent, maintenancePercent, null);
        }

        public SpeciesDef {
            roles = roles == null ? List.of() : List.copyOf(roles);
            workPercent = workPercent == null ? Map.of() : Map.copyOf(workPercent);
            joinMultiplier = Math.max(joinMultiplier, 1);
        }

        /** Neutral rules: every role, no bonuses. */
        static final SpeciesDef NEUTRAL = new SpeciesDef(List.of(), 1, Map.of(), 0, 0);

        public boolean canWork(String role) {
            return roles.isEmpty() || roles.contains(role);
        }

        public int workBonus(String role) {
            return workPercent.getOrDefault(role, 0);
        }
    }

    /** docs/24: joining slows town-wide with size. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Joining(int sizeK, int power, Integer memberCap) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class PersonnelRaw {
        public Joining joining;
        public Map<String, SpeciesDef> species;
        public Allegiance allegiance;
        public Housing housing;
        public Upkeep upkeep;
        public Saturation saturation;
        public Morale morale;
        public Hunting hunting;
        public String homelessDigs;
        public Route wanderer;
        public Route hallRecruit;
        public Map<String, Map<String, Integer>> rankOdds;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class ClassesRaw {
        public Map<String, Map<String, Integer>> callings;
        public int multiclassPermille;
        public List<ClassDef> classes;
    }

    private final boolean enabled;
    private final String homelessDigs;
    private final Route wanderer;
    private final Route hallRecruit;
    private final Map<String, Map<Integer, Integer>> rankOdds;
    private final Map<String, Map<String, Integer>> callings;
    private final int multiclassPermille;
    private final List<ClassDef> classes;
    private final Map<String, ClassDef> classesById;
    private final Map<String, List<String>> names;
    private final List<RankDef> ranks;
    private final int memberCap;
    private final int heroCap;
    private final long workRenownPerHour;
    private Allegiance allegiance;
    private Housing housing = new Housing(0);
    private Upkeep upkeep;
    private Saturation saturation;
    private Morale morale;
    private Hunting hunting;
    private Map<String, SpeciesDef> species = Map.of();
    private Joining joining;

    private People(boolean enabled, String homelessDigs, Route wanderer, Route hallRecruit,
                   Map<String, Map<Integer, Integer>> rankOdds,
                   Map<String, Map<String, Integer>> callings, int multiclassPermille,
                   List<ClassDef> classes, Map<String, List<String>> names, RanksRaw ranks) {
        this.enabled = enabled;
        this.homelessDigs = homelessDigs;
        this.wanderer = wanderer;
        this.hallRecruit = hallRecruit;
        this.rankOdds = rankOdds;
        this.callings = callings;
        this.multiclassPermille = multiclassPermille;
        this.classes = List.copyOf(classes);
        this.classesById = new LinkedHashMap<>();
        for (ClassDef c : this.classes) {
            if (classesById.put(c.id(), c) != null) {
                throw new IllegalArgumentException("duplicate class id: " + c.id());
            }
        }
        this.names = names;
        this.ranks = ranks == null ? List.of() : List.copyOf(ranks.ranks);
        this.memberCap = ranks == null ? 0 : ranks.memberCap;
        this.heroCap = ranks == null ? 0 : ranks.heroCap;
        this.workRenownPerHour = ranks == null ? 0 : ranks.workRenownPerHour;
    }

    /** Role-only tables (synthetic tests): no joining, no rolls. */
    private Runs runs = Runs.none();

    /** docs/26: attaches the run tables (runs, enemies, marks); returns
     *  this. Load-time only, like the other tables. */
    public People withRuns(InputStream runsJson, InputStream enemiesJson, InputStream marksJson) {
        this.runs = Runs.fromJson(runsJson, enemiesJson, marksJson);
        for (Map.Entry<String, SpeciesDef> e : species.entrySet()) {
            if (e.getValue().combat() == null) {
                throw new IllegalArgumentException("species " + e.getKey() + ": no combat stats (docs/26)");
            }
        }
        for (String cls : runs.classKits().keySet()) {
            classDef(cls); // known classes only
        }
        for (String cls : runs.nerveClasses()) {
            classDef(cls); // docs/27 leader kits and moves: known classes only
        }
        for (String sp : species.keySet()) {
            runs.speciesNerve(sp); // docs/27 §3a: every species has a nerve row
        }
        return this;
    }

    /** docs/26: the run tables, or {@link Runs#none()}. */
    public Runs runs() {
        return runs;
    }

    public static People none() {
        return new People(false, null, null, null, Map.of(), Map.of(), 0, List.of(), Map.of(), null);
    }

    public static People fromJson(InputStream personnel, InputStream classesJson, InputStream namesJson,
                                  InputStream ranksJson, Balance balance, Buildings buildings) {
        ObjectMapper mapper = new ObjectMapper();
        try {
            PersonnelRaw p = mapper.readValue(personnel, PersonnelRaw.class);
            ClassesRaw c = mapper.readValue(classesJson, ClassesRaw.class);
            RanksRaw ladder = mapper.readValue(ranksJson, RanksRaw.class);
            Map<String, Object> rawNames = mapper.readValue(namesJson,
                    new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() { });
            Map<String, List<String>> names = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : rawNames.entrySet()) {
                if (e.getKey().startsWith("$")) {
                    continue;
                }
                List<String> list = new ArrayList<>();
                for (Object o : (List<?>) e.getValue()) {
                    list.add((String) o);
                }
                if (list.isEmpty()) {
                    throw new IllegalArgumentException("names: empty list for " + e.getKey());
                }
                names.put(e.getKey(), List.copyOf(list));
            }
            Map<String, Map<Integer, Integer>> odds = new LinkedHashMap<>();
            for (Map.Entry<String, Map<String, Integer>> e : p.rankOdds.entrySet()) {
                Map<Integer, Integer> byRank = new LinkedHashMap<>();
                for (Map.Entry<String, Integer> r : e.getValue().entrySet()) {
                    int rank = Integer.parseInt(r.getKey());
                    if (rank < 1 || rank > 15 || r.getValue() < 0) {
                        throw new IllegalArgumentException("rankOdds " + e.getKey() + ": bad entry " + r);
                    }
                    byRank.put(rank, r.getValue());
                }
                odds.put(e.getKey(), byRank);
            }
            People people = new People(true, p.homelessDigs, p.wanderer, p.hallRecruit, odds,
                    c.callings, c.multiclassPermille, c.classes, names, ladder);
            people.allegiance = p.allegiance;
            people.housing = p.housing == null ? new Housing(0) : p.housing;
            people.upkeep = p.upkeep;
            people.saturation = p.saturation;
            people.morale = p.morale;
            people.hunting = p.hunting;
            people.species = p.species == null ? Map.of()
                    : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(p.species));
            people.joining = p.joining;
            people.validate(balance, buildings);
            return people;
        } catch (IOException e) {
            throw new UncheckedIOException("people tables unreadable", e);
        }
    }

    private void validate(Balance balance, Buildings buildings) {
        if (!buildings.has(homelessDigs) || buildings.type(homelessDigs).residentCount() < 1
                || !buildings.type(homelessDigs).isBasic()) {
            throw new IllegalArgumentException("homelessDigs must be a basic home: " + homelessDigs);
        }
        for (Route route : List.of(wanderer, hallRecruit)) {
            if (route.alignment().size() != 2 || route.alignment().get(0) > route.alignment().get(1)
                    || route.alignment().get(0) < -100 || route.alignment().get(1) > 100) {
                throw new IllegalArgumentException("alignment band must be [low, high] in −100…100");
            }
            for (Buildings.CostEntry cost : route.cost()) {
                if (!balance.hasResource(cost.resource())) {
                    throw new IllegalArgumentException("route cost: unknown resource " + cost.resource());
                }
            }
        }
        if (wanderer.attractSeconds() <= 0 || hallRecruit.seconds() <= 0) {
            throw new IllegalArgumentException("arrival times must be positive");
        }
        for (ClassDef c : classes) {
            if (c.produces() != null && !balance.hasResource(c.produces())) {
                throw new IllegalArgumentException("class " + c.id() + " produces unknown " + c.produces());
            }
            if (c.weight() < 0) {
                throw new IllegalArgumentException("class " + c.id() + ": negative weight");
            }
        }
        for (Map.Entry<String, Map<String, Integer>> e : callings.entrySet()) {
            for (String role : e.getValue().keySet()) {
                if (classesOf(role, e.getKey()).isEmpty()) {
                    throw new IllegalArgumentException("calling " + role + " has no class open to "
                            + e.getKey());
                }
            }
        }
        if (allegiance == null || allegiance.kinPercent() < 0 || allegiance.idleGraceSeconds() < 0
                || allegiance.desertChancePerPointPercent() < 0 || allegiance.rollEverySeconds() <= 0) {
            throw new IllegalArgumentException("personnel: allegiance block missing or invalid");
        }
        if (allegiance.homelessLossPerHour() < 0 || allegiance.belowDemandLossPerHour() < 0
                || housing.belowDemandPercent() < -100 || housing.belowDemandPercent() > 0) {
            throw new IllegalArgumentException("personnel: housing numbers invalid");
        }
        if (upkeep != null && (!balance.hasResource(upkeep.resource()) || upkeep.foodPerMinute() == null
                || upkeep.startsWithHallStep() < 1
                || upkeep.foodPerMinute().values().stream().anyMatch(v -> v == null || v < 0))) {
            throw new IllegalArgumentException("personnel: upkeep block invalid");
        }
        if ((upkeep == null) != (saturation == null) || (upkeep == null) != (morale == null)) {
            throw new IllegalArgumentException("personnel: upkeep, saturation and morale come together");
        }
        if (saturation != null && (saturation.risePerHour() < 0 || saturation.fallPerHour() < 0
                || saturation.hungryBelow() < 0 || saturation.hungryBelow() > 100)) {
            throw new IllegalArgumentException("personnel: saturation block invalid");
        }
        if (morale != null && (morale.birthEverySeconds() <= 0 || morale.birthRank() < 1
                || morale.birthLoyalty() == null || morale.birthLoyalty().size() != 2
                || morale.birthLoyalty().get(0) > morale.birthLoyalty().get(1)
                || morale.lowLossPerHourPercent() < 0)) {
            throw new IllegalArgumentException("personnel: morale block invalid");
        }
        if (hunting != null && (!balance.hasRole(hunting.role()) || !balance.hasResource(hunting.resource())
                || hunting.ratePercent() < 0 || hunting.retrainAfterSeconds() < 0
                || !hasClass(hunting.retrainClass()))) {
            throw new IllegalArgumentException("personnel: hunting block invalid");
        }
        for (Map.Entry<String, SpeciesDef> e : species.entrySet()) {
            SpeciesDef def = e.getValue();
            if (def.buildPercent() <= -100 || def.maintenancePercent() < -100
                    || def.workPercent().values().stream().anyMatch(v -> v == null || v <= -100)) {
                throw new IllegalArgumentException("species " + e.getKey() + ": bonuses must stay above −100 %");
            }
            if (!names.containsKey(e.getKey()) || !callings.containsKey(e.getKey())
                    || !rankOdds.containsKey(e.getKey())) {
                throw new IllegalArgumentException("species " + e.getKey() + " needs names, callings and rank odds");
            }
        }
        for (Buildings.BuildingDef def : buildings.defs()) {
            if (def.homeSpecies() != null && !species.containsKey(def.homeSpecies())) {
                throw new IllegalArgumentException("home " + def.id() + " houses unknown species "
                        + def.homeSpecies());
            }
        }
        if (joining != null && (joining.sizeK() < 1 || joining.power() < 0 || joining.power() > 4)) {
            throw new IllegalArgumentException("joining: sizeK ≥ 1 and power 0..4");
        }
        if (joining != null && joining.memberCap() != null && joining.memberCap() < 2) {
            throw new IllegalArgumentException("joining: memberCap must be ≥ 2");
        }
        if (ranks.isEmpty()) {
            throw new IllegalArgumentException("ranks: the ladder is empty");
        }
        long previous = -1;
        for (int i = 0; i < ranks.size(); i++) {
            RankDef rank = ranks.get(i);
            if (rank.rank() != i + 1 || rank.multiplier() <= 0 || rank.renown() <= previous) {
                throw new IllegalArgumentException("ranks: rung " + (i + 1)
                        + " must be numbered in order, with a positive multiplier and rising renown");
            }
            previous = rank.renown();
        }
        if (memberCap < 1 || heroCap < memberCap || heroCap > ranks.size() || workRenownPerHour < 0) {
            throw new IllegalArgumentException("ranks: caps must satisfy 1 ≤ memberCap ≤ heroCap ≤ ladder");
        }
        if (multiclassPermille < 0 || multiclassPermille > 1000) {
            throw new IllegalArgumentException("multiclassPermille must be 0..1000");
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public Allegiance allegiance() {
        return allegiance;
    }

    public Housing housing() {
        return housing;
    }

    /** docs/20 eating, or null when the tables have none. */
    public Upkeep upkeep() {
        return upkeep;
    }

    public Saturation saturation() {
        return saturation;
    }

    public Morale morale() {
        return morale;
    }

    /** docs/20 §6, or null. */
    public Hunting hunting() {
        return hunting;
    }

    /** Food a member of {@code species} eats per tick, Q32.32, truncated
     *  once (DR-0003); 0 without upkeep or for an unknown species. */
    public long eatPerTickFixed(String species) {
        if (upkeep == null) {
            return 0;
        }
        Integer perMinute = upkeep.foodPerMinute().get(species);
        return perMinute == null ? 0 : Fixed.fromUnits(perMinute) / (60L * Balance.TICKS_PER_SECOND);
    }

    public RankDef rank(int rank) {
        return ranks.get(rank - 1);
    }

    /** docs/12 OQ-8: everyone caps at Overlord, the hero at Mythic. */
    public int rankCap(boolean hero) {
        return hero ? heroCap : memberCap;
    }

    /** Renown per tick of any job, Q32.32 (docs/12 OQ-7, truncated once). */
    public long workRenownPerTickFixed() {
        return Fixed.fromUnits(workRenownPerHour) / (3600L * Balance.TICKS_PER_SECOND);
    }

    public String homelessDigs() {
        return homelessDigs;
    }

    public long wandererTicks() {
        return wanderer.attractSeconds() * Balance.TICKS_PER_SECOND;
    }

    public List<Integer> wandererAlignment() {
        return wanderer.alignment();
    }

    public long recruitTicks() {
        return hallRecruit.seconds() * Balance.TICKS_PER_SECOND;
    }

    public List<Buildings.CostEntry> recruitCost() {
        return hallRecruit.cost();
    }

    /** docs/24: {@code base} ticks × ((n + K) / K)^power, one truncation;
     *  {@code base} unchanged without a joining block. */
    public long slowedBySize(long base, int n) {
        if (joining == null || joining.power() == 0) {
            return base;
        }
        java.math.BigInteger num = java.math.BigInteger.valueOf(base);
        java.math.BigInteger den = java.math.BigInteger.ONE;
        for (int i = 0; i < joining.power(); i++) {
            num = num.multiply(java.math.BigInteger.valueOf((long) n + joining.sizeK()));
            den = den.multiply(java.math.BigInteger.valueOf(joining.sizeK()));
        }
        return Math.max(1, num.divide(den).longValueExact());
    }

    /** docs/24: members a town holds before arrivals overflow into the
     *  horde; no limit without one in the joining block. */
    public int memberCap() {
        return joining == null || joining.memberCap() == null ? Integer.MAX_VALUE : joining.memberCap();
    }

    /** docs/23: the rules of {@code speciesId} (neutral when the table has
     *  none for it). */
    public SpeciesDef species(String speciesId) {
        return species.getOrDefault(speciesId, SpeciesDef.NEUTRAL);
    }

    /** docs/23: species the tables know (joinable), table order. */
    public List<String> speciesIds() {
        return List.copyOf(species.keySet());
    }

    /** docs/23: the wait before a free slot draws a wanderer of
     *  {@code speciesId}: the goblin wait × its join multiplier. */
    public long wandererTicks(String speciesId) {
        return wandererTicks() * species(speciesId).joinMultiplier();
    }

    /** docs/23: the hall recruit time for {@code speciesId}. */
    public long recruitTicks(String speciesId) {
        return recruitTicks() * species(speciesId).joinMultiplier();
    }

    /** docs/23: the hall recruit cost for {@code speciesId} (×3 / ×8). */
    public List<Buildings.CostEntry> recruitCost(String speciesId) {
        int k = species(speciesId).joinMultiplier();
        List<Buildings.CostEntry> out = new ArrayList<>();
        for (Buildings.CostEntry c : hallRecruit.cost()) {
            out.add(new Buildings.CostEntry(c.resource(), c.amount() * k));
        }
        return out;
    }

    public List<Integer> recruitAlignment() {
        return hallRecruit.alignment();
    }

    public Map<Integer, Integer> rankOdds(String species) {
        Map<Integer, Integer> odds = rankOdds.get(species);
        if (odds == null) {
            throw new IllegalArgumentException("no rank odds for species " + species);
        }
        return odds;
    }

    public Map<String, Integer> callings(String species) {
        Map<String, Integer> c = callings.get(species);
        if (c == null) {
            throw new IllegalArgumentException("no callings for species " + species);
        }
        return c;
    }

    public int multiclassPermille() {
        return multiclassPermille;
    }

    public List<ClassDef> classesOf(String role, String species) {
        List<ClassDef> out = new ArrayList<>();
        for (ClassDef c : classes) {
            if (c.role().equals(role) && c.openTo(species)) {
                out.add(c);
            }
        }
        return out;
    }

    /** Every class open to {@code species}, table order (docs/16 OQ-1:
     *  the hero's class choice). */
    public List<ClassDef> classesOpenTo(String species) {
        List<ClassDef> out = new ArrayList<>();
        for (ClassDef c : classes) {
            if (c.openTo(species)) {
                out.add(c);
            }
        }
        return out;
    }

    public ClassDef classDef(String id) {
        ClassDef c = classesById.get(id);
        if (c == null) {
            throw new IllegalArgumentException("unknown class: " + id);
        }
        return c;
    }

    public boolean hasClass(String id) {
        return classesById.containsKey(id);
    }

    public List<String> names(String species) {
        List<String> n = names.get(species);
        if (n == null) {
            throw new IllegalArgumentException("no names for species " + species);
        }
        return n;
    }
}
