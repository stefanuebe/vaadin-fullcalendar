package org.vaadin.stefan.ui.view.testviews;

import org.vaadin.stefan.fullcalendar.option.ComponentResourceColumn;
import org.vaadin.stefan.fullcalendar.option.ResourceColumn;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.Route;
import org.vaadin.stefan.fullcalendar.*;
import org.vaadin.stefan.fullcalendar.dataprovider.InMemoryEntryProvider;
import org.vaadin.stefan.ui.layouts.TestLayout;
import org.vaadin.stefan.ui.menu.MenuItem;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Test view for component resource columns (UC-024).
 * <p>
 * Verifies:
 * <ul>
 *   <li>DatePicker and TextField render in resource cells</li>
 *   <li>Components are interactive</li>
 *   <li>Components survive view changes</li>
 *   <li>Add/remove resource creates/destroys components, also in the browser DOM (remove all, and a resource
 *   removed and re-added with the same id in one request)</li>
 *   <li>Refresh, refresh all and setting the columns again show the new components in the cells</li>
 *   <li>Swapped component columns and a group column declared last show each component under its own header</li>
 *   <li>Detach/reattach preserves component state</li>
 *   <li>A resource added and removed before attach does not create the client calendar early (part of every test's
 *   setup)</li>
 * </ul>
 * <p>
 * Route: /test/component-resource-columns
 */
@Route(value = "component-resource-columns", layout = TestLayout.class)
@MenuItem(label = "Component Resource Columns")
public class ComponentResourceColumnsTestView extends VerticalLayout {

    private final FullCalendarScheduler calendar;
    private final ComponentResourceColumn<DatePicker> dateColumn;
    private final ComponentResourceColumn<TextField> notesColumn;
    private final Span stateSpan;

    public ComponentResourceColumnsTestView() {
        setSizeFull();
        setPadding(true);

        add(new H2("Component Resource Columns"));
        add(new Paragraph("A scheduler with DatePicker and TextField component columns."));

        stateSpan = new Span("");
        stateSpan.setId("component-state");
        add(stateSpan);

        // Build scheduler
        calendar = new FullCalendarScheduler();
        calendar.options().setSchedulerLicenseKey(Scheduler.DEVELOPER_LICENSE_KEY);
        calendar.getElement().setAttribute("data-testid", "calendar");
        calendar.options().setInitialDate(LocalDate.of(2025, 3, 3));
        calendar.options().setInitialView(SchedulerView.RESOURCE_TIMELINE_WEEK);

        // Component columns
        dateColumn = new ComponentResourceColumn<>("deadline", "Deadline",
                resource -> {
                    DatePicker picker = new DatePicker();
                    picker.setWidth("130px");
                    DatePicker.DatePickerI18n i18n = new DatePicker.DatePickerI18n();
                    i18n.setDateFormat("yyyy-MM-dd");
                    picker.setI18n(i18n);
                    picker.getElement().setAttribute("data-testid",
                            "datepicker-" + resource.getId());
                    return picker;
                });

        notesColumn = new ComponentResourceColumn<>("notes", "Notes",
                resource -> {
                    TextField field = new TextField();
                    field.setWidth("120px");
                    field.setPlaceholder("Notes...");
                    field.getElement().setAttribute("data-testid",
                            "textfield-" + resource.getId());
                    return field;
                });

        calendar.options().setResourceColumns(List.of(
                new ResourceColumn("title", "Name").withWidth(150),
                dateColumn.withWidth(160),
                notesColumn.withWidth(150)
        ));

        // Resources
        Resource resA = new Resource("res-a", "Alice", "#3788d8");
        Resource resB = new Resource("res-b", "Bob", "#e53935");
        Resource resParent = new Resource("res-parent", "Building", null);
        Resource resChild = new Resource("res-child", "Floor 1", null);
        resParent.addChild(resChild);

        calendar.addResources(resA, resB, resParent);

        // Removing a resource before the calendar is in the browser must not create the client calendar early.
        // The removal of its components reaches the client before the snippet callbacks of the columns do.
        Resource removedBeforeAttach = new Resource("res-removed", "Removed", null);
        calendar.addResource(removedBeforeAttach);
        calendar.removeResource(removedBeforeAttach);

        // Entry for visual context
        ResourceEntry entry = new ResourceEntry();
        entry.setTitle("Meeting");
        entry.setStart(LocalDateTime.of(2025, 3, 3, 10, 0));
        entry.setEnd(LocalDateTime.of(2025, 3, 3, 12, 0));
        entry.addResources(resA);
        calendar.getEntryProvider().asInMemory().getItems().add(entry);

        calendar.setSizeFull();
        add(calendar);
        setFlexGrow(1, calendar);

        // Action buttons
        Button addResourceBtn = new Button("Add Resource", e -> {
            Resource newRes = new Resource("res-new", "Charlie", "#4caf50");
            calendar.addResource(newRes);
        });
        addResourceBtn.setId("btn-add-resource");

        Button removeResourceBtn = new Button("Remove Bob", e -> {
            calendar.getResourceById("res-b").ifPresent(calendar::removeResource);
        });
        removeResourceBtn.setId("btn-remove-resource");

        // removes Bob and adds a new resource with the same id in the same round trip
        Button replaceResourceBtn = new Button("Replace Bob", e -> {
            calendar.getResourceById("res-b").ifPresent(calendar::removeResource);
            calendar.addResource(new Resource("res-b", "Bob 2", "#e53935"));
        });
        replaceResourceBtn.setId("btn-replace-resource");

        // as above, but an earlier resource change in the same request has already scheduled the resource update
        Button addThenReplaceBtn = new Button("Add Charlie, Replace Bob", e -> {
            calendar.addResource(new Resource("res-new", "Charlie", "#4caf50"));
            calendar.getResourceById("res-b").ifPresent(calendar::removeResource);
            calendar.addResource(new Resource("res-b", "Bob 2", "#e53935"));
        });
        addThenReplaceBtn.setId("btn-add-then-replace-resource");

        Button removeAllBtn = new Button("Remove All", e -> calendar.removeAllResources());
        removeAllBtn.setId("btn-remove-all-resources");

        Button refreshBobBtn = new Button("Refresh Bob", e ->
                calendar.getResourceById("res-b").ifPresent(notesColumn::refresh));
        refreshBobBtn.setId("btn-refresh-resource");

        // sets the same columns again, which destroys and re-creates all components
        Button resetColumnsBtn = new Button("Set Columns Again", e ->
                calendar.options().setResourceColumns(List.of(
                        new ResourceColumn("title", "Name").withWidth(150),
                        dateColumn.withWidth(160),
                        notesColumn.withWidth(150))));
        resetColumnsBtn.setId("btn-reset-columns");

        // swaps the two component columns
        Button swapColumnsBtn = new Button("Swap Component Columns", e ->
                calendar.options().setResourceColumns(List.of(
                        new ResourceColumn("title", "Name").withWidth(150),
                        notesColumn.withWidth(150),
                        dateColumn.withWidth(160))));
        swapColumnsBtn.setId("btn-swap-columns");

        // adds a group column after the component columns. FullCalendar renders it first.
        Button groupColumnBtn = new Button("Add Group Column", e ->
                calendar.options().setResourceColumns(List.of(
                        new ResourceColumn("title", "Name").withWidth(150),
                        dateColumn.withWidth(160),
                        notesColumn.withWidth(150),
                        new ResourceColumn("dept", "Dept").withGroup(true))));
        groupColumnBtn.setId("btn-group-column");

        Button refreshAllBtn = new Button("Refresh All", e -> notesColumn.refreshAll());
        refreshAllBtn.setId("btn-refresh-all");

        Button detachBtn = new Button("Detach Calendar", e -> {
            remove(calendar);
        });
        detachBtn.setId("btn-detach");

        Button reattachBtn = new Button("Reattach Calendar", e -> {
            add(calendar);
            setFlexGrow(1, calendar);
        });
        reattachBtn.setId("btn-reattach");

        Button readStateBtn = new Button("Read State", e -> {
            StringBuilder sb = new StringBuilder();
            dateColumn.getComponents().forEach((id, picker) -> {
                sb.append("date[").append(id).append("]=").append(picker.getValue()).append(";");
            });
            notesColumn.getComponents().forEach((id, field) -> {
                sb.append("notes[").append(id).append("]=").append(field.getValue()).append(";");
            });
            stateSpan.setText(sb.toString());
        });
        readStateBtn.setId("btn-read-state");

        add(new HorizontalLayout(addResourceBtn, removeResourceBtn, replaceResourceBtn, addThenReplaceBtn, removeAllBtn,
                refreshBobBtn, refreshAllBtn, resetColumnsBtn, swapColumnsBtn, groupColumnBtn, detachBtn, reattachBtn, readStateBtn));
    }
}
