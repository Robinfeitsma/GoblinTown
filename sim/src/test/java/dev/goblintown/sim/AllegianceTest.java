package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/17 town rules (user-approved 2026-12-12) through docs/16 step 4:
 *  leaders, pull, idle loss, clamps, hourly desertion rolls. */
class AllegianceTest {

    private static final long HOUR = 3600L * Balance.TICKS_PER_SECOND;

    /** Housed goblins of the given {rank, alignment} pairs, all idle since
     *  tick 0; the hero (Grunt, idle) in its home; a gathering spot. */
    private static SimEngine town(int[]... rankAndAlignment) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Building> buildings = new ArrayList<>();
        buildings.add(new Building("heros-burrow-000001", "heros-burrow", true, 0));
        buildings.add(new Building("gathering-spot-000002", "gathering-spot", true, 0));
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withHome("heros-burrow-000001"));
        long serial = 2;
        for (int[] ra : rankAndAlignment) {
            String home = "burrow-" + String.format("%06d", serial + 1);
            buildings.add(new Building(home, "burrow", true, 0));
            members.add(Personnel.standIn(serial++, 0).withName("G" + serial).withClasses("woodcutter", null)
                    .withRank(ra[0]).withAlignment(Fixed.fromUnits(ra[1])).withHome(home));
        }
        // a full larder: nobody goes hungry within these tests (docs/20)
        Map<String, Long> stock = new java.util.LinkedHashMap<>(base.stockpile());
        stock.put("food", Fixed.fromUnits(800));
        GameState state = new GameState(0, stock, base.assignments(), base.roleXp(),
                base.roleLevel(), base.rngState(), List.of(), buildings, Map.of(), Map.of(), serial + 1,
                members, serial, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static Member member(SimEngine e, String id) {
        return e.snapshot().members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    /** docs/19 §3: housed at demand and not hungry, +0.5 per hour. */
    private static long wellHousedPerTick() {
        return Fixed.fromUnits(50) / (100L * HOUR);
    }

    /** One hour of the hero's (Grunt) pull on a goblin: 1 × 100 % × 150 % kin. */
    private static long heroPullPerTick() {
        return Fixed.fromUnits(1) * 100 * 150 / (100L * 100L * HOUR);
    }

    @Test
    void veteransLeadThreeAndEveryoneElseFollowsTheHero() {
        SimEngine e = town(new int[]{2, 50}, new int[]{7, 50}, new int[]{2, 50}, new int[]{1, 50},
                new int[]{2, 50}, new int[]{7, 50});
        GameState s = e.snapshot();
        // m-000003 and m-000007 are Veterans: 3 followers each; placed highest
        // rank first, then id: m-000002, m-000004, m-000006 (rank 2) go to
        // m-000003 (the first Veteran by id), m-000005 (rank 1) to m-000007
        assertThat(s.members()).extracting(Member::leaderId).containsExactly(
                null, "m-000003", "m-000001", "m-000003", "m-000007", "m-000003", "m-000001");
    }

    @Test
    void theLeadersPullRaisesLoyaltyAndStopsAtTheTop() {
        SimEngine e = town(new int[]{3, 50});
        e.execute(new Command.AssignWorkers("gatherer", 1)); // working: no idle loss
        e.tick((int) HOUR);
        // + the well-housed gain: a Grunt in a burrow, fed (docs/19, docs/20)
        assertThat(member(e, "m-000002").alignment())
                .isEqualTo(Fixed.fromUnits(50) + (heroPullPerTick() + wellHousedPerTick()) * HOUR);
        assertThat(member(e, "m-000002").alignmentUnits()).isEqualTo(51); // +2/h, truncated per tick
        // the larder runs out after ~3 h; hungry and low in morale the goblin
        // still climbs at +1/h (pull 1.5 − 0.5, docs/20)
        e.catchUp((int) (60 * HOUR));
        assertThat(member(e, "m-000002").alignment()).isEqualTo(Fixed.fromUnits(100));
        assertThat(member(e, TestSupport.HERO).alignment()).isEqualTo(Fixed.fromUnits(100));
    }

    @Test
    void idlingLongerThanAnHourSlowsThePull() {
        SimEngine e = town(new int[]{3, 50});
        e.tick((int) (3 * HOUR));
        long idleLoss = Fixed.fromUnits(1) / HOUR;
        // hour 1: grace (+1.5/h); hours 2–3: +1.5 − 1 = +0.5/h; all along
        // the well-housed +0.5/h (fed from a full larder)
        long expected = Fixed.fromUnits(50) + (heroPullPerTick() + wellHousedPerTick()) * 3 * HOUR
                - idleLoss * 2 * HOUR;
        assertThat(member(e, "m-000002").alignment()).isEqualTo(expected);
    }

    @Test
    void aDisloyalLeaderDesertsOnTheHourWithItsFollowers() {
        // a Veteran at −50 (chance 100 %) leading three Rabbles at 80
        SimEngine e = town(new int[]{7, -50}, new int[]{2, 80}, new int[]{2, 80}, new int[]{2, 80},
                new int[]{2, 80});
        e.execute(new Command.AssignWorkers("gatherer", 1)); // the Veteran (lowest idle id) works
        e.tick((int) HOUR - 1);
        assertThat(e.snapshot().members()).hasSize(6);
        e.tick(1);
        GameState s = e.snapshot();
        assertThat(s.events()).filteredOn(ev -> ev instanceof SimEvent.MemberDeserted)
                .containsExactly(new SimEvent.MemberDeserted(HOUR, "m-000002", "G3", 3));
        assertThat(s.members()).extracting(Member::id).containsExactly("m-000001", "m-000006");
        assertThat(s.deserters()).extracting(Member::id)
                .containsExactly("m-000002", "m-000003", "m-000004", "m-000005");
        assertThat(s.deserters()).allMatch(m -> m.homeId() == null && m.idle());
        // their four homes fell free at the hour: wanderers come 3 min later
        assertThat(s.buildings()).filteredOn(b -> !b.vacantSince().isEmpty()).hasSize(4);
        assertThat(s.assignments()).containsEntry("gatherer", 0);
    }

    @Test
    void theHeroNeverDesertsAndLoyalMembersNeverRoll() {
        SimEngine e = town(new int[]{3, 25});
        long rng = e.snapshot().rngState();
        e.catchUp((int) (5 * HOUR));
        assertThat(e.snapshot().members()).hasSize(2);
        assertThat(e.snapshot().rngState()).as("no roll above the threshold").isEqualTo(rng);
    }

    @Test
    void catchUpEqualsTickByTickWithDriftIdlingAndRolls() {
        for (long seed : new long[]{1, 2, 3}) {
            int[][] town = {{3, 18}, {2, 12}, {7, 30}, {1, 5}, {2, 60}, {3, 99}};
            SimEngine live = town(town);
            SimEngine offline = town(town);
            for (SimEngine e : List.of(live, offline)) {
                e.execute(new Command.AssignWorkers("gatherer", 1));
                e.tick((int) (seed * 1_000));
            }
            int span = (int) (9 * HOUR + 1234);
            live.tick(span);
            offline.catchUp(span);
            assertThat(SaveCodec.stateHash(offline.snapshot()))
                    .as("catch-up must equal tick-by-tick play (%d)", seed)
                    .isEqualTo(SaveCodec.stateHash(live.snapshot()));
        }
    }

    @Test
    void desertersSurviveTheSaveRoundTrip() {
        SimEngine e = town(new int[]{3, -80}, new int[]{3, 70});
        e.tick((int) HOUR);
        GameState s = e.snapshot();
        assertThat(s.deserters()).hasSize(1);
        GameState loaded = SaveCodec.fromCanonicalJson(SaveCodec.toCanonicalJson(s)).state();
        assertThat(loaded.deserters()).isEqualTo(s.deserters());
        assertThat(loaded.members()).isEqualTo(s.members());
    }
}
