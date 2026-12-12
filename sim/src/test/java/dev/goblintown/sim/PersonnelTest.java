package dev.goblintown.sim;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/16 Personnel, step 1: member records with no behaviour change. */
class PersonnelTest {

    @Test
    void aFoundingStartsWithTheHeroAlone() {
        GameState state = TestSupport.freshTown(TestSupport.SEED).snapshot();
        assertThat(state.members()).hasSize(1);
        Member hero = state.members().get(0);
        assertThat(hero.id()).isEqualTo("m-000001");
        assertThat(hero.hero()).isTrue();
        assertThat(hero.species()).isEqualTo("goblin");
        assertThat(hero.rank()).isEqualTo(3);        // docs/12: the hero starts at Grunt
        assertThat(hero.alignmentUnits()).isEqualTo(100); // docs/17 OQ-1
        assertThat(hero.idle()).isTrue();
        assertThat(state.nextMemberSerial()).isEqualTo(2);
    }

    @Test
    void countsAreDerivedFromMembers() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.execute(new Command.AssignWorkers("builder", 2));
        GameState s = engine.snapshot();

        // 16 founding helpers stood down after completion; the 4 workers
        // reuse the lowest idle ids (the hero is never picked by count)
        assertThat(s.members()).hasSize(17);
        assertThat(s.members().get(1).roleId()).isEqualTo("gatherer");
        assertThat(s.members().get(2).roleId()).isEqualTo("gatherer");
        assertThat(s.members().get(3).roleId()).isEqualTo("builder");
        assertThat(s.members().get(4).roleId()).isEqualTo("builder");
        assertThat(s.members().get(0).idle()).isTrue();
        assertThat(s.assignments()).containsEntry("gatherer", 2).containsEntry("builder", 2);
        assertThat(s.builderAssignments()).isEmpty();
        assertThat(s.helperAssignments()).isEmpty();
        assertThat(s.members()).extracting(Member::id).isSorted();
    }

    @Test
    void helpersAndBuildersAreMembersOnTheSite() {
        SimEngine engine = TestSupport.freshTown(TestSupport.SEED);
        engine.execute(new Command.Build("gathering-spot"));
        engine.execute(new Command.AssignHelpers(TestSupport.SPOT_ID, 3));
        GameState s = engine.snapshot();
        assertThat(s.helperAssignments()).containsEntry(TestSupport.SPOT_ID, 3);
        assertThat(s.members()).filteredOn(m -> m.on(TestSupport.SPOT_ID, Member.TASK_HELP))
                .extracting(Member::id).containsExactly("m-000002", "m-000003", "m-000004");

        engine.execute(new Command.UnassignHelpers(TestSupport.SPOT_ID, 1));
        assertThat(engine.snapshot().members()).filteredOn(m -> m.on(TestSupport.SPOT_ID, Member.TASK_HELP))
                .extracting(Member::id).containsExactly("m-000002", "m-000003");
        // the freed member is reused before a new one is drawn
        engine.execute(new Command.AssignHelpers(TestSupport.SPOT_ID, 2));
        assertThat(engine.snapshot().members()).hasSize(5);
    }

    @Test
    void unassigningTheBuilderRolePullsIdleBuildersFirstThenTheNewestSite() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("builder", 2));
        engine.execute(new Command.Build("rubble-wall"));
        String wall = engine.snapshot().buildings().get(2).id();
        engine.execute(new Command.AssignBuilders(wall, 1));
        engine.execute(new Command.UnassignWorkers("builder", 1));
        GameState s = engine.snapshot();
        assertThat(s.assignments()).containsEntry("builder", 1);
        assertThat(s.builderAssignments()).containsEntry(wall, 1); // the idle one left
        engine.execute(new Command.UnassignWorkers("builder", 1));
        assertThat(engine.snapshot().builderAssignments()).doesNotContainKey(wall);
    }

    @Test
    void aNamedMemberCanBeAssignedIncludingTheHero() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignMember("m-000001", "gatherer"));
        GameState s = engine.snapshot();
        assertThat(s.members().get(0).roleId()).isEqualTo("gatherer");
        assertThat(s.members().get(0).jobSinceTick()).isEqualTo(engine.tick());
        assertThat(s.assignments()).containsEntry("gatherer", 1);

        engine.execute(new Command.AssignWorkers("gatherer", 1));
        // capacity 2 (gathering spot): a third named gatherer is refused
        assertThatThrownBy(() -> engine.execute(new Command.AssignMember("m-000003", "gatherer")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds capacity 2");

        engine.execute(new Command.UnassignMember("m-000001"));
        assertThat(engine.snapshot().members().get(0).idle()).isTrue();
        assertThat(engine.snapshot().assignments()).containsEntry("gatherer", 1);
        assertThatThrownBy(() -> engine.execute(new Command.UnassignMember("m-999999")))
                .hasMessageContaining("no such member");
    }

    @Test
    void membersSurviveTheSaveRoundTrip() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        GameState s = engine.snapshot();
        GameState loaded = SaveCodec.fromCanonicalJson(SaveCodec.toCanonicalJson(s)).state();
        assertThat(loaded.members()).isEqualTo(s.members());
        assertThat(SaveCodec.stateHash(new SimEngine(TestSupport.balance(), TestSupport.buildings(),
                loaded).snapshot())).isEqualTo(SaveCodec.stateHash(s));
    }

    /**
     * docs/16 OQ-6: a v5 save (counts, no members) loads with its counts
     * turned into members plus the hero, and plays on EXACTLY as before —
     * the same counts, therefore the same production and construction.
     */
    @Test
    void v5SavesMigrateCountsToMembersWithoutChangingPlay() throws Exception {
        SimEngine original = TestSupport.freshTown(TestSupport.SEED);
        original.execute(new Command.Build("gathering-spot"));
        original.execute(new Command.Build("builders-lean-to"));
        original.execute(new Command.AssignHelpers(TestSupport.SPOT_ID, 8));
        original.execute(new Command.AssignHelpers(TestSupport.LEAN_TO_ID, 8));
        original.tick(TestSupport.FOUNDING_TICKS);
        original.execute(new Command.AssignWorkers("gatherer", 2));
        original.execute(new Command.AssignWorkers("builder", 2));
        original.execute(new Command.Build("rubble-wall"));
        String wall = original.snapshot().buildings().get(2).id();
        original.execute(new Command.AssignBuilders(wall, 1));
        original.execute(new Command.AssignHelpers(wall, 3));
        GameState before = original.snapshot();

        ObjectMapper mapper = new ObjectMapper();
        ObjectNode root = (ObjectNode) mapper.readTree(SaveCodec.toCanonicalJson(before));
        root.put("version", 5);
        ObjectNode state = (ObjectNode) root.get("state");
        state.remove("members");
        state.remove("nextMemberSerial");
        GameState v5 = SaveCodec.fromCanonicalJson(mapper.writeValueAsString(root)).state();
        assertThat(v5.members()).isNull();

        SimEngine migrated = new SimEngine(TestSupport.balance(), TestSupport.buildings(), v5);
        GameState after = migrated.snapshot();
        assertThat(after.assignments()).isEqualTo(before.assignments());
        assertThat(after.builderAssignments()).isEqualTo(before.builderAssignments());
        assertThat(after.helperAssignments()).isEqualTo(before.helperAssignments());
        // hero + 2 gatherers + 2 builders (one on the wall) + 3 helpers
        assertThat(after.members()).hasSize(8);
        assertThat(after.members().get(0).hero()).isTrue();
        assertThat(after.members()).filteredOn(m -> m.on(wall, Member.TASK_BUILD))
                .extracting(Member::roleId).containsExactly("builder");
        assertThat(after.nextMemberSerial()).isEqualTo(9);

        original.catchUp(20_000);
        migrated.catchUp(20_000);
        GameState a = original.snapshot();
        GameState b = migrated.snapshot();
        assertThat(b.stockpile()).isEqualTo(a.stockpile());
        assertThat(b.buildings()).isEqualTo(a.buildings());
        assertThat(b.roleXp()).isEqualTo(a.roleXp());
        assertThat(b.events()).isEqualTo(a.events());
    }

    @Test
    void preV5BuildersOutsideAnyRoleStayRoleless() {
        // hand-built pre-personnel shape: a site with 2 builders, nobody in
        // the builder role (pre-v5 saves); giving them the role would start
        // builder XP — they stay role-less builders
        SimEngine seed = TestSupport.freshTown(TestSupport.SEED);
        seed.execute(new Command.Build("gathering-spot"));
        GameState s = seed.snapshot();
        GameState handBuilt = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(),
                s.roleLevel(), s.rngState(), s.events(), s.buildings(),
                Map.of(TestSupport.SPOT_ID, 2), Map.of(), s.nextBuildingSerial());
        GameState after = new SimEngine(TestSupport.balance(), TestSupport.buildings(), handBuilt).snapshot();
        assertThat(after.builderAssignments()).containsEntry(TestSupport.SPOT_ID, 2);
        assertThat(after.assignments()).containsEntry("builder", 0);
        assertThat(after.members()).extracting(Member::roleId)
                .containsExactly(null, null, null);
        assertThat(List.copyOf(after.members()).get(1).siteTask()).isEqualTo(Member.TASK_BUILD);
    }
}
