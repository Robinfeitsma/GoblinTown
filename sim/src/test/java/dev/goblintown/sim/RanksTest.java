package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/16 step 3 with the real tables: rank-scaled output (docs/12 OQ-6),
 *  the town-work renown trickle and promotions (OQ-7), caps (OQ-8). */
class RanksTest {

    /** Housed gatherers of the given ranks (Woodcutters, so wood) on a
     *  finished gathering spot; the hero idle in its home. */
    private static SimEngine town(int... ranks) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Building> buildings = new ArrayList<>();
        buildings.add(new Building("heros-burrow-000001", "heros-burrow", true, 0));
        buildings.add(new Building("gathering-spot-000002", "gathering-spot", true, 0));
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withHome("heros-burrow-000001"));
        long serial = 2;
        for (int rank : ranks) {
            String home = "burrow-" + String.format("%06d", serial + 1);
            buildings.add(new Building(home, "burrow", true, 0));
            members.add(Personnel.standIn(serial++, 0).withName("G" + rank).withClasses("woodcutter", null)
                    .withRank(rank).withHome(home));
        }
        GameState state = new GameState(0, base.stockpile(), base.assignments(), base.roleXp(),
                base.roleLevel(), base.rngState(), List.of(), buildings, Map.of(), Map.of(), serial + 1,
                members, serial, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static long woodRate() {
        return TestSupport.balance().role("gatherer").amountPerTickFixed();
    }

    @Test
    void rankScalesOutputThroughTheRoleWeight() {
        // Wretch 40 % → 100 + (40 − 100) × 20 % = 88 %; Hardened 310 % → 142 %,
        // and a Hardened in a burrow is below its rank demand: × 90 % (docs/19)
        SimEngine engine = town(1, 9);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.tick(1_000);
        long expected = (woodRate() * 88 / 100 + woodRate() * 142 * 90 / 10_000) * 1_000;
        assertThat(engine.snapshot().stockpile().get("wood")).isEqualTo(expected);
    }

    @Test
    void aGruntProducesExactlyTheRoleRate() {
        SimEngine engine = town(3);
        engine.execute(new Command.AssignWorkers("gatherer", 1));
        engine.tick(600);
        assertThat(engine.snapshot().stockpile().get("wood")).isEqualTo(woodRate() * 600);
    }

    @Test
    void workingMembersArePromotedOnTheCrossingTickAndOutputRises() {
        SimEngine engine = town(1, 1);
        engine.execute(new Command.AssignWorkers("gatherer", 1)); // m-000002 works, m-000003 idles
        long gain = TestSupport.people().workRenownPerTickFixed();
        long crossing = Fixed.ceilDiv(Fixed.fromUnits(10), gain); // Rabble at 10 renown (~10 h)
        engine.catchUp((int) crossing - 1);
        assertThat(engine.snapshot().members().get(1).rank()).isEqualTo(1);
        engine.tick(1);
        GameState s = engine.snapshot();
        assertThat(s.members().get(1).rank()).isEqualTo(2);
        assertThat(s.members().get(2).rank()).isEqualTo(1);       // idle: no renown
        assertThat(s.members().get(2).renown()).isZero();
        assertThat(s.events()).filteredOn(e -> e instanceof SimEvent.CharacterPromoted)
                .containsExactly(new SimEvent.CharacterPromoted(crossing, "m-000002", "G1", 2, "Rabble", "quick"));
        // docs/26 §6: each promotion draws one mark from the pool (seeded)
        assertThat(s.members().get(1).marks()).containsExactly("quick");
        // from the next tick on it gathers at Rabble's 92 % (wood is full
        // after 10 h: measure on a copy with an empty stockpile)
        Map<String, Long> empty = new java.util.LinkedHashMap<>(s.stockpile());
        empty.put("wood", 0L);
        GameState emptied = new GameState(s.tick(), empty, s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                s.nextBuildingSerial(), s.members(), s.nextMemberSerial(), s.recruitDueTick(), s.deserters());
        SimEngine next = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(),
                emptied);
        next.tick(1);
        assertThat(next.snapshot().stockpile().get("wood")).isEqualTo(woodRate() * 92 / 100);
    }

    @Test
    void catchUpEqualsTickByTickAcrossPromotions() {
        SimEngine live = town(1, 2, 4);
        SimEngine offline = town(1, 2, 4);
        for (SimEngine e : List.of(live, offline)) {
            e.execute(new Command.AssignWorkers("gatherer", 2)); // m-000004 stays idle
        }
        int elevenHours = Balance.TICKS_PER_SECOND * 3600 * 11;
        live.tick(elevenHours);
        offline.catchUp(elevenHours);
        GameState end = live.snapshot();
        assertThat(end.events()).filteredOn(e -> e instanceof SimEvent.CharacterPromoted).isNotEmpty();
        assertThat(SaveCodec.stateHash(offline.snapshot())).isEqualTo(SaveCodec.stateHash(end));
    }

    @Test
    void membersCapAtOverlordAndKeepEarningRenown() {
        SimEngine engine = town(12);
        engine.execute(new Command.AssignWorkers("gatherer", 1));
        engine.catchUp(Balance.TICKS_PER_SECOND * 3600 * 2);
        Member m = engine.snapshot().members().get(1);
        assertThat(m.rank()).isEqualTo(12);
        assertThat(m.renown()).isPositive();
        assertThat(TestSupport.people().rankCap(true)).isEqualTo(15);
    }
}
