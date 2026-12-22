package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PreserveOnRefresh;
import com.vaadin.flow.router.Route;
import org.vaadin.stefan.fullcalendar.CalendarViewImpl;
import org.vaadin.stefan.fullcalendar.FullCalendar;
import org.vaadin.stefan.fullcalendar.JsonFeedEventSource;
import org.vaadin.stefan.fullcalendar.Timezone;
import org.vaadin.stefan.ui.layouts.TestLayout;
import org.vaadin.stefan.ui.menu.MenuItem;

import java.time.LocalDate;
import java.util.Locale;

/**
 * Test view for a calendar that the browser creates again on a reload. The view keeps its components on a refresh.
 * The browser then gets a new calendar element, which needs the current view, the date, the client-side event sources and
 * the options set while attached once more (#503).
 * <p>
 * The calendar shows the week of 2025-03-09 with an entry from a JSON feed on 2025-03-12. The button "Next"
 * navigates one week on, the button "Month" switches to the month view, the button "No week numbers" turns the week
 * numbers off, an option set while attached.
 * <p>
 * Route: /test/calendar-preserve-on-refresh
 */
@PreserveOnRefresh
@Route(value = "calendar-preserve-on-refresh", layout = TestLayout.class)
@MenuItem(label = "Calendar Preserve On Refresh")
public class CalendarPreserveOnRefreshTestView extends VerticalLayout {

    public CalendarPreserveOnRefreshTestView() {
        setSizeFull();
        add(new H2("Calendar Preserve On Refresh"));

        FullCalendar calendar = new FullCalendar();
        calendar.setLocale(Locale.ENGLISH);
        calendar.setOption("initialDate", LocalDate.of(2025, 3, 10).toString());
        calendar.setOption("initialView", CalendarViewImpl.TIME_GRID_WEEK.getClientSideValue());
        calendar.setTimezone(Timezone.UTC);
        calendar.addClientSideEventSource(new JsonFeedEventSource("/test-feeds/remote-entries.json").withId("feed"));

        Button next = new Button("Next", e -> calendar.next());
        next.setId("btn-next");
        Button month = new Button("Month", e -> calendar.changeView(CalendarViewImpl.DAY_GRID_MONTH));
        month.setId("btn-month");

        Button weekNumbers = new Button("No week numbers", e -> calendar.setOption(FullCalendar.Option.WEEK_NUMBERS, false));
        weekNumbers.setId("btn-no-week-numbers");

        add(next, month, weekNumbers, calendar);
        setFlexGrow(1, calendar);
    }
}
