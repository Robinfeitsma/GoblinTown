package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.ArrayList;
import java.util.List;

/** Opt-in (GT_RUNPROBE): prints run outcomes per depth and squad size. */
@EnabledIfEnvironmentVariable(named = "GT_RUNPROBE", matches = ".+")
class RunSmokeProbe {
    @Test
    void probe() {
        for (int depth = 1; depth <= 5; depth++) {
            for (int size : new int[]{1, 3, 6}) {
                int ok = 0, part = 0, wipe = 0;
                long clock = 0;
                for (long seed = 1; seed <= 20; seed++) {
                    SimEngine e = OverflowTest.town(8, OverflowTest.capBuildings(), false);
                    // vary the seed via a different town rng
                    GameState s0 = e.snapshot();
                    e = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(),
                            new GameState(s0.tick(), s0.stockpile(), s0.assignments(), s0.roleXp(), s0.roleLevel(),
                                    seed * 7919, s0.events(), s0.buildings(), s0.builderAssignments(),
                                    s0.helperAssignments(), s0.nextBuildingSerial(), s0.members(),
                                    s0.nextMemberSerial(), null, null));
                    List<String> squad = new ArrayList<>();
                    for (int i = 0; i < size; i++) {
                        squad.add(e.snapshot().members().get(1 + i).id());
                    }
                    e.execute(new Command.LaunchRun(depth, squad, 0, null, null));
                    long t = 0;
                    while (e.run() != null) {
                        e.advanceRun(600);
                        t += 600;
                    }
                    clock += t;
                    String out = ((dev.goblintown.sim.event.SimEvent.RunEnded) e.snapshot().events().stream()
                            .filter(x -> x instanceof dev.goblintown.sim.event.SimEvent.RunEnded)
                            .reduce((a, b) -> b).orElseThrow()).outcome();
                    if (out.equals("success")) ok++; else if (out.equals("partial")) part++; else wipe++;
                }
                System.out.printf("depth %d squad %d: success %d partial %d wipe %d, avg %.1f min%n",
                        depth, size, ok, part, wipe, clock / 20.0 / 3600);
            }
        }
    }
}
