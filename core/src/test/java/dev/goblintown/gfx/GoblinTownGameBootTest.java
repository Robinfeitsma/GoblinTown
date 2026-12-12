package dev.goblintown.gfx;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.goblintown.sim.SaveCodec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.List;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/11 step 3 boot path (rules/03 cat. 6, GL shim): the real game opens
 * its save slot — fresh founding first, a save on exit, then a restart that
 * lands on the town screen with the absence caught up.
 */
class GoblinTownGameBootTest {

    private static HeadlessApplication app;

    @TempDir
    Path dir;

    @Test
    void firstRunFoundsThenRestartResumesTheTown() throws Exception {
        ensureApp();
        Path slot = dir.resolve("save.json.gz");

        GoblinTownGame first = new GoblinTownGame("founding", slot);
        first.create();
        assertThat(first.getScreen()).isInstanceOf(FoundingView.class);
        assertThat(first.sessionForTest().isNewGame()).isTrue();
        first.render();
        first.dispose(); // saves on exit
        assertThat(SaveCodec.fromGzipBytes(Files.readAllBytes(slot)).savedAtEpochMillis())
                .isNotNull();

        GoblinTownGame second = new GoblinTownGame("founding", slot);
        second.create();
        assertThat(second.sessionForTest().isNewGame()).isFalse();
        assertThat(second.getScreen()).isInstanceOf(TownHudView.class);
        second.render(); // HUD updates from the live session under the shim
        second.dispose();
    }

    @Test
    void longAbsenceShowsTheReportThenBackToTown() throws Exception {
        ensureApp();
        Path slot = dir.resolve("save.json.gz");

        GoblinTownGame first = new GoblinTownGame("founding", slot);
        first.create();
        first.dispose(); // saves "now"
        // rewrite the slot as if saved one hour ago (≥ the report threshold)
        byte[] saved = Files.readAllBytes(slot);
        long hourAgo = SaveCodec.fromGzipBytes(saved).savedAtEpochMillis() - 3_600_000L;
        Files.write(slot, SaveCodec.toGzipBytes(SaveCodec.fromGzipBytes(saved).state(), hourAgo));

        GoblinTownGame second = new GoblinTownGame("founding", slot, ZoneOffset.UTC);
        second.create();
        assertThat(second.getScreen()).isInstanceOf(ReturnReportView.class);
        ReturnReportView report = (ReturnReportView) second.getScreen();
        assertThat(report.headlineForTest()).startsWith("Away 1h 00m");
        second.render(); // report stays until the CTA
        assertThat(second.getScreen()).isSameAs(report);

        report.ctaForTest().fire(new ChangeListener.ChangeEvent());
        second.render();
        assertThat(second.getScreen()).isInstanceOf(TownHudView.class);
        second.dispose();
    }

    @Test
    void theConstructionPanelDrivesTheSim() throws Exception {
        ensureApp();
        GoblinTownGame game = new GoblinTownGame("founding", dir.resolve("save.json.gz"));
        game.create();
        game.foundTownForTest(); // docs/18: a click on the founding view
        assertThat(game.getScreen()).isInstanceOf(TownHudView.class);
        TownHudView hud = (TownHudView) game.getScreen();
        game.render();
        assertThat(hud.modelForTest().heroNeedsClasses()).isTrue();

        // the class dialog: main, then second → ChooseHeroClasses
        press(hud, "Mason (builder)");
        press(hud, "Woodcutter (gatherer)");
        GameSession session = game.sessionForTest();
        assertThat(session.engine().snapshot().members().get(0).classId()).isEqualTo("mason");
        assertThat(hud.modelForTest().heroNeedsClasses()).isFalse();
        assertThat(find(hud.stageForTest().getRoot(), "Mason (builder)")).isNull(); // dialog gone

        // Build tab: the gathering spot's Build button sends Build
        hud.refreshForTest(TownHudView.Tab.BUILD);
        int spot = 0;
        while (!hud.modelForTest().build().get(spot).type().equals("gathering-spot")) {
            spot++;
        }
        List<TextButton> builds = all(hud.contentForTest(), "Build");
        builds.get(spot).fire(new ChangeListener.ChangeEvent());
        assertThat(session.engine().snapshot().buildings())
                .anyMatch(b -> b.type().equals("gathering-spot"));

        press(hud, "Pause");
        assertThat(session.speed()).isZero();
        press(hud, "x4");
        assertThat(session.speed()).isEqualTo(4);

        // docs/21: the personnel panel takes the right half; P again hides it
        press(hud, "Personnel (P)");
        assertThat(hud.modeForTest()).isEqualTo(TownHudView.Mode.PERSONNEL);
        assertThat(hud.panelVisibleForTest()).isTrue();
        assertThat(hud.personnelForTest().members()).hasSize(1);
        hud.expandForTest("m-000001");
        assertThat(hud.personnelForTest().members().get(0).details()).contains("Loyalty fixed (the hero)");
        TextButton miner = find(hud.contentForTest(), "Miner");
        assertThat(miner).isNotNull();
        assertThat(miner.isDisabled()).isTrue(); // the hero digs its burrow first (sim refusal)
        press(hud, "Deserters");
        assertThat(find(hud.contentForTest(), "Miner")).isNull();
        press(hud, "Construction (B)");
        assertThat(hud.modeForTest()).isEqualTo(TownHudView.Mode.CONSTRUCTION);
        press(hud, "Construction (B)");
        assertThat(hud.panelVisibleForTest()).isFalse();
        game.dispose();
    }

    private static void press(TownHudView hud, String text) {
        TextButton b = find(hud.stageForTest().getRoot(), text);
        assertThat(b).as("button " + text).isNotNull();
        b.fire(new ChangeListener.ChangeEvent()); // what a click delivers
    }

    private static TextButton find(com.badlogic.gdx.scenes.scene2d.Group group, String text) {
        List<TextButton> found = all(group, text);
        return found.isEmpty() ? null : found.get(0);
    }

    private static List<TextButton> all(com.badlogic.gdx.scenes.scene2d.Group group, String text) {
        List<TextButton> out = new java.util.ArrayList<>();
        for (com.badlogic.gdx.scenes.scene2d.Actor a : group.getChildren()) {
            if (a instanceof TextButton b && b.getText().toString().equals(text)) {
                out.add(b);
            }
            if (a instanceof com.badlogic.gdx.scenes.scene2d.Group g) {
                out.addAll(all(g, text));
            }
        }
        return out;
    }

    private static void ensureApp() {
        if (app == null) {
            app = new HeadlessApplication(new ApplicationListener() {
                @Override public void create() { }
                @Override public void render() { }
                @Override public void resize(int width, int height) { }
                @Override public void pause() { }
                @Override public void resume() { }
                @Override public void dispose() { }
            }, new HeadlessApplicationConfiguration());
        }
        com.badlogic.gdx.utils.GdxNativesLoader.load();
        HeadlessGl.install();
    }

    @AfterAll
    static void shutDown() {
        if (app != null) {
            app.exit();
        }
        HeadlessGl.restore();
    }
}
