/*
 * Copyright 2026, Stefan Uebe
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions
 * of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
 * WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
 * OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package org.vaadin.stefan.fullcalendar.option;

import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsSnippets;

/**
 * The cell callbacks of {@link ComponentResourceColumn}, which move the component of a resource into its cell and
 * park it again when the cell goes. {@code $0} is the key of the column.
 */
@JsDefinition
interface ComponentResourceColumnSnippets extends JsSnippets {

    /** The snippets hold no state, so one implementation serves all columns. */
    ComponentResourceColumnSnippets INSTANCE = JsSnippets.of(ComponentResourceColumnSnippets.class);

    /** The cell has no content of its own, the component is moved into it. */
    @JsExpression("return function() { return { domNodes: [] }; };")
    JsFunction cellContent();

    /**
     * Moves the component into the cell cushion, the content area inside the cell frame, so it sits in place of the
     * cell text. The component may be a direct child of the calendar element or parked in the hidden container, so
     * the whole calendar element is searched. A cell of a resource group has no resource and gets no component.
     */
    @JsExpression("return function(info) {"
            + " if (!info.resource) return;"
            + " var calendarEl = info.el.closest('vaadin-full-calendar-scheduler');"
            + " if (!calendarEl) return;"
            + " var resourceId = CSS.escape(info.resource.id);"
            + " var component = calendarEl.querySelector("
            + "'[data-rc-resource-id=\"' + resourceId + '\"][data-rc-column-key=\"' + $0 + '\"]');"
            + " if (component) {"
            + " var cushion = info.el.querySelector('.fc-datagrid-cell-cushion');"
            + " (cushion || info.el).appendChild(component);"
            + " component.style.display = '';"
            + " }"
            + " };")
    JsFunction cellDidMount(String columnKey);

    /** Parks the component in the hidden container. It may be in the cushion or directly in the cell. */
    @JsExpression("return function(info) {"
            + " var calendarEl = info.el.closest('vaadin-full-calendar-scheduler');"
            + " if (!calendarEl) return;"
            + " var container = calendarEl.querySelector('[data-fc-component-container]');"
            + " if (!container) return;"
            + " var component = info.el.querySelector('[data-rc-resource-id][data-rc-column-key=\"' + $0 + '\"]');"
            + " if (component) {"
            + " component.style.display = 'none';"
            + " container.appendChild(component);"
            + " }"
            + " };")
    JsFunction cellWillUnmount(String columnKey);
}
