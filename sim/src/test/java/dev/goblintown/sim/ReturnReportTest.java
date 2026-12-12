package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * docs/11-return-report.md §Report model + §Test obligations: the report is
 * a pure derivation of two states, identical for live play and catch-up,
 * with expected values derived from the real {@code data/*.json} tables.
 */
class ReturnReportTest {

    static List<Long> goldenSeeds() throws IOException {
        return DeterminismSmokeTest.goldenSeeds();
    }

    /** 2 gatherers on the founding's gathering spot: wood fills (900 at
     *  36/min = 90 000 ticks, docs/08 rev. 2), levels accrue. */
    private static final int GATHERERS = 2;

    private static SimEngine staffedTown(long seed) {
        SimEngine engine = TestSupport.townGame(seed);
        engine.execute(new Command.AssignWorkers("gatherer", GATHERERS));
        return engine;
    }

    @ParameterizedTest
    @MethodSource("goldenSeeds")
    void reportFromCatchUpEqualsReportFromLivePlay(long seed) {
        int absence = 120_000;
        SimEngine live = staffedTown(seed);
        SimEngine offline = staffedTown(seed);
        GameState before = live.snapshot();

        live.tick(absence);
        offline.catchUp(absence);

        ReturnReport fromLive = report(before, live.snapshot());
        ReturnReport fromCatchUp = report(before, offline.snapshot());
        assertThat(fromCatchUp).isEqualTo(fromLive);
        // the scenario must actually exercise the report's moving parts
        assertThat(fromLive.levelUps()).isPositive();
        assertThat(fromLive.storageFull()).containsKey("wood");
    }

    @Test
    void figuresDeriveFromTheRealTables() {
        Balance balance = TestSupport.balance();
        SimEngine engine = staffedTown(TestSupport.SEED);
        GameState before = engine.snapshot();
        // a founding starts from zero and basic buildings are free (docs/09 rev. 2)
        assertThat(before.stockpile().get("wood")).isZero();

        int absence = 100_000; // wood fills at 90 000 ticks
        engine.tick(absence);
        GameState after = engine.snapshot();
        ReturnReport report = report(before, after);

        long cap = balance.resource("wood").capFixed();
        long gain = GATHERERS * balance.role("gatherer").amountPerTickFixed();
        long expectedFillTick = before.tick() + Fixed.ceilDiv(cap, gain);

        assertThat(report.elapsedTicks()).isEqualTo(absence);
        assertThat(report.stockpileDelta()).containsExactly(
                Map.entry("food", 0L),
                Map.entry("wood", balance.resource("wood").capacity()),
                Map.entry("stone", 0L));
        assertThat(report.storageFull()).containsExactly(
                Map.entry("wood", new ReturnReport.FullSince.AtTick(expectedFillTick)));
        assertThat(report.levelUps()).isEqualTo(
                after.roleLevel().get("gatherer") - before.roleLevel().get("gatherer"));
        assertThat(report.buildingsFinished()).isZero();
        assertThat(report.tierBefore()).isZero();
        assertThat(report.tierReached()).isFalse();
        assertThat(report.events()).isEqualTo(
                after.events().subList(before.events().size(), after.events().size()));
    }

    @Test
    void resourceFullBeforeTheAbsenceIsFullTheWholeAbsence() {
        SimEngine engine = staffedTown(TestSupport.SEED);
        engine.tick(95_000); // wood is at cap from here on (fills at 90 000)
        GameState before = engine.snapshot();
        engine.tick(5_000);

        ReturnReport report = report(before, engine.snapshot());
        assertThat(report.stockpileDelta().get("wood")).isZero();
        assertThat(report.storageFull()).containsExactly(
                Map.entry("wood", new ReturnReport.FullSince.WholeAbsence()));
    }

    @Test
    void emptySpanReportsNothing() {
        GameState state = staffedTown(TestSupport.SEED).snapshot();
        ReturnReport report = report(state, state);

        assertThat(report.elapsedTicks()).isZero();
        assertThat(report.events()).isEmpty();
        assertThat(report.stockpileDelta().values()).containsOnly(0L);
        assertThat(report.buildingsFinished()).isZero();
        assertThat(report.levelUps()).isZero();
        assertThat(report.storageFull()).isEmpty();
    }

    @Test
    void finishedHallRaisesTheDerivedTier() {
        // stock the founded town directly so the hall is affordable (wood
        // 450 + stone 300 per buildings.json) without replaying the economy
        Balance balance = TestSupport.balance();
        Buildings table = TestSupport.buildings();
        GameState town = TestSupport.townGame(TestSupport.SEED).snapshot();
        Map<String, Long> stock = new LinkedHashMap<>(town.stockpile());
        stock.put("wood", balance.resource("wood").capFixed());
        stock.put("stone", balance.resource("stone").capFixed());
        GameState stocked = new GameState(town.tick(), stock, town.assignments(),
                town.roleXp(), town.roleLevel(), town.rngState(), town.events(),
                town.buildings(), town.builderAssignments(), town.helperAssignments(),
                town.nextBuildingSerial());

        SimEngine engine = new SimEngine(balance, table, stocked);
        engine.execute(new Command.AssignWorkers("builder", 2));
        // docs/09: the hall ladder starts at the hero's burrow (stage 0); the
        // goblin hall is its upgrade
        engine.execute(new Command.Build("heros-burrow"));
        engine.execute(new Command.AssignBuilders("heros-burrow-000003", 2));
        engine.tick((int) Fixed.ceilDiv(table.type("heros-burrow").progressCostLong(), 2));
        engine.execute(new Command.Upgrade("heros-burrow-000003"));
        engine.execute(new Command.AssignBuilders("heros-burrow-000003", 2));
        GameState before = engine.snapshot();
        engine.tick((int) Fixed.ceilDiv(table.type("goblin-hall").progressCostLong(), 2));

        ReturnReport report = report(before, engine.snapshot());
        assertThat(report.buildingsUpgraded()).isEqualTo(1);
        assertThat(report.tierBefore()).isZero();
        assertThat(report.tierAfter()).isEqualTo(table.type("goblin-hall").grantsTier());
        assertThat(report.tierReached()).isTrue();
    }

    @Test
    void upgradesAreCountedApartFromNewBuildings() {
        SimEngine engine = staffedTown(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("builder", 2));
        engine.tick(46_000); // 450 wood for the wood camp
        engine.execute(new Command.Upgrade(TestSupport.SPOT_ID));
        engine.execute(new Command.AssignBuilders(TestSupport.SPOT_ID, 2));
        GameState before = engine.snapshot();
        engine.tick((int) Fixed.ceilDiv(
                TestSupport.buildings().type("wood-camp").progressCostLong(), 2));

        ReturnReport report = report(before, engine.snapshot());
        assertThat(report.buildingsUpgraded()).isEqualTo(1);
        assertThat(report.buildingsFinished()).isZero();
    }

    @Test
    void commandTimeEventsAtTheStartTickBelongToTheSpan() {
        // slicing is by history position, not by tick: a cancel issued right
        // after `before` (same tick) is part of the reported span
        SimEngine engine = TestSupport.freshTown(TestSupport.SEED);
        GameState before = engine.snapshot();
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.CancelSite("burrow-000001"));

        ReturnReport report = report(before, engine.snapshot());
        assertThat(report.elapsedTicks()).isZero();
        assertThat(report.events()).containsExactly(
                new SimEvent.SiteCancelled(before.tick(), "burrow-000001"));
    }

    @Test
    void unrelatedStatesAreRejected() {
        SimEngine engine = staffedTown(TestSupport.SEED);
        GameState early = engine.snapshot();
        engine.tick(100_000); // includes the wood fill at 90 000
        GameState late = engine.snapshot();

        assertThatThrownBy(() -> report(late, early))
                .isInstanceOf(IllegalArgumentException.class);

        // same tick count, different history (other staffing → other events)
        SimEngine other = TestSupport.townGame(TestSupport.SEED);
        other.execute(new Command.AssignWorkers("gatherer", 1));
        other.tick(100_000); // 1 gatherer: same level-ups, no fill event
        assertThatThrownBy(() -> report(late, other.snapshot()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ReturnReport report(GameState before, GameState after) {
        return ReturnReport.between(before, after, TestSupport.balance(), TestSupport.buildings());
    }
}
