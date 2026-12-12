package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/08 rev. 2: cumulative level curve (C2), per-role XP gain (C3),
 * computed overflow guard (C4), save v4 level recompute (C5) and the P1
 * fill time — expected values from the doc tables + real data.
 */
class LevelCurveTest {

    private static final int TPS = Balance.TICKS_PER_SECOND;

    @Test
    void cumulativeThresholdsMatchTheDocTable() {
        Balance.RoleDef gatherer = TestSupport.balance().role("gatherer");
        // docs/08 rev. 2 §XP curve check: level reached → cumulative S(n−1)
        assertThat(gatherer.levelThresholdFixed(1)).isEqualTo(Fixed.fromUnits(100));
        assertThat(gatherer.levelThresholdFixed(4)).isEqualTo(Fixed.fromUnits(700));
        assertThat(gatherer.levelThresholdFixed(9)).isEqualTo(Fixed.fromUnits(2_700));
        assertThat(gatherer.levelThresholdFixed(19)).isEqualTo(Fixed.fromUnits(10_450));
        assertThat(gatherer.levelThresholdFixed(29)).isEqualTo(Fixed.fromUnits(23_200));
    }

    @Test
    void levelPaceIsIndependentOfHeadcountAndMatchesTheDoc() {
        // level 5 at 700 XP / 2 XP/s ≈ 350 s (a hair later: the per-tick XP
        // truncates once at load, DR-0003) — for 1 goblin and for 4 alike
        for (int workers : new int[]{1, 4}) {
            SimEngine engine = TestSupport.newGame(TestSupport.SEED);
            engine.execute(new Command.AssignWorkers("gatherer", workers));
            engine.tick(349 * TPS);
            assertThat(engine.snapshot().roleLevel().get("gatherer"))
                    .as("%d workers at 349 s", workers).isEqualTo(4);
            engine.tick(2 * TPS);
            assertThat(engine.snapshot().roleLevel().get("gatherer"))
                    .as("%d workers at 351 s", workers).isEqualTo(5);
        }
    }

    @Test
    void eightHoursReachLevel47() {
        // docs/08 rev. 2 P3: 8 h = 57 600 XP → S(46) = 56 350 ≤ pool < S(47)
        SimEngine engine = TestSupport.newGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 1));
        engine.catchUp(8 * 3600 * TPS);
        assertThat(engine.snapshot().roleLevel().get("gatherer")).isEqualTo(47);
    }

    @Test
    void fourGatherersFillWoodInTwelveAndAHalfMinutes() {
        // P1: 900 / (4 × 18 per min) = 12.5 min (fill tick within truncation)
        SimEngine engine = TestSupport.newGame(TestSupport.SEED);
        engine.execute(new Command.AssignWorkers("gatherer", 4));
        engine.catchUp(13 * 60 * TPS);
        long fill = engine.snapshot().events().stream()
                .filter(e -> e instanceof SimEvent.StockpileFull f && f.resourceId().equals("wood"))
                .mapToLong(SimEvent::tick).findFirst().orElseThrow();
        long gain = 4L * TestSupport.balance().role("gatherer").amountPerTickFixed();
        long supply = Fixed.fromUnits(TestSupport.balance().foundingSupply("wood"));
        assertThat(fill).isEqualTo(Fixed.ceilDiv(Fixed.fromUnits(900) - supply, gain));
        // without the founding supply this is the docs/08 12.5 min (45 000 ticks)
        assertThat(Fixed.ceilDiv(Fixed.fromUnits(900), gain) / TPS).isEqualTo(750);
    }

    @Test
    void overflowGuardIsTheLastLevelThatFitsQ3232() {
        Balance.RoleDef gatherer = TestSupport.balance().role("gatherer");
        int max = gatherer.maxLevel();
        // base 100 / growth 50: 25n² + 75n ≤ 2^31 − 1 units → n ≈ 9 266
        long limit = Fixed.unitsFloor(Long.MAX_VALUE);
        long nFits = max - 1;
        long nOver = max;
        assertThat(nFits * 100 + 50 * nFits * (nFits - 1) / 2).isLessThanOrEqualTo(limit);
        assertThat(nOver * 100 + 50 * nOver * (nOver - 1) / 2).isGreaterThan(limit);
        assertThat(max).isBetween(9_000, 9_500);
    }

    @Test
    void preV4SavesGetLevelsRecomputedFromTheirPools() {
        // a v3 save from the old curve: pool 2 700 XP but an inflated level 300
        Balance balance = TestSupport.balance();
        GameState s = TestSupport.newGame(TestSupport.SEED).snapshot();
        Map<String, Long> xp = new LinkedHashMap<>(s.roleXp());
        xp.put("gatherer", Fixed.fromUnits(2_700));
        Map<String, Integer> levels = new LinkedHashMap<>(s.roleLevel());
        levels.put("gatherer", 300);
        GameState old = new GameState(s.tick(), s.stockpile(), s.assignments(), xp, levels,
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(),
                s.helperAssignments(), s.nextBuildingSerial());
        byte[] v3 = gzip(SaveCodec.toCanonicalJson(old)
                .replace("\"version\":" + SaveCodec.SAVE_VERSION, "\"version\":3"));

        SaveCodec.SaveEnvelope loaded = SaveCodec.load(v3, balance);
        assertThat(loaded.version()).isEqualTo(3);
        assertThat(loaded.state().roleLevel().get("gatherer")).isEqualTo(10); // S(9) = 2 700
        assertThat(loaded.state().roleLevel().get("miner")).isEqualTo(1);
        assertThat(loaded.state().roleXp().get("gatherer")).isEqualTo(Fixed.fromUnits(2_700));

        // current-version saves pass through untouched
        byte[] v4 = SaveCodec.toGzipBytes(old);
        assertThat(SaveCodec.load(v4, balance).state().roleLevel().get("gatherer")).isEqualTo(300);
    }

    private static byte[] gzip(String json) {
        try {
            var out = new java.io.ByteArrayOutputStream();
            try (var gz = new java.util.zip.GZIPOutputStream(out)) {
                gz.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

}
