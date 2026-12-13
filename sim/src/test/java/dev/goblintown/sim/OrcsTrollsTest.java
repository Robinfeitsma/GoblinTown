package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/23 (user-approved 2026-12-13): orc and troll homes, joining by
 *  species, troll home slots, species work bonuses, recruit species, save
 *  v10. Expected numbers come from docs/23 and the real data tables. */
class OrcsTrollsTest {

    private static final long MINUTE = 60L * Balance.TICKS_PER_SECOND;

    private static Member being(int serial, String species, int rank, String home, String classId) {
        return new Member(Personnel.memberId(serial), "X" + serial, species, classId, null, rank, 0L, List.of(),
                null, null, null, home, Fixed.fromUnits(50), null, 0L, false);
    }

    private static Building done(String type, int serial) {
        return new Building(type + "-" + String.format("%06d", serial), type, true, 0);
    }

    /** A town: the hero in the hall-ladder home given first, the other
     *  buildings, the extra members, {@code food} units in stock. */
    private static SimEngine town(long food, List<Building> buildings, Member... extra) {
        return town(TestSupport.SEED, food, buildings, extra);
    }

    private static SimEngine town(long seed, long food, List<Building> buildings, Member... extra) {
        GameState base = TestSupport.foundedTown(seed).snapshot();
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withHome(buildings.get(0).id())
                .withClasses("mason", "woodcutter"));
        members.addAll(List.of(extra));
        Map<String, Long> stock = new LinkedHashMap<>(base.stockpile());
        stock.put("food", Fixed.fromUnits(food));
        GameState state = new GameState(0L, stock, base.assignments(), base.roleXp(), base.roleLevel(),
                base.rngState(), List.of(), buildings, Map.of(), Map.of(), 100, members, 100, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static Member member(SimEngine e, String id) {
        return e.snapshot().members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    private static List<Member> ofSpecies(SimEngine e, String species) {
        return e.snapshot().members().stream().filter(m -> m.species().equals(species)).toList();
    }

    @Test
    void hallRecruitsAnOrcOnlyWithAnOrcHome() {
        SimEngine noHome = town(500, List.of(done("goblin-hall", 1)));
        assertThatThrownBy(() -> noHome.execute(new Command.Recruit("orc")))
                .hasMessageContaining("needs a complete orc home");

        SimEngine engine = town(500, List.of(done("goblin-hall", 1), done("orc-den", 2)));
        engine.execute(new Command.Recruit("orc"));
        // docs/23 §2: 150 food (×3), 3 min (×3)
        assertThat(engine.snapshot().stockpile().get("food")).isEqualTo(Fixed.fromUnits(350));
        assertThat(engine.snapshot().recruitSpecies()).isEqualTo("orc");
        long due = TestSupport.people().slowedBySize(3 * MINUTE, 1); // docs/24: town of 1
        assertThat(engine.snapshot().recruitDueTick()).isEqualTo(due);
        assertThatThrownBy(() -> engine.execute(new Command.Recruit("troll")))
                .hasMessageContaining("already on the way");

        engine.tick((int) due - 1);
        assertThat(ofSpecies(engine, "orc")).isEmpty();
        engine.tick(1);
        List<Member> orcs = ofSpecies(engine, "orc");
        assertThat(orcs).hasSize(1);
        Member orc = orcs.get(0);
        People people = TestSupport.people();
        assertThat(people.names("orc")).contains(orc.name());
        assertThat(people.classDef(orc.classId()).openTo("orc")).isTrue();
        assertThat(orc.rank()).isBetween(2, 6); // docs/13 orc odds
        assertThat(orc.homeId()).isEqualTo("orc-den-000002"); // own species' home first
        assertThat(engine.snapshot().events()).contains(new SimEvent.MemberJoined(
                due, orc.id(), orc.name(), SimEvent.ROUTE_HALL, "orc"));
        assertThat(engine.snapshot().recruitSpecies()).isNull();
    }

    @Test
    void trollRecruitCostsEightTimesAGoblin() {
        SimEngine engine = town(500, List.of(done("goblin-hall", 1), done("orc-den", 2), done("troll-cave", 3)));
        engine.execute(new Command.Recruit("troll"));
        assertThat(engine.snapshot().stockpile().get("food")).isEqualTo(Fixed.fromUnits(100)); // 400 food
        assertThat(engine.snapshot().recruitDueTick()).isEqualTo(TestSupport.people().slowedBySize(8 * MINUTE, 1));
        SimEngine goblin = town(500, List.of(done("goblin-hall", 1)));
        goblin.execute(new Command.Recruit());
        assertThat(goblin.snapshot().stockpile().get("food")).isEqualTo(Fixed.fromUnits(450));
        assertThat(goblin.snapshot().recruitDueTick()).isEqualTo(TestSupport.people().slowedBySize(MINUTE, 1));
        assertThat(goblin.snapshot().recruitSpecies()).isNull();
    }

    @Test
    void speciesHomesDrawTheirOwnSpeciesSlower() {
        SimEngine engine = town(0, List.of(done("heros-burrow", 1), done("orc-den", 2),
                done("troll-cave", 3), done("burrow", 4)));
        // docs/23 ×3 / ×8, docs/24: one queue per species, waits fixed now (town of 1)
        People people = TestSupport.people();
        long goblin = people.slowedBySize(3 * MINUTE, 1);
        long orc = people.slowedBySize(9 * MINUTE, 1);
        long troll = people.slowedBySize(24 * MINUTE, 1);
        assertThat(engine.snapshot().wandererDue())
                .containsEntry("goblin", goblin).containsEntry("orc", orc).containsEntry("troll", troll);
        engine.tick((int) goblin);
        assertThat(ofSpecies(engine, "goblin")).hasSize(2); // hero + the burrow's wanderer
        engine.tick((int) (orc - goblin) - 1);
        assertThat(ofSpecies(engine, "orc")).isEmpty();
        engine.tick(1);
        assertThat(ofSpecies(engine, "orc")).singleElement() // one at a time, town-wide
                .satisfies(o -> assertThat(o.homeId()).isEqualTo("orc-den-000002"));
        engine.tick((int) (troll - orc) - 1);
        assertThat(ofSpecies(engine, "troll")).isEmpty();
        engine.tick(1);
        assertThat(ofSpecies(engine, "troll")).singleElement()
                .satisfies(t -> assertThat(t.homeId()).isEqualTo("troll-cave-000003"));
        SimEvent.MemberJoined trollJoined = engine.snapshot().events().stream()
                .filter(e -> e instanceof SimEvent.MemberJoined j && "troll".equals(j.species()))
                .map(e -> (SimEvent.MemberJoined) e).findFirst().orElseThrow();
        assertThat(trollJoined.route()).isEqualTo(SimEvent.ROUTE_HOME);
        assertThat(trollJoined.tick()).isEqualTo(troll);
    }

    @Test
    void orcsAndTrollsNeverLiveInGoblinHomes() {
        // a free hovel: a homeless troll neither moves in nor digs a burrow
        // (user, 2026-12-13); it waits for a troll home and takes the new
        // slot the tick the cave completes, before any wanderer
        long cost = TestSupport.buildings().type("troll-cave").progressCostFixed();
        Member builder = being(2, "goblin", 3, "hovel-000002", "mason").withRole("builder", 0)
                .withSite("troll-cave-000003", Member.TASK_BUILD, 0);
        SimEngine engine = town(0, List.of(done("heros-burrow", 1), done("hovel", 2),
                new Building("troll-cave-000003", "troll-cave", false, cost - Fixed.ONE)),
                builder, being(3, "troll", 5, null, "mason"));
        Member troll = member(engine, "m-000003");
        assertThat(troll.homeId()).isNull();
        assertThat(troll.digging()).isFalse();
        assertThat(engine.snapshot().buildings()).hasSize(3); // no burrow dug
        engine.tick(1);
        assertThat(member(engine, "m-000003").homeId()).isEqualTo("troll-cave-000003");
        assertThat(engine.snapshot().buildings().get(2).vacantSince()).isEmpty();
    }

    @Test
    void orcsAndTrollsLiveOnlyInTheirOwnSpeciesHomes() {
        // a goblin never moves into an orc den; a homeless goblin digs instead
        SimEngine engine = town(0, List.of(done("heros-burrow", 1), done("orc-den", 2)),
                being(2, "goblin", 3, null, "woodcutter"));
        assertThat(member(engine, "m-000002").digging()).isTrue();
    }

    @Test
    void speciesCannotWorkRolesTheyLack() {
        SimEngine engine = town(0, List.of(done("heros-burrow", 1), done("digging-spot", 2)),
                being(2, "troll", 5, "heros-burrow-000001", "mason"));
        assertThatThrownBy(() -> engine.execute(new Command.AssignMember("m-000002", "miner")))
                .hasMessageContaining("trolls cannot work as miner");
        assertThatThrownBy(() -> engine.execute(new Command.AssignWorkers("miner", 1)))
                .hasMessageContaining("only 0 idle members who can work as miner");
    }

    @Test
    void anOrcMinesTwentyPercentMore() {
        long goblinRate = minerRate("goblin");
        long orcRate = minerRate("orc");
        long base = TestSupport.balance().role("miner").amountPerTickFixed();
        assertThat(goblinRate).isEqualTo(base);
        assertThat(orcRate).isEqualTo(base * 120 / 100);
    }

    private static long minerRate(String species) {
        SimEngine engine = town(0, List.of(done("heros-burrow", 1), done("digging-spot", 2),
                done("orc-den", 3), done("burrow", 4)),
                being(2, species, 3, species.equals("orc") ? "orc-den-000003" : "burrow-000004", "digger"));
        engine.execute(new Command.AssignMember("m-000002", "miner"));
        return engine.productionPerTickFixed("stone");
    }

    @Test
    void aTrollBuildsHalfAgainFaster() {
        SimEngine engine = town(0, List.of(done("heros-burrow", 1), done("builders-lean-to", 2),
                done("troll-cave", 3)),
                being(2, "troll", 5, "troll-cave-000003", "mason"));
        engine.execute(new Command.AssignMember("m-000002", "builder"));
        engine.execute(new Command.Build("burrow"));
        String site = engine.snapshot().buildings().get(3).id();
        engine.execute(new Command.AssignMemberToSite("m-000002", site));
        engine.tick(1);
        assertThat(engine.snapshot().buildings().get(3).progress()).isEqualTo(Fixed.ONE * 150 / 100);
        engine.tick(2_399); // 3 600 points ÷ 1.5 per tick = 2 400 ticks
        assertThat(engine.snapshot().buildings().get(3).complete()).isTrue();
    }

    @Test
    void maintenanceBuffFollowsTheBuildersSpecies() {
        Buildings.Maintenance rules = TestSupport.buildings().maintenance();
        int base = rules.buffPercent(1);
        long woodBase = TestSupport.balance().resources().stream()
                .filter(r -> r.id().equals("wood")).findFirst().orElseThrow().capFixed();
        long pile = Fixed.fromUnits(300);
        assertThat(woodCap("goblin")).isEqualTo(woodBase + pile * (100 + base) / 100);
        assertThat(woodCap("troll")).isEqualTo(woodBase + pile * (100 + base * 80 / 100) / 100);
        assertThat(woodCap("orc")).isEqualTo(woodBase + pile * (100 + base * 110 / 100) / 100);
    }

    /** The woodpile (first building) maintained by one builder of
     *  {@code species}; the hero's burrow comes after it. */
    private static long woodCap(String species) {
        SimEngine engine = town(0, List.of(done("heros-burrow", 1)));
        GameState s = engine.snapshot();
        List<Building> buildings = List.of(done("woodpile", 1), done("heros-burrow", 2),
                done("builders-lean-to", 3), done("burrow", 4), done("orc-den", 5), done("troll-cave", 6));
        String home = switch (species) {
            case "orc" -> "orc-den-000005";
            case "troll" -> "troll-cave-000006";
            default -> "burrow-000004";
        };
        List<Member> members = List.of(s.members().get(0).withHome("heros-burrow-000002"),
                being(2, species, 3, home, "mason").withRole("builder", 0));
        GameState state = new GameState(0L, s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), List.of(), buildings, Map.of(), Map.of(), 100, members, 100, null, null);
        SimEngine town = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
        assertThat(town.maintainedBuildings()).first().isEqualTo("woodpile-000001");
        return town.storageCapFixed("wood");
    }

    @Test
    void pendingSpeciesRecruitSurvivesASaveAndCatchUpIsExact() {
        SimEngine a = speciesTown();
        a.execute(new Command.Recruit("orc"));
        GameState loaded = SaveCodec.fromCanonicalJson(SaveCodec.toCanonicalJson(a.snapshot())).state();
        assertThat(loaded.recruitSpecies()).isEqualTo("orc");
        SimEngine b = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), loaded);
        int ticks = (int) (40 * MINUTE);
        a.tick(ticks);
        b.catchUp(ticks);
        assertThat(SaveCodec.stateHash(b.snapshot())).isEqualTo(SaveCodec.stateHash(a.snapshot()));
        assertThat(SaveCodec.toCanonicalJson(b.snapshot())).isEqualTo(SaveCodec.toCanonicalJson(a.snapshot()));
        assertThat(ofSpecies(a, "orc")).hasSize(2); // the miner + the recruit, who took the den's free slot
    }

    /** Hall, orc den, troll cave, a quarry and a lean-to; an orc miner and
     *  a troll builder already at work, a burrow site under way. */
    private static SimEngine speciesTown() {
        return speciesTown(TestSupport.SEED);
    }

    private static SimEngine speciesTown(long seed) {
        SimEngine engine = town(seed, 600, List.of(done("goblin-hall", 1), done("orc-den", 2), done("troll-cave", 3),
                done("stone-quarry", 4), done("builders-lean-to", 5), done("food-cache", 6)),
                being(2, "orc", 4, null, "digger"),
                being(3, "troll", 5, null, "mason"));
        engine.execute(new Command.AssignMember("m-000002", "miner"));
        engine.execute(new Command.AssignMember("m-000003", "builder"));
        engine.execute(new Command.Build("burrow"));
        String site = engine.snapshot().buildings().get(6).id();
        engine.execute(new Command.AssignMemberToSite("m-000003", site));
        return engine;
    }

    @Test
    void twoRunsAgreeOnEveryGoldenSeed() throws Exception {
        List<String> seeds;
        try (var in = OrcsTrollsTest.class.getResourceAsStream("/golden-seeds.txt")) {
            seeds = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines()
                    .map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
        }
        for (String line : seeds) {
            long seed = Long.parseLong(line);
            String[] hashes = new String[2];
            for (int run = 0; run < 2; run++) {
                SimEngine e = speciesTown(seed);
                e.execute(new Command.Recruit("troll"));
                e.tick((int) (30 * MINUTE));
                hashes[run] = SaveCodec.stateHash(e.snapshot());
            }
            assertThat(hashes[1]).as("seed " + seed).isEqualTo(hashes[0]);
        }
    }
}
