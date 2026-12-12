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
 * {@code data/names.json} (names — docs/16 OQ-8). Validated against the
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class PersonnelRaw {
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

    private People(boolean enabled, String homelessDigs, Route wanderer, Route hallRecruit,
                   Map<String, Map<Integer, Integer>> rankOdds,
                   Map<String, Map<String, Integer>> callings, int multiclassPermille,
                   List<ClassDef> classes, Map<String, List<String>> names) {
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
    }

    /** Role-only tables (synthetic tests): no joining, no rolls. */
    public static People none() {
        return new People(false, null, null, null, Map.of(), Map.of(), 0, List.of(), Map.of());
    }

    public static People fromJson(InputStream personnel, InputStream classesJson, InputStream namesJson,
                                  Balance balance, Buildings buildings) {
        ObjectMapper mapper = new ObjectMapper();
        try {
            PersonnelRaw p = mapper.readValue(personnel, PersonnelRaw.class);
            ClassesRaw c = mapper.readValue(classesJson, ClassesRaw.class);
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
                    c.callings, c.multiclassPermille, c.classes, names);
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
        if (multiclassPermille < 0 || multiclassPermille > 1000) {
            throw new IllegalArgumentException("multiclassPermille must be 0..1000");
        }
    }

    public boolean enabled() {
        return enabled;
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
