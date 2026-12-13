package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/26 run system v1 (user-approved 2026-12-13). Expected values from
 *  docs/26 and the real tables (runs.json, enemies.json, marks.json). */
class RunTest {

    private static final List<String> SQUAD = List.of("m-000002", "m-000003", "m-000004");

    @Test
    void launchRefusesWhatDocs26Refuses() {
        SimEngine e = town(5, 0, null);
        assertThatThrownBy(() -> e.execute(new Command.LaunchRun(1, List.of(), 0, null, null)))
                .hasMessageContaining("1–6 squad members");
        assertThatThrownBy(() -> e.execute(new Command.LaunchRun(6, SQUAD, 0, null, null)))
                .hasMessageContaining("no dungeon depth 6");
        assertThatThrownBy(() -> e.execute(new Command.LaunchRun(1, List.of("m-000001"), 0, null, null)))
                .hasMessageContaining("the hero always goes");
        assertThatThrownBy(() -> e.execute(new Command.LaunchRun(1, SQUAD, 1, null, null)))
                .hasMessageContaining("fodder");
        SimEngine hungry = town(5, 0, null, 30);
        assertThatThrownBy(() -> hungry.execute(new Command.LaunchRun(1, SQUAD, 0, null, null)))
                .hasMessageContaining("rations: 40 food");
    }

    @Test
    void launchTakesTheSquadOutOfTownButKeepsTheirHomes() {
        SimEngine e = town(5, 4, null);
        GameState before = e.snapshot();
        e.execute(new Command.LaunchRun(1, SQUAD, 2, null, null));
        GameState s = e.snapshot();
        assertThat(s.members()).extracting(Member::id).containsExactly("m-000005");
        assertThat(s.run().away()).extracting(Member::id).containsExactly("m-000001", "m-000002", "m-000003", "m-000004");
        assertThat(s.run().squad()).extracting(RunState.Unit::kind).containsExactly(
                "hero", "member", "member", "member", "fodder", "fodder");
        assertThat(Fixed.unitsFloor(s.stockpile().get("food"))).isEqualTo(500 - 6 * 10); // rations
        assertThat(s.horde()).containsEntry("goblin", 2L);
        assertThat(s.buildings()).extracting(Building::vacantSince)
                .isEqualTo(before.buildings().stream().map(Building::vacantSince).toList()); // homes stay theirs
        assertThat(s.events()).last().isEqualTo(new SimEvent.RunLaunched(0, 1, 3, 2));
        assertThatThrownBy(() -> e.execute(new Command.AssignMember("m-000002", "gatherer")))
                .hasMessageContaining("away on a run");
        assertThatThrownBy(() -> e.execute(new Command.LaunchRun(1, List.of("m-000005"), 0, null, null)))
                .hasMessageContaining("already out");
    }

    @Test
    void theRunMovesOnlyInLivePlayAndOneStepEqualsManySteps() {
        SimEngine a = town(5, 0, null);
        SimEngine b = town(5, 0, null);
        SimEngine c = town(5, 0, null);
        for (SimEngine e : List.of(a, b, c)) {
            e.execute(new Command.LaunchRun(2, SQUAD, 0, null, null));
        }
        for (int i = 0; i < 4_000; i++) {
            a.advanceRun(1);
        }
        b.advanceRun(4_000);
        assertThat(SaveCodec.toCanonicalJson(b.snapshot())).isEqualTo(SaveCodec.toCanonicalJson(a.snapshot()));
        // offline: the town catches up, the run waits (docs/03 Q4)
        long clock = c.snapshot().run().clock();
        c.catchUp(50_000);
        assertThat(c.snapshot().run().clock()).isEqualTo(clock);
        // and the town's catch-up still equals its tick-by-tick play
        SimEngine d = town(5, 0, null);
        d.execute(new Command.LaunchRun(2, SQUAD, 0, null, null));
        d.tick(50_000);
        assertThat(SaveCodec.toCanonicalJson(c.snapshot())).isEqualTo(SaveCodec.toCanonicalJson(d.snapshot()));
    }

    @Test
    void aStrongSquadSucceedsAndBringsLootAndRenownHome() {
        SimEngine e = town(5, 0, "berserker");
        e.execute(new Command.LaunchRun(1, SQUAD, 0, null, null));
        long food = e.snapshot().stockpile().get("food");
        e.finishRunNow();
        GameState s = e.snapshot();
        assertThat(s.run()).isNull();
        SimEvent.RunEnded ended = last(s, SimEvent.RunEnded.class);
        assertThat(ended.outcome()).isEqualTo("success");
        assertThat(ended.died()).isZero();
        assertThat(ended.lootUnits()).isGreaterThanOrEqualTo(300); // the depth-1 boss alone
        assertThat(s.members()).extracting(Member::id)
                .containsExactly("m-000001", "m-000002", "m-000003", "m-000004", "m-000005");
        assertThat(s.members().get(1).renown()).isGreaterThanOrEqualTo(Fixed.fromUnits(10)); // success +10
        assertThat(s.stockpile().get("food")).isGreaterThanOrEqualTo(food);
    }

    @Test
    void aRetreatComesHomeWithoutLoot() {
        SimEngine e = town(5, 0, null);
        e.execute(new Command.LaunchRun(1, SQUAD, 0, null, 4)); // fewer than 4 of 3 stand: retreat at the first fight
        GameState launched = e.snapshot();
        e.finishRunNow();
        GameState s = e.snapshot();
        SimEvent.RunEnded ended = last(s, SimEvent.RunEnded.class);
        assertThat(ended.outcome()).isEqualTo("partial");
        assertThat(ended.lootUnits()).isZero();
        assertThat(s.stockpile()).isEqualTo(launched.stockpile());
        assertThat(s.members()).hasSize(5);
        assertThat(s.members().get(1).renown() - launched.run().away().get(1).renown())
                .isGreaterThanOrEqualTo(Fixed.fromUnits(3)); // partial +3
    }

    @Test
    void aWipeDestroysTheTownAndTheHeroWalksOn() {
        // docs/27 §7: a wipe needs someone who holds; a lone Banner-bearer never breaks
        SimEngine e = withHoard(withClass(town(5, 8, null), "m-000002", "goblin", "banner-bearer", 1), 1_000);
        e.execute(new Command.LaunchRun(5, List.of("m-000002"), 0, 0, null));
        e.finishRunNow();
        GameState s = e.snapshot();
        assertThat(last(s, SimEvent.RunEnded.class).outcome()).isEqualTo("wipe");
        SimEvent.TownWiped wiped = last(s, SimEvent.TownWiped.class);
        assertThat(wiped.killed() + wiped.scattered()).isEqualTo(3); // m-000003..5 stayed home
        assertThat(s.events()).filteredOn(ev -> ev instanceof SimEvent.MemberDied d && "run".equals(d.cause()))
                .hasSize(1);
        assertThat(s.members().get(0).hero()).isTrue();
        assertThat(s.members().get(0).digging()).isTrue(); // a new founding
        assertThat(s.buildings()).noneMatch(Building::complete);
        assertThat(s.scattered()).hasSize(wiped.scattered());
        // half the hoard (500) went into the supply cache: food up to 500
        assertThat(wiped.cacheUnits()).isEqualTo(500);
        assertThat(s.horde().getOrDefault("goblin", 0L) + wiped.vanguard()).isBetween(0L, 8L);
    }

    @Test
    void aSavedRunResumesExactly() {
        SimEngine a = town(5, 2, null);
        a.execute(new Command.LaunchRun(2, SQUAD, 2, null, null));
        a.advanceRun(3_000);
        GameState mid = SaveCodec.fromCanonicalJson(SaveCodec.toCanonicalJson(a.snapshot())).state();
        SimEngine b = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), mid);
        assertThat(SaveCodec.toCanonicalJson(b.snapshot())).isEqualTo(SaveCodec.toCanonicalJson(a.snapshot()));
        a.finishRunNow();
        b.finishRunNow();
        assertThat(SaveCodec.stateHash(b.snapshot())).isEqualTo(SaveCodec.stateHash(a.snapshot()));
    }

    @Test
    void promotionsDrawMarksThatStrengthenRunUnits() {
        SimEngine e = town(5, 0, null);
        Runs runs = TestSupport.people().runs();
        assertThat(runs.marks()).extracting(Runs.Mark::id).containsExactly("tough", "fierce", "quick");
        Runs.Stats goblin = TestSupport.people().species("goblin").combat();
        RunState.Unit plain = RunSim.unit(runs, "x", "x", "goblin", "member", 3, null, goblin, 100, 100, 0, 0, 0);
        RunState.Unit tough = RunSim.unit(runs, "x", "x", "goblin", "member", 3, null, goblin, 100, 100, 5, 0, 0);
        assertThat(plain.maxHealth()).isEqualTo(20);
        assertThat(tough.maxHealth()).isEqualTo(21);
        // combat percent (docs/12 OQ-6): Wretch 40 % at weight 100 → 40; at 50 → 70
        assertThat(RunSim.combatPercent(40, 100)).isEqualTo(40);
        assertThat(RunSim.combatPercent(40, 50)).isEqualTo(70);
        assertThat(e.snapshot().members()).allSatisfy(m -> assertThat(m.marks()).isEmpty());
    }

    static List<Long> goldenSeeds() throws java.io.IOException {
        return DeterminismSmokeTest.goldenSeeds();
    }

    /** rules/03 two-run rule: the same seed and commands give the same run. */
    @ParameterizedTest
    @MethodSource("goldenSeeds")
    void twoRunsOfTheSameSeedMatch(long seed) {
        String[] hashes = new String[2];
        for (int run = 0; run < 2; run++) {
            GameState s = town(5, 3, null).snapshot();
            GameState t = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(), seed,
                    s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(), s.nextBuildingSerial(),
                    s.members(), s.nextMemberSerial(), null, null, null, null, null, s.horde(), 0L, null);
            SimEngine e = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
            e.execute(new Command.LaunchRun(1 + (int) Math.floorMod(seed, 3L), SQUAD, 3, null, null));
            e.tick(2_000);
            e.advanceRun(2_000);
            e.finishRunNow();
            e.tick(5_000);
            hashes[run] = SaveCodec.stateHash(e.snapshot());
        }
        assertThat(hashes[1]).isEqualTo(hashes[0]);
    }

    // ------------------------------------------------------------ docs/27 nerve

    @Test
    void breakingPointsFollowRankTierAndSpecies() {
        People people = TestSupport.people();
        Runs runs = people.runs();
        Runs.Stats s = people.species("goblin").combat();
        // B2 45 + goblin +5; B5 15 + orc 0; B1 60 + troll −5; fodder 60 + 5; B7 and the hero never
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "goblin", "member", 3))).isEqualTo(50);
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "orc", "member", 10))).isEqualTo(15);
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "troll", "member", 1))).isEqualTo(55);
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "goblin", "fodder", 1))).isEqualTo(65);
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "dwarf", "enemy", 4))).isEqualTo(35);
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "goblin", "member", 13))).isEqualTo(-1);
        assertThat(RunSim.breakingPoint(runs, people, unit(runs, s, "goblin", "hero", 1))).isEqualTo(-1);
    }

    @Test
    void darknessSteadiesDeepkinAndLightSteadiesHighfolk() {
        Runs runs = TestSupport.people().runs();
        assertThat(runs.speciesNerve("goblin").light("dark")).isEqualTo(2);
        assertThat(runs.speciesNerve("goblin").light("sunlight")).isEqualTo(-2);
        assertThat(runs.speciesNerve("troll").light("sunlight")).isEqualTo(-4);
        assertThat(runs.speciesNerve("human").light("dark")).isEqualTo(-2);
        assertThat(runs.speciesNerve("dwarf").light("dark")).isEqualTo(-1);
        // zone light (docs/27 §3a v1): dim where Highfolk hold it or at a beacon
        assertThat(RunSim.zoneLight(runs, "encounter", List.of(new RunState.Foe("cave-rat", 1)))).isEqualTo("dark");
        assertThat(RunSim.zoneLight(runs, "encounter",
                List.of(new RunState.Foe("cave-rat", 1), new RunState.Foe("dwarf", 1)))).isEqualTo("dim");
        assertThat(RunSim.zoneLight(runs, "beacon", List.of())).isEqualTo("dim");
        assertThat(RunSim.zoneLight(runs, "room", List.of())).isEqualTo("dark");
    }

    @Test
    void aBrokenSquadRetreatsAndTheFledComeHomeWithPartialRenown() {
        int found = 0;
        for (long seed = 1; seed <= 30 && found < 3; seed++) {
            SimEngine e = reseed(town(5, 0, null), seed);
            e.execute(new Command.LaunchRun(4, SQUAD, 0, 0, null));
            List<String> fled = new ArrayList<>();
            while (e.run() != null) {
                for (RunState.Unit u : e.snapshot().run().squad()) {
                    if (u.fled() && !fled.contains(u.id())) {
                        fled.add(u.id());
                    }
                }
                e.advanceRun(1);
            }
            if (fled.isEmpty()) {
                continue;
            }
            found++;
            GameState s = e.snapshot();
            assertThat(last(s, SimEvent.RunEnded.class).outcome()).isNotEqualTo("wipe");
            for (String id : fled) {
                Member m = s.members().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
                assertThat(m.renown()).as(id).isGreaterThanOrEqualTo(Fixed.fromUnits(3));
            }
        }
        assertThat(found).as("seeds with a broken squad member").isGreaterThan(0);
    }

    @Test
    void aV14RunLoadsWithFullNerveAndLitBeacons() throws Exception {
        SimEngine a = town(5, 0, null);
        a.execute(new Command.LaunchRun(2, SQUAD, 0, null, null));
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        com.fasterxml.jackson.databind.node.ObjectNode root = (com.fasterxml.jackson.databind.node.ObjectNode)
                mapper.readTree(SaveCodec.toCanonicalJson(a.snapshot()));
        root.put("version", 14);
        com.fasterxml.jackson.databind.node.ObjectNode run =
                (com.fasterxml.jackson.databind.node.ObjectNode) root.get("state").get("run");
        for (com.fasterxml.jackson.databind.JsonNode u : run.withArray("squad")) {
            ((com.fasterxml.jackson.databind.node.ObjectNode) u).remove(List.of("nerve", "fled", "fear", "actions",
                    "leader", "move"));
        }
        for (com.fasterxml.jackson.databind.JsonNode z : run.withArray("zones")) {
            ((com.fasterxml.jackson.databind.node.ObjectNode) z).remove("light");
        }
        RunState loaded = SaveCodec.fromCanonicalJson(mapper.writeValueAsString(root)).state().run();
        assertThat(loaded.squad()).allSatisfy(u -> assertThat(u.nerve()).isEqualTo(100));
        assertThat(loaded.zones()).allSatisfy(z -> assertThat(z.light())
                .isEqualTo("beacon".equals(z.type()) ? "dim" : "dark"));
    }

    private static RunState.Unit unit(Runs runs, Runs.Stats s, String species, String kind, int rank) {
        return RunSim.unit(runs, "x", "x", species, kind, rank, null, s, 100, 100, 0, 0, 0);
    }

    private static SimEngine reseed(SimEngine e, long seed) {
        GameState s = e.snapshot();
        GameState t = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(), seed,
                s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(), s.nextBuildingSerial(),
                s.members(), s.nextMemberSerial(), null, null, null, null, null, s.horde(), 0L, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
    }

    private static SimEngine withClass(SimEngine e, String id, String species, String classId, int rank) {
        GameState s = e.snapshot();
        List<Member> list = new ArrayList<>();
        for (Member m : s.members()) {
            list.add(!m.id().equals(id) ? m : new Member(m.id(), m.name(), species, classId, null, rank, 0L,
                    List.of(), null, null, null, m.homeId(), m.alignment(), null, 0L, false));
        }
        GameState t = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                s.nextBuildingSerial(), list, s.nextMemberSerial(), null, null, null, null, null, s.horde(), 0L, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
    }

    // ------------------------------------------------------------ helpers

    private static <T extends SimEvent> T last(GameState s, Class<T> type) {
        T found = null;
        for (SimEvent ev : s.events()) {
            if (type.isInstance(ev)) {
                found = type.cast(ev);
            }
        }
        assertThat(found).as("a " + type.getSimpleName()).isNotNull();
        return found;
    }

    private static SimEngine town(int members, long hordeGoblins, String squadClass) {
        return town(members, hordeGoblins, squadClass, 500);
    }

    /** {@code members} (hero + housed goblins) in a town of ten mansions;
     *  with {@code squadClass} the first three are rank-9 orcs of that class. */
    private static SimEngine town(int members, long hordeGoblins, String squadClass, int food) {
        GameState s = OverflowTest.town(members, OverflowTest.capBuildings(), false).snapshot();
        List<Member> list = new ArrayList<>(s.members());
        if (squadClass != null) {
            for (int i = 1; i <= 3; i++) {
                Member m = list.get(i);
                list.set(i, new Member(m.id(), m.name(), "orc", squadClass, null, 9, 0L, List.of(), null, null,
                        null, m.homeId(), m.alignment(), null, 0L, false));
            }
        }
        Map<String, Long> stock = new LinkedHashMap<>(s.stockpile());
        stock.put("food", Fixed.fromUnits(food));
        Map<String, Long> horde = new LinkedHashMap<>();
        if (hordeGoblins > 0) {
            horde.put("goblin", hordeGoblins);
        }
        GameState t = new GameState(s.tick(), stock, s.assignments(), s.roleXp(), s.roleLevel(), s.rngState(),
                s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(), s.nextBuildingSerial(),
                list, s.nextMemberSerial(), null, null, null, null, null, horde, 0L, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
    }

    private static SimEngine withHoard(SimEngine e, long points) {
        GameState s = e.snapshot();
        GameState t = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                s.nextBuildingSerial(), s.members(), s.nextMemberSerial(), s.recruitDueTick(), s.deserters(),
                s.highMoraleSince(), s.recruitSpecies(), s.wandererDue(), s.horde(), Fixed.fromUnits(points),
                s.birthWaitTicks());
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
    }
}
