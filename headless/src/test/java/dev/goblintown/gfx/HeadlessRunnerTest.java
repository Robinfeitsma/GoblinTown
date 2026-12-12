package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.GameState;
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

    /** The founding (docs/09 rev. 2): a gathering spot built by 8 helpers
     *  (3 600 points ÷ 4 per tick = 900 ticks), then 2 gatherers. */
    private static final String[] FOUNDING = {
            "--build", "gathering-spot",
            "--build-help", "gathering-spot-000001=8",
            "--ticks", "900",
            "--assign", "gatherer=2"};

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
        SimEngine engine = SimEngine.newGame(balance, buildings, seed);
        engine.execute(new Command.Build("gathering-spot"));
        engine.execute(new Command.AssignHelpers("gathering-spot-000001", 8));
        engine.tick(900);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        return engine;
    }

    @Test
    void cliMatchesTheEngineBitForBit() throws Exception {
        String cliOutput = run(founded(20260211, "--ticks", "6000"));
        assertThat(cliOutput).contains("tier    0");
        assertThat(cliOutput).contains("defence 0  residents 0");

        // the same world built directly through the engine API
        Balance balance = Balance.fromJson(table("/economy.json"));
        Buildings buildings = Buildings.fromJson(table("/buildings.json"), balance);
        SimEngine engine = foundedEngine(balance, buildings, 20260211);
        engine.tick(6000);

        assertThat(hashOf(cliOutput)).isEqualTo(SaveCodec.stateHash(engine.snapshot()));
    }

    @Test
    void cliCatchUpEqualsCliTickCountingIncludingConstruction() throws Exception {
        // the founding site completes inside a closed-form window on one side
        String live = run(founded(20260211, "--ticks", "6000"));
        String blended = run(withTables(
                "--seed", "20260211",
                "--build", "gathering-spot",
                "--build-help", "gathering-spot-000001=8",
                "--catch-up", "900",
                "--assign", "gatherer=2",
                "--catch-up", "6000"));

        assertThat(hashOf(blended)).as("CLI catch-up vs CLI tick-counting")
                .isEqualTo(hashOf(live));
    }

    @Test
    void cliUpgradesInPlaceWithBuilders() throws Exception {
        // lean-to for builder slots, 46 000 ticks of 2 gatherers (36/min →
        // 450 wood at 45 000), then the spot becomes a wood camp: 4 500
        // points ÷ 2 builders = 2 250 ticks
        String output = run(founded(7,
                "--build", "builders-lean-to",
                "--build-help", "builders-lean-to-000002=8",
                "--ticks", "900",
                "--assign", "builder=2",
                "--ticks", "45100",
                "--upgrade", "gathering-spot-000001",
                "--build-assign", "gathering-spot-000001=2",
                "--ticks", "2250",
                "--timeline"));
        assertThat(output).contains("BuildingUpgraded[tick=49150, buildingId=gathering-spot-000001,"
                + " fromType=gathering-spot, toType=wood-camp]");
        // helpers can't build a non-basic step; builders need the role
        runFailing(founded(7, "--build", "trench", "--build-help", "trench-000002=1"));
        runFailing(founded(7, "--build", "trench", "--build-assign", "trench-000002=1"));
    }

    @Test
    void cliAssignsNamedMembersIncludingTheHero() throws Exception {
        // founding: hero + 8 helpers (stood down); the 2 gatherers by count
        // are m-000002/3. The spot has 2 slots: free one by name, then put
        // the hero on it (docs/16)
        String output = run(founded(20260211,
                "--unassign-member", "m-000003",
                "--assign-member", "m-000001=gatherer",
                "--ticks", "60"));
        assertThat(output).contains("members 9  idle 7");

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
                "--cancel", "burrow-000001",
                "--timeline"));
        assertThat(output).contains("SiteCancelled");
        runFailing(founded(5, "--cancel", "gathering-spot-000001"));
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
        String output = run(founded(20260211, "--report", "--catch-up", "100000"));

        // the same span through the sim directly: counts come from the sim,
        // the wood figures from docs/08 rev. 2 (2 gatherers x 18 wood/min =
        // 36 wood/min → the 900-wood cap fills after 25 min = +00:25:00)
        Balance balance = Balance.fromJson(table("/economy.json"));
        Buildings buildings = Buildings.fromJson(table("/buildings.json"), balance);
        SimEngine engine = foundedEngine(balance, buildings, 20260211L);
        GameState before = engine.snapshot();
        engine.catchUp(100_000);
        ReturnReport report = ReturnReport.between(before, engine.snapshot(), balance, buildings);

        // 100 000 ticks = 1 666 s → "27m" (minutes floor)
        assertThat(output).contains("report  Away 27m · +900 wood · "
                + report.levelUps() + " level-ups · wood full since +00:25:00\n");
        List<String> rows = output.lines().filter(l -> l.startsWith("row     ")).toList();
        assertThat(rows).hasSize(report.events().size());
        assertThat(rows).contains("row     +00:25:00  wood storage full");
        // the report never changes the run itself: hash as without --report
        String plain = run(founded(20260211, "--catch-up", "100000"));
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
    }
}
