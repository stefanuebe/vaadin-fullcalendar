package org.vaadin.stefan.fullcalendar;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinSession;
import elemental.json.JsonArray;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A scheduler in a view kept with {@code @PreserveOnRefresh} moves to a new UI on a reload, and the browser creates a
 * new calendar element. Flow reports that attach as initial attach, as it does for a client resync. The new element
 * needs the resources too (#499).
 */
class SchedulerMoveToNewUiTest {

    private FullCalendarScheduler calendar;
    private UI ui;

    @BeforeEach
    void setUp() {
        calendar = new FullCalendarScheduler();

        // The tests run no browser. A UI with a session that counts as locked is enough to attach the calendar and to
        // run the response.
        ui = new UI();
        ui.getInternals().setSession(new VaadinSession(null) {
            @Override
            public boolean hasLock() {
                return true;
            }
        });
        calendar.addResource(new Resource("a", "A", null));
        ui.add(calendar);
        assertEquals(List.of("a"), respond(ui));
    }

    @Test
    void moveToNewUi_sendsTheResourcesAgain() {
        UI newUi = moveToNewUi();

        assertEquals(List.of("a"), respond(newUi));
    }

    @Test
    void resourceWriteWithoutResponseBeforeTheMove_reachesTheNewClient() {
        // no response goes out in the old UI, for example a change in ui.access without push
        calendar.addResource(new Resource("b", "B", null));

        UI newUi = moveToNewUi();

        assertEquals(List.of("a", "b"), respond(newUi).stream().sorted().toList());
    }

    @Test
    void clientResync_sendsTheResourcesAgain() {
        // on a resync the client rebuilds every element, and Flow attaches the calendar again in the same UI
        ui.getInternals().getStateTree().prepareForResync();

        assertEquals(List.of("a"), respond(ui));
    }

    /** Runs what the server does before its response and returns the ids of the resources sent with addResources. */
    private List<String> respond(UI target) {
        target.getInternals().getStateTree().runExecutionsBeforeClientResponse();

        return target.getInternals().dumpPendingJavaScriptInvocations().stream()
                .filter(invocation -> invocation.getInvocation().getExpression().contains(".addResources("))
                .flatMap(invocation -> invocation.getInvocation().getParameters().stream())
                .filter(argument -> argument instanceof JsonArray)
                .map(argument -> (JsonArray) argument)
                .flatMap(array -> IntStream.range(0, array.length()).mapToObj(i -> array.getObject(i).getString("id")))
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
