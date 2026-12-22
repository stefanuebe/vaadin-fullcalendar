package org.vaadin.stefan.fullcalendar;

import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.vaadin.stefan.fullcalendar.FullCalendar.Option;

import java.util.stream.Stream;

public class FullCalendarOptionsTest {
    @Test
    void testNonEmptyOptionKeys() {
        Assertions.assertFalse(Stream.of(Option.values())
                .map(Option::getOptionKey)
                .anyMatch(s -> s == null || s.trim().isEmpty()));
    }

    @Test
    void optionSetWhileDetachedReplacesValueSetWhileAttached() {
        UI ui = new UI();
        FullCalendar calendar = new FullCalendar();
        ui.add(calendar);
        Assertions.assertTrue(calendar.isAttached());
        calendar.setOption(Option.WEEK_NUMBERS, true);

        ui.remove(calendar);
        Assertions.assertFalse(calendar.isAttached());
        calendar.setOption(Option.WEEK_NUMBERS, false);

        Assertions.assertEquals(false, calendar.getOption(Option.WEEK_NUMBERS).orElseThrow());
    }
}
