package dev.goblintown.sim;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/09 §Maintenance (user-approved 2026-12-12) with the real tables:
 *  who maintains, the buffs per building kind, builder XP, the buff step. */
class MaintenanceTest {

    /** A town of the given buildings with the idle hero plus
     *  {@code builders} builders and {@code gatherers} Grunt gatherers, each
     *  housed in its own burrow appended after them (burrow-000101 …). */
    private static SimEngine town(List<Building> given, int builders, int gatherers) {
        List<Building> buildings = new ArrayList<>(given);
        GameState base = TestSupport.foundedTown(TestSupport.SEED).snapshot();
        List<Member> members = new ArrayList<>();
        members.add(base.members().get(0).idled(0));
        long serial = 2;
        for (int i = 0; i < builders; i++) {
            members.add(Personnel.standIn(serial++, 0).withName("B" + i).withClasses("mason", null)
                    .withRole("builder", 0).withHome(home(buildings)));
        }
        for (int i = 0; i < gatherers; i++) {
            members.add(Personnel.standIn(serial++, 0).withName("G" + i).withClasses("woodcutter", null)
                    .withRole("gatherer", 0).withHome(home(buildings)));
        }
        GameState state = new GameState(0, base.stockpile(), base.assignments(), base.roleXp(),
                base.roleLevel(), base.rngState(), List.of(), buildings, Map.of(), Map.of(), 100,
                members, serial, null, null);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), state);
    }

    private static String home(List<Building> buildings) {
        Building burrow = done("burrow", 101 + (int) buildings.stream()
                .filter(b -> b.type().equals("burrow")).count());
        buildings.add(burrow);
        return burrow.id();
    }

    private static Building done(String type, int serial) {
        return new Building(type + "-" + String.format("%06d", serial), type, true, 0);
    }

    private static List<Building> hallSpotAndLeanTo() {
        return List.of(done("heros-burrow", 1), done("gathering-spot", 2), done("builders-lean-to", 3));
    }

    private static long woodRate() {
        return TestSupport.balance().role("gatherer").amountPerTickFixed();
    }

    @Test
    void freeBuildersMaintainCompleteBuildingsInCreationOrder() {
        SimEngine one = town(hallSpotAndLeanTo(), 1, 0);
        assertThat(one.maintainedBuildings()).containsExactly("heros-burrow-000001");
        assertThat(one.maintenanceMorale()).isEqualTo(1); // the hall ladder: no clear effect
        SimEngine five = town(hallSpotAndLeanTo(), 5, 0);
        assertThat(five.maintainedBuildings()).containsExactly("heros-burrow-000001",
                "gathering-spot-000002", "builders-lean-to-000003", "burrow-000101", "burrow-000102");
        assertThat(five.maintenancePercent()).isEqualTo(10); // builder level 1
    }

    @Test
    void aMaintainedWorkplaceRaisesItsWorkersOutput() {
        SimEngine plain = town(hallSpotAndLeanTo(), 1, 2);   // only the burrow maintained
        SimEngine kept = town(hallSpotAndLeanTo(), 2, 2);    // + the gathering spot
        plain.tick(600);
        kept.tick(600);
        assertThat(plain.snapshot().stockpile().get("wood")).isEqualTo(woodRate() * 2 * 600);
        assertThat(kept.snapshot().stockpile().get("wood")).isEqualTo(woodRate() * 110 / 100 * 2 * 600);
    }

    @Test
    void onlyWorkersInTheMaintainedBuildingGetTheBuff() {
        // two spots, the first maintained: its 2 slots fill first (id order)
        List<Building> b = List.of(done("gathering-spot", 1), done("gathering-spot", 2),
                done("heros-burrow", 3));
        SimEngine e = town(b, 1, 3);
        assertThat(e.maintainedBuildings()).containsExactly("gathering-spot-000001");
        e.tick(600);
        long expected = (woodRate() * 110 / 100 * 2 + woodRate()) * 600;
        assertThat(e.snapshot().stockpile().get("wood")).isEqualTo(expected);
    }

    @Test
    void maintainedStorageAndDefenceAreRaised() {
        List<Building> b = new ArrayList<>(List.of(done("woodpile", 1)));
        for (int i = 2; i <= 11; i++) {
            b.add(done("rubble-heap", i));
        }
        b.add(done("heros-burrow", 12));
        SimEngine e = town(b, 11, 0);
        long baseCap = Fixed.fromUnits(900);
        assertThat(e.storageCapFixed("wood")).isEqualTo(baseCap + Fixed.fromUnits(300) * 110 / 100);
        assertThat(e.defence()).isEqualTo(11); // 10 × 1 × 110 %, floored once
        assertThat(e.maintenanceMorale()).isZero();       // the hero's burrow is 12th: unmaintained
        assertThat(town(b, 0, 0).defence()).isEqualTo(10);
    }

    @Test
    void builderXpFollowsTheJob() {
        Balance.RoleDef builder = TestSupport.balance().role("builder");
        // maintaining a step-1 building: full XP
        SimEngine step1 = town(List.of(done("heros-burrow", 1)), 1, 0);
        step1.tick(60);
        assertThat(step1.snapshot().roleXp().get("builder")).isEqualTo(builder.xpPerTickFixed() * 60);
        // maintaining the goblin hall (hall step 2): ×1.5
        SimEngine step2 = town(List.of(done("goblin-hall", 1)), 1, 0);
        step2.tick(60);
        assertThat(step2.snapshot().roleXp().get("builder"))
                .isEqualTo(builder.xpPerTickFixed() * 150 / 100 * 60);
        // nothing to maintain (the only building is under upgrade): 10 %
        // (the hero's burrow and the builder's own burrow are both upgrading)
        GameState t = town(List.of(new Building("heros-burrow-000001", "heros-burrow", true, 0,
                "goblin-hall")), 1, 0).snapshot();
        List<Building> upgrading = List.of(t.buildings().get(0),
                new Building("burrow-000101", "burrow", true, 0, "hovel"));
        SimEngine idle = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(),
                new GameState(0, t.stockpile(), t.assignments(), t.roleXp(), t.roleLevel(), t.rngState(),
                        List.of(), upgrading, Map.of(), Map.of(), 100, t.members(), t.nextMemberSerial(),
                        null, null));
        assertThat(idle.maintainedBuildings()).isEmpty();
        idle.tick(60);
        assertThat(idle.snapshot().roleXp().get("builder"))
                .isEqualTo(builder.xpPerTickFixed() * 10 / 100 * 60);
    }

    @Test
    void theBuffStepsUpTheTickAfterTheBuilderLevelCrossesIt() {
        Balance.RoleDef builder = TestSupport.balance().role("builder");
        long threshold = builder.levelThresholdFixed(10); // reaching level 11
        long gain = builder.xpPerTickFixed();
        long ticksToCross = 500;
        GameState s = town(hallSpotAndLeanTo(), 2, 2).snapshot();
        Map<String, Long> xp = new java.util.LinkedHashMap<>(s.roleXp());
        xp.put("builder", threshold - gain * ticksToCross);
        Map<String, Integer> level = new java.util.LinkedHashMap<>(s.roleLevel());
        level.put("builder", 10);
        GameState near = new GameState(0, s.stockpile(), s.assignments(), xp, level, s.rngState(),
                List.of(), s.buildings(), Map.of(), Map.of(), s.nextBuildingSerial(), s.members(),
                s.nextMemberSerial(), null, null);
        SimEngine live = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), near);
        SimEngine offline = new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(),
                near);
        assertThat(live.maintenancePercent()).isEqualTo(10);
        live.tick((int) ticksToCross);
        assertThat(live.snapshot().roleLevel().get("builder")).isEqualTo(11);
        live.tick(1);
        assertThat(live.maintenancePercent()).isEqualTo(11);
        long wood = live.snapshot().stockpile().get("wood");
        assertThat(wood).isEqualTo(woodRate() * 110 / 100 * 2 * ticksToCross + woodRate() * 111 / 100 * 2);
        live.tick(10_000);
        offline.catchUp((int) ticksToCross + 1 + 10_000);
        assertThat(SaveCodec.stateHash(offline.snapshot())).isEqualTo(SaveCodec.stateHash(live.snapshot()));
    }
}
