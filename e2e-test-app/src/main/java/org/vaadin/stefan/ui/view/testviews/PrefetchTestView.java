package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;
import org.vaadin.stefan.fullcalendar.CalendarView;
import org.vaadin.stefan.fullcalendar.CalendarViewImpl;
import org.vaadin.stefan.fullcalendar.CustomCalendarView;
import org.vaadin.stefan.fullcalendar.FullCalendar;
import org.vaadin.stefan.fullcalendar.JsonFactory;
import org.vaadin.stefan.fullcalendar.dataprovider.EntryProvider;
import org.vaadin.stefan.fullcalendar.option.CalendarDuration;
import org.vaadin.stefan.ui.layouts.TestLayout;
import org.vaadin.stefan.ui.menu.MenuItem;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.util.stream.Stream;

/**
 * Test view for the prefetch mode (issue #442): shows the range of the last entry fetch, so the browser test can
 * check how far the client widens it per view. The dates avoid daylight saving time changes, because the client
 * widens the range in the time zone of the browser.
 * <p>
 * Route: /test/prefetch
 */
@Route(value = "prefetch", layout = TestLayout.class)
@MenuItem(label = "Prefetch")
public class PrefetchTestView extends VerticalLayout {

    /** A custom time grid view. Its duration of two weeks is set through the options, see the constructor. */
    static class TwoWeekView implements CustomCalendarView {
        @Override
        public String getClientSideValue() {
            return "timeGridTwoWeeks";
        }

        @Override
        public ObjectNode getViewSettings() {
            ObjectNode options = JsonFactory.createObject();
            options.put("type", "timeGrid");
            return options;
        }
    }

    public PrefetchTestView() {
        setSizeFull();
        add(new H2("Prefetch mode (#442)"));

        Span fetchedStart = new Span();
        fetchedStart.setId("fetched-start");
        Span fetchedEnd = new Span();
        fetchedEnd.setId("fetched-end");

        FullCalendar calendar = new FullCalendar();
        TwoWeekView twoWeeks = new TwoWeekView();
        calendar.setCustomCalendarViews(twoWeeks);
        calendar.options().view(twoWeeks).setDuration(CalendarDuration.ofWeeks(2));
        calendar.options().setInitialDate(LocalDate.of(2025, 6, 4));
        calendar.changeView(CalendarViewImpl.TIME_GRID_WEEK);
        calendar.setEntryProvider(EntryProvider.fromCallbacks(query -> {
            fetchedStart.setText(String.valueOf(query.getStart()));
            fetchedEnd.setText(String.valueOf(query.getEnd()));
            return Stream.empty();
        }, id -> null));

        HorizontalLayout buttons = new HorizontalLayout(
                viewButton(calendar, "month", CalendarViewImpl.DAY_GRID_MONTH, LocalDate.of(2025, 6, 4)),
                viewButton(calendar, "day-grid-week", CalendarViewImpl.DAY_GRID_WEEK, LocalDate.of(2025, 8, 13)),
                viewButton(calendar, "two-weeks", twoWeeks, LocalDate.of(2025, 1, 15)),
                viewButton(calendar, "day", CalendarViewImpl.TIME_GRID_DAY, LocalDate.of(2025, 7, 16)));

        add(buttons, new HorizontalLayout(new Span("Fetched:"), fetchedStart, fetchedEnd), calendar);
        setFlexGrow(1, calendar);
    }

    /**
     * Each button also goes to its own date. Otherwise the library may skip the fetch, because the new range lies
     * within the range it fetched before.
     */
    private static Button viewButton(FullCalendar calendar, String id, CalendarView view, LocalDate date) {
        Button button = new Button(id, e -> {
            calendar.changeView(view);
            calendar.gotoDate(date);
        });
        button.setId("view-" + id);
        return button;
    }
}
