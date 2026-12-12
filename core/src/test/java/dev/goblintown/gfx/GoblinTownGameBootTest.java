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
