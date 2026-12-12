package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.SaveCodec;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * docs/11 §Absence → ticks + §Screens and plumbing (step 3): the desktop
 * session's persistence and time glue, driven by a fake wall clock and a
 * temp save slot. Expected values come from the real data tables (shipped
 * on the core classpath) and from the sim itself (rules/03).
 */
class GameSessionTest {

    private static final long T0 = 1_765_500_000_000L; // arbitrary wall-clock origin
    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;

    @TempDir
    Path dir;

    private final AtomicLong now = new AtomicLong(T0);
    private final Balance balance = Balance.fromJson(
            GameSessionTest.class.getResourceAsStream("/economy.json"));
    private final Buildings buildings = Buildings.fromJson(
            GameSessionTest.class.getResourceAsStream("/buildings.json"), balance);

    private Path slot() {
        return dir.resolve("sub/save.json.gz");
    }

    private GameSession open() {
        return GameSession.open(balance, buildings, slot(), now::get);
    }

    /** A staffed town (2 gatherers on a gathering spot built by 8 helpers
     *  in 900 ticks, docs/09 rev. 2), saved at T0. */
    private GameState saveStaffedTownAtT0() {
        GameSession first = open();
        SimEngine engine = first.engine();
        engine.execute(new Command.Build("gathering-spot"));
        engine.execute(new Command.AssignHelpers("gathering-spot-000001", 8));
        engine.tick(900);
        engine.execute(new Command.AssignWorkers("gatherer", 2));
        first.save();
        return engine.snapshot();
    }

    @Test
    void noSaveStartsANewGame() {
        GameSession session = open();
        assertThat(session.isNewGame()).isTrue();
        assertThat(session.report()).isNull();
        assertThat(session.engine().tick()).isZero();
        assertThat(slot()).doesNotExist();
    }

    @Test
    void returnAfterAnHourCatchesUpAndReports() {
        GameState saved = saveStaffedTownAtT0();
        now.set(T0 + HOUR);

        GameSession session = open();
        long hourTicks = 3600L * Balance.TICKS_PER_SECOND;
        assertThat(session.isNewGame()).isFalse();
        assertThat(session.engine().tick()).isEqualTo(saved.tick() + hourTicks);
        assertThat(session.absenceStartMillis()).isEqualTo(T0);
        assertThat(session.absenceCapped()).isFalse();

        // same world as catching up the saved state directly in the sim
        SimEngine reference = new SimEngine(balance, buildings, saved);
        reference.catchUp((int) hourTicks);
        assertThat(SaveCodec.stateHash(session.engine().snapshot()))
                .isEqualTo(SaveCodec.stateHash(reference.snapshot()));
        assertThat(session.report()).isEqualTo(
                ReturnReport.between(saved, reference.snapshot(), balance, buildings));
    }

    @Test
    void shortAbsenceCatchesUpWithoutAReport() {
        GameState saved = saveStaffedTownAtT0();
        // one second below the data-table threshold (docs/11: 5 min)
        now.set(T0 + balance.reportThresholdTicks() / Balance.TICKS_PER_SECOND * 1000 - 1000);

        GameSession session = open();
        assertThat(session.report()).isNull();
        assertThat(session.engine().tick()).isGreaterThan(saved.tick());

        now.set(T0 + balance.reportThresholdTicks() / Balance.TICKS_PER_SECOND * 1000);
        assertThat(open().report()).as("exactly at the threshold reports").isNotNull();
    }

    @Test
    void clockMovedBackwardsMeansNoAbsence() {
        GameState saved = saveStaffedTownAtT0();
        now.set(T0 - HOUR);
        GameSession session = open();
        assertThat(session.engine().tick()).isEqualTo(saved.tick());
        assertThat(session.report()).isNull();
    }

    @Test
    void absenceBeyondTheCapIsCut() {
        GameState saved = saveStaffedTownAtT0();
        now.set(T0 + balance.absenceCapTicks() / Balance.TICKS_PER_SECOND * 1000 + 30 * 24 * HOUR);

        GameSession session = open();
        assertThat(session.absenceCapped()).isTrue();
        assertThat(session.engine().tick()).isEqualTo(saved.tick() + balance.absenceCapTicks());
        assertThat(session.report()).isNotNull();
    }

    @Test
    void saveWithoutTimestampLoadsWithoutCatchUp() throws Exception {
        // a headless/v2-style save: no savedAtEpochMillis
        SimEngine engine = SimEngine.newGame(balance, buildings, 7L);
        engine.tick(100);
        Files.createDirectories(slot().getParent());
        Files.write(slot(), SaveCodec.toGzipBytes(engine.snapshot()));
        now.set(T0 + 10 * HOUR);

        GameSession session = open();
        assertThat(session.isNewGame()).isFalse();
        assertThat(session.engine().tick()).isEqualTo(100L);
        assertThat(session.report()).isNull();
    }

    @Test
    void corruptSaveFailsLoudlyAndIsLeftUntouched() throws Exception {
        Files.createDirectories(slot().getParent());
        byte[] garbage = {1, 2, 3, 4};
        Files.write(slot(), garbage);
        assertThatThrownBy(this::open).isInstanceOf(RuntimeException.class);
        assertThat(Files.readAllBytes(slot())).isEqualTo(garbage);
    }

    @Test
    void saveIsAtomicAndStampedWithTheClock() throws Exception {
        GameSession session = open();
        now.set(T0 + 1234);
        session.save();
        assertThat(slot().resolveSibling("save.json.gz.tmp")).doesNotExist();
        SaveCodec.SaveEnvelope envelope = SaveCodec.fromGzipBytes(Files.readAllBytes(slot()));
        assertThat(envelope.savedAtEpochMillis()).isEqualTo(T0 + 1234);
    }

    @Test
    void liveTickingFollowsTheWallClock() {
        GameSession session = open();
        now.addAndGet(1000);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(Balance.TICKS_PER_SECOND);

        now.addAndGet(1500);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(Balance.TICKS_PER_SECOND * 5 / 2);

        // backwards clock: no ticks, no rewind, and time resumes from there
        now.addAndGet(-10_000);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(Balance.TICKS_PER_SECOND * 5 / 2);
        now.addAndGet(1000);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(Balance.TICKS_PER_SECOND * 7 / 2);
    }

    @Test
    void speedScalesTicksAndPauseHoldsWithoutMakingUpTime() {
        GameSession session = open();
        long second = Balance.TICKS_PER_SECOND;
        session.setSpeed(4);
        now.addAndGet(1000);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(4 * second);

        session.setSpeed(0); // docs/18: pause
        now.addAndGet(5000);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(4 * second);

        session.setSpeed(1); // resuming re-anchors: the paused 5 s are not made up
        now.addAndGet(1000);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(5 * second);

        session.setSpeed(2);
        now.addAndGet(500);
        session.advance();
        assertThat(session.engine().tick()).isEqualTo(6 * second);
    }

    @Test
    void commandsReturnTheSimsRefusalOrNull() {
        GameSession session = open();
        assertThat(session.execute(new dev.goblintown.sim.command.Command.AssignWorkers("gatherer", 1)))
                .contains("exceeds capacity"); // no gathering spot yet
        assertThat(session.execute(new dev.goblintown.sim.command.Command.Build("gathering-spot")))
                .isNull();
        assertThat(session.execute(new dev.goblintown.sim.command.Command.Build("no-such-building")))
                .isNotNull();
    }

    @Test
    void autosaveFiresOnTheInterval() throws Exception {
        GameSession session = open();
        now.addAndGet(GameSession.AUTOSAVE_INTERVAL_MILLIS - 1);
        session.advance();
        assertThat(slot()).doesNotExist();

        now.addAndGet(1);
        session.advance();
        assertThat(SaveCodec.fromGzipBytes(Files.readAllBytes(slot())).savedAtEpochMillis())
                .isEqualTo(T0 + GameSession.AUTOSAVE_INTERVAL_MILLIS);
    }

    @Test
    void absenceTicksConversionIsExactAndFloored() {
        assertThat(GameSession.absenceTicks(-5)).isZero();
        assertThat(GameSession.absenceTicks(0)).isZero();
        assertThat(GameSession.absenceTicks(16)).isZero();   // < 1 tick (16.67 ms)
        assertThat(GameSession.absenceTicks(17)).isEqualTo(1);
        assertThat(GameSession.absenceTicks(HOUR)).isEqualTo(3600L * Balance.TICKS_PER_SECOND);
        assertThat(GameSession.absenceTicks(Long.MAX_VALUE)).isPositive(); // no overflow
    }

    @Test
    void devExtraAwayActsLikeAnOlderSave() {
        saveStaffedTownAtT0();
        now.set(T0 + MINUTE); // one real minute: below the report threshold
        assertThat(open().report()).isNull();

        GameSession dev = GameSession.open(balance, buildings, slot(), now::get, 60 * MINUTE);
        assertThat(dev.report()).isNotNull();
        assertThat(dev.report().elapsedTicks())
                .isEqualTo(GameSession.absenceTicks(MINUTE + 60 * MINUTE));
    }
}
