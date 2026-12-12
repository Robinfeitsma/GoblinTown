package dev.goblintown.gfx;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.event.SimEvent;

import java.util.List;

/**
 * Return-report screen (docs/11 §Timeline, §Call to action; scene2d per
 * docs/10 OQ-3): headline, paged timeline, one call-to-action button. Reads
 * only the report and its text form; issues no {@code Command}.
 *
 * <p>Only the visible page's rows exist as widgets (virtualized). The CTA
 * does not switch screens itself: it raises a flag the game polls in
 * {@code render()}, so the stage is never disposed from inside its own
 * input dispatch.
 */
final class ReturnReportView implements Screen {

    /** docs/11 table, PLACEHOLDER: rows per timeline page. */
    static final int TIMELINE_PAGE_SIZE = 20;

    static final String CTA_BACK_TO_TOWN = "Back to town";

    private final ReturnReport report;
    private final ReturnReportText text;

    private Stage stage;
    private BitmapFont font;
    private Label.LabelStyle labelStyle;
    private Table rows;
    private Label pageLabel;
    private Label headline;
    private TextButton cta;
    private int page;
    private boolean continueRequested;

    ReturnReportView(ReturnReport report, ReturnReportText text) {
        this.report = report;
        this.text = text;
    }

    @Override
    public void show() {
        stage = new Stage(new ScreenViewport());
        font = new BitmapFont();
        labelStyle = new Label.LabelStyle(font, Color.WHITE);
        TextButton.TextButtonStyle buttonStyle = new TextButton.TextButtonStyle();
        buttonStyle.font = font;
        buttonStyle.fontColor = Color.GOLD;
        buttonStyle.overFontColor = Color.WHITE;

        Table root = new Table();
        root.setFillParent(true);
        root.top().left().pad(16);

        headline = new Label(text.headline(), labelStyle);
        headline.setWrap(true);
        root.add(headline).growX().left().colspan(5).padBottom(16).row();

        rows = new Table();
        rows.top().left();
        root.add(rows).grow().left().top().colspan(5).row();

        if (!report.events().isEmpty()) {
            root.add(pagerButton("|<", buttonStyle, () -> showPage(0))).left().padRight(12);
            root.add(pagerButton("<", buttonStyle, () -> showPage(page - 1))).left().padRight(12);
            pageLabel = new Label("", labelStyle);
            root.add(pageLabel).left().padRight(12);
            root.add(pagerButton(">", buttonStyle, () -> showPage(page + 1))).left().padRight(12);
            root.add(pagerButton(">|", buttonStyle, () -> showPage(pageCount() - 1))).left().expandX();
            root.row();
        }

        cta = new TextButton(CTA_BACK_TO_TOWN, buttonStyle);
        cta.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                continueRequested = true;
            }
        });
        root.add(cta).left().colspan(5).padTop(16);

        stage.addActor(root);
        showPage(0);
        Gdx.input.setInputProcessor(stage);
    }

    /** Pages in the timeline; at least one (the empty message). */
    int pageCount() {
        int n = report.events().size();
        return Math.max(1, (n + TIMELINE_PAGE_SIZE - 1) / TIMELINE_PAGE_SIZE);
    }

    /** Shows page {@code p} (clamped), rebuilding only its rows. */
    void showPage(int p) {
        page = Math.max(0, Math.min(p, pageCount() - 1));
        rows.clearChildren();
        List<SimEvent> events = report.events();
        if (events.isEmpty()) {
            rows.add(new Label(ReturnReportText.EMPTY_TIMELINE, labelStyle)).left();
            return;
        }
        int from = page * TIMELINE_PAGE_SIZE;
        int to = Math.min(events.size(), from + TIMELINE_PAGE_SIZE);
        for (SimEvent event : events.subList(from, to)) {
            rows.add(new Label(text.row(event), labelStyle)).left().row();
        }
        pageLabel.setText("page " + (page + 1) + " of " + pageCount());
    }

    /** True once the player clicked the call to action. */
    boolean continueRequested() {
        return continueRequested;
    }

    private static TextButton pagerButton(String caption, TextButton.TextButtonStyle style,
                                          Runnable action) {
        TextButton button = new TextButton(caption, style);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    @Override
    public void render(float delta) {
        // clear first: without it the previous screen's pixels stay visible
        Gdx.gl.glClearColor(0.02f, 0.02f, 0.03f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(delta);
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }

    @Override
    public void pause() {
    }

    @Override
    public void resume() {
    }

    @Override
    public void hide() {
        if (Gdx.input.getInputProcessor() == stage) {
            Gdx.input.setInputProcessor(null);
        }
    }

    @Override
    public void dispose() {
        stage.dispose();
        font.dispose();
    }

    // --- test accessors (rules/03 cat. 5: UI state is asserted, not guessed)

    int pageForTest() {
        return page;
    }

    List<String> visibleRowsForTest() {
        List<String> texts = new java.util.ArrayList<>();
        for (Actor actor : rows.getChildren()) {
            if (actor instanceof Label label) {
                texts.add(label.getText().toString());
            }
        }
        return texts;
    }

    String headlineForTest() {
        return headline.getText().toString();
    }

    String pageLabelForTest() {
        return pageLabel == null ? null : pageLabel.getText().toString();
    }

    TextButton ctaForTest() {
        return cta;
    }
}
