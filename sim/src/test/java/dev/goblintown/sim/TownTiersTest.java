package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/22 town tiers (user-approved 2026-12-12): tier + building gating,
 *  the hall ladder to tier 5, the new steps of the existing ladders. */
class TownTiersTest {

    /** The hero in its hall at {@code hallType}, the given finished
     *  buildings (ids type-000002 …), plenty of wood and stone. */
    private static SimEngine town(String hallType, String... types) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Building> buildings = new ArrayList<>();
        buildings.add(new Building("hall-000001", hallType, true, 0));
        int serial = 2;
        for (String type : types) {
            buildings.add(new Building(type + "-" + String.format("%06d", serial++), type, true, 0));
        }
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withHome("hall-000001"));
        Map<String, Long> stock = new LinkedHashMap<>(base.stockpile());
        stock.put("wood", Fixed.fromUnits(900));
        stock.put("stone", Fixed.fromUnits(600));
        stock.put("food", Fixed.fromUnits(800));
        GameState state = new GameState(0, stock, base.assignments(), base.roleXp(), base.roleLevel(),
                base.rngState(), List.of(), buildings, Map.of(), Map.of(), serial, members, 2, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static String refusal(SimEngine e, Command c) {
        return e.refusals().apply(c);
    }

    @Test
    void theHouseWaitsForTheGoblinHall() {
        SimEngine low = town("heros-burrow", "hovel");
        assertThat(low.townTier()).isZero();
        assertThat(refusal(low, new Command.Upgrade("hovel-000002"))).contains("needs town tier 1");
        SimEngine hall = town("goblin-hall", "hovel");
        assertThat(hall.townTier()).isEqualTo(1);
        assertThat(refusal(hall, new Command.Upgrade("hovel-000002"))).isNull();
    }

    @Test
    void theChieftainsHallNamesWhatIsMissingAndAHigherStepCounts() {
        SimEngine e = town("goblin-hall", "wood-shed", "stone-yard");
        assertThat(refusal(e, new Command.Upgrade("hall-000001"))).contains("needs a completed house");
        // a mansion stands for a house (a higher step of the same ladder)
        SimEngine withMansion = town("goblin-hall", "mansion", "wood-shed", "stone-yard");
        assertThat(refusal(withMansion, new Command.Upgrade("hall-000001"))).contains("needs 1200 wood")
                .doesNotContain("house");
    }

    @Test
    void theDreadThroneNeedsTwoMansions() {
        SimEngine one = town("overlords-citadel", "mansion");
        assertThat(one.townTier()).isEqualTo(4);
        assertThat(refusal(one, new Command.Upgrade("hall-000001"))).contains("needs 2 completed mansion");
        SimEngine two = town("overlords-citadel", "mansion", "house");
        assertThat(refusal(two, new Command.Upgrade("hall-000001"))).contains("needs 2 completed mansion");
        SimEngine both = town("overlords-citadel", "mansion", "mansion");
        assertThat(refusal(both, new Command.Upgrade("hall-000001"))).doesNotContain("mansion");
    }

    @Test
    void theTierRisesWhenTheHallUpgradeCompletesNotBefore() {
        SimEngine e = town("goblin-hall", "house", "wood-shed", "stone-yard", "builders-lean-to");
        GameState s = e.snapshot();
        Map<String, Long> stock = new LinkedHashMap<>(s.stockpile());
        stock.put("wood", Fixed.fromUnits(1_200));
        stock.put("stone", Fixed.fromUnits(800));
        e = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(),
                new GameState(s.tick(), stock, s.assignments(), s.roleXp(), s.roleLevel(), s.rngState(),
                        s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                        s.nextBuildingSerial(), s.members(), s.nextMemberSerial(), s.recruitDueTick(),
                        s.deserters(), s.highMoraleSince()));
        e.execute(new Command.Upgrade("hall-000001"));
        e.execute(new Command.AssignMember(TestSupport.HERO, "builder")); // a Mason: a builder
        e.execute(new Command.AssignMemberToSite(TestSupport.HERO, "hall-000001"));
        // the site keeps working at its step: tier 1 until the very tick it completes
        while (e.snapshot().buildings().get(0).upgradeTo() != null) {
            assertThat(e.townTier()).isEqualTo(1);
            e.tick(60);
        }
        assertThat(e.townTier()).isEqualTo(2);
        assertThat(e.snapshot().buildings().get(0).type()).isEqualTo("chieftains-hall");
        assertThat(e.snapshot().members().get(0).homeId()).isEqualTo("hall-000001");
    }

    @Test
    void everyNewStepHasItsTier() {
        Buildings table = TestSupport.buildings();
        assertThat(table.type("house").minTier()).isEqualTo(1);
        for (String t : List.of("lumber-camp", "deep-quarry", "lumber-store", "stone-vault", "granary")) {
            assertThat(table.type(t).minTier()).as(t).isEqualTo(2);
        }
        assertThat(table.type("masons-guild").minTier()).isEqualTo(3);
        assertThat(table.type("mansion").minTier()).isEqualTo(3);
        assertThat(table.type("dread-throne").grantsTier()).isEqualTo(5);
        assertThat(table.type("house").satisfies(9)).isTrue();
        assertThat(table.type("house").satisfies(10)).isFalse();
        assertThat(table.type("mansion").satisfies(15)).isTrue();
    }
}
