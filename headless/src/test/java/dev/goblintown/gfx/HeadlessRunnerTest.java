package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.People;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.SaveCodec;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * CLI-level tests for the reproduction tool (rules/03 §10: "headless runs —
 * used to reproduce any reported state from its seed"). Verifies the CLI
 * produces the SAME hash the sim engine does directly — including the
 * buildings flow (build → staff → complete → staff roles) — and that
 * save→load→extend round-trips through the tool.
 */
class HeadlessRunnerTest {

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final HeadlessRunner runner = new HeadlessRunner();

    private Path balanceFile() throws URISyntaxException {
        return Path.of(Balance.class.getResource("/economy.json").toURI());
    }

    private Path buildingsFile() throws URISyntaxException {
        return Path.of(Buildings.class.getResource("/buildings.json").toURI());
    }

    private String[] withTables(String... args) throws Exception {
        String[] all = new String[args.length + 4];
        all[0] = "--balance";
        all[1] = balanceFile().toString();
        all[2] = "--buildings";
        all[3] = buildingsFile().toString();
        System.arraycopy(args, 0, all, 4, args.length);
        return all;
    }

    private String run(String... args) {
        buffer.reset();
        int exit = runner.run(args, new PrintStream(buffer));
        assertThat(exit).as("CLI run failed:\n%s", buffer).isEqualTo(0);
        return buffer.toString();
    }

    private String runFailing(String... args) {
        buffer.reset();
        int exit = runner.run(args, new PrintStream(buffer));
        assertThat(exit).as("CLI run should have failed:\n%s", buffer).isNotEqualTo(0);
        return buffer.toString();
    }

    private String hashOf(String output) {
        return output.lines().filter(l -> l.startsWith("hash    "))
                .map(l -> l.substring("hash    ".length())).findFirst().orElseThrow();
    }

    private static InputStream table(String name) {
        return Balance.class.getResourceAsStream(name);
    }

    /**
     * The founding (docs/16 step 2): the hero alone, a Mason (full speed,
     * 3 600 ticks per basic building), digs its home, then builds a
     * gathering spot and two burrows. Wanderers come one at a time
     * (docs/24: 3 min × ((N + 20) / 20)²): at 10 800 + 11 907 = 22 707 and
     * 13 068 later at 35 775. Both become gatherers at tick 35 800.
     */
    private static final String[] FOUNDING = {
            "--hero-classes", "mason,woodcutter",
            "--ticks", "3600",
            "--build", "gathering-spot",
            "--assign-site", "m-000001=gathering-spot-000002",
            "--ticks", "3600",
            "--build", "burrow",
            "--assign-site", "m-000001=burrow-000003",
            "--ticks", "3600",
            "--build", "burrow",
            "--assign-site", "m-000001=burrow-000004",
            "--ticks", "25000",
            "--assign", "gatherer=2"};

    private static final long FOUNDING_END = 35_800;

    private static People people(Balance balance, Buildings buildings) {
        return People.fromJson(table("/personnel.json"), table("/classes.json"), table("/names.json"), table("/ranks.json"),
                balance, buildings).withRuns(table("/runs.json"), table("/enemies.json"), table("/marks.json"));
    }

    private static String[] args(String[] head, String... tail) {
        String[] all = new String[head.length + tail.length];
        System.arraycopy(head, 0, all, 0, head.length);
        System.arraycopy(tail, 0, all, head.length, tail.length);
        return all;
    }

    private String[] founded(long seed, String... after) throws Exception {
        return withTables(args(args(new String[]{"--seed", Long.toString(seed)}, FOUNDING), after));
    }

    private static SimEngine foundedEngine(Balance balance, Buildings buildings, long seed) {
        SimEngine engine = SimEngine.newGame(balance, buildings, people(balance, buildings), seed);
        engine.execute(new Command.ChooseHeroClasses("mason", "woodcutter"));
        engine.tick(3600);
        engine.execute(new Command.Build("gathering-spot"));
        engine.execute(new Command.AssignMemberToSite("m-000001", "gathering-spot-000002"));
        engine.tick(3600);
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.AssignMemberToSite("m-000001", "burrow-000003"));
        engine.tick(3600);
        engine.execute(new Command.Build("burrow"));
        engine.execute(new Command.AssignMemberToSite("m-000001", "burrow-000004"));
        engine.tick(25000);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        return engine;
    }

    @Test
    void cliMatchesTheEngineBitForBit() throws Exception {
        String cliOutput = run(founded(20260211, "--ticks", "6000"));
        assertThat(cliOutput).contains("tier    0");
        assertThat(cliOutput).contains("defence 0  residents 3  morale 5  maintained 0"); // no builders;
        // morale 5: every member is fed (docs/20), nothing is maintained
        assertThat(cliOutput).contains("members 3  idle 1"); // the hero

        // the same world built directly through the engine API
        Balance balance = Balance.fromJson(table("/economy.json"));
        Buildings buildings = Buildings.fromJson(table("/buildings.json"), balance);
        SimEngine engine = foundedEngine(balance, buildings, 20260211);
        engine.tick(6000);

        assertThat(hashOf(cliOutput)).isEqualTo(SaveCodec.stateHash(engine.snapshot()));
    }

    @Test
    void cliCatchUpEqualsCliTickCountingIncludingConstruction() throws Exception {
        // the same founding with every wait in closed form: the hero's
        // burrow, three sites and two wanderer arrivals land inside catch-up
        // windows (docs/16: arrivals are catch-up events)
        String live = run(founded(20260211, "--ticks", "6000"));
        String[] blendedFounding = FOUNDING.clone();
        for (int i = 0; i < blendedFounding.length; i++) {
            if (blendedFounding[i].equals("--ticks")) {
                blendedFounding[i] = "--catch-up";
            }
        }
        String blended = run(withTables(args(args(new String[]{"--seed", "20260211"}, blendedFounding),
                "--catch-up", "6000")));
        assertThat(hashOf(blended)).as("CLI catch-up vs CLI tick-counting")
                .isEqualTo(hashOf(live));
    }

    @Test
    void cliUpgradesInPlaceWithTheHero() throws Exception {
        // seed 7 rolls two Wretch gatherers: 18 wood/min × 88 % each (docs/12
        // rank weight 20 %) → 450 wood after ~51 100 ticks; wait 60 000. The
        // Mason hero builds the wood camp alone: 4 500 points at 1 per tick
        String output = run(founded(7,
                "--ticks", "60000",
                "--upgrade", "gathering-spot-000002",
                "--assign-site", "m-000001=gathering-spot-000002",
                "--ticks", "4500",
                "--timeline"));
        long expected = FOUNDING_END + 60_000 + 4_500;
        assertThat(output).contains("BuildingUpgraded[tick=" + expected
                + ", buildingId=gathering-spot-000002, fromType=gathering-spot, toType=wood-camp]");
        // a gatherer can't build a non-basic site; builders need the role
        runFailing(founded(7, "--build", "trench", "--assign-site", "m-000002=trench-000005"));
        runFailing(founded(7, "--build", "trench", "--build-assign", "trench-000005=1"));
    }

    @Test
    void cliAssignsNamedMembersIncludingTheHero() throws Exception {
        // the spot has 2 slots, both taken: free one by name, then put the
        // hero on it (docs/16)
        String output = run(founded(20260211,
                "--unassign-member", "m-000003",
                "--assign-member", "m-000001=gatherer",
                "--ticks", "60"));
        assertThat(output).contains("members 3  idle 1");

        Balance balance = Balance.fromJson(table("/economy.json"));
        Buildings buildings = Buildings.fromJson(table("/buildings.json"), balance);
        SimEngine engine = foundedEngine(balance, buildings, 20260211);
        engine.execute(new Command.UnassignMember("m-000003"));
        engine.execute(new Command.AssignMember("m-000001", "gatherer"));
        engine.tick(60);
        assertThat(hashOf(output)).isEqualTo(SaveCodec.stateHash(engine.snapshot()));

        runFailing(founded(20260211, "--assign-member", "m-000001=gatherer")); // full
        runFailing(founded(20260211, "--assign-member", "m-000001"));
        runFailing(founded(20260211, "--unassign-member", "m-424242"));
        runFailing(founded(20260211, "--assign", "gatherer=1"));               // nobody idle
        runFailing(founded(20260211, "--hero-classes", "mason"));
        runFailing(founded(20260211, "--assign-site", "m-000001"));
    }

    @Test
    void cliRecruitNeedsTheHall() throws Exception {
        String output = runFailing(founded(20260211, "--recruit"));
        assertThat(output).contains("goblin hall");
    }

    @Test
    void cliSaveThenLoadRoundTrips(@TempDir Path tmp) throws Exception {
        Path savePath = tmp.resolve("save.gz");
        String first = run(founded(99, "--ticks", "5000", "--save", savePath.toString()));
        assertThat(Files.exists(savePath)).isTrue();

        // load the save and extend — must match an engine that never stopped
        String second = run(withTables("--load", savePath.toString(), "--ticks", "5000"));

        Balance balance = Balance.fromJson(table("/economy.json"));
        Buildings buildings = Buildings.fromJson(table("/buildings.json"), balance);
        SimEngine engine = foundedEngine(balance, buildings, 99);
        engine.tick(10_000);
        assertThat(hashOf(second)).isEqualTo(SaveCodec.stateHash(engine.snapshot()));
        assertThat(first).contains("saved   ");
    }

    @Test
    void cliEnforcesLaddersAndSlotsAndKnownTypes() throws Exception {
        // ladders: step 2 is reached by upgrading, never built fresh
        runFailing(withTables("--seed", "5", "--build", "stone-quarry"));
        // unknown building type
        runFailing(withTables("--seed", "5", "--build", "opc"));
        // slots gate: the spot exists but is not complete → capacity 0
        runFailing(withTables("--seed", "5", "--build", "gathering-spot",
                "--assign", "gatherer=1"));
        // unknown role
        runFailing(withTables("--seed", "5", "--assign", "wizard=1"));
    }

    @Test
    void cliCancelRefundsAndRejectsCompletedCancellations() throws Exception {
        String output = run(withTables(
                "--seed", "5",
                "--build", "burrow",
                "--ticks", "100",
                "--cancel", "burrow-000002",
                "--timeline"));
        assertThat(output).contains("SiteCancelled");
        runFailing(founded(5, "--cancel", "gathering-spot-000002"));
        // nor the site a homeless member digs (docs/09 OQ-10)
        runFailing(withTables("--seed", "5", "--cancel", "heros-burrow-000001"));
    }

    @Test
    void cliRejectsBadArgsAndUnknownFiles(@TempDir Path tmp) {
        // exit 1 = bad arguments / unparseable data; exit 2 = filesystem I/O
        assertThat(runner.run(new String[]{"--bogus"}, new PrintStream(buffer))).isEqualTo(1);
        assertThat(runner.run(new String[]{"--balance", "/nope.json"},
                new PrintStream(buffer))).isEqualTo(2);
        assertThat(runner.run(new String[]{"--balance", tmp.toString(), "--ticks", "1"},
                new PrintStream(buffer))).isEqualTo(1); // unreadable table = parse failure
        assertThat(runner.run(new String[]{"--load", "/nope.gz"},
                new PrintStream(buffer))).isEqualTo(2);
    }

    // ---- docs/11 return report: --report -----------------------------

    @Test
    void reportPrintsHeadlineAndEveryTimelineRow() throws Exception {
        String output = run(founded(99, "--report", "--catch-up", "100000"));

        // seed 99 rolls a Woodcutter and a Shieldbearer: both gatherers make
        // wood (a class only changes its own calling's output, docs/14)
        // the same span through the sim directly: counts come from the sim,
        // the wood figures from docs/08 rev. 2, docs/12 and docs/19 (the
        // Marked lives in a burrow, below its rank demand: 18 wood/min ×
        // 110 % × 90 % + 18 = 35.82 wood/min → the 900-wood cap fills at
        // tick offset 90 453 = +00:25:07)
        Balance balance = Balance.fromJson(table("/economy.json"));
        Buildings buildings = Buildings.fromJson(table("/buildings.json"), balance);
        SimEngine engine = foundedEngine(balance, buildings, 99L);
        GameState before = engine.snapshot();
        assertThat(before.members()).extracting(m -> m.classId())
                .containsExactly("mason", "woodcutter", "shieldbearer");
        // a Marked (150 % → 110 %, × 90 % below demand) and a Grunt (100 %)
        assertThat(before.members()).extracting(m -> m.rank()).containsExactly(3, 5, 3);
        engine.catchUp(100_000);
        ReturnReport report = ReturnReport.between(before, engine.snapshot(), balance, buildings);

        // 100 000 ticks = 1 666 s → "27m" (minutes floor)
        assertThat(output).contains("report  Away 27m · +900 wood · "
                + report.levelUps() + " level-ups · wood full since +00:25:07\n");
        List<String> rows = output.lines().filter(l -> l.startsWith("row     ")).toList();
        assertThat(rows).hasSize(report.events().size());
        assertThat(rows).contains("row     +00:25:07  wood storage full");
        // the report never changes the run itself: hash as without --report
        String plain = run(founded(99, "--catch-up", "100000"));
        assertThat(hashOf(output)).isEqualTo(hashOf(plain));
    }

    @Test
    void reportOverAnEmptySpanSaysNothingHappened() throws Exception {
        String output = run(withTables("--seed", "1", "--report"));
        assertThat(output).contains("report  Away 0m\n");
        assertThat(output).contains("row     " + ReportText.EMPTY_TIMELINE);
    }

    @Test
    void reportMayBeGivenOnlyOnce() throws Exception {
        String output = runFailing(withTables("--report", "--ticks", "1", "--report"));
        assertThat(output).contains("--report may be given once");
    }

    @Test
    void reportTextFollowsDocs11() {
        assertThat(ReportText.away(0)).isEqualTo("0m");
        assertThat(ReportText.away((8L * 3600 + 12 * 60 + 59) * 60)).isEqualTo("8h 12m");
        assertThat(ReportText.relative((3L * 3600 + 5 * 60 + 9) * 60 + 59)).isEqualTo("+03:05:09");
        assertThat(ReportText.rowText(new SimEvent.BuildingFinished(1, "wood-camp-000001", "wood-camp")))
                .isEqualTo("wood-camp finished (wood-camp-000001)");
        assertThat(ReportText.rowText(new SimEvent.BuildingUpgraded(1, "burrow-000001", "burrow", "hovel")))
                .isEqualTo("burrow upgraded to hovel (burrow-000001)");
        assertThat(ReportText.rowText(new SimEvent.RoleLevelUp(1, "gatherer", 3)))
                .isEqualTo("gatherer reached level 3");
        assertThat(ReportText.rowText(new SimEvent.StockpileFull(1, "wood")))
                .isEqualTo("wood storage full");
        assertThat(ReportText.rowText(new SimEvent.SiteCancelled(1, "food-larder-000001")))
                .isEqualTo("construction cancelled (food-larder-000001)");
        assertThat(ReportText.rowText(new SimEvent.MemberJoined(1, "m-000002", "Snikkit", SimEvent.ROUTE_HOME)))
                .isEqualTo("Snikkit joined (drawn by a free home)");
        assertThat(ReportText.rowText(new SimEvent.MemberJoined(1, "m-000003", "Nagg", SimEvent.ROUTE_HALL)))
                .isEqualTo("Nagg joined (recruited at the hall)");
        // docs/23: species named for orcs and trolls; deserters take their warband
        assertThat(ReportText.rowText(new SimEvent.MemberJoined(1, "m-000004", "Urzul", SimEvent.ROUTE_HALL, "orc")))
                .isEqualTo("Urzul the orc joined (recruited at the hall)");
        assertThat(ReportText.rowText(new SimEvent.MemberDeserted(1, "m-000005", "Snikkit", 3)))
                .isEqualTo("Snikkit deserted with 3 of its warband");
        // docs/24: arrivals at the member cap
        assertThat(ReportText.rowText(new SimEvent.HordeJoined(1, "goblin", SimEvent.ROUTE_HOME)))
                .isEqualTo("a wandering goblin joined the horde (the town is full)");
        assertThat(ReportText.rowText(new SimEvent.HordeJoined(1, "orc", SimEvent.ROUTE_HALL)))
                .isEqualTo("a recruited orc joined the horde (the town is full)");
    }
}
