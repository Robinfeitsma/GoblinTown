package dev.goblintown.gfx;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.goblintown.sim.Balance;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.event.SimEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/11 §Timeline + §Call to action under the GL shim (rules/03 cat. 6):
 * the report view pages through its timeline building only the visible
 * rows, shows the empty message without a pager, and its CTA requests the
 * switch to town.
 */
class ReturnReportViewTest {

    private static HeadlessApplication app;
    private static final long TPS = Balance.TICKS_PER_SECOND;

    @BeforeAll
    static void boot() {
        app = new HeadlessApplication(new ApplicationListener() {
            @Override public void create() { }
            @Override public void render() { }
            @Override public void resize(int width, int height) { }
            @Override public void pause() { }
            @Override public void resume() { }
            @Override public void dispose() { }
        }, new HeadlessApplicationConfiguration());
        HeadlessGl.install();
    }

    private static ReturnReportView view(List<SimEvent> events) {
        ReturnReport report = new ReturnReport(10 * 3600 * TPS, Map.of("wood", 0L), events,
                0, 0, events.size(), 0, 0, 0, 0, 0, Map.of(), 0, 0);
        ReturnReportView view = new ReturnReportView(report,
                new ReturnReportText(report, 0L, 0L, false, ZoneOffset.UTC));
        view.show();
        return view;
    }

    /** n level-ups, one per minute from 00:01 — distinct, ordered rows. */
    private static List<SimEvent> levelUps(int n) {
        List<SimEvent> events = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            events.add(new SimEvent.RoleLevelUp(i * 60 * TPS, "gatherer", i + 1));
        }
        return events;
    }

    @Test
    void pagesThroughTheTimelineBuildingOnlyVisibleRows() {
        int pageSize = ReturnReportView.TIMELINE_PAGE_SIZE;
        int n = 2 * pageSize + 5; // three pages, the last one partial
        ReturnReportView view = view(levelUps(n));
        try {
            assertThat(view.pageCount()).isEqualTo(3);
            assertThat(view.pageLabelForTest()).isEqualTo("page 1 of 3");
            assertThat(view.visibleRowsForTest()).hasSize(pageSize)
                    .first().isEqualTo("00:01  gatherer reached level 2");
            assertThat(view.headlineForTest()).isEqualTo("Away 10h 00m · " + n + " level-ups");

            view.showPage(1);
            assertThat(view.pageLabelForTest()).isEqualTo("page 2 of 3");
            assertThat(view.visibleRowsForTest()).hasSize(pageSize).first()
                    .isEqualTo(String.format("00:%02d  gatherer reached level %d",
                            pageSize + 1, pageSize + 2));

            view.showPage(99); // "last" and out-of-range clamp to the final page
            assertThat(view.pageForTest()).isEqualTo(2);
            assertThat(view.visibleRowsForTest()).hasSize(5).last()
                    .isEqualTo(String.format("00:%02d  gatherer reached level %d", n, n + 1));

            view.showPage(-1);
            assertThat(view.pageForTest()).isZero();

            view.render(1f / 60f); // must not throw under the shim
            view.resize(800, 600);
        } finally {
            view.dispose();
        }
    }

    @Test
    void emptyTimelineShowsTheMessageAndNoPager() {
        ReturnReportView view = view(List.of());
        try {
            assertThat(view.visibleRowsForTest()).containsExactly(ReturnReportText.EMPTY_TIMELINE);
            assertThat(view.pageLabelForTest()).isNull();
            assertThat(view.ctaForTest().getText().toString())
                    .isEqualTo(ReturnReportView.CTA_BACK_TO_TOWN);
        } finally {
            view.dispose();
        }
    }

    @Test
    void ctaRequestsBackToTown() {
        ReturnReportView view = view(levelUps(1));
        try {
            assertThat(view.continueRequested()).isFalse();
            view.ctaForTest().fire(new ChangeListener.ChangeEvent());
            assertThat(view.continueRequested()).isTrue();
        } finally {
            view.dispose();
        }
    }

    @AfterAll
    static void shutDown() {
        if (app != null) {
            app.exit();
        }
        HeadlessGl.restore();
    }
}
