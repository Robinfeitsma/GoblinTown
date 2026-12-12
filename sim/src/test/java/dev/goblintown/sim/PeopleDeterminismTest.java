package dev.goblintown.sim;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The determinism gates (rules/03) over the people scenario (docs/16 step
 * 2): seeded rolls, wanderers, digging and arrivals inside an 8 h catch-up
 * window. Every golden seed.
 */
class PeopleDeterminismTest {

    static List<Long> goldenSeeds() throws IOException {
        return DeterminismSmokeTest.goldenSeeds();
    }

    @ParameterizedTest
    @MethodSource("goldenSeeds")
    void twoRunsHashTheSame(long seed) {
        String first = SaveCodec.stateHash(TestSupport.runPeopleScenario(seed).snapshot());
        String second = SaveCodec.stateHash(TestSupport.runPeopleScenario(seed).snapshot());
        assertThat(second).as("two-run rule violated for seed %d — P0 bug, do not retry", seed)
                .isEqualTo(first);
    }

    @ParameterizedTest
    @MethodSource("goldenSeeds")
    void catchUpEqualsTickByTickWithArrivals(long seed) {
        int eightHours = Balance.TICKS_PER_SECOND * 60 * 60 * 8;
        SimEngine live = TestSupport.runPeopleScenario(seed);
        SimEngine offline = TestSupport.runPeopleScenario(seed);
        live.tick(eightHours);
        offline.catchUp(eightHours);
        GameState end = live.snapshot();
        assertThat(SaveCodec.stateHash(offline.snapshot()))
                .as("catch-up must equal tick-by-tick play (seed %d)", seed)
                .isEqualTo(SaveCodec.stateHash(end));
        // the window really held arrivals and a completion
        assertThat(end.members()).hasSizeGreaterThanOrEqualTo(4);
        assertThat(end.buildings()).allMatch(Building::complete);
    }
}
