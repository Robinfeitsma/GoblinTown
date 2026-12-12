package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.People;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** docs/18: the panel's rows and buttons mirror the engine and the real
 *  tables; disabled buttons carry the sim's own refusal. */
class TownPanelModelTest {

    private static InputStream t(String name) {
        return TownPanelModelTest.class.getResourceAsStream(name);
    }

    private final Balance balance = Balance.fromJson(t("/economy.json"));
    private final Buildings buildings = Buildings.fromJson(t("/buildings.json"), balance);
    private final People people = People.fromJson(t("/personnel.json"), t("/classes.json"), t("/names.json"),
            t("/ranks.json"), balance, buildings);

    private TownPanelModel model(SimEngine e) {
        return TownPanelModel.of(e, balance, buildings, people);
    }

    @Test
    void aNewTownAsksForTheHerosClassesAndOffersStepOneBuildings() {
        SimEngine e = SimEngine.newGame(balance, buildings, people, 7);
        TownPanelModel m = model(e);
        assertThat(m.heroNeedsClasses()).isTrue();
        assertThat(m.heroClasses()).extracting(People.ClassDef::id).contains("mason", "woodcutter");
        assertThat(m.build()).extracting(TownPanelModel.BuildRow::type)
                .contains("gathering-spot", "burrow").doesNotContain("hovel", "goblin-hall");
        TownPanelModel.BuildRow spot = m.build().stream()
                .filter(r -> r.type().equals("gathering-spot")).findFirst().orElseThrow();
        assertThat(spot.build().enabled()).isTrue();
        assertThat(spot.effect()).isEqualTo("2 gatherer slots");
        // the hero digs its burrow first (docs/16): a site, the hero on it
        assertThat(m.town()).isEmpty();
        assertThat(m.sites()).extracting(TownPanelModel.SiteRow::name).containsExactly("Heros burrow");
        assertThat(m.sites().get(0).hero()).isNull();
        assertThat(m.sites().get(0).doneIn()).startsWith("done in");
        TownPanelModel.RoleRow gatherer = m.roles().get(0);
        assertThat(gatherer.add().refusal()).contains("exceeds capacity");
        assertThat(gatherer.remove().enabled()).isFalse();
    }

    @Test
    void aSiteRowShowsProgressWorkersAndTheHeroButton() {
        SimEngine e = SimEngine.newGame(balance, buildings, people, 7);
        e.execute(new Command.ChooseHeroClasses("mason", "woodcutter"));
        e.execute(new Command.Build("gathering-spot"));
        assertThat(model(e).sites().get(1).hero().refusal()).contains("digging its home first");
        e.tick(3_600); // the burrow is dug
        TownPanelModel before = model(e);
        assertThat(before.town()).extracting(TownPanelModel.TownRow::name).containsExactly("Heros burrow");
        TownPanelModel.SiteRow site = before.sites().get(0);
        assertThat(site.doneIn()).isEqualTo("nobody working");
        assertThat(site.hero().enabled()).isTrue();
        assertThat(site.addBuilder().refusal()).contains("idle builder");

        e.execute(site.hero().command());
        e.tick(60);
        TownPanelModel.SiteRow working = model(e).sites().get(0);
        assertThat(working.hero()).isNull(); // the hero is already there
        assertThat(working.builders()).isEqualTo(1);
        long cost = buildings.type("gathering-spot").progressCostFixed() / dev.goblintown.sim.Fixed.ONE;
        assertThat(working.percent()).isEqualTo((int) (60 * 100 / cost));
        assertThat(working.doneIn()).isEqualTo("done in " + TownPanelModel.duration(cost - 60));
    }

    @Test
    void durationsAndNames() {
        assertThat(TownPanelModel.duration(60 * 75)).isEqualTo("1:15");
        assertThat(TownPanelModel.duration(60 * 3725)).isEqualTo("1:02:05");
        assertThat(TownPanelModel.name("builders-lean-to")).isEqualTo("Builders lean to");
    }
}
