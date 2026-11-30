package org.vaadin.stefan.fullcalendar;

import com.vaadin.browserless.BrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.internal.PendingJavaScriptInvocation;
import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsSnippets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.vaadin.stefan.fullcalendar.option.JsCallback;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * With snippets in the initial options, the client creates its calendar only once {@code initWithFunctions} brought
 * them. A client call that reaches the client before it would create the calendar without them, so the calendar holds
 * its calls back until the initial options are sent (#486).
 */
class SnippetCallOrderTest extends BrowserlessTest {

    @JsDefinition
    public interface Snippets extends JsSnippets {
        @JsExpression("return function() { return 'x'; };")
        JsFunction dayCellClass();
    }

    private static final String INIT = "initWithFunctions";

    private FullCalendar calendar;
    private UI ui;

    @BeforeEach
    void setUp() {
        calendar = new FullCalendar();
        ui = UI.getCurrent();
    }

    /** Runs what the server does before its response and returns the client calls in their order. */
    private List<String> respond() {
        ui.getInternals().getStateTree().runExecutionsBeforeClientResponse();
        List<String> calls = new ArrayList<>();
        for (PendingJavaScriptInvocation invocation : ui.getInternals().dumpPendingJavaScriptInvocations()) {
            String function = invocation.getInvocation().getExpression().contains("this.initCalendar()")
                    ? INIT
                    : ClientCalls.functionName(invocation);
            if (function != null) {
                calls.add(function);
            }
        }
        return calls;
    }

    private void setSnippetOption() {
        calendar.options().setDayCellClass(JsCallback.of(Snippets.class));
    }

    private static void assertBefore(List<String> calls, String first, String second) {
        assertTrue(calls.contains(first) && calls.contains(second), calls.toString());
        assertTrue(calls.indexOf(first) < calls.indexOf(second), calls.toString());
    }

    @Test
    void callsBeforeTheFirstAttach_followTheSnippetsOfTheInitialOptions() {
        setSnippetOption();
        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);
        calendar.addRemoteEntrySource(new JsonFeedEntrySource("/feed")
                .withFailure(JsCallback.of(JsFunction.of("return function() {};"))));

        ui.add(calendar);
        List<String> calls = respond();

        assertEquals(INIT, calls.getFirst(), calls.toString());
        assertBefore(calls, "changeView", "addEventSource");
    }

    @Test
    void callsWhileDetached_followTheSnippetsOfTheInitialOptions_onTheNextAttach() {
        setSnippetOption();
        ui.add(calendar);
        respond();
        ui.remove(calendar);
        respond();

        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);
        ui.add(calendar);
        List<String> calls = respond();

        assertBefore(calls, INIT, "changeView");
    }

    /** The call is made in the round trip of the detach, before the response tells the server the element is gone. */
    @Test
    void callsInTheRoundTripOfTheDetach_followTheSnippetsOfTheInitialOptions_onTheNextAttach() {
        setSnippetOption();
        ui.add(calendar);
        respond();

        ui.remove(calendar);
        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);
        respond();
        ui.add(calendar);
        List<String> calls = respond();

        assertBefore(calls, INIT, "changeView");
    }

    @Test
    void callsAfterTheInitialOptions_areSentWithoutTheInitialOptionsAgain() {
        setSnippetOption();
        ui.add(calendar);
        respond();

        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);

        assertEquals(List.of("changeView"), respond());
    }

    /** Flow keeps the client element, so the calendar is there and the call goes out once. */
    @Test
    void callsWhileDetached_inADetachAndAttachOfOneRoundTrip_areSentOnce() {
        setSnippetOption();
        ui.add(calendar);
        respond();

        ui.remove(calendar);
        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);
        ui.add(calendar);
        List<String> calls = respond();

        assertEquals(1, calls.stream().filter("changeView"::equals).count(), calls.toString());
        assertFalse(calls.contains(INIT), calls.toString());
    }

    @Test
    void withoutSnippets_theCallsAreSentAsBefore() {
        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);

        ui.add(calendar);

        assertEquals(List.of("changeView"), respond());
        assertFalse(calendar.getElement().getPropertyRaw("initialOptions").toString().contains("__awaitFunctions"));
    }
}
