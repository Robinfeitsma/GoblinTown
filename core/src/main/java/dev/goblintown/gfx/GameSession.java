package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.People;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.SaveCodec;
import dev.goblintown.sim.SimEngine;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.LongSupplier;

/**
 * The desktop host's persistence + time glue (docs/11 §Absence → ticks,
 * §Screens and plumbing): load the single save slot, convert the wall-clock
 * absence into ticks, catch up, keep the town ticking from the wall clock
 * while the game runs, and save (on exit, on pause, every autosave
 * interval). No GL — fully testable headless.
 *
 * <p>Wall-clock time is allowed here (presentation/platform ring); the sim
 * only ever receives tick counts (rules/02 §10). Game rules stay in the
 * sim: this class only decides HOW MANY ticks to run and WHEN to save.
 */
final class GameSession {

    /** Platform setting, not game balance (docs/11 table, PLACEHOLDER). */
    static final long AUTOSAVE_INTERVAL_MILLIS = 60_000L;

    /** Above this many due ticks, closed-form catch-up replaces per-tick
     *  stepping (identical results, H2) — e.g. after a stall or sleep. */
    private static final long PER_TICK_LIMIT = 600L;

    private final Balance balance;
    private final Buildings buildings;
    private final Path savePath;
    private final LongSupplier clock;

    private final SimEngine engine;
    private final ReturnReport report;
    private final long absenceStartMillis;
    private final long reportStartTick;
    private final boolean absenceCapped;
    private final boolean newGame;

    // live-ticking anchor: ticks due = elapsed wall time since the anchor
    private long anchorMillis;
    private long anchorTick;
    private long lastSaveMillis;
    /** docs/18 §Time controls: 0 = paused, else ticks per wall tick. Not saved. */
    private int speed = 1;

    private GameSession(Balance balance, Buildings buildings, Path savePath, LongSupplier clock,
                        SimEngine engine, ReturnReport report, long absenceStartMillis,
                        long reportStartTick, boolean absenceCapped, boolean newGame) {
        this.balance = balance;
        this.buildings = buildings;
        this.savePath = savePath;
        this.clock = clock;
        this.engine = engine;
        this.report = report;
        this.absenceStartMillis = absenceStartMillis;
        this.reportStartTick = reportStartTick;
        this.absenceCapped = absenceCapped;
        this.newGame = newGame;
        long now = clock.getAsLong();
        this.anchorMillis = now;
        this.anchorTick = engine.tick();
        this.lastSaveMillis = now;
    }

    /**
     * Opens the save slot: no file → new game (seeded from the clock); a
     * file → load, catch up the absence, derive the report if the absence
     * reaches the threshold. A corrupt save fails loudly and is left
     * untouched (docs/11 §Edge cases) — never silently replaced.
     */
    static GameSession open(Balance balance, Buildings buildings, Path savePath, LongSupplier clock) {
        return open(balance, buildings, savePath, clock, 0L);
    }

    /**
     * As {@link #open(Balance, Buildings, Path, LongSupplier)}, with a
     * <b>dev-only</b> extra absence ({@code --away} launch option): the save
     * is treated as {@code extraAwayMillis} older than it is, so the return
     * report can be tried without waiting. Changes no game number.
     */
    static GameSession open(Balance balance, Buildings buildings, Path savePath, LongSupplier clock,
                            long extraAwayMillis) {
        return open(balance, buildings, People.none(), savePath, clock, extraAwayMillis);
    }

    /** The game's path: with the people tables (docs/16 joining, rolls). */
    static GameSession open(Balance balance, Buildings buildings, People people, Path savePath,
                            LongSupplier clock, long extraAwayMillis) {
        long now = clock.getAsLong();
        if (!Files.exists(savePath)) {
            SimEngine engine = SimEngine.newGame(balance, buildings, people, now);
            return new GameSession(balance, buildings, savePath, clock, engine, null,
                    now, engine.tick(), false, true);
        }
        SaveCodec.SaveEnvelope envelope;
        try {
            envelope = SaveCodec.load(Files.readAllBytes(savePath), balance);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read save " + savePath, e);
        }
        SimEngine engine = new SimEngine(balance, buildings, people, envelope.state());
        if (envelope.savedAtEpochMillis() == null) {
            // v1/v2 or headless save: no absence known → no catch-up, no report
            return new GameSession(balance, buildings, savePath, clock, engine, null,
                    now, engine.tick(), false, false);
        }
        long savedAt = envelope.savedAtEpochMillis() - Math.max(0L, extraAwayMillis);
        long dueTicks = absenceTicks(now - savedAt);
        long capTicks = balance.absenceCapTicks();
        boolean capped = dueTicks > capTicks;
        long ticks = Math.min(dueTicks, capTicks);

        GameState before = engine.snapshot();
        advanceEngine(engine, ticks);
        ReturnReport report = ticks >= balance.reportThresholdTicks() && ticks > 0
                ? ReturnReport.between(before, engine.snapshot(), balance, buildings)
                : null;
        return new GameSession(balance, buildings, savePath, clock, engine, report,
                savedAt, before.tick(), capped, false);
    }

    /** Wall-clock milliseconds → whole ticks, floor; negative → 0 (clock
     *  moved backwards, docs/11 §Edge cases). Overflow-free for any long. */
    static long absenceTicks(long awayMillis) {
        if (awayMillis <= 0) {
            return 0;
        }
        long perSecond = Balance.TICKS_PER_SECOND;
        return (awayMillis / 1000) * perSecond + (awayMillis % 1000) * perSecond / 1000;
    }

    /**
     * Runs the ticks the wall clock says are due since the last anchor.
     * Called once per frame. A backwards clock re-anchors without ticking;
     * a huge jump (sleep, stall) is capped like an absence.
     */
    void advance() {
        long now = clock.getAsLong();
        if (now < anchorMillis || speed == 0) {
            // backwards clock, or paused (docs/18): re-anchor, run nothing
            anchorMillis = now;
            anchorTick = engine.tick();
            autosave(now);
            return;
        }
        long due = absenceTicks(now - anchorMillis) * speed - (engine.tick() - anchorTick);
        if (due > balance.absenceCapTicks()) {
            due = balance.absenceCapTicks();
            anchorMillis = now;
            anchorTick = engine.tick() + due;
        }
        if (due > 0) {
            advanceEngine(engine, due);
        }
        autosave(now);
    }

    private void autosave(long now) {
        if (now - lastSaveMillis >= AUTOSAVE_INTERVAL_MILLIS) {
            save();
        }
    }

    /** docs/18 §Time controls: 0 (pause), 1, 2 or 4. Re-anchors so that a
     *  switch never makes up or loses ticks. */
    void setSpeed(int newSpeed) {
        if (newSpeed != 0 && newSpeed != 1 && newSpeed != 2 && newSpeed != 4) {
            throw new IllegalArgumentException("speed must be 0, 1, 2 or 4: " + newSpeed);
        }
        anchorMillis = clock.getAsLong();
        anchorTick = engine.tick();
        speed = newSpeed;
    }

    int speed() {
        return speed;
    }

    /** docs/26: skip the run to its end (presentation only, H9). */
    void finishRun() {
        engine.finishRunNow();
    }

    /** Runs one player command (docs/18: every button is one command);
     *  returns the sim's refusal message, or null when it was accepted. */
    String execute(dev.goblintown.sim.command.Command command) {
        try {
            engine.execute(command);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    private static void advanceEngine(SimEngine engine, long ticks) {
        long left = ticks;
        if (left <= PER_TICK_LIMIT) {
            engine.tick((int) left);
            engine.advanceRun(left); // docs/26 §8: the run moves in live play only
            return;
        }
        while (left > 0) {
            int chunk = (int) Math.min(left, Integer.MAX_VALUE);
            engine.catchUp(chunk);
            left -= chunk;
        }
    }

    /**
     * Writes the slot with the current wall-clock time: temp file first,
     * then an atomic rename — a crash mid-write keeps the previous save.
     */
    void save() {
        long now = clock.getAsLong();
        try {
            Path dir = savePath.toAbsolutePath().getParent();
            if (dir != null) {
                Files.createDirectories(dir);
            }
            Path temp = savePath.resolveSibling(savePath.getFileName() + ".tmp");
            Files.write(temp, SaveCodec.toGzipBytes(engine.snapshot(), now));
            Files.move(temp, savePath, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write save " + savePath, e);
        }
        lastSaveMillis = now;
    }

    SimEngine engine() {
        return engine;
    }

    Buildings buildings() {
        return buildings;
    }

    /** The return report of this start, or {@code null} if none is due. */
    ReturnReport report() {
        return report;
    }

    /** Wall-clock time the reported absence began (the save's timestamp). */
    long absenceStartMillis() {
        return absenceStartMillis;
    }

    /** Tick of the loaded state: the start of the reported span. */
    long reportStartTick() {
        return reportStartTick;
    }

    /** True iff the absence exceeded the cap and was cut ("7d+ (capped)"). */
    boolean absenceCapped() {
        return absenceCapped;
    }

    /** True iff no save existed: a fresh founding. */
    boolean isNewGame() {
        return newGame;
    }
}
