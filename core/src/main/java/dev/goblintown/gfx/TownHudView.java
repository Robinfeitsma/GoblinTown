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
 * and time controls (docs/18). Reads snapshots and a {@link TownPanelModel};
 * every button sends one {@link Command} through the {@link GameSession}
 * (input → commands; the screen owns no game truth). Without a bound
 * session (tests, fixtures) it is the read-only stock/tier skeleton.
 */
final class TownHudView implements com.badlogic.gdx.Screen {

    /** How often the panel re-derives its rows (presentation only). */
    private static final float REFRESH_SECONDS = 0.25f;
    private static final float MESSAGE_SECONDS = 4f;

    enum Tab { BUILD, SITES, TOWN }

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
                panel.setVisible(!panel.isVisible());
            }
        });
        top.add(toggle).padLeft(16);
        stage.addActor(top);
        syncSpeed();

        panel = new Table();
        panel.setBackground(tint(0.07f, 0.07f, 0.08f, 0.92f));
        panel.top().pad(8);
        Table tabs = new Table();
        for (Tab t : Tab.values()) {
            TextButton b = new TextButton(TownPanelModel.name(t.name().toLowerCase()), buttonStyle);
            b.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    tab = t;
                    refresh(true);
                }
            });
            tabButtons.add(b);
            tabs.add(b).width(90).padRight(4);
        }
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
                    panel.setVisible(!panel.isVisible());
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
        for (int i = 0; i < tabButtons.size(); i++) {
            tabButtons.get(i).setProgrammaticChangeEvents(false);
            tabButtons.get(i).setChecked(Tab.values()[i] == tab);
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
                for (TownPanelModel.TownRow r : model.town()) {
                    sb.append('|').append(r.id()).append(r.upgrade() != null).append(r.recruit() != null)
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
                for (int i = 0; i < model.town().size(); i++) {
                    int row = i;
                    Supplier<TownPanelModel.TownRow> r = () -> model.town().get(row);
                    content.add(label(() -> r.get().name() + (r.get().maintained() ? "  (maintained)" : ""),
                            textStyle)).left().row();
                    content.add(label(() -> r.get().effect(), dimStyle)).left().row();
                    if (r.get().upgrade() != null) {
                        content.add(button(() -> r.get().upgrade())).left().row();
                    }
                    if (r.get().recruit() != null) {
                        content.add(button(() -> r.get().recruit())).left().row();
                    }
                    if (r.get().note() != null) {
                        content.add(label(() -> r.get().note() == null ? "" : r.get().note(), dimStyle))
                                .left().row();
                    }
                    content.add().height(8).row();
                }
        }
        for (int i = 0; i < model.roles().size(); i++) {
            int row = i;
            Supplier<TownPanelModel.RoleRow> r = () -> model.roles().get(row);
            strip.add(label(() -> r.get().role(), dimStyle)).padRight(4);
            strip.add(button(() -> r.get().remove())).width(28);
            strip.add(label(() -> " " + r.get().workers() + "/" + r.get().capacity() + " ", textStyle));
            strip.add(button(() -> r.get().add())).width(28).padRight(12);
        }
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

    Table contentForTest() {
        return content;
    }

    Label messageForTest() {
        return message;
    }
}
