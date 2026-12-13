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

/** docs/20 morale and food upkeep (user-approved 2026-12-12): eating from
 *  the chief's burrow, the meal line, saturation and hunger, per-member
 *  morale, births, hunting and retraining. */
class MoraleTest {

    private static final long HOUR = 3600L * Balance.TICKS_PER_SECOND;

    /** A goblin: rank, role (or null), class. Each gets its own burrow. */
    private record Goblin(int rank, String role, String classId) {
    }

    private static final List<String> SPOT_AND_LEAN_TO = List.of("gathering-spot", "builders-lean-to");

    /** The hero (idle) in its finished burrow, the finished {@code types},
     *  the goblins housed one per burrow, {@code food} in stock. Preset
     *  roles skip the slot check (no command assigns them). */
    private static SimEngine town(int food, List<String> types, Goblin... goblins) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Building> buildings = new ArrayList<>();
        buildings.add(new Building("heros-burrow-000001", "heros-burrow", true, 0));
        int building = 2;
        for (String type : types) {
            buildings.add(new Building(type + "-" + String.format("%06d", building++), type, true, 0));
        }
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withHome("heros-burrow-000001"));
        long serial = 2;
        for (Goblin g : goblins) {
            String home = "burrow-" + String.format("%06d", building++);
            buildings.add(new Building(home, "burrow", true, 0));
            Member m = Personnel.standIn(serial++, 0).withName("G" + serial).withClasses(g.classId(), null)
                    .withRank(g.rank()).withHome(home);
            members.add(g.role() == null ? m : m.withRole(g.role(), 0));
        }
        Map<String, Long> stock = new LinkedHashMap<>(base.stockpile());
        stock.put("food", Fixed.fromUnits(food));
        GameState state = new GameState(0, stock, base.assignments(), base.roleXp(), base.roleLevel(),
                base.rngState(), List.of(), buildings, Map.of(), Map.of(), building, members, serial,
                null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static Member member(SimEngine e, String id) {
        return e.snapshot().members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    private static long eat() {
        return TestSupport.people().eatPerTickFixed("goblin");
    }

    private static long woodRate() {
        return TestSupport.balance().role("gatherer").amountPerTickFixed();
    }

    @Test
    void eatingStartsWithTheChiefsBurrow() {
        SimEngine fresh = TestSupport.foundedTown(TestSupport.SEED); // the hero digs its burrow
        assertThat(fresh.eatingPerTickFixed()).isZero();
        SimEngine housed = town(100, SPOT_AND_LEAN_TO, new Goblin(3, null, "woodcutter"));
        assertThat(housed.eatingPerTickFixed()).isEqualTo(2 * eat());
        housed.tick(3_600);
        assertThat(housed.snapshot().stockpile().get("food"))
                .isEqualTo(Fixed.fromUnits(100) - 2 * eat() * 3_600);
    }

    @Test
    void whenFoodIsShortTheStrongestGroupEatsFirst() {
        // no stock; one Forager (18/min) and 10 goblins: the hero's group
        // (the hero, then its followers hungriest first) eats 9 meals
        Goblin[] goblins = new Goblin[10];
        goblins[0] = new Goblin(3, "gatherer", "forager");
        for (int i = 1; i < goblins.length; i++) {
            goblins[i] = new Goblin(3, null, "woodcutter");
        }
        SimEngine e = town(0, SPOT_AND_LEAN_TO, goblins);
        e.tick(1);
        // hero + 8 followers fed (9 × 2 = 18 per minute): m-000002 … m-000009
        long fall = Fixed.fromUnits(25) / HOUR;
        assertThat(member(e, "m-000010").saturation()).isEqualTo(Member.FULL - fall);
        assertThat(member(e, "m-000011").saturation()).isEqualTo(Member.FULL - fall);
        assertThat(member(e, "m-000009").saturation()).isEqualTo(Member.FULL);
        assertThat(member(e, TestSupport.HERO).saturation()).isEqualTo(Member.FULL);
        assertThat(e.snapshot().stockpile().get("food")).isZero();
    }

    @Test
    void theUnfedGoHungryOnTheComputedTickAndLoseMorale() {
        SimEngine e = town(0, SPOT_AND_LEAN_TO, new Goblin(3, null, "woodcutter"));
        assertThat(e.moraleOf("m-000002")).isEqualTo(5); // fed, at demand, nothing maintained
        long fall = Fixed.fromUnits(25) / HOUR;
        long crossing = (Member.FULL - Fixed.fromUnits(50)) / fall + 1; // just over 2 h
        e.catchUp((int) crossing - 1);
        assertThat(e.hungryCount()).isZero();
        e.tick(1);
        assertThat(e.hungryCount()).isEqualTo(2); // the hero too
        assertThat(e.snapshot().events()).filteredOn(ev -> ev instanceof SimEvent.MembersHungry)
                .containsExactly(new SimEvent.MembersHungry(crossing, 2));
        assertThat(e.moraleOf("m-000002")).isEqualTo(-10); // hungry: low band
    }

    @Test
    void highMoraleWithFoodBringsABirthEveryHourSlowedBySize() {
        // two idle builders maintain the hero's burrow (+1) and the lean-to:
        // 2 of 4 complete buildings, half maintained (+5), fed (+5) = 11
        SimEngine e = town(800, List.of("builders-lean-to"), new Goblin(3, "builder", "mason"), new Goblin(3, "builder", "carpenter"));
        assertThat(e.morale()).isEqualTo(11);
        // docs/24: 1 h × ((3 + 20) / 20)² for a town of 3
        long wait = TestSupport.people().slowedBySize(HOUR, 3);
        assertThat(wait).isEqualTo(HOUR * 23 * 23 / 400);
        e.tick((int) wait - 1);
        assertThat(e.snapshot().members()).hasSize(3);
        e.tick(1);
        GameState s = e.snapshot();
        assertThat(s.members()).hasSize(4);
        Member born = s.members().get(3);
        assertThat(s.events()).filteredOn(ev -> ev instanceof SimEvent.MemberBorn)
                .containsExactly(new SimEvent.MemberBorn(wait, born.id(), born.name()));
        assertThat(born.rank()).isEqualTo(1);
        assertThat(born.alignmentUnits()).isBetween(60, 80);
        assertThat(born.homeId()).isNull();
        assertThat(born.digging()).isTrue();
        assertThat(born.saturation()).isEqualTo(Member.FULL);
    }

    @Test
    void huntersMakeHalfAForagersFoodAndMayRetrain() {
        SimEngine e = town(0, SPOT_AND_LEAN_TO, new Goblin(3, "gatherer", "woodcutter"), new Goblin(3, "gatherer", "forager"));
        assertThatThrownBy(() -> e.execute(new Command.Hunt("m-000003", true)))
                .hasMessageContaining("already gathers food");
        assertThatThrownBy(() -> e.execute(new Command.Retrain("m-000002")))
                .hasMessageContaining("not hunted long enough");
        e.execute(new Command.Hunt("m-000002", true));
        assertThat(e.productionPerTickFixed("food")).isEqualTo(woodRate() + woodRate() * 50 / 100);
        assertThat(e.productionPerTickFixed("wood")).isZero();
        e.catchUp((int) (2 * HOUR));
        assertThat(e.canRetrain("m-000002")).isTrue();
        e.execute(new Command.Retrain("m-000002"));
        Member m = member(e, "m-000002");
        assertThat(m.classId()).isEqualTo("forager");
        assertThat(m.hunting()).isFalse();
        assertThat(e.productionPerTickFixed("food")).isEqualTo(2 * woodRate());
        // leaving the role stops hunting
        SimEngine f = town(0, SPOT_AND_LEAN_TO, new Goblin(3, "gatherer", "woodcutter"));
        f.execute(new Command.Hunt("m-000002", true));
        f.execute(new Command.UnassignMember("m-000002"));
        assertThat(member(f, "m-000002").hunting()).isFalse();
    }

    @Test
    void catchUpMatchesTickingThroughHungerAndBirths() {
        for (int run = 0; run < 2; run++) {
            SimEngine ticked = busyTown();
            SimEngine caught = busyTown();
            // 2 h: births; the larder runs out and the line shares the hunt
            // (the hourly redraw rotates who goes without, nobody drops to
            // the hungry line); then the hunter stops and everyone goes hungry
            ticked.tick((int) (2 * HOUR));
            caught.catchUp((int) (2 * HOUR));
            ticked.execute(new Command.Hunt("m-000006", false));
            caught.execute(new Command.Hunt("m-000006", false));
            ticked.tick((int) (6 * HOUR));
            caught.catchUp((int) (6 * HOUR));
            assertThat(SaveCodec.stateHash(caught.snapshot()))
                    .isEqualTo(SaveCodec.stateHash(ticked.snapshot()));
            assertThat(caught.snapshot().events()).isEqualTo(ticked.snapshot().events());
            // both things this test is about happened
            assertThat(ticked.snapshot().events()).anyMatch(ev -> ev instanceof SimEvent.MemberBorn);
            assertThat(ticked.snapshot().events()).anyMatch(ev -> ev instanceof SimEvent.MembersHungry);
        }
    }

    /** High morale (4 of 8 buildings maintained) with a small larder and
     *  one hunter: a birth comes, the larder runs out after about an hour,
     *  the line feeds a few, the rest go hungry. */
    private static SimEngine busyTown() {
        SimEngine e = town(200, SPOT_AND_LEAN_TO, new Goblin(3, "builder", "mason"),
                new Goblin(3, "builder", "carpenter"), new Goblin(3, "builder", "mason"),
                new Goblin(3, "builder", "carpenter"), new Goblin(3, "gatherer", "woodcutter"));
        e.execute(new Command.Hunt("m-000006", true));
        return e;
    }
}
