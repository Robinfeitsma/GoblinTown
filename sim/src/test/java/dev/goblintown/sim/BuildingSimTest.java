package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Buildings &amp; construction semantics (docs/09 rev. 2, approved) at the
 * simulation level — real tables via the test classpath (rules/03), synthetic
 * tables only where an edge case needs numbers the approved data can't hit
 * (cap re-segmentation across a completion boundary, tier derivation).
 *
 * <p>Expectations derive from the table at run time (progress costs, helper
 * speed, production rates), never from copied numbers.
 */
class BuildingSimTest {

    private static final Buildings TABLE = TestSupport.buildings();
    private static final Balance BALANCE = TestSupport.balance();

    /** Ticks for {@code helpers} helpers to finish a type from scratch. */
    private static long helperTicks(String type, int helpers) {
        return Fixed.ceilDiv(TABLE.type(type).progressCostFixed(),
                helpers * TABLE.helperProgressPerTickFixed());
    }

    /** Ticks for {@code builders} builders (one point each per tick). */
    private static long builderTicks(String type, int builders) {
        return Fixed.ceilDiv(TABLE.type(type).progressCostLong(), builders);
    }

    /** Ticks until {@code gatherers} gatherers have produced {@code units} wood. */
    private static int woodTicks(int gatherers, long units) {
        return (int) Fixed.ceilDiv(Fixed.fromUnits(units),
                gatherers * BALANCE.role("gatherer").amountPerTickFixed());
    }

    private static List<SimEvent> eventsOf(SimEngine engine, Class<? extends SimEvent> kind) {
        return engine.snapshot().events().stream().filter(kind::isInstance).map(e -> (SimEvent) e)
                .toList();
    }

    private static long wood(SimEngine engine) {
        return Fixed.unitsFloor(engine.snapshot().stockpile().get("wood"));
    }

    // ---------------------------------------------------------------
    // founding from zero: basic buildings, helpers (REAL tables)
    // ---------------------------------------------------------------

    @Test
    void foundingStartsEmptyAndHelpersBuildBasicsAtHalfSpeed() {
        assertThat(wood(TestSupport.freshTown(TestSupport.SEED)))
                .as("docs/09 rev. 2 OQ-6: every founding starts from zero").isZero();
        assertThat(helperTicks("gathering-spot", TestSupport.FOUNDING_HELPERS))
                .as("TestSupport.FOUNDING_TICKS derives from the table")
                .isEqualTo(TestSupport.FOUNDING_TICKS);
        assertThat(helperTicks("gathering-spot", 1))
                .as("a helper is half a builder").isEqualTo(2 * builderTicks("gathering-spot", 1));

        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        List<SimEvent> finished = eventsOf(engine, SimEvent.BuildingFinished.class);
        assertThat(finished).containsExactly(
                new SimEvent.BuildingFinished(TestSupport.FOUNDING_TICKS, TestSupport.SPOT_ID,
                        "gathering-spot"),
                new SimEvent.BuildingFinished(TestSupport.FOUNDING_TICKS, TestSupport.LEAN_TO_ID,
                        "builders-lean-to"));
        assertThat(wood(engine)).as("basic buildings are free").isZero();
        assertThat(engine.roleCapacity("gatherer")).isEqualTo(2);
        assertThat(engine.roleCapacity("builder")).isEqualTo(2);
        assertThat(engine.snapshot().helperAssignments()).as("helpers stand down").isEmpty();
        assertThat(engine.snapshot().buildings().get(0).progress())
                .isEqualTo(TABLE.type("gathering-spot").progressCostFixed());
    }

    @Test
    void onlyStepOneCanBeBuiltFresh() {
        SimEngine engine = TestSupport.freshTown(TestSupport.SEED);
        assertThatThrownBy(() -> engine.execute(new Command.Build("wood-camp")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("upgrade a lower step");
    }

    @Test
    void helpersMayOnlyBuildBasicBuildings() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.Build("trench")); // free, but builders only
        assertThatThrownBy(() -> engine.execute(new Command.AssignHelpers("trench-000003", 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not basic");
    }

    @Test
    void buildersComeFromTheBuilderRolePool() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.Build("trench"));
        assertThatThrownBy(() -> engine.execute(new Command.AssignBuilders("trench-000003", 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("only 0 idle builders");

        engine.execute(new Command.AssignWorkers("builder", 2)); // lean-to: 2 slots
        engine.execute(new Command.AssignBuilders("trench-000003", 2));
        assertThatThrownBy(() -> engine.execute(new Command.AssignBuilders("trench-000003", 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("only 0 idle builders");

        // leaving the role pulls builders off the newest site
        engine.execute(new Command.UnassignWorkers("builder", 1));
        assertThat(engine.snapshot().builderAssignments()).containsEntry("trench-000003", 1);

        engine.tick((int) builderTicks("trench", 1));
        assertThat(engine.defence()).isEqualTo(TABLE.type("trench").defenceValue());
        assertThat(engine.snapshot().roleXp().get("builder"))
                .as("builder XP at the gatherer's rate (OQ-9)").isPositive();
    }

    @Test
    void upgradeKeepsWorkingThenReplacesTheStep() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.execute(new Command.AssignWorkers("builder", 2));
        engine.tick(woodTicks(2, 450));
        long before = wood(engine);
        engine.execute(new Command.Upgrade(TestSupport.SPOT_ID));
        assertThat(wood(engine)).as("wood camp's cost upfront").isEqualTo(before - 450);
        assertThatThrownBy(() -> engine.execute(new Command.Upgrade(TestSupport.SPOT_ID)))
                .hasMessageContaining("already upgrading");
        assertThatThrownBy(() -> engine.execute(new Command.AssignHelpers(TestSupport.SPOT_ID, 1)))
                .as("the target step is not basic").hasMessageContaining("not basic");

        engine.execute(new Command.AssignBuilders(TestSupport.SPOT_ID, 2));
        long upgradeTicks = builderTicks("wood-camp", 2);
        engine.tick((int) upgradeTicks - 1);
        assertThat(engine.roleCapacity("gatherer")).as("still a gathering spot").isEqualTo(2);
        assertThat(wood(engine)).as("its gatherers keep working meanwhile").isGreaterThan(before - 450);
        engine.tick(1);

        assertThat(eventsOf(engine, SimEvent.BuildingUpgraded.class)).containsExactly(
                new SimEvent.BuildingUpgraded(engine.tick(), TestSupport.SPOT_ID,
                        "gathering-spot", "wood-camp"));
        Building camp = engine.snapshot().buildings().get(0);
        assertThat(camp.id()).isEqualTo(TestSupport.SPOT_ID);
        assertThat(camp.type()).isEqualTo("wood-camp");
        assertThat(camp.upgradeTo()).isNull();
        assertThat(engine.roleCapacity("gatherer")).isEqualTo(4);
        assertThat(engine.snapshot().builderAssignments()).isEmpty();
        // the lumber camp (step 3) waits for town tier 2 (docs/22)
        assertThatThrownBy(() -> engine.execute(new Command.Upgrade(TestSupport.SPOT_ID)))
                .hasMessageContaining("needs town tier 2");
    }

    @Test
    void cancellingAnUpgradeRefundsAndKeepsTheStep() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.tick(woodTicks(2, 450));
        long before = wood(engine);
        engine.execute(new Command.Upgrade(TestSupport.SPOT_ID));
        engine.execute(new Command.CancelSite(TestSupport.SPOT_ID));

        assertThat(wood(engine)).as("full refund (OQ-2)").isEqualTo(before);
        Building spot = engine.snapshot().buildings().get(0);
        assertThat(spot.type()).isEqualTo("gathering-spot");
        assertThat(spot.upgradeTo()).isNull();
        assertThat(engine.roleCapacity("gatherer")).isEqualTo(2);
        assertThatThrownBy(() -> engine.execute(new Command.CancelSite(TestSupport.SPOT_ID)))
                .hasMessageContaining("cannot cancel a completed building");
    }

    @Test
    void storageStepsReplaceEachOther() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.Build("woodpile"));
        engine.execute(new Command.AssignHelpers("woodpile-000003", TestSupport.FOUNDING_HELPERS));
        engine.tick(TestSupport.FOUNDING_TICKS);
        long base = BALANCE.resource("wood").capFixed();
        assertThat(engine.storageCapFixed("wood"))
                .isEqualTo(base + TABLE.type("woodpile").capacityBonusFixed("wood"));

        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.execute(new Command.AssignWorkers("builder", 2));
        engine.tick(woodTicks(2, 300));
        engine.execute(new Command.Upgrade("woodpile-000003"));
        engine.execute(new Command.AssignBuilders("woodpile-000003", 2));
        engine.tick((int) builderTicks("wood-shed", 2));
        assertThat(engine.storageCapFixed("wood"))
                .as("the shed replaces the pile's bonus, it doesn't add to it")
                .isEqualTo(base + TABLE.type("wood-shed").capacityBonusFixed("wood"));
    }

    @Test
    void residentsAndDefenceAreDerivedFromCompleteBuildings() {
        SimEngine engine = TestSupport.freshTown(TestSupport.SEED);
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.Build("rubble-wall"));
        engine.execute(new Command.Build("rubble-heap"));
        assertThat(engine.residents()).isZero();
        assertThat(engine.defence()).as("sites count nothing").isZero();
        for (String id : List.of("burrow-000001", "rubble-wall-000002", "rubble-heap-000003")) {
            engine.execute(new Command.AssignHelpers(id, TestSupport.FOUNDING_HELPERS));
        }
        engine.tick(TestSupport.FOUNDING_TICKS);
        assertThat(engine.residents()).isEqualTo(TABLE.type("burrow").residentCount());
        assertThat(engine.defence()).isEqualTo(TABLE.type("rubble-wall").defenceValue()
                + TABLE.type("rubble-heap").defenceValue());
    }

    @Test
    void paidSiteCostIsDeductedUpfrontAndRefundedInFullOnCancel() {
        SimEngine engine = TestSupport.townGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        engine.tick(woodTicks(2, 100));
        long before = wood(engine);
        engine.execute(new Command.Build("spike-barricade")); // 100 wood
        assertThat(wood(engine)).isEqualTo(before - 100);
        engine.execute(new Command.CancelSite("spike-barricade-000003"));
        assertThat(wood(engine)).isEqualTo(before);
        assertThat(engine.snapshot().buildings()).hasSize(2);
        assertThat(eventsOf(engine, SimEvent.SiteCancelled.class)).containsExactly(
                new SimEvent.SiteCancelled(engine.tick(), "spike-barricade-000003"));
    }

    @Test
    void unaffordableAndUnknownAreRejected() {
        SimEngine fresh = TestSupport.freshTown(TestSupport.SEED);
        assertThatThrownBy(() -> fresh.execute(new Command.Build("rough-gate")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("needs");
        assertThatThrownBy(() -> fresh.execute(new Command.Upgrade("burrow-000009")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no such building");
        assertThatThrownBy(() -> fresh.execute(new Command.AssignHelpers("burrow-000009", 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> fresh.execute(new Command.AssignWorkers("gatherer", 1)))
                .as("no workplace yet").hasMessageContaining("exceeds capacity 0");
    }

    @Test
    void sameTickConstructionEventsKeepCreationOrderInCatchUp() {
        // "gathering-spot-…" sorts before "builders-lean-to-…" as a string;
        // live play emits creation order — catch-up must match (H1)
        SimEngine live = TestSupport.freshTown(TestSupport.SEED);
        SimEngine offline = TestSupport.freshTown(TestSupport.SEED);
        for (SimEngine e : List.of(live, offline)) {
            e.execute(new Command.Build("woodpile"));
            e.execute(new Command.Build("builders-lean-to"));
            e.execute(new Command.AssignHelpers("woodpile-000001", 8));
            e.execute(new Command.AssignHelpers("builders-lean-to-000002", 8));
        }
        live.tick(1_000);
        offline.catchUp(1_000);
        assertThat(SaveCodec.stateHash(offline.snapshot()))
                .isEqualTo(SaveCodec.stateHash(live.snapshot()));
    }

    @Test
    void upgradeAndHelpersCatchUpBitExactly() {
        SimEngine live = TestSupport.townGame(TestSupport.SEED);
        SimEngine offline = TestSupport.townGame(TestSupport.SEED);
        for (SimEngine e : List.of(live, offline)) {
            e.execute(new Command.AssignWorkers("gatherer", 2));
            e.execute(new Command.AssignWorkers("builder", 2));
            e.execute(new Command.Build("burrow"));
            e.execute(new Command.AssignHelpers("burrow-000003", 3)); // odd: ½-point remainders
        }
        live.tick(46_000);
        offline.catchUp(46_000);
        for (SimEngine e : List.of(live, offline)) {
            e.execute(new Command.Upgrade(TestSupport.SPOT_ID));
            e.execute(new Command.AssignBuilders(TestSupport.SPOT_ID, 2));
        }
        live.tick(30_000);
        offline.catchUp(30_000);
        assertThat(SaveCodec.stateHash(offline.snapshot()))
                .isEqualTo(SaveCodec.stateHash(live.snapshot()));
        assertThat(eventsOf(live, SimEvent.BuildingUpgraded.class)).hasSize(1);
    }

    // ---------------------------------------------------------------
    // synthetic tables: edges the approved data can't hit
    // ---------------------------------------------------------------

    /** Balance: one resource ("food", cap 10), one role producing 1/tick
     *  exactly (unitsPerMinute 3600), no XP growth, founding supply 8. */
    private static Balance tinyBalance() {
        Balance.Raw raw = new Balance.Raw();
        raw.resources = List.of(new Balance.ResourceDef("food", 10L));
        raw.roles = List.of(new Balance.RoleDef(
                "forager", "food", 3600L, 0L, 100L, 0L));
        raw.foundingSupplies = Map.of("food", 8L);
        return Balance.of(raw);
    }

    /**
     * Two buildings: the hut (hosts forager, 1 slot, 1 point — completes on
     * tick 1 and unlocks work) and the bunker (nothing hosted, +10 food cap,
     * 10 points — completes on tick 2 with 5 builders, applying its bonus
     * from tick 3). Stock: 8 founding − 2 costs = 6.
     */
    private static Buildings hutAndBunker() {
        Buildings.Raw raw = new Buildings.Raw();
        raw.buildings = List.of(
                new Buildings.BuildingDef(
                        "hut", "forager", 1, List.of(new Buildings.CostEntry("food", 1L)),
                        1L, Boolean.TRUE, null, 0, Map.of(), null, null, null, null, null, null, null, null, null, null, null, null),
                new Buildings.BuildingDef(
                        "bunker", null, 0, List.of(new Buildings.CostEntry("food", 1L)),
                        10L, Boolean.TRUE, null, 0, Map.of("food", 10L), null, null, null, null, null, null, null, null, null, null, null, null));
        return Buildings.of(raw, tinyBalance());
    }

    private static void startSyntheticTown(SimEngine engine) {
        engine.execute(new Command.Build("hut"));
        engine.execute(new Command.Build("bunker"));
        assertThat(Fixed.unitsFloor(engine.snapshot().stockpile().get("food"))).isEqualTo(6);
        engine.execute(new Command.AssignBuilders("hut-000001", 1));
        engine.execute(new Command.AssignBuilders("bunker-000002", 5));
        engine.tick(1); // hut complete (tick 1), bunker at 5/10
        engine.execute(new Command.AssignWorkers("forager", 1)); // hut's slot
    }

    /**
     * The re-segmentation core (docs/09 + DR-0003): a capacity bonus lands at
     * a completion boundary INSIDE a catch-up window; the closed form must
     * split the window at the boundary and be bit-identical to live play.
     * Numbers: stock 7 after the hut tick (6 + 1 produced), cap 10 through
     * tick 2's bunker completion, cap 20 from tick 3 → the fill transition
     * must fire on tick 15 (stock 7 at tick 2, 7 + (t − 2) = 20 at t = 15),
     * never earlier. Both paths must agree bit for bit INCLUDING events.
     */
    @Test
    void capacityBonusReSegmentsClosedFormExactly() {
        Balance balance = tinyBalance();

        SimEngine live = new SimEngine(balance, hutAndBunker(),
                GameState.initial(balance, TestSupport.SEED));
        startSyntheticTown(live);
        live.tick(19);

        SimEngine offline = new SimEngine(balance, hutAndBunker(),
                GameState.initial(balance, TestSupport.SEED));
        startSyntheticTown(offline);
        offline.catchUp(19);

        assertThat(SaveCodec.stateHash(offline.snapshot()))
                .as("cap re-segmentation must be bit-exact in the closed form")
                .isEqualTo(SaveCodec.stateHash(live.snapshot()));

        List<SimEvent.StockpileFull> fills = live.snapshot().events().stream()
                .filter(SimEvent.StockpileFull.class::isInstance)
                .map(SimEvent.StockpileFull.class::cast)
                .toList();
        assertThat(fills).hasSize(1);
        assertThat(fills.get(0).tick()).isEqualTo(15);
        assertThat(Fixed.unitsFloor(live.snapshot().stockpile().get("food")))
                .isEqualTo(20); // the BONUS cap, not the 10 base cap
    }

    @Test
    void townTierIsDerivedFromCompletedGrantsTier() {
        Balance balance = tinyBalance();
        Buildings.Raw raw = new Buildings.Raw();
        raw.buildings = List.of(new Buildings.BuildingDef(
                "keep", "forager", 0, List.of(new Buildings.CostEntry("food", 1L)),
                1L, Boolean.TRUE, null, 1, Map.of(), null, null, null, null, null, null, null, null, null, null, null, null));
        Buildings buildings = Buildings.of(raw, balance);

        SimEngine live = new SimEngine(balance, buildings,
                GameState.initial(balance, TestSupport.SEED));
        live.execute(new Command.Build("keep"));
        assertThat(live.townTier()).isZero(); // in-progress, not granted yet
        live.execute(new Command.AssignBuilders("keep-000001", 1));
        live.tick(1);
        assertThat(live.townTier()).isEqualTo(1); // highest completed grant wins

        SimEngine offline = new SimEngine(balance, buildings,
                GameState.initial(balance, TestSupport.SEED));
        offline.execute(new Command.Build("keep"));
        offline.execute(new Command.AssignBuilders("keep-000001", 1));
        offline.catchUp(1);
        assertThat(SaveCodec.stateHash(offline.snapshot()))
                .isEqualTo(SaveCodec.stateHash(live.snapshot()));
        assertThat(offline.townTier()).isEqualTo(1);
    }
}
