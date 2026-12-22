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

import org.vaadin.stefan.fullcalendar.Entry;
import org.vaadin.stefan.fullcalendar.JsonFactory;
import org.vaadin.stefan.fullcalendar.FullCalendarOptions;
import org.vaadin.stefan.fullcalendar.FullCalendarViewOptions;
import tools.jackson.databind.JsonNode;
import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsSnippets;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.POJONode;

import java.lang.reflect.Method;
import java.util.Objects;

/**
 * A JavaScript function that the client passes to FullCalendar as a callback, for instance as the value of an option.
 * <p>
 * Extended props you set on an entry with {@link Entry#setExtendedProp(String, Object)} can be read in entry
 * callbacks as {@code info.event.extendedProps}.
 * <p>
 * A callback comes in two forms:
 * <ul>
 *     <li><b>A string</b>, {@link #of(String)}.</li>
 *     <li><b>A snippet</b>, {@link #of(Class)} or {@link #of(JsFunction)}. Its JavaScript is declared in an interface
 *     annotated with {@link JsDefinition}, which Vaadin's build puts into the frontend bundle. Use it under a strict
 *     Content Security Policy, such as Vaadin's {@code vaadin.content-security-policy=strict}, which refuses a
 *     string.</li>
 * </ul>
 * <p>
 * A snippet method returns {@link JsFunction} and takes the function as its {@link JsExpression}, after
 * {@code return }, exactly as it would be passed to {@link #of(String)}:
 * <pre>{@code
 * @JsDefinition
 * public interface MyCallbacks extends JsSnippets {
 *     @JsExpression("return function(info) { info.el.title = info.event.title; }")
 *     JsFunction entryDidMount();
 * }
 *
 * calendar.options().setEntryDidMount(JsCallback.of(MyCallbacks.class));
 * }</pre>
 * {@link #of(Class)} takes the method named like the property the callback is set for, here {@code entryDidMount}.
 * Values that change go in as parameters of the method, which the expression reads as {@code $0}, {@code $1}, and so
 * on, and the callback is created with {@link #of(JsFunction)}:
 * <pre>{@code
 * @JsDefinition
 * public interface MyCallbacks extends JsSnippets {
 *     @JsExpression("return function(info) { info.el.style.borderColor = $0; }")
 *     JsFunction border(String color);
 * }
 *
 * calendar.options().setEntryDidMount(JsCallback.of(JsSnippets.of(MyCallbacks.class).border("red")));
 * }</pre>
 * The JavaScript has to be complete when the application is built. A string joined from values at runtime, such as
 * {@code "... " + color + " ..."}, cannot be a snippet. Its values go in as parameters instead.
 *
 * <p><b>Expert note on {@code this}:</b> Prefer the parameters the library passes to a callback. Most of them give
 * access to the calendar, for instance as {@code arg.view.calendar}, and the documentation of each callback in the
 * FullCalendar library names them. Use {@code this} only if the parameters offer no way to the calendar. The add-on
 * binds {@code this} mainly so that callbacks written for earlier versions of the add-on keep working.
 *
 * <p>A callback that is a regular function is called with {@code this} set to the calendar object of the
 * FullCalendar library, once the calendar exists. That includes callbacks nested in an option value, such as the
 * {@code click} of a button in {@link FullCalendarOptions#getButtons() buttons}. An arrow function keeps its lexical
 * {@code this}, so it does not get the calendar.
 *
 * <p>A callback that the library calls while it creates the calendar keeps the {@code this} the library gives it.
 * For a {@link FullCalendarViewOptions#getValidRange() validRange} function that is the calendar as well. For a
 * {@link FullCalendarViewOptions#getNow() now} function or a date format function, such as one for
 * {@link FullCalendarViewOptions#getTitleFormat() titleFormat}, it is an internal object of the library in
 * that call. Later calls get the calendar.
 */
public final class JsCallback implements ClassNameValue, ContentValue, CssSelectorValue, DateFormatValue,
        DateRangeValue, OrderValue, Order.Key, HeaderAlignValue, ListDayFormatValue, MoreLinkClickValue,
        NowValue, OverlapValue, SlotHeaderFormatValue, TextValue, ViewNameValue, WeekNumberCalculationValue {

    private static final String MARKER_KEY = "__jsCallback";
    private static final String SNIPPET_MARKER_KEY = "__jsSnippet";

    /** The function string, for the string form. */
    private final String jsFunction;
    /** The snippet, a function of a JsSnippets interface. */
    private final JsFunction snippet;
    /** The interface of {@link #of(Class)}, until {@link #forProperty(String)} picks the method. */
    private final Class<? extends JsSnippets> definitionType;

    private JsCallback(String jsFunction, JsFunction snippet, Class<? extends JsSnippets> definitionType) {
        this.jsFunction = jsFunction;
        this.snippet = snippet;
        this.definitionType = definitionType;
    }

    /**
     * Creates a JsCallback wrapping the given JavaScript function string.
     * Returns {@code null} if {@code jsFunction} is {@code null} or blank (whitespace-only),
     * as a convenience for "clear callback" patterns: with a string variable {@code function} that is {@code null}
     * or blank, {@code options().setEntryDidMount(JsCallback.of(function))} clears the option.
     * <p>
     * The function string is passed to the browser as-is. No syntax validation is performed
     * server-side. Syntactically invalid JavaScript will produce a {@code SyntaxError} in the
     * browser console at evaluation time.
     *
     * @param jsFunction the JavaScript function string, or {@code null}/blank to clear
     * @return a new JsCallback, or {@code null} if the input is {@code null} or blank
     */
    public static JsCallback of(String jsFunction) {
        return jsFunction == null || jsFunction.isBlank() ? null : new JsCallback(jsFunction.strip(), null, null);
    }

    /**
     * Creates a JsCallback from the snippet method of the given interface that is named like the property the
     * callback is set for, for instance {@code entryDidMount} for
     * {@link FullCalendarOptions#setEntryDidMount(JsCallback)}. The method takes no parameters and returns
     * {@link JsFunction}. See the class documentation for how it is declared.
     * <p>
     * The method is named like
     * <ul>
     *     <li>the option for an option of {@link FullCalendarOptions}, for instance {@code entryDidMount},</li>
     *     <li>the option in the library for a raw option,</li>
     *     <li>the browser event for a native entry listener,</li>
     *     <li>the property for the other setters, such as {@code allow} for an entry source.</li>
     * </ul>
     * <p>
     * An option of {@link FullCalendarOptions} looks the method up when it is sent to the client, and a missing method
     * throws an {@link IllegalArgumentException} there. The other setters look it up when the callback is set and
     * throw right away. Where no property name is known, for instance in a value nested in an option, use
     * {@link #of(JsFunction)}.
     *
     * @param definitionType the interface, annotated with {@link JsDefinition}
     * @return a new JsCallback, or {@code null} if the input is {@code null}
     */
    public static JsCallback of(Class<? extends JsSnippets> definitionType) {
        return definitionType == null ? null : new JsCallback(null, null, definitionType);
    }

    /**
     * Creates a JsCallback from a snippet, a {@link JsFunction} that a method of a {@link JsSnippets} interface
     * returned. See the class documentation for how it is declared. The values the method was called with can be of
     * any type Vaadin can send to the browser.
     * <p>
     * A function of {@link JsFunction#of(String)} works too. The browser compiles it from its string, as it does for
     * {@link #of(String)}, so a strict Content Security Policy refuses it.
     *
     * @param snippet the snippet
     * @return a new JsCallback, or {@code null} if the input is {@code null}
     */
    public static JsCallback of(JsFunction snippet) {
        return snippet == null ? null : new JsCallback(null, snippet, null);
    }

    /**
     * Returns {@code null}, for use as a readable way to clear a previously set callback:
     * <pre>{@code
     * calendar.options().setEntryDidMount(JsCallback.clearCallback());
     * }</pre>
     * Equivalent to passing {@code null} directly to the setter, but more expressive
     * about the intent.
     *
     * @return always {@code null}
     */
    public static JsCallback clearCallback() {
        return null;
    }

    /**
     * Picks the snippet method of a callback created with {@link #of(Class)}, the method named like the given
     * property. Any other callback is returned as it is, also when null is passed. The add-on calls this in each
     * setter that takes a JsCallback.
     *
     * @param callback     the callback, may be null
     * @param propertyName the name of the property the callback is set for
     * @return the callback with its method picked, or null
     * @throws IllegalArgumentException when the interface has no such method, or it is not a snippet method without
     *                                  parameters
     */
    public static JsCallback forProperty(JsCallback callback, String propertyName) {
        if (callback == null || callback.definitionType == null) {
            return callback;
        }

        Class<? extends JsSnippets> type = callback.definitionType;
        Method method;
        try {
            method = type.getMethod(propertyName);
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(type.getName() + " has no method " + propertyName
                    + "() without parameters for the callback " + propertyName, e);
        }

        Object snippet;
        try {
            // the interface may be package-private, which makes its public methods inaccessible from here
            method.setAccessible(true);
            snippet = method.invoke(JsSnippets.of(type));
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Cannot get the snippet " + type.getName() + "." + propertyName, e);
        }

        if (!(snippet instanceof JsFunction function)) {
            throw new IllegalArgumentException(type.getName() + "." + propertyName + "() does not return JsFunction");
        }
        return of(function);
    }

    /**
     * Returns whether the value is a marker object as {@link #toMarkerJson()} produces it. A converter whose other forms
     * are objects too tells them apart with it.
     *
     * @param value the value
     * @return true for a marker object
     */
    public static boolean isMarker(JsonNode value) {
        return value != null && value.isObject() && (value.has(MARKER_KEY) || value.has(SNIPPET_MARKER_KEY));
    }

    /**
     * Reads a JsCallback back from the marker object {@link #toMarkerJson()} produces.
     *
     * @param marker the marker object
     * @return the JsCallback
     * @throws IllegalArgumentException when the value is no marker object
     * @throws NullPointerException when null is passed
     */
    public static JsCallback fromMarkerJson(JsonNode marker) {
        Objects.requireNonNull(marker);
        if (marker.get(SNIPPET_MARKER_KEY) instanceof POJONode pojo && pojo.getPojo() instanceof JsFunction function) {
            return new JsCallback(null, function, null);
        }

        JsonNode function = marker.get(MARKER_KEY);
        if (function == null || !function.isString() || function.asString().isBlank()) {
            throw new IllegalArgumentException("Not a JsCallback marker: " + marker);
        }
        return of(function.asString());
    }

    /**
     * Returns the JavaScript function string. A snippet has none, see {@link #isSnippet()}.
     *
     * @return JS function string, or {@code null} for a snippet
     */
    public String getJsFunction() {
        return jsFunction;
    }

    /**
     * Returns whether this callback is a snippet, created with {@link #of(Class)} or {@link #of(JsFunction)}.
     *
     * @return true for a snippet
     */
    public boolean isSnippet() {
        return jsFunction == null;
    }

    /**
     * Produces the JSON marker object that the client recognises as a JsCallback.
     * The marker has the form {@code {"__jsCallback": "function..."}} for a string. For a snippet it is
     * {@code {"__jsSnippet": <the JsFunction>}}, where the JsFunction is a {@link POJONode}. That marker cannot be
     * sent to the client as it is: the add-on takes the function out before sending and sends it as a parameter of
     * the call, so Vaadin resolves it.
     *
     * @return ObjectNode marker
     * @throws IllegalStateException for a callback of {@link #of(Class)} that was not set for a property
     */
    public ObjectNode toMarkerJson() {
        ObjectNode marker = JsonFactory.createObject();
        if (jsFunction != null) {
            marker.put(MARKER_KEY, jsFunction);
        } else if (snippet != null) {
            marker.putPOJO(SNIPPET_MARKER_KEY, snippet);
        } else {
            throw new IllegalStateException("JsCallback.of(" + definitionType.getName() + ".class) is only "
                    + "supported where the callback is set for a property. Use JsCallback.of(JsFunction) here.");
        }
        return marker;
    }

    @Override
    public String toString() {
        if (jsFunction != null) {
            return "JsCallback{" + jsFunction + '}';
        }
        return snippet != null
                ? "JsCallback{snippet " + snippet + '}'
                : "JsCallback{" + definitionType.getName() + '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        JsCallback that = (JsCallback) o;
        return Objects.equals(jsFunction, that.jsFunction) && Objects.equals(snippet, that.snippet)
                && Objects.equals(definitionType, that.definitionType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(jsFunction, snippet, definitionType);
    }
}
