package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PreserveOnRefresh;
import com.vaadin.flow.router.Route;
import org.vaadin.stefan.fullcalendar.*;
import org.vaadin.stefan.fullcalendar.option.ComponentResourceColumn;
import org.vaadin.stefan.fullcalendar.option.ResourceColumn;
import org.vaadin.stefan.ui.layouts.TestLayout;
import org.vaadin.stefan.ui.menu.MenuItem;

import java.time.LocalDate;
import java.util.List;

/**
 * Test view for a scheduler that the browser creates again on a reload. The view keeps its components on a refresh.
 * The browser then gets a new calendar element, which needs the resources and the column components again (#499).
 * <p>
 * The scheduler shows the resources Alice and Bob, each with a text field in the component column "Notes".
 * <p>
 * Route: /test/scheduler-preserve-on-refresh
 */
@PreserveOnRefresh
@Route(value = "scheduler-preserve-on-refresh", layout = TestLayout.class)
@MenuItem(label = "Scheduler Preserve On Refresh")
public class SchedulerPreserveOnRefreshTestView extends VerticalLayout {

    public SchedulerPreserveOnRefreshTestView() {
        setSizeFull();
        add(new H2("Scheduler Preserve On Refresh"));

        FullCalendarScheduler calendar = new FullCalendarScheduler();
        calendar.options().setSchedulerLicenseKey(Scheduler.DEVELOPER_LICENSE_KEY);
        calendar.options().setInitialDate(LocalDate.of(2025, 3, 3));
        calendar.options().setInitialView(SchedulerView.RESOURCE_TIMELINE_WEEK);

        ComponentResourceColumn<TextField> notesColumn = new ComponentResourceColumn<>("notes", "Notes", resource -> {
            TextField field = new TextField();
            field.getElement().setAttribute("data-testid", "textfield-" + resource.getId());

            return field;
        });
        calendar.options().setResourceColumns(List.of(new ResourceColumn("title", "Name"), notesColumn.withWidth(150)));
        calendar.addResources(new Resource("res-a", "Alice", null), new Resource("res-b", "Bob", null));

        add(calendar);
        setFlexGrow(1, calendar);
    }
}
