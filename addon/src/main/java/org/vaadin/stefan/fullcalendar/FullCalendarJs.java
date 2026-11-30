package org.vaadin.stefan.fullcalendar;

import com.vaadin.flow.dom.Element;
import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsInvokers;
import tools.jackson.databind.node.ArrayNode;

/**
 * The client calls that carry snippet callbacks. Flow resolves a {@link JsFunction} only as a parameter of a call, so
 * the functions go as parameters and the script puts each one back where {@link SnippetFunctions} took it out. This
 * is the pattern of Vaadin Charts, see ADR 0006.
 */
@JsDefinition
interface FullCalendarJs extends JsInvokers {

    /** Declares putFunctions(target, paths, functions), which sets each function at its path in the target. */
    String PUT_FUNCTIONS = """
            const putFunctions = (target, paths, functions) => paths.forEach((path, i) => {
              let parent = target;
              for (let j = 0; j < path.length - 1; j++) {
                parent = parent[path[j]];
              }
              parent[path[path.length - 1]] = functions[i];
            });
            """;

    /** Puts the functions into the initial options and creates the calendar, which waited for them. */
    @JsExpression(PUT_FUNCTIONS + """
            putFunctions(this.initialOptions, $0, $1);
            delete this.initialOptions.__awaitFunctions;
            this.initCalendar();
            """)
    void initWithFunctions(ArrayNode paths, JsFunction... functions);

    /** Calls the client method of the given name with the arguments, after putting the functions into them. */
    @JsExpression(PUT_FUNCTIONS + """
            putFunctions($1, $2, $3);
            this[$0](...$1);
            """)
    void call(String method, ArrayNode arguments, ArrayNode paths, JsFunction... functions);

    /** As {@link #call}, for initDraggable, whose first argument is the element of the draggable. */
    @JsExpression(PUT_FUNCTIONS + """
            putFunctions($1, $2, $3);
            this.initDraggable($0, ...$1);
            """)
    void initDraggable(Element element, ArrayNode arguments, ArrayNode paths, JsFunction... functions);
}
