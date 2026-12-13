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

/**
 * docs/16 step 2 with the real tables: the hero alone, homes, wanderers,
 * the hall recruit, homeless digging (docs/09 OQ-10), Foragers, rolls.
 */
class JoiningTest {

    private static final long WANDERER_TICKS = 180L * Balance.TICKS_PER_SECOND; // personnel.json
    private static final long RECRUIT_TICKS = 60L * Balance.TICKS_PER_SECOND;

    private static Member member(GameState s, String id) {
        return s.members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    private static <T extends SimEvent> List<T> events(GameState s, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (SimEvent e : s.events()) {
            if (type.isInstance(e)) {
                out.add(type.cast(e));
            }
        }
        return out;
    }

    @Test
    void theHeroStartsAloneDiggingTheHerosBurrow() {
        GameState s = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        assertThat(s.members()).hasSize(1);
        Member hero = s.members().get(0);
        assertThat(hero.name()).isIn(TestSupport.people().names("goblin"));
        assertThat(hero.classId()).isNull(); // chosen by the player
        assertThat(hero.digging()).isTrue();
        assertThat(hero.siteId()).isEqualTo(TestSupport.HERO_HOME);
        assertThat(s.buildings()).extracting(Building::type).containsExactly("heros-burrow");
        assertThat(s.stockpile().values()).allMatch(v -> v == 0L); // docs/16 OQ-1: no stock
    }

    @Test
    void withoutABuilderClassTheHeroDigsAtHelperSpeed() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        // 3 600 points at ½ point per tick
        engine.tick(7_199);
        assertThat(member(engine.snapshot(), TestSupport.HERO).homeId()).isNull();
        engine.tick(1);
        GameState s = engine.snapshot();
        assertThat(member(s, TestSupport.HERO).homeId()).isEqualTo(TestSupport.HERO_HOME);
        assertThat(member(s, TestSupport.HERO).siteId()).isNull();
        // the hero's home never draws wanderers (docs/09)
        assertThat(s.buildings().get(0).vacantSince()).isEmpty();
    }

    @Test
    void aBuilderClassHeroDigsAtFullSpeed() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        engine.execute(new Command.ChooseHeroClasses("carpenter", "forager"));
        engine.tick(3_600);
        assertThat(member(engine.snapshot(), TestSupport.HERO).homeId()).isEqualTo(TestSupport.HERO_HOME);
    }

    @Test
    void heroClassesAreChosenOnceFromGoblinClasses() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        assertThatThrownBy(() -> engine.execute(new Command.ChooseHeroClasses("mason", "mason")))
                .hasMessageContaining("must differ");
        assertThatThrownBy(() -> engine.execute(new Command.ChooseHeroClasses("berserker", "mason")))
                .hasMessageContaining("not a class open to goblin");
        assertThatThrownBy(() -> engine.execute(new Command.ChooseHeroClasses("wizard", "mason")))
                .hasMessageContaining("not a class open to goblin");
        engine.execute(new Command.ChooseHeroClasses("mason", "necromancer"));
        assertThatThrownBy(() -> engine.execute(new Command.ChooseHeroClasses("carpenter", "slaver")))
                .hasMessageContaining("already chosen");
        assertThat(member(engine.snapshot(), TestSupport.HERO).secondClassId()).isEqualTo("necromancer");
    }

    @Test
    void aFreeBurrowDrawsAWandererAfterTheWait() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        engine.execute(new Command.ChooseHeroClasses("mason", "woodcutter"));
        engine.tick(3_600);
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.AssignMemberToSite(TestSupport.HERO, "burrow-000002"));
        engine.tick(3_600); // done at 7 200: one free slot
        GameState done = engine.snapshot();
        assertThat(done.buildings().get(1).vacantSince()).containsExactly(7_200L);

        long wait = TestSupport.people().slowedBySize(WANDERER_TICKS, 1); // docs/24: town of 1
        assertThat(wait).isEqualTo(WANDERER_TICKS * 21 * 21 / 400);
        assertThat(done.wandererDue()).containsEntry("goblin", 7_200L + wait);
        engine.tick((int) wait - 1);
        assertThat(engine.snapshot().members()).hasSize(1);
        engine.tick(1);
        GameState s = engine.snapshot();
        assertThat(s.members()).hasSize(2);
        Member w = s.members().get(1);
        assertThat(events(s, SimEvent.MemberJoined.class)).containsExactly(
                new SimEvent.MemberJoined(7_200L + wait, "m-000002", w.name(), SimEvent.ROUTE_HOME));
        assertThat(w.homeId()).isEqualTo("burrow-000002");
        assertThat(w.idle()).isTrue();
        assertThat(w.species()).isEqualTo("goblin");
        assertThat(w.rank()).isBetween(1, 5);                     // docs/13 goblin odds
        assertThat(w.alignmentUnits()).isBetween(40, 60);              // docs/17 home band
        assertThat(TestSupport.people().classDef(w.classId()).openTo("goblin")).isTrue();
        assertThat(s.buildings().get(1).vacantSince()).isEmpty();
    }

    @Test
    void countCommandsNeedIdleMembersAndNeverTakeTheHero() {
        GameState s = TestSupport.runPeopleScenario(TestSupport.SEED).snapshot();
        SimEngine engine = new SimEngine(TestSupport.balance(), TestSupport.buildings(),
                TestSupport.people(), s);
        assertThatThrownBy(() -> engine.execute(new Command.AssignWorkers("gatherer", 1)))
                .hasMessageContaining("only 0 idle members");
    }

    /** A town of housed members with chosen classes, the hall complete and
     *  stock to recruit (hand-built: docs/16 rolls are tested elsewhere). */
    private static SimEngine hallTown(int foodUnits, String... classes) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Building> buildings = new ArrayList<>();
        buildings.add(new Building("goblin-hall-000001", "goblin-hall", true, 0));
        buildings.add(new Building("gathering-spot-000002", "gathering-spot", true, 0));
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withSite(null, null, 0).withHome("goblin-hall-000001"));
        long serial = 2;
        for (String c : classes) {
            String home = "burrow-" + String.format("%06d", serial + 1);
            buildings.add(new Building(home, "burrow", true, 0));
            members.add(Personnel.standIn(serial++, 0).withName("Test").withClasses(c, null).withHome(home));
        }
        Map<String, Long> stock = new LinkedHashMap<>(base.stockpile());
        stock.put("food", Fixed.fromUnits(foodUnits));
        GameState state = new GameState(0, stock, base.assignments(), base.roleXp(), base.roleLevel(),
                base.rngState(), List.of(), buildings, Map.of(), Map.of(), serial + 1, members, serial, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    @Test
    void foragersMakeFoodWhileOtherGatherersMakeWood() {
        SimEngine engine = hallTown(0, "forager", "woodcutter");
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.tick(3_600); // one minute: 18 per worker (docs/16 OQ-7)
        GameState s = engine.snapshot();
        assertThat(Fixed.unitsFloor(s.stockpile().get("wood"))).isBetween(17L, 18L);
        // the three members eat 2 food/min each meanwhile (docs/20): 18 − 6
        long eaten = 3 * TestSupport.people().eatPerTickFixed("goblin") * 3_600;
        assertThat(s.stockpile().get("food")).isEqualTo(s.stockpile().get("wood") - eaten);
        assertThat(Fixed.unitsFloor(s.stockpile().get("food"))).isBetween(11L, 12L);
    }

    @Test
    void theHallRecruitsOneAtATimeAndTheRecruitDigsWithoutAFreeHome() {
        SimEngine engine = hallTown(120, "woodcutter");
        engine.execute(new Command.Recruit());
        assertThat(Fixed.unitsFloor(engine.snapshot().stockpile().get("food"))).isEqualTo(70);
        long due = TestSupport.people().slowedBySize(RECRUIT_TICKS, 2); // docs/24: town of 2
        assertThat(engine.snapshot().recruitDueTick()).isEqualTo(due);
        assertThatThrownBy(() -> engine.execute(new Command.Recruit()))
                .hasMessageContaining("already on the way");

        engine.tick((int) due);
        GameState s = engine.snapshot();
        Member recruit = s.members().get(s.members().size() - 1);
        assertThat(events(s, SimEvent.MemberJoined.class)).extracting(SimEvent.MemberJoined::route)
                .containsExactly(SimEvent.ROUTE_HALL);
        assertThat(recruit.alignmentUnits()).isBetween(30, 50);        // docs/17 hall band
        assertThat(recruit.homeId()).isNull();                     // docs/16 OQ-3
        assertThat(recruit.digging()).isTrue();                    // docs/09 OQ-10
        assertThat(s.buildings().get(s.buildings().size() - 1).type()).isEqualTo("burrow");
        assertThat(s.recruitDueTick()).isNull();

        // a digger keeps digging: no reassignment, its site can't be cancelled
        String site = recruit.siteId();
        assertThatThrownBy(() -> engine.execute(new Command.AssignMember(recruit.id(), "gatherer")))
                .hasMessageContaining("digging its home");
        assertThatThrownBy(() -> engine.execute(new Command.CancelSite(site)))
                .hasMessageContaining("digging its home");
        // 3 600 points at helper speed, then it moves in
        engine.tick(7_200);
        assertThat(member(engine.snapshot(), recruit.id()).homeId()).isEqualTo(site);

        engine.execute(new Command.Recruit());
        assertThatThrownBy(() -> engine.execute(new Command.Recruit()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRecruitTakesAFreeHomeBeforeItDrawsAWanderer() {
        SimEngine engine = hallTown(100); // 50 to recruit, the rest is eaten (docs/20)
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.AssignMemberToSite(TestSupport.HERO, "burrow-000003"));
        engine.tick(1_800); // hero without a builder class: helper speed; not done yet
        engine.execute(new Command.Recruit());
        engine.tick(5_400); // burrow done at 7 200; the recruit arrived first (1 800 + slowed 1 min) and dug
        GameState s = engine.snapshot();
        assertThat(s.members()).hasSize(2);
        // second case: a free slot exists when the recruit arrives
        SimEngine housed = hallTown(100);
        housed.execute(new Command.Build("burrow"));
        housed.execute(new Command.AssignMemberToSite(TestSupport.HERO, "burrow-000003"));
        housed.tick(7_200);
        housed.execute(new Command.Recruit());
        housed.tick((int) (housed.snapshot().recruitDueTick() - housed.tick()));
        GameState h = housed.snapshot();
        Member recruit = h.members().get(1);
        assertThat(recruit.homeId()).isEqualTo("burrow-000003");
        assertThat(recruit.digging()).isFalse();
        assertThat(h.buildings().get(2).vacantSince()).isEmpty(); // no wanderer will come
    }

    @Test
    void recruitingNeedsTheHallAndItsCost() {
        SimEngine fresh = TestSupport.foundedTown(TestSupport.SEED);
        assertThatThrownBy(() -> fresh.execute(new Command.Recruit()))
                .hasMessageContaining("goblin hall");
        SimEngine poor = hallTown(49);
        assertThatThrownBy(() -> poor.execute(new Command.Recruit()))
                .hasMessageContaining("needs 50 food");
    }

    @Test
    void theHallLadderIsUnique() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        assertThatThrownBy(() -> engine.execute(new Command.Build("heros-burrow")))
                .hasMessageContaining("unique");
    }

    @Test
    void aNonBuilderHelpsOnBasicSitesOnlyAndLeavesItsRole() {
        SimEngine engine = hallTown(0, "woodcutter");
        engine.execute(new Command.AssignWorkers("gatherer", 1));
        engine.execute(new Command.Build("rubble-wall"));
        engine.execute(new Command.AssignMemberToSite("m-000002", "rubble-wall-000004"));
        GameState s = engine.snapshot();
        assertThat(member(s, "m-000002").roleId()).isNull();
        assertThat(s.helperAssignments()).containsEntry("rubble-wall-000004", 1);
        assertThat(s.assignments()).containsEntry("gatherer", 0);
    }

    @Test
    void stateWithJoiningSurvivesTheSaveRoundTrip() {
        SimEngine engine = hallTown(50, "woodcutter");
        engine.execute(new Command.Recruit());
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.AssignMemberToSite(TestSupport.HERO, "burrow-000004"));
        engine.tick(8_000);
        GameState s = engine.snapshot();
        GameState loaded = SaveCodec.fromCanonicalJson(SaveCodec.toCanonicalJson(s)).state();
        SimEngine reloaded = new SimEngine(TestSupport.balance(), TestSupport.buildings(),
                TestSupport.people(), loaded);
        assertThat(SaveCodec.stateHash(reloaded.snapshot())).isEqualTo(SaveCodec.stateHash(s));
        engine.catchUp(40_000);
        reloaded.tick(40_000);
        assertThat(SaveCodec.stateHash(reloaded.snapshot())).isEqualTo(SaveCodec.stateHash(engine.snapshot()));
    }

    @Test
    void preStep2MembersGetNamesClassesAndHomes() {
        // a step-1 shaped state (no names, no classes, nobody housed)
        GameState s = TestSupport.townGame(TestSupport.SEED).snapshot();
        SimEngine engine = new SimEngine(TestSupport.balance(), TestSupport.buildings(),
                TestSupport.people(), s);
        GameState after = engine.snapshot();
        assertThat(after.members()).allMatch(m -> m.name() != null);
        assertThat(after.members()).filteredOn(m -> !m.hero()).allMatch(m -> m.classId() != null);
        assertThat(after.members()).allMatch(m -> m.homeId() != null || m.digging());
        assertThat(SaveCodec.stateHash(new SimEngine(TestSupport.balance(), TestSupport.buildings(),
                TestSupport.people(), after).snapshot()))
                .as("load normalization is idempotent").isEqualTo(SaveCodec.stateHash(after));
    }
}
