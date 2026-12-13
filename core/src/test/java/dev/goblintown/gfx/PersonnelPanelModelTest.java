package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.Member;
import dev.goblintown.sim.People;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/21: the personnel rows mirror the engine and the real tables; job
 *  buttons are one command each with the sim's own refusal. */
class PersonnelPanelModelTest {

    private static InputStream t(String name) {
        return PersonnelPanelModelTest.class.getResourceAsStream(name);
    }

    private final Balance balance = Balance.fromJson(t("/economy.json"));
    private final Buildings buildings = Buildings.fromJson(t("/buildings.json"), balance);
    private final People people = People.fromJson(t("/personnel.json"), t("/classes.json"), t("/names.json"),
            t("/ranks.json"), balance, buildings);

    private PersonnelPanelModel model(SimEngine e, PersonnelPanelModel.Sort sort,
                                      PersonnelPanelModel.Filter filter, String expanded) {
        return PersonnelPanelModel.of(e, balance, buildings, people, sort, filter, expanded);
    }

    private PersonnelPanelModel model(SimEngine e, String expanded) {
        return model(e, PersonnelPanelModel.Sort.RANK, PersonnelPanelModel.Filter.ALL, expanded);
    }

    /** A founded town: classes chosen; the hero (a Mason: full-speed
     *  builder) digs its burrow, then builds a gathering spot and two
     *  burrows; wanderers move into the burrows. */
    private SimEngine town() {
        SimEngine e = SimEngine.newGame(balance, buildings, people, 7);
        e.execute(new Command.ChooseHeroClasses("mason", "woodcutter"));
        e.tick(3_600); // the hero's burrow
        for (String type : List.of("gathering-spot", "burrow", "burrow")) {
            e.execute(new Command.Build(type));
            List<dev.goblintown.sim.Building> b = e.snapshot().buildings();
            e.execute(new Command.AssignMemberToSite("m-000001", b.get(b.size() - 1).id()));
            e.tick(3_600);
        }
        e.catchUp(60 * 60 * 30); // half an hour: two wanderers in
        assertThat(e.snapshot().members()).hasSize(3);
        return e;
    }

    private static Member member(SimEngine e, String id) {
        return e.snapshot().members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void theHeroComesFirstAndOnlyTheExpandedRowHasDetails() {
        SimEngine e = town();
        PersonnelPanelModel m = model(e, null);
        assertThat(m.members()).hasSize(e.snapshot().members().size());
        assertThat(m.members().get(0).hero()).isTrue();
        assertThat(m.members()).allSatisfy(r -> {
            assertThat(r.details()).isEmpty();
            assertThat(r.jobs()).isEmpty();
        });
        PersonnelPanelModel open = model(e, "m-000001");
        PersonnelPanelModel.MemberRow hero = open.members().get(0);
        assertThat(hero.summary()).contains(member(e, "m-000001").name()).contains("Mason / Woodcutter");
        assertThat(hero.details()).anyMatch(d -> d.equals("Loyalty fixed (the hero)"))
                .anyMatch(d -> d.startsWith("Leads the tribe"))
                .anyMatch(d -> d.startsWith("Home: Heros burrow — suits every rank"))
                .anyMatch(d -> d.startsWith("Morale "))
                .anyMatch(d -> d.startsWith("Saturation ") && d.contains("heads its own warband"));
        assertThat(hero.jobs()).extracting(TownPanelModel.Action::label)
                .contains("Gatherer", "Miner", "Builder", "Unassign");
    }

    @Test
    void aGoblinShowsItsLoyaltyPartsAndJobButtonsSendCommands() {
        SimEngine e = town();
        String id = e.snapshot().members().get(1).id();
        PersonnelPanelModel.MemberRow row = model(e, id).members().stream()
                .filter(r -> r.id().equals(id)).findFirst().orElseThrow();
        assertThat(row.details()).anyMatch(d -> d.startsWith("Loyalty ") && d.contains("leader +1.5"))
                .anyMatch(d -> d.startsWith("In the warband of the hero"));
        TownPanelModel.Action gatherer = row.jobs().stream()
                .filter(a -> a.label().equals("Gatherer")).findFirst().orElseThrow();
        assertThat(gatherer.enabled()).isTrue();
        e.execute(gatherer.command());
        assertThat(member(e, id).roleId()).isEqualTo("gatherer");

        // a gatherer that is not a Forager may hunt (docs/20 §6)
        row = model(e, id).members().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
        boolean forager = "forager".equals(member(e, id).classId());
        assertThat(row.jobs()).extracting(TownPanelModel.Action::label).contains("Hunt");
        TownPanelModel.Action hunt = row.jobs().stream()
                .filter(a -> a.label().equals("Hunt")).findFirst().orElseThrow();
        assertThat(hunt.enabled()).isEqualTo(!forager);
        if (!forager) {
            e.execute(hunt.command());
            assertThat(model(e, null).members()).anyMatch(r -> r.summary().contains("Gatherer (hunting)"));
        }
    }

    @Test
    void sortsAndFiltersKeepTheHeroOnTop() {
        SimEngine e = town();
        PersonnelPanelModel byName = model(e, PersonnelPanelModel.Sort.NAME, PersonnelPanelModel.Filter.ALL, null);
        assertThat(byName.members().get(0).hero()).isTrue();
        List<String> names = byName.members().subList(1, byName.members().size()).stream()
                .map(r -> r.summary().substring(0, r.summary().indexOf(" · "))).toList();
        assertThat(names).isSorted();
        PersonnelPanelModel idle = model(e, PersonnelPanelModel.Sort.RANK, PersonnelPanelModel.Filter.IDLE, null);
        assertThat(idle.members()).allSatisfy(r -> assertThat(r.summary()).contains(" · idle · "));
        PersonnelPanelModel group = model(e, PersonnelPanelModel.Sort.GROUP, PersonnelPanelModel.Filter.ALL, null);
        assertThat(group.members()).extracting(PersonnelPanelModel.MemberRow::id)
                .containsExactlyElementsOf(e.mealLineIds());
    }

    @Test
    void deserterRowsCountTheirFollowers() {
        SimEngine e = town();
        GameState s = e.snapshot();
        Member leader = s.members().get(1).withRank(7);
        Member follower = s.members().get(2).withLeader(leader.id());
        GameState gone = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(), s.roleLevel(),
                s.rngState(), s.events(), s.buildings(), s.builderAssignments(), s.helperAssignments(),
                s.nextBuildingSerial(), List.of(s.members().get(0)), s.nextMemberSerial(), s.recruitDueTick(),
                List.of(leader.idled(0).withHome(null), follower.idled(0).withHome(null)), s.highMoraleSince());
        PersonnelPanelModel m = model(new SimEngine(balance, buildings, people, gone), null);
        assertThat(m.deserters()).hasSize(2);
        assertThat(m.deserters().get(0).text()).contains("Veteran").endsWith("war-boss of 1");
        assertThat(m.members()).hasSize(1);
    }
}
