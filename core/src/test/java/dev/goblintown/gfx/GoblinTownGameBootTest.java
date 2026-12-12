package dev.goblintown.gfx;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import dev.goblintown.sim.SaveCodec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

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
        app = new HeadlessApplication(new ApplicationListener() {
            @Override public void create() { }
            @Override public void render() { }
            @Override public void resize(int width, int height) { }
            @Override public void pause() { }
            @Override public void resume() { }
            @Override public void dispose() { }
        }, new HeadlessApplicationConfiguration());
        // FoundingView builds Pixmap textures: natives first (BootSmokeTest)
        com.badlogic.gdx.utils.GdxNativesLoader.load();
        HeadlessGl.install();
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

    @AfterAll
    static void shutDown() {
        if (app != null) {
            app.exit();
        }
        HeadlessGl.restore();
    }
}
