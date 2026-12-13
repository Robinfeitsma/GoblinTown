package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/24 (user-approved 2026-12-13): the town-wide joining queue slowed
 *  by size, the member cap, the horde (personnel overflow) and the hoard
 *  (material overflow). Expected values from docs/24 and the real tables. */
class OverflowTest {

    private static final long MINUTE = 60L * Balance.TICKS_PER_SECOND;
    private static final int CAP = 60; // personnel.json overflow.memberCap

    @Test
    void theSizeFactorFollowsTheDocTable() {
        People people = TestSupport.people();
        assertThat(people.memberCap()).isEqualTo(CAP);
        // ((N + 20) / 20)²: N = 20 → ×4, 50 → ×12.25, 100 → ×36, 60 → ×16
        assertThat(people.slowedBySize(3 * MINUTE, 20)).isEqualTo(12 * MINUTE);
        assertThat(people.slowedBySize(3 * MINUTE, 50)).isEqualTo(3 * MINUTE * 4900 / 400);
        assertThat(people.slowedBySize(3 * MINUTE, 100)).isEqualTo(108 * MINUTE);
        assertThat(people.slowedBySize(3 * MINUTE, CAP)).isEqualTo(48 * MINUTE);
        assertThat(people.slowedBySize(60 * MINUTE, CAP)).isEqualTo(16 * 60 * MINUTE);
    }

    @Test
    void wanderersComeOneAtATimeTownWide() {
        // two free burrows: one wanderer at the first due tick, the second
        // a full (slowed) wait after it — never both together
        SimEngine e = town(1, List.of(done("heros-burrow", 1), done("burrow", 2), done("burrow", 3)));
        People people = TestSupport.people();
        long first = people.slowedBySize(3 * MINUTE, 1);
        long second = first + people.slowedBySize(3 * MINUTE, 2);
        e.tick((int) first);
        assertThat(e.snapshot().members()).hasSize(2);
        assertThat(e.snapshot().wandererDue()).containsEntry("goblin", second);
        e.tick((int) (second - first) - 1);
        assertThat(e.snapshot().members()).hasSize(2);
        e.tick(1);
        assertThat(e.snapshot().members()).hasSize(3);
        assertThat(e.snapshot().wandererDue()).doesNotContainKey("goblin"); // no free slot left
    }

    @Test
    void atTheCapWanderersAndRecruitsJoinTheHorde() {
        SimEngine e = town(CAP, capBuildings("goblin-hall"));
        e.execute(new Command.Recruit());
        GameState s = e.snapshot();
        long wanderer = TestSupport.people().slowedBySize(3 * MINUTE, CAP);
        long recruit = TestSupport.people().slowedBySize(MINUTE, CAP);
        assertThat(s.wandererDue()).containsEntry("goblin", wanderer); // no free slot needed at the cap
        assertThat(s.recruitDueTick()).isEqualTo(recruit);
        assertThat(Fixed.unitsFloor(s.stockpile().get("food"))).isEqualTo(450); // the food is still paid
        e.tick((int) wanderer);
        s = e.snapshot();
        assertThat(s.members()).hasSize(CAP);
        assertThat(s.horde()).containsEntry("goblin", 2L);
        assertThat(s.events()).filteredOn(ev -> ev instanceof SimEvent.HordeJoined).containsExactly(
                new SimEvent.HordeJoined(recruit, "goblin", SimEvent.ROUTE_HALL),
                new SimEvent.HordeJoined(wanderer, "goblin", SimEvent.ROUTE_HOME));
        assertThat(s.wandererDue()).containsEntry("goblin", wanderer + wanderer); // the queue keeps running
    }

    @Test
    void atTheCapAFullStoreFillsTheHoard() {
        SimEngine below = town(CAP - 1, capBuildings("gathering-spot"), true);
        SimEngine at = town(CAP, capBuildings("gathering-spot"), true);
        long rate = at.productionPerTickFixed("wood");
        assertThat(rate).isPositive();
        below.tick(600);
        at.tick(600);
        assertThat(below.hoardFixed()).isZero(); // below the cap overflow is lost, as before
        assertThat(at.hoardFixed()).isEqualTo(rate * 600); // 1 point per unit (personnel.json)
        SimEngine fast = town(CAP, capBuildings("gathering-spot"), true);
        fast.catchUp(600);
        assertThat(fast.hoardFixed()).isEqualTo(at.hoardFixed());
    }

    @Test
    void catchUpEqualsTickByTickAtTheCap() {
        SimEngine a = town(CAP, capBuildings("goblin-hall", "gathering-spot"), true);
        SimEngine b = town(CAP, capBuildings("goblin-hall", "gathering-spot"), true);
        a.execute(new Command.Recruit());
        b.execute(new Command.Recruit());
        int ticks = (int) (3 * 60 * MINUTE);
        a.tick(ticks);
        b.catchUp(ticks);
        assertThat(SaveCodec.toCanonicalJson(b.snapshot())).isEqualTo(SaveCodec.toCanonicalJson(a.snapshot()));
        assertThat(a.snapshot().horde().get("goblin")).isGreaterThanOrEqualTo(4L);
        GameState loaded = SaveCodec.fromCanonicalJson(SaveCodec.toCanonicalJson(a.snapshot())).state();
        assertThat(loaded.horde()).isEqualTo(a.snapshot().horde());
        assertThat(loaded.hoard()).isEqualTo(a.snapshot().hoard());
        assertThat(loaded.wandererDue()).isEqualTo(a.snapshot().wandererDue());
    }

    // ------------------------------------------------------------ helpers

    private static Building done(String type, int serial) {
        return new Building(type + "-" + String.format("%06d", serial), type, true, 0);
    }

    /** The hero's home, ten mansions (60 slots) and the extras. */
    private static List<Building> capBuildings(String... extra) {
        List<Building> list = new ArrayList<>();
        list.add(done("heros-burrow", 1));
        int serial = 2;
        for (int i = 0; i < 10; i++) {
            list.add(done("mansion", serial++));
        }
        for (String type : extra) {
            list.add(done(type, serial++));
        }
        return list;
    }

    private static SimEngine town(int members, List<Building> buildings) {
        return town(members, buildings, false);
    }

    /** {@code members} in total (the hero first, then housed goblins);
     *  with {@code woodFull} the first goblin gathers and wood is at its
     *  cap. 500 food in stock. */
    private static SimEngine town(int members, List<Building> buildings, boolean woodFull) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Member> list = new ArrayList<>();
        list.add(base.members().get(0).idled(0).withHome(buildings.get(0).id()).withClasses("mason", "woodcutter"));
        List<String> homes = new ArrayList<>();
        for (Building b : buildings) {
            if (b.type().equals("mansion")) {
                for (int i = 0; i < 6; i++) {
                    homes.add(b.id());
                }
            }
        }
        for (int i = 1; i < members; i++) {
            Member m = Personnel.standIn(i + 1, 0).withName("G" + i).withClasses("woodcutter", null)
                    .withHome(homes.get(i - 1));
            list.add(woodFull && i == 1 ? m.withRole("gatherer", 0) : m);
        }
        Map<String, Long> stock = new LinkedHashMap<>(base.stockpile());
        stock.put("food", Fixed.fromUnits(500));
        GameState state = new GameState(0L, stock, base.assignments(), base.roleXp(), base.roleLevel(),
                base.rngState(), List.of(), buildings, Map.of(), Map.of(), 100, list, members + 1L, null, null);
        SimEngine probe = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
        if (woodFull) {
            stock.put("wood", probe.storageCapFixed("wood"));
        }
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }
}
