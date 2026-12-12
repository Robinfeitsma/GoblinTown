package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/11 §Headline + §Timeline, desktop text form: local {@code HH:MM}
 * times from the save timestamp, parts omitted when empty, the capped
 * absence wording. Pure — no GL.
 */
class ReturnReportTextTest {

    /** 2026-01-01T00:00:00Z: a clean origin so HH:MM reads off directly. */
    private static final long MIDNIGHT_UTC = 1_767_225_600_000L;
    private static final long START_TICK = 5_000L;
    private static final long TPS = Balance.TICKS_PER_SECOND;

    private static long at(int hours, int minutes) {
        return START_TICK + (hours * 3600L + minutes * 60L) * TPS;
    }

    private static ReturnReportText text(ReturnReport report, boolean capped, ZoneId zone) {
        return new ReturnReportText(report, MIDNIGHT_UTC, START_TICK, capped, zone);
    }

    private static ReturnReport report(long elapsed, Map<String, Long> delta, List<SimEvent> events,
                                       int finished, int levelUps,
                                       Map<String, ReturnReport.FullSince> full,
                                       int tierBefore, int tierAfter) {
        return new ReturnReport(elapsed, delta, events, finished, 0, levelUps, 0, 0, 0, 0, 0, full, tierBefore,
                tierAfter);
    }

    @Test
    void fullHeadlineListsEveryPartInDocOrder() {
        Map<String, Long> delta = new LinkedHashMap<>();
        delta.put("wood", 1_440L);
        delta.put("stone", 0L);
        delta.put("food", -30L);
        Map<String, ReturnReport.FullSince> full = new LinkedHashMap<>();
        full.put("wood", new ReturnReport.FullSince.AtTick(at(3, 12)));
        full.put("stone", new ReturnReport.FullSince.WholeAbsence());
        List<SimEvent> events = List.of(
                new SimEvent.BuildingFinished(at(1, 0), "wood-camp-000001", "wood-camp"),
                new SimEvent.BuildingFinished(at(2, 0), "quarry-000002", "quarry"),
                new SimEvent.RoleLevelUp(at(2, 30), "gatherer", 3),
                new SimEvent.StockpileFull(at(3, 12), "wood"));

        ReturnReport r = report(at(8, 12) - START_TICK, delta, events, 2, 1, full, 0, 1);

        assertThat(text(r, false, ZoneOffset.UTC).headline()).isEqualTo(
                "Away 8h 12m · +1,440 wood, -30 food · 2 buildings finished · 1 level-up"
                        + " · Town tier 1 reached · wood full since 03:12 · stone full all along");
    }

    @Test
    void quietAbsenceIsJustTheTimeAway() {
        ReturnReport r = report(5 * 60 * TPS, Map.of("wood", 0L), List.of(), 0, 0, Map.of(), 1, 1);
        assertThat(text(r, false, ZoneOffset.UTC).headline()).isEqualTo("Away 5m");
    }

    @Test
    void cappedAbsenceSaysSo() {
        ReturnReport r = report(7L * 24 * 3600 * TPS, Map.of(), List.of(), 0, 0, Map.of(), 0, 0);
        assertThat(text(r, true, ZoneOffset.UTC).headline()).isEqualTo("Away 7d+ (capped)");
    }

    @Test
    void rowsCarryLocalClockTimes() {
        ReturnReport r = report(at(9, 0) - START_TICK, Map.of(), List.of(), 0, 0, Map.of(), 0, 0);
        ReturnReportText utc = text(r, false, ZoneOffset.UTC);
        ReturnReportText plusTwo = text(r, false, ZoneOffset.ofHours(2));

        assertThat(utc.row(new SimEvent.RoleLevelUp(at(3, 12), "miner", 4)))
                .isEqualTo("03:12  miner reached level 4");
        assertThat(plusTwo.row(new SimEvent.StockpileFull(at(3, 12), "stone")))
                .isEqualTo("05:12  stone storage full");
        assertThat(utc.row(new SimEvent.BuildingFinished(at(0, 0), "quarry-000003", "quarry")))
                .isEqualTo("00:00  quarry finished (quarry-000003)");
        assertThat(utc.row(new SimEvent.SiteCancelled(at(0, 59), "quarry-000004")))
                .isEqualTo("00:59  construction cancelled (quarry-000004)");
    }

    @Test
    void secondsAreFlooredInTheClockColumn() {
        ReturnReport r = report(TPS * 120, Map.of(), List.of(), 0, 0, Map.of(), 0, 0);
        // 59.98 s after midnight is still 00:00
        assertThat(text(r, false, ZoneOffset.UTC).time(START_TICK + 59 * TPS + 59))
                .isEqualTo("00:00");
        assertThat(text(r, false, ZoneOffset.UTC).time(START_TICK + 60 * TPS))
                .isEqualTo("00:01");
    }
}
