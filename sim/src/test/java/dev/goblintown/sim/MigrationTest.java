package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/25 step B (user-approved 2026-12-13): the "stay" migration —
 *  B-1 nobody dies, members scatter and return first; B-2 the town resets,
 *  the hero and boons stay; B-3 from tier 5; §6 supply cache and vanguard. */
class MigrationTest {

    private static final long MINUTE = 60L * Balance.TICKS_PER_SECOND;

    @Test
    void migrationNeedsTierFive() {
        SimEngine e = OverflowTest.town(5, OverflowTest.capBuildings("overlords-citadel"), false);
        assertThat(e.townTier()).isEqualTo(4);
        assertThatThrownBy(() -> e.execute(new Command.Migrate()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("town tier 5");
    }

    @Test
    void theTownResetsMembersScatterAndTheHeadStartArrives() {
        Map<String, Long> horde = new LinkedHashMap<>(Map.of("goblin", 8L, "orc", 3L));
        SimEngine e = withState(OverflowTest.town(10, OverflowTest.capBuildings("dread-throne"), false),
                Fixed.fromUnits(2_000), horde, Map.of("industry", 2));
        GameState before = e.snapshot();
        Member heroBefore = before.members().get(0);
        e.execute(new Command.Migrate());
        GameState s = e.snapshot();

        // B-1: the nine goblins scatter with rank and class, nobody dies
        assertThat(s.scattered()).hasSize(9);
        assertThat(s.scattered()).extracting(Member::id)
                .containsExactlyElementsOf(before.members().subList(1, 10).stream().map(Member::id).toList());
        assertThat(s.scattered()).allSatisfy(m -> {
            assertThat(m.homeId()).isNull();
            assertThat(m.idle()).isTrue();
        });
        assertThat(s.scattered().get(0).rank()).isEqualTo(before.members().get(1).rank());
        // B-2: the town is gone, the hero and the boons stay
        assertThat(s.buildings()).extracting(Building::type).containsOnly("heros-burrow", "burrow");
        assertThat(s.buildings()).noneMatch(Building::complete);
        assertThat(e.townTier()).isZero();
        Member hero = s.members().get(0);
        assertThat(hero.hero()).isTrue();
        assertThat(hero.rank()).isEqualTo(heroBefore.rank());
        assertThat(hero.classId()).isEqualTo(heroBefore.classId());
        assertThat(hero.digging()).isTrue();
        assertThat(s.boons()).containsEntry("industry", 2);
        assertThat(s.roleLevel().values()).containsOnly(1);
        // §6 supply cache: 2 000 points fill food (800) then wood (900), the rest goes to stone
        assertThat(Fixed.unitsFloor(s.stockpile().get("food"))).isEqualTo(800);
        assertThat(Fixed.unitsFloor(s.stockpile().get("wood"))).isEqualTo(900);
        assertThat(Fixed.unitsFloor(s.stockpile().get("stone"))).isEqualTo(300);
        assertThat(s.hoard()).isZero();
        // §6 vanguard: 5 goblins (no orc home stands yet), rank 1, digging
        List<Member> vanguard = s.members().subList(1, s.members().size());
        assertThat(vanguard).hasSize(5).allSatisfy(m -> {
            assertThat(m.species()).isEqualTo("goblin");
            assertThat(m.rank()).isEqualTo(1);
            assertThat(m.digging()).isTrue();
        });
        assertThat(s.horde()).containsEntry("goblin", 3L).containsEntry("orc", 3L);
        assertThat(s.events()).filteredOn(ev -> ev instanceof SimEvent.TownMigrated)
                .containsExactly(new SimEvent.TownMigrated(0, 9, 2_000, 5));
        assertThat(s.events()).filteredOn(ev -> ev instanceof SimEvent.MemberJoined j
                && SimEvent.ROUTE_VANGUARD.equals(j.route())).hasSize(5);
    }

    @Test
    void scatteredMembersReturnBeforeNewWanderers() {
        SimEngine e = OverflowTest.town(3, OverflowTest.capBuildings("dread-throne"), false);
        GameState before = e.snapshot();
        e.execute(new Command.Migrate());
        // the hero digs its home (3 600), then builds a burrow (3 600)
        e.tick(3_600);
        e.execute(new Command.Build("burrow"));
        String burrow = e.snapshot().buildings().get(e.snapshot().buildings().size() - 1).id();
        e.execute(new Command.AssignMemberToSite(TestSupport.HERO, burrow));
        e.tick(3_600);
        long due = e.snapshot().wandererDue().get("goblin");
        assertThat(due).isEqualTo(7_200 + TestSupport.people().slowedBySize(3 * MINUTE, 1));
        e.tick((int) (due - 7_200));
        GameState s = e.snapshot();
        Member back = s.members().get(1);
        assertThat(back.id()).isEqualTo(before.members().get(1).id()); // oldest scattered first
        assertThat(back.rank()).isEqualTo(before.members().get(1).rank());
        assertThat(back.homeId()).isEqualTo(burrow);
        assertThat(s.scattered()).hasSize(1);
        assertThat(s.events()).last().isEqualTo(new SimEvent.MemberJoined(due, back.id(), back.name(),
                SimEvent.ROUTE_RETURN));
    }

    @Test
    void migrationIsDeterministicAndSurvivesSaveAndCatchUp() {
        SimEngine a = OverflowTest.town(12, OverflowTest.capBuildings("dread-throne"), false);
        SimEngine b = OverflowTest.town(12, OverflowTest.capBuildings("dread-throne"), false);
        a.execute(new Command.Migrate());
        b.execute(new Command.Migrate());
        a.tick(40_000);
        b.catchUp(40_000);
        String json = SaveCodec.toCanonicalJson(a.snapshot());
        assertThat(SaveCodec.toCanonicalJson(b.snapshot())).isEqualTo(json);
        GameState loaded = SaveCodec.fromCanonicalJson(json).state();
        assertThat(loaded.scattered()).isEqualTo(a.snapshot().scattered());
        assertThat(SaveCodec.stateHash(new SimEngine(TestSupport.balance(), TestSupport.buildings(),
                TestSupport.people(), loaded).snapshot())).isEqualTo(SaveCodec.stateHash(a.snapshot()));
    }

    private static SimEngine withState(SimEngine e, long hoardFixed, Map<String, Long> horde,
                                       Map<String, Integer> boons) {
        GameState s = e.snapshot();
        GameState t = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                s.nextBuildingSerial(), s.members(), s.nextMemberSerial(), s.recruitDueTick(), s.deserters(),
                s.highMoraleSince(), s.recruitSpecies(), s.wandererDue(), horde, hoardFixed,
                s.birthWaitTicks(), new LinkedHashMap<>(boons));
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
    }
}
