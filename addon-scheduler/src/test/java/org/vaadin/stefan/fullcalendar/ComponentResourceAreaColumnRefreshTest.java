package org.vaadin.stefan.fullcalendar;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.component.textfield.TextField;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ComponentResourceAreaColumn#refresh(Resource)} and {@link ComponentResourceAreaColumn#refreshAll()} take
 * effect when they are called, so later changes in the same request see their result.
 */
class ComponentResourceAreaColumnRefreshTest {

    private FullCalendarScheduler calendar;
    private UI ui;
    private Resource resource;
    private ComponentResourceAreaColumn<TextField> column;
    private final AtomicBoolean callbackReturnsNull = new AtomicBoolean();
    private String failingResourceId;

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
        resource = new Resource("r1", "Room 1", null);
        calendar.addResource(resource);
        column = new ComponentResourceAreaColumn<>("notes", "Notes",
                r -> callbackReturnsNull.get() || r.getId().equals(failingResourceId) ? null : new TextField());
        calendar.setResourceAreaColumns(List.of(new ResourceAreaColumn("title"), column));
        ui.add(calendar);
        respond();
    }

    /** Runs what the server does before its response. */
    private void respond() {
        ui.getInternals().getStateTree().runExecutionsBeforeClientResponse();
        ui.getInternals().dumpPendingJavaScriptInvocations();
    }

    private long componentElementsOf(String resourceId) {
        return calendar.getElement().getChildren()
                .filter(element -> resourceId.equals(element.getAttribute("data-rc-resource-id")))
                .count();
    }

    @Test
    void setUp_hasOneComponentElementForTheResource() {
        assertEquals(1, componentElementsOf("r1"));
    }

    @Test
    void refresh_replacesTheComponentRightAway() {
        TextField old = column.getComponent(resource).orElseThrow();

        column.refresh(resource);

        TextField replacement = column.getComponent(resource).orElseThrow();
        assertNotSame(old, replacement);
        assertFalse(old.getParent().isPresent());
        assertEquals(calendar.getElement(), replacement.getElement().getParent());
    }

    @Test
    void refresh_thenRemoveResource_leavesNoComponent() {
        column.refresh(resource);
        calendar.removeResource(resource);
        respond();

        assertTrue(column.getComponent(resource).isEmpty());
        assertEquals(0, componentElementsOf("r1"));
    }

    @Test
    void refreshAll_replacesTheComponentsRightAway() {
        TextField old = column.getComponent(resource).orElseThrow();

        column.refreshAll();

        TextField replacement = column.getComponent(resource).orElseThrow();
        assertNotSame(old, replacement);
        assertFalse(old.getParent().isPresent());
        assertEquals(calendar.getElement(), replacement.getElement().getParent());
    }

    @Test
    void refresh_whileIteratingTheComponents_doesNotFail() {
        calendar.addResource(new Resource("r2", "Room 2", null));

        assertDoesNotThrow(() -> column.getComponents().keySet().forEach(id ->
                column.refresh(calendar.getResourceById(id).orElseThrow())));
        assertEquals(2, column.getComponents().size());
    }

    /** Passed before #491 as well, kept as a guard for the same request order as the refresh case. */
    @Test
    void refreshAll_thenRemoveResource_leavesNoComponent() {
        column.refreshAll();
        calendar.removeResource(resource);
        respond();

        assertTrue(column.getComponents().isEmpty());
        assertEquals(0, componentElementsOf("r1"));
    }

    @Test
    void refresh_thenColumnsWithoutIt_leavesNoComponentInTheUnboundColumn() {
        column.refresh(resource);
        calendar.setResourceAreaColumns(List.of(new ResourceAreaColumn("title")));
        respond();

        assertFalse(column.isBound());
        assertTrue(column.getComponents().isEmpty());
        assertEquals(0, componentElementsOf("r1"));
    }

    @Test
    void refreshAll_thenColumnsWithoutIt_doesNotFail() {
        column.refreshAll();
        calendar.setResourceAreaColumns(List.of(new ResourceAreaColumn("title")));

        assertDoesNotThrow(this::respond);
        assertTrue(column.getComponents().isEmpty());
        assertEquals(0, componentElementsOf("r1"));
    }

    @Test
    void refreshAll_failingCallback_throwsToTheCaller() {
        callbackReturnsNull.set(true);

        assertThrows(IllegalStateException.class, column::refreshAll);
        assertTrue(column.getComponents().isEmpty());
    }

    @Test
    void refresh_failingCallback_throwsToTheCallerAndLeavesNoComponent() {
        callbackReturnsNull.set(true);

        assertThrows(IllegalStateException.class, () -> column.refresh(resource));
        assertTrue(column.getComponent(resource).isEmpty());
    }

    @Test
    void refreshAll_failingCallbackForOneResource_stillCreatesTheOthers() {
        Resource second = new Resource("r2", "Room 2", null);
        calendar.addResource(second);
        failingResourceId = "r1";

        assertThrows(IllegalStateException.class, column::refreshAll);
        assertTrue(column.getComponent(resource).isEmpty());
        assertTrue(column.getComponent(second).isPresent());
    }
}
