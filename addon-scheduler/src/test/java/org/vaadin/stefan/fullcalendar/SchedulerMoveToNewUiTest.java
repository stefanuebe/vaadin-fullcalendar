package org.vaadin.stefan.fullcalendar;

import com.vaadin.browserless.BrowserlessTest;
import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A scheduler in a view kept with {@code @PreserveOnRefresh} moves to a new UI on a reload, and the browser creates a
 * new calendar element. Flow reports that attach as initial attach, as it does for a client resync. The new element
 * needs the resources too (#499).
 */
class SchedulerMoveToNewUiTest extends BrowserlessTest {

    private FullCalendarScheduler calendar;
    private UI ui;

    @BeforeEach
    void setUp() {
        calendar = new FullCalendarScheduler();
        ui = UI.getCurrent();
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
                .filter(argument -> argument instanceof ArrayNode)
                .flatMap(array -> ((ArrayNode) array).valueStream())
                .map(resource -> resource.get("id").asString())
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
