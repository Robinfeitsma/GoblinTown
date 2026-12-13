package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Fixed;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.Member;
import dev.goblintown.sim.People;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.SaveCodec;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * CLI for the headless simulator (H7): the tool that reproduces any reported
 * state from its seed + command list (rules/03 §10). Talks to {@code :sim}
 * directly, never through core (DR-0001).
 *
 * <pre>
 * Usage:
 *   --balance <file>        balance table (default: data/economy.json)
 *   --buildings <file>      building table (default: data/buildings.json);
 *                           the people tables personnel.json, classes.json
 *                           and names.json are read from the same folder
 *   --seed <long>           rng seed for a fresh game (default 0)
 *   --load <file>           start from a gzipped save instead of a fresh game
 *   --build <type>          start a construction site (repeatable, ordered)
 *   --build-assign <id=count>   put idle builder-role workers on a site or
 *                               upgrade (repeatable, ordered)
 *   --build-unassign <id=count> pull builders off a site (repeatable, ordered)
 *   --build-help <id=count>     put helpers (non-builders, reduced speed) on
 *                               a BASIC site (repeatable, ordered)
 *   --build-unhelp <id=count>   pull helpers off a site
 *   --upgrade <buildingId>  start upgrading a complete building to the next
 *                           step of its ladder (cost deducted upfront)
 *   --cancel <buildingId>   cancel a site or an upgrade, full refund
 *   --assign <role=count>   assign workers (repeatable; runs in arg order,
 *                           interleaved with --ticks/--catch-up!)
 *   --assign-member <memberId=role>  put one named member on a role
 *                           (docs/16; the hero is m-000001)
 *   --unassign-member <memberId>     take one named member off its job
 *   --hero-classes <main,second>     choose the hero's two classes (once)
 *   --assign-site <memberId=buildingId>  put one named member on a site
 *   --recruit               recruit one goblin at the hall (food, docs/16)
 *   --recruit-species s     recruit an orc or troll at the hall (needs its home, docs/23)
 *   --buy-boon id           buy the next level of a boon with the hoard (docs/25)
 *   --migrate               give up the town, re-found in the same stratum (docs/25 step B)
 *   --launch-run spec       depth=1,squad=m-000002+m-000003,fodder=0,retreat=30,min=0 (docs/26);
 *                           --ticks also moves the run (live play), --catch-up does not
 *   --run-to-end            skip the run to its end (docs/26)
 *   --hunt id / --unhunt id a gatherer hunts food at half rate, or stops (docs/20)
 *   --retrain id            retrain a long-time hunter as a Forager (docs/20)
 *   --ticks <n>             advance n ticks one-by-one
 *   --catch-up <n>          advance n ticks in closed form (H2)
 *   --save <file>           write the resulting state as a gzipped save
 *   --timeline              print the full event timeline
 *   --report                return-report marker (docs/11): snapshot the
 *                           state HERE (argument order); after the last
 *                           step print the report from here to the end
 *
 * Prints the state hash last — two runs are reproducible iff their hashes
 * match (H1). Exit code 0 on success.
 * </pre>
 */
final class HeadlessRunner {

    int run(String[] args, PrintStream out) {
        try {
            Path balancePath = Path.of("data/economy.json");
            Path buildingsPath = Path.of("data/buildings.json");
            Path loadPath = null;
            Path savePath = null;
            long seed = 0;
            boolean timeline = false;
            // steps run in ARGUMENT ORDER: commands and tick/catch-up batches
            // interleave exactly the way the user wrote them (the foundation
            // flow is sequential: build → staff → wait → staff roles → wait)
            List<Object> steps = new ArrayList<>(); // Command | TickBatch | ReportMark

            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--balance" -> balancePath = Path.of(next(args, ++i, arg));
                    case "--buildings" -> buildingsPath = Path.of(next(args, ++i, arg));
                    case "--seed" -> seed = Long.parseLong(next(args, ++i, arg));
                    case "--load" -> loadPath = Path.of(next(args, ++i, arg));
                    case "--build" -> steps.add(new Command.Build(next(args, ++i, arg)));
                    case "--cancel" -> steps.add(new Command.CancelSite(next(args, ++i, arg)));
                    case "--build-assign" -> {
                        Arg2 parts = idParts(next(args, ++i, arg));
                        steps.add(new Command.AssignBuilders(parts.id(), parts.count()));
                    }
                    case "--build-unassign" -> {
                        Arg2 parts = idParts(next(args, ++i, arg));
                        steps.add(new Command.UnassignBuilders(parts.id(), parts.count()));
                    }
                    case "--build-help" -> {
                        Arg2 parts = idParts(next(args, ++i, arg));
                        steps.add(new Command.AssignHelpers(parts.id(), parts.count()));
                    }
                    case "--build-unhelp" -> {
                        Arg2 parts = idParts(next(args, ++i, arg));
                        steps.add(new Command.UnassignHelpers(parts.id(), parts.count()));
                    }
                    case "--upgrade" -> steps.add(new Command.Upgrade(next(args, ++i, arg)));
                    case "--assign" -> {
                        Arg2 parts = roleCount(next(args, ++i, arg), "--assign");
                        steps.add(new Command.AssignWorkers(parts.id(), parts.count()));
                    }
                    case "--unassign" -> {
                        Arg2 parts = roleCount(next(args, ++i, arg), "--unassign");
                        steps.add(new Command.UnassignWorkers(parts.id(), parts.count()));
                    }
                    case "--assign-member" -> {
                        String value = next(args, ++i, arg);
                        int eq = value.indexOf('=');
                        if (eq <= 0 || eq == value.length() - 1) {
                            throw new IllegalArgumentException(
                                    "--assign-member expects memberId=role, got: " + value);
                        }
                        steps.add(new Command.AssignMember(value.substring(0, eq), value.substring(eq + 1)));
                    }
                    case "--unassign-member" -> steps.add(new Command.UnassignMember(next(args, ++i, arg)));
                    case "--hero-classes" -> {
                        String[] parts = next(args, ++i, arg).split(",", -1);
                        if (parts.length != 2) {
                            throw new IllegalArgumentException("--hero-classes expects main,second");
                        }
                        steps.add(new Command.ChooseHeroClasses(parts[0], parts[1]));
                    }
                    case "--assign-site" -> {
                        String value = next(args, ++i, arg);
                        int eq = value.indexOf('=');
                        if (eq <= 0 || eq == value.length() - 1) {
                            throw new IllegalArgumentException(
                                    "--assign-site expects memberId=buildingId, got: " + value);
                        }
                        steps.add(new Command.AssignMemberToSite(value.substring(0, eq), value.substring(eq + 1)));
                    }
                    case "--recruit" -> steps.add(new Command.Recruit());
                    case "--recruit-species" -> steps.add(new Command.Recruit(next(args, ++i, arg))); // docs/23
                    case "--launch-run" -> steps.add(launchRun(next(args, ++i, arg))); // docs/26
                    case "--run-to-end" -> steps.add(RunToEnd.INSTANCE); // docs/26
                    case "--migrate" -> steps.add(new Command.Migrate()); // docs/25 step B
                    case "--buy-boon" -> steps.add(new Command.BuyBoon(next(args, ++i, arg))); // docs/25
                    case "--hunt" -> steps.add(new Command.Hunt(next(args, ++i, arg), true));
                    case "--unhunt" -> steps.add(new Command.Hunt(next(args, ++i, arg), false));
                    case "--retrain" -> steps.add(new Command.Retrain(next(args, ++i, arg)));
                    case "--ticks" -> steps.add(new TickBatch(Integer.parseInt(next(args, ++i, arg)), false));
                    case "--catch-up" -> steps.add(new TickBatch(Integer.parseInt(next(args, ++i, arg)), true));
                    case "--save" -> savePath = Path.of(next(args, ++i, arg));
                    case "--timeline" -> timeline = true;
                    case "--report" -> {
                        if (steps.contains(ReportMark.INSTANCE)) {
                            throw new IllegalArgumentException("--report may be given once");
                        }
                        steps.add(ReportMark.INSTANCE);
                    }
                    default -> throw new IllegalArgumentException("unknown option: " + arg);
                }
            }

            boolean loadHasCommands = steps.stream().anyMatch(s -> s instanceof Command);
            if (loadPath != null && (seed != 0 || loadHasCommands)) {
                throw new IllegalArgumentException("--load is a complete starting state; "
                        + "--seed/--assign/--build/--cancel would make it ambiguous "
                        + "(--ticks/--catch-up may follow a load)");
            }

            Balance balance = Balance.fromJson(Files.newInputStream(balancePath));
            dev.goblintown.sim.Buildings buildings =
                    dev.goblintown.sim.Buildings.fromJson(
                            Files.newInputStream(buildingsPath), balance);
            People people = People.fromJson(
                    Files.newInputStream(buildingsPath.resolveSibling("personnel.json")),
                    Files.newInputStream(buildingsPath.resolveSibling("classes.json")),
                    Files.newInputStream(buildingsPath.resolveSibling("names.json")),
                    Files.newInputStream(buildingsPath.resolveSibling("ranks.json")),
                    balance, buildings).withRuns(
                    Files.newInputStream(buildingsPath.resolveSibling("runs.json")),
                    Files.newInputStream(buildingsPath.resolveSibling("enemies.json")),
                    Files.newInputStream(buildingsPath.resolveSibling("marks.json")));
            SimEngine engine;
            if (loadPath != null) {
                engine = new SimEngine(balance, buildings, people,
                        SaveCodec.load(Files.readAllBytes(loadPath), balance).state());
                out.println("loaded " + loadPath);
            } else {
                engine = SimEngine.newGame(balance, buildings, people, seed);
            }
            long startTick = engine.tick();
            GameState reportStart = null;
            for (Object step : steps) {
                if (step instanceof Command command) {
                    engine.execute(command);
                } else if (step == RunToEnd.INSTANCE) {
                    engine.finishRunNow();
                } else if (step == ReportMark.INSTANCE) {
                    reportStart = engine.snapshot();
                } else {
                    TickBatch batch = (TickBatch) step;
                    if (batch.ticks() <= 0) {
                        continue;
                    }
                    long t0 = System.nanoTime();
                    if (batch.catchUp()) {
                        engine.catchUp(batch.ticks());
                        out.printf("catch-up %d ticks (%.1f ms)%n",
                                batch.ticks(), (System.nanoTime() - t0) / 1e6);
                    } else {
                        engine.tick(batch.ticks());
                        engine.advanceRun(batch.ticks()); // live play moves the run (docs/26 §8)
                        out.printf("ticks    %d (per-tick, %.1f ms)%n",
                                batch.ticks(), (System.nanoTime() - t0) / 1e6);
                    }
                }
            }

            GameState end = engine.snapshot();
            if (timeline) {
                for (dev.goblintown.sim.event.SimEvent event : end.events()) {
                    out.println("event   " + event);
                }
            }
            if (reportStart != null) {
                ReturnReport report = ReturnReport.between(reportStart, end, balance, buildings);
                for (String line : ReportText.lines(report, reportStart.tick())) {
                    out.println(line);
                }
            }
            if (savePath != null) {
                Files.write(savePath, SaveCodec.toGzipBytes(end));
                out.println("saved   " + savePath + " (" + Files.size(savePath) + " bytes gzipped)");
            }

            StringBuilder stock = new StringBuilder("stock   {");
            boolean first = true;
            for (var entry : end.stockpile().entrySet()) {
                if (!first) {
                    stock.append(", ");
                }
                first = false;
                stock.append(entry.getKey()).append("=").append(FixedUnits.of(entry.getValue()));
            }
            out.println(stock.append("}"));
            out.println("tier    " + engine.townTier());
            out.println("defence " + engine.defence() + "  residents " + engine.residents()
                    + "  morale " + engine.morale() + "  maintained " + engine.maintainedBuildings().size()
                    + "  hungry " + engine.hungryCount());
            long idle = end.members().stream().filter(Member::idle).count();
            out.println("members " + end.members().size() + "  idle " + idle);
            if (!end.horde().isEmpty() || end.hoard() != 0 || !end.boons().isEmpty()) { // docs/24, docs/25
                out.println("horde   " + end.horde() + "  hoard " + Fixed.unitsFloor(end.hoard())
                        + "  boons " + end.boons());
            }
            if (end.run() != null) { // docs/26: a run is out (paused unless played live)
                dev.goblintown.sim.RunState r = end.run();
                long standing = r.squad().stream().filter(dev.goblintown.sim.RunState.Unit::alive).count();
                out.println("run     depth " + r.depth() + "  clock " + r.clock() + "  zone " + r.zone()
                        + "  " + r.phase() + "  standing " + standing + "/" + r.squad().size()
                        + "  loot " + r.loot());
                if (timeline) {
                    for (dev.goblintown.sim.event.SimEvent e : r.log()) {
                        out.println("runlog  " + e);
                    }
                }
            }
            out.println("ticks   " + startTick + " -> " + end.tick());
            out.println("hash    " + SaveCodec.stateHash(end));
            return 0;
        } catch (IOException e) {
            out.println("ERROR   " + e);
            return 2;
        } catch (RuntimeException e) {
            out.println("ERROR   " + e);
            return 1;
        }
    }

    private static String next(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("missing value for " + option);
        }
        return args[index];
    }

    /** One {@code id=count} / {@code role=count} argument, parsed. */
    private record Arg2(String id, int count) {
    }

    /** Splits {@code buildingId=count} for builder options. */
    private static Arg2 idParts(String value) {
        String[] parts = value.split("=", 2);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("expects buildingId=count, got: " + value);
        }
        try {
            int count = Integer.parseInt(parts[1]);
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + value);
            }
            return new Arg2(parts[0], count);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("expects buildingId=count, got: " + value);
        }
    }

    /** Splits {@code role=count} for worker options. */
    private static Arg2 roleCount(String value, String option) {
        String[] parts = value.split("=", 2);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException(option + " expects role=count, got: " + value);
        }
        try {
            int count = Integer.parseInt(parts[1]);
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + value);
            }
            return new Arg2(parts[0], count);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " expects role=count, got: " + value);
        }
    }

    /** An ordered CLI step: the return-report start point (docs/11). */
    private enum ReportMark { INSTANCE }

    /** An ordered CLI step: advance some ticks, per-tick or closed-form. */
    /** docs/26: {@code depth=1,squad=m-000002+m-000003,fodder=2,retreat=30,min=0}. */
    private static Command.LaunchRun launchRun(String spec) {
        int depth = 1;
        List<String> squad = new ArrayList<>();
        int fodder = 0;
        Integer retreat = null;
        Integer min = null;
        for (String part : spec.split(",")) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) {
                throw new IllegalArgumentException("--launch-run: expected key=value, got " + part);
            }
            switch (kv[0]) {
                case "depth" -> depth = Integer.parseInt(kv[1]);
                case "squad" -> squad.addAll(List.of(kv[1].split("\\+")));
                case "fodder" -> fodder = Integer.parseInt(kv[1]);
                case "retreat" -> retreat = Integer.parseInt(kv[1]);
                case "min" -> min = Integer.parseInt(kv[1]);
                default -> throw new IllegalArgumentException("--launch-run: unknown key " + kv[0]);
            }
        }
        return new Command.LaunchRun(depth, squad, fodder, retreat, min);
    }

    private enum RunToEnd { INSTANCE }

    private record TickBatch(int ticks, boolean catchUp) {
    }

    /** Q32.32 → human units, exact up to 9 fraction digits. */
    private record FixedUnits(long raw) {
        static FixedUnits of(long raw) {
            return new FixedUnits(raw);
        }

        @Override
        public String toString() {
            long whole = raw >> 32;
            long frac = raw & 0xFFFF_FFFFL;
            if (frac == 0) {
                return whole + "";
            }
            String fracStr = String.format("%09d", frac).replaceAll("0+$", "");
            return whole + "." + fracStr;
        }
    }
}
