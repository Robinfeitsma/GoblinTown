package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/19 housing effects (user-approved 2026-12-12): rank demand, the
 *  housing factor, loyalty drift from housing, automatic moves. */
class HousingTest {

    private static final long HOUR = 3600L * Balance.TICKS_PER_SECOND;

    /** A goblin: rank, alignment, home ({@code null} = homeless) and
     *  renown (Q32.32). */
    private record Goblin(int rank, int alignment, String home, long renown) {
        Goblin(int rank, int alignment, String home) {
            this(rank, alignment, home, 0L);
        }
    }

    /**
     * A town at {@code tick}: the hero (idle) in its burrow, a gathering
     * spot, the given extra buildings, then the goblins (m-000002 …).
     */
    private static SimEngine town(long tick, List<Building> extra, Goblin... goblins) {
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Building> buildings = new ArrayList<>();
        buildings.add(new Building("heros-burrow-000001", "heros-burrow", true, 0));
        buildings.add(new Building("gathering-spot-000002", "gathering-spot", true, 0));
        buildings.addAll(extra);
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0).withHome("heros-burrow-000001"));
        long serial = 2;
        for (Goblin g : goblins) {
            members.add(Personnel.standIn(serial++, 0).withName("G" + serial).withClasses("woodcutter", null)
                    .withRank(g.rank()).withAlignment(Fixed.fromUnits(g.alignment())).withHome(g.home())
                    .withRenown(g.renown()));
        }
        GameState state = new GameState(tick, base.stockpile(), base.assignments(), base.roleXp(),
                base.roleLevel(), base.rngState(), List.of(), buildings, Map.of(), Map.of(), 100,
                members, serial, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static Building burrow(int n) {
        return new Building("burrow-" + String.format("%06d", n), "burrow", true, 0);
    }

    private static Building hovel(int n, List<Long> vacantSince) {
        return new Building("hovel-" + String.format("%06d", n), "hovel", true, 0, null, vacantSince);
    }

    private static Member member(SimEngine e, String id) {
        return e.snapshot().members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    private static Building building(SimEngine e, String id) {
        return e.snapshot().buildings().stream().filter(b -> b.id().equals(id)).findFirst().orElseThrow();
    }

    /** The hero's (Grunt) pull on a goblin per tick: 1/h × 100 % × 150 % kin. */
    private static long pull() {
        return Fixed.fromUnits(1) * 100 * 150 / (100L * 100L * HOUR);
    }

    private static long wellHoused() {
        return Fixed.fromUnits(50) / (100L * HOUR);
    }

    private static long lossPerTick() {
        return Fixed.fromUnits(1) / HOUR;
    }

    @Test
    void homesSatisfyRanksUpToTheirLimit() {
        Buildings table = TestSupport.buildings();
        assertThat(table.type("burrow").satisfies(3)).isTrue();
        assertThat(table.type("burrow").satisfies(4)).isFalse();
        assertThat(table.type("hovel").satisfies(6)).isTrue();
        assertThat(table.type("hovel").satisfies(7)).isFalse();
        assertThat(table.type("heros-burrow").satisfies(15)).isTrue();
    }

    @Test
    void belowDemandWorksAtNinetyPercentAndLosesLoyalty() {
        // a Blooded (rank 4: 125 % → 105 % output) in a burrow, a Grunt
        // beside it; both work, so no idle loss
        SimEngine e = town(0, List.of(burrow(3), burrow(4)),
                new Goblin(4, 50, "burrow-000003"), new Goblin(3, 50, "burrow-000004"));
        e.execute(new Command.AssignWorkers("gatherer", 2));
        e.tick((int) HOUR / 60); // one minute
        long wood = TestSupport.balance().role("gatherer").amountPerTickFixed();
        long perTick = wood * 105 * 90 / 10_000 + wood;
        assertThat(e.snapshot().stockpile().get("wood")).isEqualTo(perTick * (HOUR / 60));
        assertThat(member(e, "m-000002").alignment())
                .isEqualTo(Fixed.fromUnits(50) + (pull() - lossPerTick()) * (HOUR / 60));
        // the Grunt is housed at demand and not hungry: +0.5/h (docs/19, docs/20)
        assertThat(member(e, "m-000003").alignment())
                .isEqualTo(Fixed.fromUnits(50) + (pull() + wellHoused()) * (HOUR / 60));
    }

    @Test
    void homelessLoseLoyaltyExceptTheLowestRank() {
        // both arrive homeless and dig a burrow (a job: no idle loss); a dig
        // at helper speed takes 7 200 ticks, so 3 600 ticks stay homeless
        SimEngine e = town(0, List.of(), new Goblin(1, 50, null), new Goblin(2, 50, null));
        assertThat(member(e, "m-000002").digging()).isTrue();
        e.tick(3_600);
        assertThat(member(e, "m-000002").homeId()).isNull();
        assertThat(member(e, "m-000002").alignment()).isEqualTo(Fixed.fromUnits(50) + pull() * 3_600);
        assertThat(member(e, "m-000003").alignment())
                .isEqualTo(Fixed.fromUnits(50) + (pull() - lossPerTick()) * 3_600);
    }

    @Test
    void aPromotionPastTheDemandMovesIntoAFreeHovel() {
        long gain = TestSupport.people().workRenownPerTickFixed();
        long renown = Fixed.fromUnits(TestSupport.people().rank(4).renown()) - gain * 10;
        SimEngine e = town(0, List.of(burrow(3), hovel(4, null)),
                new Goblin(3, 50, "burrow-000003", renown));
        e.execute(new Command.AssignWorkers("gatherer", 1));
        e.tick(9);
        assertThat(member(e, "m-000002").homeId()).isEqualTo("burrow-000003");
        e.tick(1); // promoted to Blooded on tick 10: the burrow no longer suits it
        assertThat(member(e, "m-000002").rank()).isEqualTo(4);
        assertThat(member(e, "m-000002").homeId()).isEqualTo("hovel-000004");
        assertThat(building(e, "burrow-000003").vacantSince()).containsExactly(10L);
        assertThat(building(e, "hovel-000004").vacantSince()).containsExactly(0L);
    }

    @Test
    void moversTakeTheOldestFreeSlotAndNobodyElseMoves() {
        // at load: the Blooded moves to the hovel whose slot fell free first;
        // the Veteran fits no home and stays; the Grunt is at demand; the
        // hero never moves
        SimEngine e = town(1_000, List.of(burrow(3), burrow(4), burrow(5),
                        hovel(6, List.of(500L, 500L)), hovel(7, List.of(200L, 800L))),
                new Goblin(4, 50, "burrow-000003"), new Goblin(7, 50, "burrow-000004"),
                new Goblin(3, 50, "burrow-000005"));
        assertThat(member(e, "m-000002").homeId()).isEqualTo("hovel-000007");
        assertThat(building(e, "hovel-000007").vacantSince()).containsExactly(800L);
        assertThat(building(e, "burrow-000003").vacantSince()).containsExactly(1_000L);
        assertThat(member(e, "m-000003").homeId()).isEqualTo("burrow-000004");
        assertThat(member(e, "m-000004").homeId()).isEqualTo("burrow-000005");
        assertThat(member(e, TestSupport.HERO).homeId()).isEqualTo("heros-burrow-000001");
    }

    @Test
    void catchUpMatchesTickingThroughPromotionsAndMoves() {
        for (int run = 0; run < 2; run++) {
            SimEngine ticked = movingTown();
            SimEngine caught = movingTown();
            ticked.tick((int) (12 * HOUR));
            caught.catchUp((int) (12 * HOUR));
            assertThat(SaveCodec.stateHash(caught.snapshot()))
                    .isEqualTo(SaveCodec.stateHash(ticked.snapshot()));
            assertThat(caught.snapshot().events()).isEqualTo(ticked.snapshot().events());
            // both Grunts were promoted and moved; a wanderer took a burrow
            assertThat(member(ticked, "m-000002").homeId()).isEqualTo("hovel-000006");
            assertThat(member(ticked, "m-000003").homeId()).isEqualTo("hovel-000006");
            assertThat(ticked.snapshot().members()).hasSizeGreaterThan(4);
        }
    }

    /** Grunts promoted before the empty hovel draws wanderers (3 min):
     *  promotions, moves, wanderers and drift all happen in 12 hours. */
    private static SimEngine movingTown() {
        long gain = TestSupport.people().workRenownPerTickFixed();
        SimEngine e = town(0, List.of(burrow(3), burrow(4), burrow(5), hovel(6, null)),
                new Goblin(3, 30, "burrow-000003", Fixed.fromUnits(80) - gain * 1_000),
                new Goblin(3, 21, "burrow-000004", Fixed.fromUnits(80) - gain * 5_000),
                new Goblin(2, 40, "burrow-000005"));
        e.execute(new Command.AssignWorkers("gatherer", 2));
        return e;
    }
}
