package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;

import java.io.InputStream;
import java.util.List;

/**
 * Shared helpers for the sim test suite: the real tables (loaded from the
 * repo-root {@code data/} directory via the test classpath — no copied
 * fixtures) and standard engines.
 *
 * <p>Two engine flavors on purpose (rules/03: expected values derive from
 * the design docs *and* the data table — same source of truth everywhere):
 * <ul>
 *   <li>{@link #newGame(long)} — role-only tables ({@code Buildings.none()}):
 *       free assignment, Phase-1 linear economy. The classic tick-economy
 *       math tests run here.</li>
 *   <li>{@link #townGame(long)} — the REAL founding flow with the real
 *       building table: gathering spot + builder's lean-to built by helpers.
 *       Building tests run here and in {@code BuildingSimTest}.</li>
 * </ul>
 */
final class TestSupport {

    /** Default seed used when no golden seed list applies. */
    static final long SEED = 20260211L;

    static Balance balance() {
        InputStream in = TestSupport.class.getResourceAsStream("/economy.json");
        if (in == null) {
            throw new IllegalStateException("data/economy.json not on test classpath "
                    + "(see build.gradle: sim test resources include ../data)");
        }
        return Balance.fromJson(in);
    }

    static Buildings buildings() {
        InputStream in = TestSupport.class.getResourceAsStream("/buildings.json");
        if (in == null) {
            throw new IllegalStateException("data/buildings.json not on test classpath "
                    + "(see build.gradle: sim test resources include ../data)");
        }
        return Buildings.fromJson(in, balance());
    }

    /** Role-only engine: unlimited assignment capacity (Phase-1 semantics). */
    static SimEngine newGame(long seed) {
        return SimEngine.newGame(balance(), Buildings.none(), seed);
    }

    /** Real tables, fresh founding (empty town, foundingSupplies stock). */
    static SimEngine freshTown(long seed) {
        return SimEngine.newGame(balance(), buildings(), seed);
    }

    /**
     * The standard founding flow with the REAL tables (docs/09 rev. 2): a
     * founding starts from zero stock, so the first buildings are BASIC —
     * free, built by helpers at half speed. Gathering spot and builder's
     * lean-to, 8 helpers each: 3,600 points ÷ (8 × ½ point/tick) = 900 ticks,
     * both finish on the same tick (creation order). Afterwards: gatherer and
     * builder capacity 2 each. {@code BuildingSimTest} re-derives 900 from
     * the table.
     */
    static final int FOUNDING_HELPERS = 8;
    static final int FOUNDING_TICKS = 900;
    static final String SPOT_ID = "gathering-spot-000001";
    static final String LEAN_TO_ID = "builders-lean-to-000002";

    static SimEngine townGame(long seed) {
        SimEngine engine = freshTown(seed);
        engine.execute(new Command.Build("gathering-spot"));
        engine.execute(new Command.Build("builders-lean-to"));
        engine.execute(new Command.AssignHelpers(SPOT_ID, FOUNDING_HELPERS));
        engine.execute(new Command.AssignHelpers(LEAN_TO_ID, FOUNDING_HELPERS));
        engine.tick(FOUNDING_TICKS);
        return engine;
    }

    /**
     * The standard determinism scenario the golden-seed tests replay: basic
     * buildings by helpers, the builder role, an in-place upgrade (gathering
     * spot → wood camp), a second basic site, a paid site cancelled mid-flow,
     * role shuffles — production, level-ups, caps, all through the command
     * boundary the H1 contract covers.
     */
    static final List<ScenarioStep> SCENARIO = List.of(
            new ScenarioStep(new Command.Build("gathering-spot"), 0),
            new ScenarioStep(new Command.Build("builders-lean-to"), 0),
            new ScenarioStep(new Command.AssignHelpers(SPOT_ID, FOUNDING_HELPERS), 0),
            new ScenarioStep(new Command.AssignHelpers(LEAN_TO_ID, FOUNDING_HELPERS), FOUNDING_TICKS),
            new ScenarioStep(new Command.AssignWorkers("gatherer", 2), 0),
            // 2 gatherers make 36 wood/min: 450 wood for the camp at 45 000 ticks
            new ScenarioStep(new Command.AssignWorkers("builder", 2), 46_000),
            new ScenarioStep(new Command.Upgrade(SPOT_ID), 0),
            // ceilDiv(4 500 points, 2 builders) = 2 250 ticks → wood camp
            new ScenarioStep(new Command.AssignBuilders(SPOT_ID, 2), 2_300),
            new ScenarioStep(new Command.AssignWorkers("gatherer", 2), 24_000),
            new ScenarioStep(new Command.Build("digging-spot"), 0),
            // 3 600 ÷ (4 helpers × ½) = 1 800 ticks
            new ScenarioStep(new Command.AssignHelpers("digging-spot-000003", 4), 1_800),
            new ScenarioStep(new Command.AssignWorkers("miner", 2), 6_000),
            new ScenarioStep(new Command.Build("spike-barricade"), 0),
            new ScenarioStep(new Command.AssignBuilders("spike-barricade-000004", 2), 200),
            new ScenarioStep(new Command.CancelSite("spike-barricade-000004"), 600),
            new ScenarioStep(new Command.UnassignWorkers("gatherer", 2), 600)
    );

    /** The people tables from data/ (docs/16). */
    static People people() {
        return People.fromJson(resource("/personnel.json"), resource("/classes.json"),
                resource("/names.json"), resource("/ranks.json"), balance(), buildings())
                .withRuns(resource("/runs.json"), resource("/enemies.json"), resource("/marks.json"));
    }

    private static java.io.InputStream resource(String name) {
        java.io.InputStream in = TestSupport.class.getResourceAsStream(name);
        if (in == null) {
            throw new IllegalStateException(name + " not on test classpath");
        }
        return in;
    }

    /** The real game (docs/16 step 2): the hero alone, digging the hero's
     *  burrow from tick 0. */
    static SimEngine foundedTown(long seed) {
        return SimEngine.newGame(balance(), buildings(), people(), seed);
    }

    static final String HERO = "m-000001";
    static final String HERO_HOME = "heros-burrow-000001";

    /**
     * Golden scenario with joining (docs/16 step 2), from {@link #foundedTown}:
     * the hero (Mason, so full speed: 3 600 ticks per basic building) digs
     * its home, then builds a gathering spot, burrows and a lean-to alone.
     * Wanderers come one at a time, town-wide (docs/24): 3 min ×
     * ((N + 20) / 20)². The first burrow frees at 10 800 → m-000002 at
     * 10 800 + 11 907 = 22 707; then (N = 2) 13 068 later → m-000003 at
     * 35 775.
     */
    static final List<ScenarioStep> PEOPLE_SCENARIO = List.of(
            new ScenarioStep(new Command.ChooseHeroClasses("mason", "woodcutter"), 3_600),
            new ScenarioStep(new Command.Build("gathering-spot"), 0),
            new ScenarioStep(new Command.AssignMemberToSite(HERO, "gathering-spot-000002"), 3_600),
            new ScenarioStep(new Command.Build("burrow"), 0),
            new ScenarioStep(new Command.AssignMemberToSite(HERO, "burrow-000003"), 3_600),
            new ScenarioStep(new Command.Build("burrow"), 0),
            new ScenarioStep(new Command.AssignMemberToSite(HERO, "burrow-000004"), 3_600),
            new ScenarioStep(new Command.Build("builders-lean-to"), 0),
            new ScenarioStep(new Command.AssignMemberToSite(HERO, "builders-lean-to-000005"), 3_600),
            new ScenarioStep(new Command.Build("burrow"), 0),
            new ScenarioStep(new Command.AssignMemberToSite(HERO, "burrow-000006"), 1_200 + 3_600),
            // tick 22 800: burrow-000006 done, m-000002 drawn at 22 707
            new ScenarioStep(new Command.AssignWorkers("gatherer", 1), 13_000),
            // tick 35 800: m-000003 drawn at 35 775
            new ScenarioStep(new Command.AssignMember("m-000003", "builder"), 600),
            new ScenarioStep(new Command.Build("rubble-wall"), 0),
            new ScenarioStep(new Command.AssignBuilders("rubble-wall-000007", 1), 0),
            new ScenarioStep(new Command.AssignMemberToSite(HERO, "rubble-wall-000007"), 1_000)
    );

    static SimEngine runPeopleScenario(long seed) {
        SimEngine engine = foundedTown(seed);
        for (ScenarioStep step : PEOPLE_SCENARIO) {
            engine.execute(step.command());
            engine.tick(step.ticks());
        }
        return engine;
    }

    record ScenarioStep(Command command, int ticks) {
    }

    private TestSupport() {
    }
}
