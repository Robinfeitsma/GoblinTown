package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/25 step A (user-approved 2026-12-13): boons bought with the hoard,
 *  horde defence. Expected values from docs/25 and the real tables. */
class BoonTest {

    private static final long MINUTE = 60L * Balance.TICKS_PER_SECOND;

    @Test
    void costsDoublePerLevelUpToWhatTheHoardCanHold() {
        Balance.Boons boons = TestSupport.balance().boons();
        assertThat(boons.list()).extracting(Balance.BoonDef::id)
                .containsExactly("industry", "storehouses", "masonry", "renown");
        assertThat(boons.costPoints(1)).isEqualTo(40_000);
        assertThat(boons.costPoints(2)).isEqualTo(80_000);
        assertThat(boons.costPoints(10)).isEqualTo(20_480_000);
        assertThat(boons.costPoints(16)).isEqualTo(1_310_720_000L); // docs/25: the highest reachable
        assertThat(boons.costPoints(17)).isEqualTo(-1);
        assertThat(boons.boon("renown").maxLevel()).isEqualTo(10);
    }

    @Test
    void buyingSpendsTheHoardAndRaisesOutput() {
        SimEngine e = withHoard(OverflowTest.town(10, OverflowTest.capBuildings("gathering-spot"), true), 50_000);
        long before = e.productionPerTickFixed("wood");
        e.execute(new Command.BuyBoon("industry"));
        GameState s = e.snapshot();
        assertThat(s.boons()).containsEntry("industry", 1);
        assertThat(Fixed.unitsFloor(s.hoard())).isEqualTo(10_000);
        assertThat(s.events()).last().isEqualTo(new SimEvent.BoonBought(0, "industry", 1, 40_000));
        long after = e.productionPerTickFixed("wood");
        assertThat(after).isBetween(before * 105 / 100 - 1, before * 105 / 100 + 1); // +5 %
        assertThat(e.boonRefusal("industry")).contains("10000 of 80000");
        assertThatThrownBy(() -> e.execute(new Command.BuyBoon("industry")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hoard holds");
        assertThatThrownBy(() -> e.execute(new Command.BuyBoon("luck")))
                .hasMessageContaining("unknown boon");
    }

    @Test
    void storehousesRaiseEveryCapByTenPercentPerLevel() {
        SimEngine e = withHoard(OverflowTest.town(2, OverflowTest.capBuildings(), false), 40_000);
        long wood = e.storageCapFixed("wood");
        e.execute(new Command.BuyBoon("storehouses"));
        assertThat(e.storageCapFixed("wood")).isEqualTo(wood * 110 / 100);
    }

    @Test
    void renownShortensWaitsBelowTheCapOnly() {
        SimEngine e = withHoard(new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(),
                OverflowTest.town(1, List.of(OverflowTest.done("heros-burrow", 1)), false).snapshot()), 40_000);
        e.execute(new Command.BuyBoon("renown"));
        e.execute(new Command.Build("burrow"));
        e.execute(new Command.AssignMemberToSite(TestSupport.HERO, "burrow-000100"));
        e.tick(3_600);
        long expected = 3_600 + TestSupport.people().slowedBySize(3 * MINUTE, 1) * 95 / 100;
        assertThat(e.snapshot().wandererDue()).containsEntry("goblin", expected);

        SimEngine capped = withHoard(OverflowTest.town(60, OverflowTest.capBuildings("goblin-hall"), false), 40_000);
        capped.execute(new Command.BuyBoon("renown"));
        capped.execute(new Command.Recruit());
        assertThat(capped.snapshot().recruitDueTick()).isEqualTo(TestSupport.people().slowedBySize(MINUTE, 60));
    }

    @Test
    void renownStopsAtItsLimit() {
        Map<String, Integer> levels = new LinkedHashMap<>(Map.of("renown", 10));
        SimEngine e = withState(OverflowTest.town(2, OverflowTest.capBuildings(), false), Fixed.fromUnits(2_000_000_000L),
                null, levels);
        assertThat(e.boonRefusal("renown")).contains("at its limit");
        assertThat(e.boonRefusal("industry")).isNull();
    }

    @Test
    void theHordeGuardsTheWarren() {
        SimEngine plain = OverflowTest.town(2, OverflowTest.capBuildings(), false);
        Map<String, Long> horde = new LinkedHashMap<>();
        horde.put("goblin", 25L);
        horde.put("orc", 5L);  // ×2
        horde.put("troll", 1L); // ×4 → 25 + 10 + 4 = 39 → +3
        SimEngine guarded = withState(plain, 0, horde, null);
        assertThat(guarded.hordeDefence()).isEqualTo(3);
        assertThat(guarded.defence()).isEqualTo(plain.defence() + 3);
    }

    @Test
    void boonsSurviveSaveAndLoadAndCatchUpStaysExact() {
        SimEngine a = withHoard(OverflowTest.town(60, OverflowTest.capBuildings("gathering-spot"), true), 200_000);
        SimEngine b = withHoard(OverflowTest.town(60, OverflowTest.capBuildings("gathering-spot"), true), 200_000);
        for (SimEngine e : List.of(a, b)) {
            e.execute(new Command.BuyBoon("industry"));
            e.execute(new Command.BuyBoon("storehouses"));
            e.execute(new Command.BuyBoon("masonry"));
        }
        a.tick(20_000);
        b.catchUp(20_000);
        String json = SaveCodec.toCanonicalJson(a.snapshot());
        assertThat(SaveCodec.toCanonicalJson(b.snapshot())).isEqualTo(json);
        GameState loaded = SaveCodec.fromCanonicalJson(json).state();
        assertThat(loaded.boons()).containsExactly(Map.entry("industry", 1), Map.entry("storehouses", 1),
                Map.entry("masonry", 1));
    }

    // ------------------------------------------------------------ helpers

    private static SimEngine withHoard(SimEngine e, long points) {
        return withState(e, Fixed.fromUnits(points), null, null);
    }

    /** {@code e}'s state with the hoard, horde and boons replaced (null = keep). */
    private static SimEngine withState(SimEngine e, long hoardFixed, Map<String, Long> horde,
                                       Map<String, Integer> boons) {
        GameState s = e.snapshot();
        GameState t = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                s.nextBuildingSerial(), s.members(), s.nextMemberSerial(), s.recruitDueTick(), s.deserters(),
                s.highMoraleSince(), s.recruitSpecies(), s.wandererDue(), horde == null ? s.horde() : horde,
                hoardFixed, s.birthWaitTicks(), boons == null ? s.boons() : boons);
        return new SimEngine(TestSupport.balance(), TestSupport.buildings(), TestSupport.people(), t);
    }
}
