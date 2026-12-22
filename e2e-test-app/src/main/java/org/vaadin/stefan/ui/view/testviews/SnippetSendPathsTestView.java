package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.js.JsSnippets;
import com.vaadin.flow.router.Route;
import org.vaadin.stefan.fullcalendar.Draggable;
import org.vaadin.stefan.fullcalendar.FullCalendarScheduler;
import org.vaadin.stefan.fullcalendar.JsonFeedEntrySource;
import org.vaadin.stefan.fullcalendar.Resource;
import org.vaadin.stefan.fullcalendar.Scheduler;
import org.vaadin.stefan.fullcalendar.SchedulerView;
import org.vaadin.stefan.fullcalendar.option.JsCallback;
import org.vaadin.stefan.ui.layouts.TestLayout;
import org.vaadin.stefan.ui.menu.MenuItem;

import java.time.LocalDate;
import java.util.List;

/**
 * Issue #486: snippet callbacks reach the client on every way the add-on sends them: the initial options, also
 * with other client calls queued before attach, option changes, entry sources (add, set, restore on reattach),
 * resources (add, update, remove) and draggables. Each snippet records its
 * name in {@code window.__snippetsArrived} when the client creates the callback, see
 * {@link SnippetSendPathsTestSnippets}.
 * <p>
 * Route: /test/snippet-send-paths
 */
@Route(value = "snippet-send-paths", layout = TestLayout.class)
@MenuItem(label = "Snippet Send Paths")
public class SnippetSendPathsTestView extends VerticalLayout {

    private static final SnippetSendPathsTestSnippets SNIPPETS = JsSnippets.of(SnippetSendPathsTestSnippets.class);

    public SnippetSendPathsTestView() {
        setSizeFull();
        add(new H2("Snippet callbacks in entry sources, resources and draggables"));

        FullCalendarScheduler calendar = new FullCalendarScheduler();
        calendar.options().setSchedulerLicenseKey(Scheduler.DEVELOPER_LICENSE_KEY);
        calendar.options().setInitialDate(LocalDate.of(2025, 3, 3));
        calendar.options().setInitialView(SchedulerView.RESOURCE_TIMELINE_DAY);
        // a snippet in the initial options, with client calls queued before attach beside it
        calendar.options().setSlotLaneClass(JsCallback.of(SNIPPETS.arrived("option-initial")));
        calendar.changeView(SchedulerView.RESOURCE_TIMELINE_WEEK);

        Resource room = new Resource("room", "Room", null);
        room.setEntryAllow(JsCallback.of(SNIPPETS.arrived("resource-add")));
        Resource hall = new Resource("hall", "Hall", null);
        hall.setEntryAllow(JsCallback.of(SNIPPETS.arrived("resource-add-hall")));
        calendar.addResources(room, hall);

        calendar.addRemoteEntrySource(source("source-add"));

        Div draggable = new Div("Drag me");
        draggable.setId("draggable");
        calendar.addDraggable(new Draggable(draggable)
                .withEventDataCallback(JsCallback.of(SNIPPETS.arrived("draggable"))));

        Button updateResource = new Button("Update resource", e -> {
            room.setEntryAllow(JsCallback.of(SNIPPETS.arrived("resource-update")));
            calendar.updateResource(room);
        });
        updateResource.setId("update-resource");

        Button setOption = new Button("Set option",
                e -> calendar.options().setSlotLaneClass(JsCallback.of(SNIPPETS.arrived("option-set"))));
        setOption.setId("set-option");

        Button removeResource = new Button("Remove resource", e -> calendar.removeResource(hall));
        removeResource.setId("remove-resource");

        Button setSources = new Button("Set sources",
                e -> calendar.setRemoteEntrySources(List.of(source("source-set"))));
        setSources.setId("set-sources");

        Button toggle = new Button("Detach / attach", e -> {
            if (calendar.isAttached()) {
                remove(calendar);
            } else {
                addAndExpand(calendar);
            }
        });
        toggle.setId("toggle");

        add(draggable, setOption, updateResource, removeResource, setSources, toggle);
        addAndExpand(calendar);
    }

    private static JsonFeedEntrySource source(String name) {
        return new JsonFeedEntrySource("/test/api/snippet-send-paths/none")
                .withId(name)
                .withFailure(JsCallback.of(SNIPPETS.arrived(name)));
    }
}
