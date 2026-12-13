package dev.goblintown.gfx;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.People;
import dev.goblintown.sim.ReturnReport;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.ZoneId;

/**
 * Glue only. Game truth lives in the sim ring (architecture rule M6:
 * the engine is a slave, not a landlord). Balance numbers, rules and
 * simulation state must NOT appear in this module.
 *
 * <p>Start flow (docs/11 §Screens and plumbing): open the save slot through
 * {@link GameSession} — no save → founding view (as before); a save → its
 * absence is caught up; if a return report is due, {@link ReturnReportView}
 * shows first and its call to action opens the town screen. The session keeps the town
 * ticking from the wall clock every frame and saves on pause, on exit and
 * every autosave interval. A dev-launch flag can still start directly on
 * the town-HUD skeleton (docs/10).
 */
public class GoblinTownGame extends Game {

    /** Single save slot (docs/11, PLACEHOLDER location): user home. */
    static final String SAVE_FILE = ".goblintown/save.json.gz";

    private final String startScreen;
    private final Path savePathOverride;
    private final ZoneId zone;
    private long devExtraAwayMillis;
    private GameSession session;
    private TownHudView hud;
    private FoundingView founding;
    private Balance balance;
    private Buildings buildings;
    private People people;
    private ReturnReportView reportView;

    public GoblinTownGame() {
        this("founding");
    }

    /** @param startScreen "founding" | "hud" (dev routing, docs/10). */
    public GoblinTownGame(String startScreen) {
        this(startScreen, null);
    }

    /** Test seam: an explicit save path instead of the user-home slot. */
    GoblinTownGame(String startScreen, Path savePath) {
        this(startScreen, savePath, ZoneId.systemDefault());
    }

    /** Test seam: explicit save path and time zone for report times. */
    GoblinTownGame(String startScreen, Path savePath, ZoneId zone) {
        this.startScreen = startScreen;
        this.savePathOverride = savePath;
        this.zone = zone;
    }

    @Override
    public void create() {
        balance = Balance.fromJson(table("/economy.json"));
        buildings = Buildings.fromJson(table("/buildings.json"), balance);
        people = People.fromJson(table("/personnel.json"), table("/classes.json"),
                table("/names.json"), table("/ranks.json"), balance, buildings)
                .withRuns(table("/runs.json"), table("/enemies.json"), table("/marks.json"));
        Path savePath = savePathOverride != null ? savePathOverride
                : Gdx.files.external(SAVE_FILE).file().toPath();
        session = GameSession.open(balance, buildings, people, savePath, System::currentTimeMillis,
                devExtraAwayMillis);

        ReturnReport report = session.report();
        if (report != null) {
            ReturnReportText text = new ReturnReportText(report, session.absenceStartMillis(),
                    session.reportStartTick(), session.absenceCapped(), zone);
            setScreen(reportView = new ReturnReportView(report, text));
            return;
        }
        boolean toTown = "hud".equals(startScreen) || !session.isNewGame();
        setScreen(toTown ? newHud() : (founding = new FoundingView()));
    }

    @Override
    public void render() {
        session.advance();
        if (reportView != null && reportView.continueRequested()) {
            // docs/11 §Call to action: "Back to town" (only reachable case)
            ReturnReportView done = reportView;
            reportView = null;
            setScreen(newHud());
            done.dispose();
        }
        if (founding != null && getScreen() == founding
                && (Gdx.input.justTouched() || Gdx.input.isKeyJustPressed(com.badlogic.gdx.Input.Keys.ANY_KEY))) {
            // docs/18: the founding view opens the town (hero-class dialog first)
            FoundingView done = founding;
            founding = null;
            setScreen(newHud());
            done.dispose();
        }
        if (hud != null && getScreen() == hud) {
            hud.update(session.engine().snapshot(), session.engine().townTier(),
                    session.engine().defence());
        }
        super.render();
    }

    /** The town screen with the construction panel bound (docs/18). */
    private TownHudView newHud() {
        hud = new TownHudView().bind(session, balance, buildings, people);
        return hud;
    }

    /** Test seam: what a click on the founding view does. */
    void foundTownForTest() {
        if (founding != null) {
            FoundingView done = founding;
            founding = null;
            setScreen(newHud());
            done.dispose();
        }
    }

    @Override
    public void pause() {
        session.save();
        super.pause();
    }

    @Override
    public void dispose() {
        if (session != null) {
            session.save();
        }
        super.dispose();
        Screen screen = getScreen();
        if (screen != null) {
            screen.dispose();
        }
    }

    /** Dev launch option {@code --away <minutes>}: pretend the save is that
     *  much older (try the return report without waiting). */
    public GoblinTownGame withDevExtraAway(long minutes) {
        this.devExtraAwayMillis = Math.max(0L, minutes) * 60_000L;
        return this;
    }

    GameSession sessionForTest() {
        return session;
    }

    private static InputStream table(String name) {
        InputStream in = GoblinTownGame.class.getResourceAsStream(name);
        if (in == null) {
            throw new IllegalStateException(name + " not on the classpath (build.gradle: "
                    + "core resources include ../data)");
        }
        return in;
    }
}
