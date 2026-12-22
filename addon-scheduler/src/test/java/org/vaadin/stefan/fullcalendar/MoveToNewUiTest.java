package org.vaadin.stefan.fullcalendar;

import com.vaadin.browserless.BrowserlessTest;
import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A calendar in a view kept with {@code @PreserveOnRefresh} moves to a new UI on a reload, and the browser creates a
 * new calendar element. Flow reports that attach as initial attach, as it does for a client resync. The new element
 * needs the options, the current view, the date and the remote entry sources too (#503).
 * <p>
 * {@code preserve-on-refresh.spec.js} checks the same in the browser, the date included.
 * <p>
 * The test is about the core {@link FullCalendar}, but lives in this module, because browserless tests need JUnit 6,
 * which only this module uses on the 7.x line.
 */
class MoveToNewUiTest extends BrowserlessTest {

    private FullCalendar calendar;
    private UI ui;

    @BeforeEach
    void setUp() {
        calendar = new FullCalendar();
        ui = UI.getCurrent();
        calendar.addRemoteEntrySource(new JsonFeedEntrySource("/feed.json").withId("feed"));
        ui.add(calendar);
        respond(ui);
        // not the default month view, so the restore call shows the switch
        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);
        // an option set while attached, which only the restore call brings to a new element
        calendar.setOption(FullCalendar.Option.WEEK_NUMBERS, false);
        respond(ui);
    }

    @Test
    void firstAttach_restoresNothing() {
        FullCalendar fresh = new FullCalendar();
        fresh.addRemoteEntrySource(new JsonFeedEntrySource("/feed.json").withId("feed"));
        ui.add(fresh);

        assertEquals(List.of(), respond(ui));
    }

    @Test
    void moveToNewUi_sendsViewAndRemoteEntrySourcesAgain() {
        UI newUi = moveToNewUi();

        assertRestored(respond(newUi));
    }

    @Test
    void clientResync_sendsViewAndRemoteEntrySourcesAgain() {
        // on a resync the client rebuilds every element, and Flow attaches the calendar again in the same UI
        ui.getInternals().getStateTree().prepareForResync();

        assertRestored(respond(ui));
    }

    private void assertRestored(List<String> calls) {
        assertEquals(2, calls.size(), calls.toString());
        assertTrue(calls.get(0).startsWith("restoreStateFromServer"), calls.toString());
        // the date comes from the client's datesSet, which a browserless test does not get. The E2E test covers it.
        assertTrue(calls.get(0).contains("timeGridWeek"), calls.toString());
        assertTrue(calls.get(0).contains("\"weekNumbers\":false"), calls.toString());
        assertTrue(calls.get(1).startsWith("restoreEventSources") && calls.get(1).contains("feed"), calls.toString());
    }

    /**
     * Runs what the server does before its response and returns the restore calls sent, each as its name with its
     * arguments.
     */
    private List<String> respond(UI target) {
        target.getInternals().getStateTree().runExecutionsBeforeClientResponse();

        return target.getInternals().dumpPendingJavaScriptInvocations().stream()
                .map(invocation -> invocation.getInvocation())
                .filter(invocation -> invocation.getExpression().contains(".restoreStateFromServer(")
                        || invocation.getExpression().contains(".restoreEventSources("))
                .map(invocation -> (invocation.getExpression().contains(".restoreStateFromServer(")
                        ? "restoreStateFromServer" : "restoreEventSources") + invocation.getParameters())
                .toList();
    }

    /** Moves the calendar to a new UI as Flow does for @PreserveOnRefresh, and returns the new UI. */
    private UI moveToNewUi() {
        calendar.getElement().getNode().removeFromTree(false);
        UI newUi = new UI();
        newUi.getInternals().setSession(ui.getSession());
        newUi.add(calendar);

        return newUi;
    }
}
