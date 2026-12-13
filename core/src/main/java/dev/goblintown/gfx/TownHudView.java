package dev.goblintown.gfx;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.Fixed;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.People;
import dev.goblintown.sim.command.Command;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The town HUD (docs/10, OQ-3: scene2d widgets) with the construction panel
 * and time controls (docs/18) and the personnel panel (docs/21), one at a
 * time on the right half. Reads snapshots, a {@link TownPanelModel} and a
 * {@link PersonnelPanelModel};
 * every button sends one {@link Command} through the {@link GameSession}
 * (input → commands; the screen owns no game truth). Without a bound
 * session (tests, fixtures) it is the read-only stock/tier skeleton.
 */
final class TownHudView implements com.badlogic.gdx.Screen {

    /** How often the panel re-derives its rows (presentation only). */
    private static final float REFRESH_SECONDS = 0.25f;
    private static final float MESSAGE_SECONDS = 4f;

    enum Tab { BUILD, SITES, TOWN }

    /** Which panel the right half shows (docs/21: one at a time). */
    enum Mode { CONSTRUCTION, PERSONNEL, RUN }

    enum PersonnelTab { MEMBERS, DESERTERS }

    private Stage stage;
    private Label stockLine;
    private Label tierLine;

    // construction panel (docs/18), present only with a session
    private GameSession session;
    private Balance balance;
    private Buildings buildings;
    private People people;
    private Texture white;
    private BitmapFont font;
    private Label.LabelStyle textStyle;
    private Label.LabelStyle dimStyle;
    private TextButton.TextButtonStyle buttonStyle;
    private Table panel;
    private Table content;
    private Table strip;
    private Label message;
    private Table classDialog;
    private final List<TextButton> speedButtons = new ArrayList<>();
    private final List<TextButton> tabButtons = new ArrayList<>();
    private final List<Runnable> updaters = new ArrayList<>();
    private TownPanelModel model;
    private Tab tab = Tab.BUILD;
    private Table tabs;
    private final List<Runnable> tabSync = new ArrayList<>();
    private Mode mode = Mode.CONSTRUCTION;
    private PersonnelTab personnelTab = PersonnelTab.MEMBERS;
    private PersonnelPanelModel.Sort sort = PersonnelPanelModel.Sort.RANK;
    private PersonnelPanelModel.Filter filter = PersonnelPanelModel.Filter.ALL;
    private String expandedId;
    private PersonnelPanelModel personnel;
    /** docs/26 run panel: the model and the player's launch choices. */
    private RunPanelModel runModel;
    private int runDepth = 1;
    private final java.util.Set<String> runPicked = new java.util.TreeSet<>();
    private int runFodder;
    private int runRetreat = 30;
    private String structure = "";
    private float sinceRefresh = REFRESH_SECONDS;
    private float messageLeft;
    private String chosenMainClass;

    /** Binds the live session and tables: the panel and time controls
     *  appear on {@link #show()}. */
    TownHudView bind(GameSession session, Balance balance, Buildings buildings, People people) {
        this.session = session;
        this.balance = balance;
        this.buildings = buildings;
        this.people = people;
        return this;
    }

    @Override
    public void show() {
        stage = new Stage(new ScreenViewport());
        font = new BitmapFont();
        Label.LabelStyle style = new Label.LabelStyle(font, Color.WHITE);
        stockLine = new Label("stock  —", style);
        tierLine = new Label("tier   0", style);
        stockLine.setPosition(16, 16);
        tierLine.setPosition(16, 48);
        stage.addActor(stockLine);
        stage.addActor(tierLine);
        if (session != null) {
            buildControls();
            Gdx.input.setInputProcessor(stage);
        }
    }

    /** Renders from a snapshot + the engine-derived tier (M6 boundary). */
    void update(GameState snapshot, int townTier) {
        update(snapshot, townTier, 0);
    }

    /** As above, plus the town's defence (docs/09 rev. 2: shown only). */
    void update(GameState snapshot, int townTier, int defence) {
        StringBuilder sb = new StringBuilder("stock ");
        for (var entry : snapshot.stockpile().entrySet()) {
            sb.append(' ').append(entry.getKey()).append('=')
                    .append(Fixed.unitsFloor(entry.getValue()));
        }
        stockLine.setText(sb);
        tierLine.setText("tier  " + townTier + "   defence " + defence);
    }

    // ------------------------------------------------------------------
    // construction panel and time controls (docs/18)
    // ------------------------------------------------------------------

    private void buildControls() {
        Pixmap pixel = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixel.setColor(Color.WHITE);
        pixel.fill();
        white = new Texture(pixel);
        pixel.dispose();
        textStyle = new Label.LabelStyle(font, Color.WHITE);
        dimStyle = new Label.LabelStyle(font, new Color(0.6f, 0.6f, 0.6f, 1f));
        buttonStyle = new TextButton.TextButtonStyle(tint(0.25f, 0.27f, 0.22f), tint(0.4f, 0.45f, 0.3f),
                tint(0.45f, 0.5f, 0.25f), font);
        buttonStyle.over = tint(0.32f, 0.35f, 0.27f);
        buttonStyle.disabled = tint(0.15f, 0.15f, 0.15f);
        buttonStyle.disabledFontColor = new Color(0.45f, 0.45f, 0.45f, 1f);

        Table top = new Table();
        top.setFillParent(true);
        top.top().left().pad(8);
        String[] labels = {"Pause", "x1", "x2", "x4"};
        int[] speeds = {0, 1, 2, 4};
        for (int i = 0; i < labels.length; i++) {
            int speed = speeds[i];
            TextButton b = new TextButton(labels[i], buttonStyle);
            b.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    session.setSpeed(speed);
                    syncSpeed();
                }
            });
            speedButtons.add(b);
            top.add(b).width(56).padRight(4);
        }
        TextButton toggle = new TextButton("Construction (B)", buttonStyle);
        toggle.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                toggle(Mode.CONSTRUCTION);
            }
        });
        top.add(toggle).padLeft(16);
        TextButton people = new TextButton("Personnel (P)", buttonStyle);
        people.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                toggle(Mode.PERSONNEL);
            }
        });
        top.add(people).padLeft(4);
        TextButton runs = new TextButton("Run (R)", buttonStyle);
        runs.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                toggle(Mode.RUN);
            }
        });
        top.add(runs).padLeft(4);
        stage.addActor(top);
        syncSpeed();

        panel = new Table();
        panel.setBackground(tint(0.07f, 0.07f, 0.08f, 0.92f));
        panel.top().pad(8);
        tabs = new Table();
        rebuildTabs();
        panel.add(tabs).left().row();
        content = new Table();
        content.top().left();
        ScrollPane scroll = new ScrollPane(content, new ScrollPane.ScrollPaneStyle());
        scroll.setFadeScrollBars(false);
        panel.add(scroll).expand().fill().padTop(6).row();
        strip = new Table();
        strip.left();
        panel.add(strip).left().fillX().padTop(6).row();
        message = new Label("", new Label.LabelStyle(font, new Color(1f, 0.6f, 0.4f, 1f)));
        message.setWrap(true);
        panel.add(message).left().fillX().padTop(4);
        stage.addActor(panel);
        layoutPanel();

        stage.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.B) {
                    toggle(Mode.CONSTRUCTION);
                    return true;
                }
                if (keycode == Input.Keys.P) {
                    toggle(Mode.PERSONNEL);
                    return true;
                }
                if (keycode == Input.Keys.R) {
                    toggle(Mode.RUN);
                    return true;
                }
                if (keycode == Input.Keys.SPACE) {
                    session.setSpeed(session.speed() == 0 ? 1 : 0);
                    syncSpeed();
                    return true;
                }
                return false;
            }
        });
    }

    /** docs/21 §Rules: B construction, P personnel, one panel at a time;
     *  the same key again hides it. */
    private void toggle(Mode wanted) {
        if (panel.isVisible() && mode == wanted) {
            panel.setVisible(false);
            return;
        }
        panel.setVisible(true);
        if (mode != wanted) {
            mode = wanted;
            rebuildTabs();
        }
        refresh(true);
    }

    /** The tab row of the current panel: Build / Sites / Town, or
     *  Members / Deserters with the sort and filter choices (docs/21). */
    private void rebuildTabs() {
        tabs.clearChildren();
        tabButtons.clear();
        tabSync.clear();
        if (mode == Mode.CONSTRUCTION) {
            for (Tab t : Tab.values()) {
                tabs.add(choice(TownPanelModel.name(t.name().toLowerCase()), () -> tab == t, () -> tab = t))
                        .width(90).padRight(4);
            }
            return;
        }
        if (mode == Mode.RUN) { // docs/26: depth choice
            tabs.add(new Label("depth", dimStyle)).padRight(4);
            for (int d = 1; d <= 5; d++) {
                int depth = d;
                tabs.add(choice(String.valueOf(d), () -> runDepth == depth, () -> runDepth = depth)).width(32).padRight(2);
            }
            return;
        }
        for (PersonnelTab t : PersonnelTab.values()) {
            tabs.add(choice(TownPanelModel.name(t.name().toLowerCase()), () -> personnelTab == t,
                    () -> personnelTab = t)).width(90).padRight(4);
        }
        tabs.row();
        Table sorts = new Table();
        sorts.add(new Label("sort", dimStyle)).padRight(4);
        for (PersonnelPanelModel.Sort o : PersonnelPanelModel.Sort.values()) {
            sorts.add(choice(TownPanelModel.name(o.name().toLowerCase()), () -> sort == o, () -> sort = o))
                    .padRight(2);
        }
        sorts.add(new Label("  show", dimStyle)).padRight(4);
        for (PersonnelPanelModel.Filter f : PersonnelPanelModel.Filter.values()) {
            sorts.add(choice(TownPanelModel.name(f.name().toLowerCase()), () -> filter == f, () -> filter = f))
                    .padRight(2);
        }
        tabs.add(sorts).colspan(PersonnelTab.values().length).left().padTop(4);
    }

    /** A toggle-like button: checked while {@code on} holds; a click runs
     *  {@code pick} and redraws. */
    private TextButton choice(String text, Supplier<Boolean> on, Runnable pick) {
        TextButton b = new TextButton(text, buttonStyle);
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                pick.run();
                refresh(true);
            }
        });
        tabButtons.add(b);
        tabSync.add(() -> {
            b.setProgrammaticChangeEvents(false);
            b.setChecked(on.get());
        });
        return b;
    }

    private Drawable tint(float r, float g, float b) {
        return tint(r, g, b, 1f);
    }

    private Drawable tint(float r, float g, float b, float a) {
        return new TextureRegionDrawable(new TextureRegion(white)).tint(new Color(r, g, b, a));
    }

    private void layoutPanel() {
        float w = stage.getViewport().getWorldWidth();
        float h = stage.getViewport().getWorldHeight();
        panel.setBounds(w / 2, 8, w / 2 - 8, h - 56);
    }

    private void syncSpeed() {
        int[] speeds = {0, 1, 2, 4};
        for (int i = 0; i < speedButtons.size(); i++) {
            speedButtons.get(i).setProgrammaticChangeEvents(false);
            speedButtons.get(i).setChecked(speeds[i] == session.speed());
        }
    }

    /** Sends a command; a refusal shows as the message line (docs/18). */
    private void send(Command command) {
        String refusal = session.execute(command);
        if (refusal != null) {
            message.setText(refusal);
            messageLeft = MESSAGE_SECONDS;
        }
        refresh(true);
    }

    /** Re-derives the model; rebuilds the rows only when their structure
     *  changed (so a click is never lost to a rebuild), else updates texts
     *  and enabled states in place. */
    private void refresh(boolean force) {
        model = TownPanelModel.of(session.engine(), balance, buildings, people);
        if (mode == Mode.RUN) {
            runModel = RunPanelModel.of(session.engine(), people, runDepth, runPicked, runFodder, runRetreat);
        }
        if (mode == Mode.PERSONNEL) {
            personnel = PersonnelPanelModel.of(session.engine(), balance, buildings, people, sort, filter,
                    expandedId);
            if (expandedId != null && personnel.members().stream().noneMatch(m -> m.id().equals(expandedId))) {
                expandedId = null; // deserted or filtered away: the expansion closes (docs/21)
            }
        }
        for (Runnable sync : tabSync) {
            sync.run();
        }
        String key = structureKey();
        if (force || !key.equals(structure)) {
            structure = key;
            rebuild();
        }
        for (Runnable u : updaters) {
            u.run();
        }
        syncClassDialog();
    }

    private String structureKey() {
        if (mode == Mode.RUN) {
            StringBuilder sb = new StringBuilder("R").append(runModel.running()).append(runModel.units().size())
                    .append(':').append(runModel.log().size());
            for (RunPanelModel.Pick p : runModel.picks()) {
                sb.append('|').append(p.id());
            }
            return sb.toString();
        }
        if (mode == Mode.PERSONNEL) {
            StringBuilder sb = new StringBuilder("P").append(personnelTab).append(sort).append(filter)
                    .append(expandedId);
            if (personnelTab == PersonnelTab.MEMBERS) {
                for (PersonnelPanelModel.MemberRow r : personnel.members()) {
                    sb.append('|').append(r.id()).append(r.details().size()).append(':').append(r.jobs().size());
                }
            } else {
                for (PersonnelPanelModel.DeserterRow r : personnel.deserters()) {
                    sb.append('|').append(r.id());
                }
            }
            for (TownPanelModel.RoleRow r : model.roles()) {
                sb.append('#').append(r.role());
            }
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder(tab.name());
        switch (tab) {
            case BUILD:
                for (TownPanelModel.BuildRow r : model.build()) {
                    sb.append('|').append(r.type());
                }
                break;
            case SITES:
                for (TownPanelModel.SiteRow r : model.sites()) {
                    sb.append('|').append(r.id()).append(r.hero() != null);
                }
                break;
            default:
                sb.append("|boons").append(model.boons().size())
                        .append(model.migrate() != null && model.migrate().enabled());
                for (TownPanelModel.TownRow r : model.town()) {
                    sb.append('|').append(r.id()).append(r.upgrade() != null).append(r.recruits().size())
                            .append(r.note() != null);
                }
        }
        for (TownPanelModel.RoleRow r : model.roles()) {
            sb.append('#').append(r.role());
        }
        return sb.toString();
    }

    private void rebuild() {
        updaters.clear();
        content.clearChildren();
        strip.clearChildren();
        if (mode == Mode.PERSONNEL) {
            rebuildPersonnel();
            rebuildStrip();
            return;
        }
        if (mode == Mode.RUN) {
            rebuildRun();
            rebuildStrip();
            return;
        }
        switch (tab) {
            case BUILD:
                for (int i = 0; i < model.build().size(); i++) {
                    int row = i;
                    Supplier<TownPanelModel.BuildRow> r = () -> model.build().get(row);
                    content.add(label(() -> r.get().name(), textStyle)).left().padRight(10);
                    content.add(label(() -> r.get().cost(), textStyle)).left().padRight(10);
                    content.add(label(() -> r.get().time(), dimStyle)).left().padRight(10);
                    content.add(button(() -> r.get().build())).width(64).row();
                    content.add(label(() -> r.get().build().enabled() ? r.get().effect()
                            : r.get().effect() + "  — " + r.get().build().refusal(), dimStyle))
                            .colspan(4).left().padBottom(6).row();
                }
                break;
            case SITES:
                for (int i = 0; i < model.sites().size(); i++) {
                    int row = i;
                    Supplier<TownPanelModel.SiteRow> r = () -> model.sites().get(row);
                    Table line = new Table();
                    line.add(label(() -> r.get().name() + "  " + r.get().percent() + "%  " + r.get().doneIn(),
                            textStyle)).left().expandX();
                    if (r.get().hero() != null) {
                        line.add(button(() -> r.get().hero())).width(56).padRight(4);
                    }
                    line.add(button(() -> r.get().cancel())).width(64);
                    content.add(line).left().fillX().row();
                    Table workers = new Table();
                    workers.add(label(() -> "builders", dimStyle)).padRight(4);
                    workers.add(button(() -> r.get().removeBuilder())).width(28);
                    workers.add(label(() -> " " + r.get().builders() + " ", textStyle));
                    workers.add(button(() -> r.get().addBuilder())).width(28).padRight(16);
                    if (r.get().basic()) {
                        workers.add(label(() -> "helpers", dimStyle)).padRight(4);
                        workers.add(button(() -> r.get().removeHelper())).width(28);
                        workers.add(label(() -> " " + r.get().helpers() + " ", textStyle));
                        workers.add(button(() -> r.get().addHelper())).width(28);
                    }
                    content.add(workers).left().padBottom(8).row();
                }
                if (model.sites().isEmpty()) {
                    content.add(new Label("No sites. Build something.", dimStyle)).left();
                }
                break;
            default:
                if (!model.boons().isEmpty()) { // docs/25: the hoard's boons
                    content.add(label(() -> "Boons (bought with the hoard, kept forever)", textStyle)).left().row();
                    for (int i = 0; i < model.boons().size(); i++) {
                        int row = i;
                        Supplier<TownPanelModel.BoonRow> b = () -> model.boons().get(row);
                        content.add(label(() -> b.get().text(), dimStyle)).left().row();
                        content.add(button(() -> b.get().buy())).left().row();
                    }
                    content.add().height(8).row();
                }
                if (model.migrate() != null) { // docs/25 step B: two clicks to give the town up
                    TextButton migrate = new TextButton(model.migrate().label(), buttonStyle);
                    boolean[] armed = {false};
                    migrate.addListener(new ChangeListener() {
                        @Override
                        public void changed(ChangeEvent event, Actor actor) {
                            TownPanelModel.Action a = model.migrate();
                            if (a == null || !a.enabled()) {
                                return;
                            }
                            if (!armed[0]) {
                                armed[0] = true;
                                migrate.setText("Click again: give up this town and re-found");
                            } else {
                                armed[0] = false;
                                send(a.command());
                            }
                        }
                    });
                    updaters.add(() -> {
                        TownPanelModel.Action a = model.migrate();
                        if (a != null) {
                            if (!a.enabled()) {
                                armed[0] = false;
                            }
                            if (!armed[0]) {
                                migrate.setText(a.label());
                            }
                            migrate.setDisabled(!a.enabled());
                        }
                    });
                    content.add(migrate).left().row();
                    if (!model.migrate().enabled()) {
                        content.add(label(() -> model.migrate() == null || model.migrate().refusal() == null ? ""
                                : model.migrate().refusal(), dimStyle)).left().row();
                    }
                    content.add().height(8).row();
                }
                for (int i = 0; i < model.town().size(); i++) {
                    int row = i;
                    Supplier<TownPanelModel.TownRow> r = () -> model.town().get(row);
                    content.add(label(() -> r.get().name() + (r.get().maintained() ? "  (maintained)" : ""),
                            textStyle)).left().row();
                    content.add(label(() -> r.get().effect(), dimStyle)).left().row();
                    if (r.get().upgrade() != null) {
                        content.add(button(() -> r.get().upgrade())).left().row();
                    }
                    for (int k = 0; k < r.get().recruits().size(); k++) {
                        int kind = k;
                        content.add(button(() -> r.get().recruits().get(kind))).left().row();
                    }
                    if (r.get().note() != null) {
                        content.add(label(() -> r.get().note() == null ? "" : r.get().note(), dimStyle))
                                .left().row();
                    }
                    content.add().height(8).row();
                }
        }
        rebuildStrip();
    }

    /** docs/26 minimal run panel: choices and Launch, or the run's state,
     *  units and log with Skip to end. */
    private void rebuildRun() {
        if (!runModel.running()) {
            content.add(label(() -> "Squad (the hero always goes)", textStyle)).left().row();
            for (int i = 0; i < runModel.picks().size(); i++) {
                int row = i;
                Supplier<RunPanelModel.Pick> p = () -> runModel.picks().get(row);
                TextButton pick = new TextButton(p.get().text(), buttonStyle);
                pick.addListener(new ChangeListener() {
                    @Override
                    public void changed(ChangeEvent event, Actor actor) {
                        String id = p.get().id();
                        if (!runPicked.remove(id)) {
                            runPicked.add(id);
                        }
                        refresh(false);
                    }
                });
                updaters.add(() -> {
                    pick.setProgrammaticChangeEvents(false);
                    pick.setChecked(p.get().picked());
                    pick.setText((p.get().picked() ? "[x] " : "[ ] ") + p.get().text());
                });
                content.add(pick).left().row();
            }
            Table knobs = new Table();
            knobs.add(label(() -> "fodder " + runFodder + " / " + runModel.fodderMax() + "   ", textStyle));
            knobs.add(stepper("-", () -> runFodder = Math.max(0, runFodder - 1)));
            knobs.add(stepper("+", () -> runFodder = runFodder + 1)).padRight(12);
            knobs.add(label(() -> "retreat below " + runRetreat + " % hero health   ", textStyle));
            knobs.add(stepper("-", () -> runRetreat = Math.max(0, runRetreat - 10)));
            knobs.add(stepper("+", () -> runRetreat = Math.min(100, runRetreat + 10)));
            content.add(knobs).left().padTop(6).row();
            content.add(button(() -> runModel.launch())).left().padTop(6).row();
            content.add(label(() -> runModel.launch() == null || runModel.launch().refusal() == null ? ""
                    : runModel.launch().refusal(), dimStyle)).left().row();
            return;
        }
        content.add(label(() -> runModel.header() == null ? "" : runModel.header(), textStyle)).left().row();
        for (int i = 0; i < runModel.units().size(); i++) {
            int row = i;
            content.add(label(() -> row < runModel.units().size() ? runModel.units().get(row) : "", dimStyle))
                    .left().row();
        }
        content.add().height(6).row();
        for (int i = 0; i < runModel.log().size(); i++) {
            int row = i;
            content.add(label(() -> row < runModel.log().size() ? runModel.log().get(row) : "", dimStyle))
                    .left().row();
        }
        TextButton skip = new TextButton("Skip to end", buttonStyle);
        skip.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                session.finishRun();
                refresh(true);
            }
        });
        content.add(skip).left().padTop(6).row();
    }

    private TextButton stepper(String text, Runnable change) {
        TextButton b = new TextButton(text, buttonStyle);
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                change.run();
                refresh(false);
            }
        });
        return b;
    }

    /** docs/21 layout: one line per member (click to expand), warnings in
     *  orange; the expanded member shows its detail lines and job buttons. */
    private void rebuildPersonnel() {
        Label.LabelStyle warnStyle = new Label.LabelStyle(font, new Color(1f, 0.6f, 0.4f, 1f));
        if (personnelTab == PersonnelTab.DESERTERS) {
            for (int i = 0; i < personnel.deserters().size(); i++) {
                int row = i;
                content.add(label(() -> personnel.deserters().get(row).text(), textStyle)).left().row();
            }
            if (personnel.deserters().isEmpty()) {
                content.add(new Label("Nobody has deserted.", dimStyle)).left();
            }
            return;
        }
        for (int i = 0; i < personnel.members().size(); i++) {
            int row = i;
            Supplier<PersonnelPanelModel.MemberRow> r = () -> personnel.members().get(row);
            String id = r.get().id();
            Label summary = label(() -> r.get().summary(), textStyle);
            summary.setWrap(true);
            summary.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    expandedId = id.equals(expandedId) ? null : id;
                    refresh(true);
                }
            });
            content.add(summary).left().fillX().expandX().row();
            content.add(label(() -> r.get().warnings().isEmpty() ? "" : "! " + String.join(", ",
                    r.get().warnings()), warnStyle)).left().row();
            for (int d = 0; d < r.get().details().size(); d++) {
                int line = d;
                Label detail = label(() -> r.get().details().get(line), dimStyle);
                detail.setWrap(true);
                content.add(detail).left().fillX().padLeft(12).row();
            }
            if (!r.get().jobs().isEmpty()) {
                Table jobs = new Table();
                for (int j = 0; j < r.get().jobs().size(); j++) {
                    int job = j;
                    jobs.add(button(() -> r.get().jobs().get(job))).padRight(4).padBottom(2);
                    if (j % 4 == 3) {
                        jobs.row();
                    }
                }
                content.add(jobs).left().padLeft(12).row();
            }
            content.add().height(6).row();
        }
        if (personnel.members().isEmpty()) {
            content.add(new Label("Nobody matches.", dimStyle)).left();
        }
    }

    private void rebuildStrip() {
        for (int i = 0; i < model.roles().size(); i++) {
            int row = i;
            Supplier<TownPanelModel.RoleRow> r = () -> model.roles().get(row);
            strip.add(label(() -> r.get().role(), dimStyle)).padRight(4);
            strip.add(button(() -> r.get().remove())).width(28);
            strip.add(label(() -> " " + r.get().workers() + "/" + r.get().capacity() + " ", textStyle));
            strip.add(button(() -> r.get().add())).width(28).padRight(12);
        }
        strip.row();
        strip.add(label(() -> model.population(), dimStyle)).colspan(4 * model.roles().size()).left().padTop(4);
        strip.row();
        strip.add(label(() -> "idle " + model.idle() + "   morale " + model.morale()
                + (model.hungry() > 0 ? "   hungry " + model.hungry() : "") + "   defence "
                + model.defence() + "   maintained " + model.maintained() + "   " + model.production(),
                dimStyle)).colspan(4 * model.roles().size()).left().padTop(4);
    }

    private Label label(Supplier<String> text, Label.LabelStyle style) {
        Label l = new Label(text.get(), style);
        updaters.add(() -> l.setText(text.get()));
        return l;
    }

    private TextButton button(Supplier<TownPanelModel.Action> action) {
        TownPanelModel.Action initial = action.get();
        TextButton b = new TextButton(initial.label(), buttonStyle);
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                TownPanelModel.Action a = action.get();
                if (a != null && a.enabled()) {
                    send(a.command());
                }
            }
        });
        updaters.add(() -> {
            TownPanelModel.Action a = action.get();
            if (a != null) {
                b.setText(a.label());
                b.setDisabled(!a.enabled());
            }
        });
        return b;
    }

    /** docs/18 §Rules: the hero's classes are chosen once, main then
     *  second, before the town is played. */
    private void syncClassDialog() {
        boolean needed = model.heroNeedsClasses();
        if (!needed) {
            if (classDialog != null) {
                classDialog.remove();
                classDialog = null;
            }
            return;
        }
        if (classDialog != null) {
            return;
        }
        classDialog = new Table();
        classDialog.setBackground(tint(0.05f, 0.05f, 0.06f, 0.97f));
        classDialog.pad(16);
        rebuildClassDialog();
        float w = stage.getViewport().getWorldWidth();
        float h = stage.getViewport().getWorldHeight();
        classDialog.setBounds(w * 0.1f, h * 0.15f, w * 0.8f, h * 0.7f);
        stage.addActor(classDialog);
    }

    private void rebuildClassDialog() {
        classDialog.clearChildren();
        classDialog.top();
        String title = chosenMainClass == null ? "Choose your hero's main class"
                : "Main class: " + TownPanelModel.name(chosenMainClass) + ". Choose a second class";
        classDialog.add(new Label(title, textStyle)).colspan(4).padBottom(12).row();
        int column = 0;
        for (People.ClassDef c : model.heroClasses()) {
            TextButton b = new TextButton(TownPanelModel.name(c.id()) + " (" + c.role() + ")", buttonStyle);
            b.setDisabled(c.id().equals(chosenMainClass));
            b.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (c.id().equals(chosenMainClass)) {
                        return;
                    }
                    if (chosenMainClass == null) {
                        chosenMainClass = c.id();
                        rebuildClassDialog();
                    } else {
                        String main = chosenMainClass;
                        chosenMainClass = null;
                        send(new Command.ChooseHeroClasses(main, c.id()));
                    }
                }
            });
            classDialog.add(b).fillX().pad(2);
            if (++column % 4 == 0) {
                classDialog.row();
            }
        }
    }

    @Override
    public void render(float delta) {
        // clear first: without it the previous screen's pixels stay visible
        Gdx.gl.glClearColor(0.02f, 0.02f, 0.03f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (session != null) {
            sinceRefresh += delta;
            if (sinceRefresh >= REFRESH_SECONDS) {
                sinceRefresh = 0;
                refresh(false);
            }
            if (messageLeft > 0) {
                messageLeft -= delta;
                if (messageLeft <= 0) {
                    message.setText("");
                }
            }
        }
        stage.act(delta);
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
        if (panel != null) {
            layoutPanel();
        }
    }

    @Override
    public void pause() {
    }

    @Override
    public void resume() {
    }

    @Override
    public void hide() {
    }

    @Override
    public void dispose() {
        stage.dispose();
        if (white != null) {
            white.dispose();
        }
        font.dispose();
    }

    /** Test accessor (rules/03 cat. 5: UI state is asserted, not guessed). */
    Stage stageForTest() {
        return stage;
    }

    /** Test accessors for the panel (docs/18). */
    TownPanelModel modelForTest() {
        return model;
    }

    void refreshForTest(Tab newTab) {
        tab = newTab;
        refresh(true);
    }

    /** Test seams for the personnel panel (docs/21). */
    void toggleForTest(Mode wanted) {
        toggle(wanted);
    }

    void expandForTest(String memberId) {
        expandedId = memberId;
        refresh(true);
    }

    PersonnelPanelModel personnelForTest() {
        return personnel;
    }

    boolean panelVisibleForTest() {
        return panel.isVisible();
    }

    Mode modeForTest() {
        return mode;
    }

    Table contentForTest() {
        return content;
    }

    Label messageForTest() {
        return message;
    }
}
