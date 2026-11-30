package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.js.JsSnippets;
import com.vaadin.flow.router.Route;
import org.vaadin.stefan.fullcalendar.CalendarViewImpl;
import org.vaadin.stefan.fullcalendar.Entry;
import org.vaadin.stefan.fullcalendar.FullCalendar;
import org.vaadin.stefan.fullcalendar.dataprovider.EntryProvider;
import org.vaadin.stefan.fullcalendar.option.JsCallback;
import org.vaadin.stefan.ui.layouts.TestLayout;
import org.vaadin.stefan.ui.menu.MenuItem;

import java.time.LocalDate;

/**
 * Test view for callbacks declared as snippets, which work under a strict Content Security Policy. The spec serves
 * the page with a policy that forbids {@code eval} and {@code new Function}.
 * <p>
 * Verifies:
 * <ul>
 *   <li>{@code JsCallback.of(Class)} for {@code setEntryDidMount}: sets {@code data-did-mount="true"}</li>
 *   <li>{@code JsCallback.of(JsFunction)} with a parameter for {@code setEntryClass}: adds {@code csp-len-5} to the
 *   entry "Hello"</li>
 *   <li>a native click listener from a snippet: increments {@code #click-count} and shows the title it reads from
 *   {@code info} in {@code #clicked-title}</li>
 *   <li>the automatic entry id: {@code id="entry-csp-entry"}</li>
 * </ul>
 * <p>
 * Route: /test/strict-csp
 */
@Route(value = "strict-csp", layout = TestLayout.class)
@MenuItem(label = "Strict CSP")
public class StrictCspTestView extends VerticalLayout {

    public StrictCspTestView() {
        setSizeFull();
        setPadding(true);

        add(new H2("Callbacks under a strict Content Security Policy"));
        add(new Paragraph("The entry gets its attribute, class and id from snippets. Clicking it increments the counter."));

        Span clickCounter = new Span("0");
        clickCounter.setId("click-count");
        add(clickCounter);

        Span clickedTitle = new Span();
        clickedTitle.setId("clicked-title");
        add(clickedTitle);

        FullCalendar calendar = new FullCalendar();
        calendar.options().setInitialDate(LocalDate.of(2025, 3, 10));
        calendar.options().setInitialView(CalendarViewImpl.DAY_GRID_MONTH);

        Entry entry = new Entry("csp-entry");
        entry.setTitle("Hello");
        entry.setStart(LocalDate.of(2025, 3, 10).atStartOfDay());
        entry.setAllDay(true);
        calendar.setEntryProvider(EntryProvider.inMemoryFrom(entry));

        calendar.options().setEntryDidMount(JsCallback.of(StrictCspTestSnippets.class));
        calendar.options().setEntryClass(
                JsCallback.of(JsSnippets.of(StrictCspTestSnippets.class).titleLengthClass("csp-len-")));
        calendar.addEntryNativeEventListener("click", JsCallback.of(StrictCspTestSnippets.class));

        add(calendar);
        setFlexGrow(1, calendar);
    }
}
