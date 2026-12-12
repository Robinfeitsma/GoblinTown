package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;

import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/18 §Rules: the UI's dry-run checker reports exactly the sim's own
 *  refusals and never changes the live engine. */
class RefusalsTest {

    @Test
    void reportsTheSimsReasonOrNullAndLeavesTheEngineAlone() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        String before = SaveCodec.stateHash(engine.snapshot());
        Function<Command, String> check = engine.refusals();

        assertThat(check.apply(new Command.Build("gathering-spot"))).isNull();
        assertThat(check.apply(new Command.Recruit())).contains("goblin hall");
        assertThat(check.apply(new Command.AssignWorkers("gatherer", 1))).contains("exceeds capacity");
        String direct;
        try {
            engine.execute(new Command.Recruit());
            direct = null;
        } catch (IllegalArgumentException e) {
            direct = e.getMessage();
        }
        assertThat(check.apply(new Command.Recruit())).isEqualTo(direct);
        assertThat(SaveCodec.stateHash(engine.snapshot())).isEqualTo(before);
    }

    @Test
    void productionSumsTheWorkersRates() {
        SimEngine engine = TestSupport.foundedTown(TestSupport.SEED);
        assertThat(engine.productionPerTickFixed("wood")).isZero();
    }
}
