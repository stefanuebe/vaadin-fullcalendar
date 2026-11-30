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
package org.vaadin.stefan.fullcalendar;

import org.vaadin.stefan.fullcalendar.converters.ConstraintValueConverter;
import org.vaadin.stefan.fullcalendar.option.ConstraintValue;
import org.vaadin.stefan.fullcalendar.option.JsCallback;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.databind.node.ObjectNode;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * Abstract base class for all remote entry sources. Remote entry sources (JSON feed, Google Calendar, iCal)
 * fetch entries directly in the browser — they do NOT go through the server-side {@link org.vaadin.stefan.fullcalendar.dataprovider.EntryProvider}.
 * <br><br>
 * Entries fetched by these sources are NOT accessible as Java {@link Entry} objects on the server side.
 * If the entries are editable, dropped or resized entries
 * from these sources fire {@link RemoteEntryDroppedEvent} / {@link RemoteEntryResizedEvent} instead of
 * the normal entry events.
 * <br><br>
 * Whether the entries of a source can be dragged and resized follows the calendar's {@code editable} option, unless
 * the source sets its own value with {@link #withEditable(boolean)}. Handle persistence yourself in the corresponding
 * server-side events.
 *
 * @param <S> concrete subtype for fluent chaining
 */
@Getter
public abstract class RemoteEntrySource<S extends RemoteEntrySource<S>> implements Serializable {

    private static final ConstraintValueConverter CONSTRAINT_CONVERTER = new ConstraintValueConverter();

    /**
     * Developer-assigned ID. Auto-generated UUID if not set.
     * Used server-side to identify which source a dropped/resized entry came from.
     */
    private String id = UUID.randomUUID().toString();

    /**
     * Entry color. FullCalendar sets it on each entry's element as the CSS variable {@code --fc-event-color}.
     * The theme's styles read it, so where the color shows depends on the theme. See {@link Entry#setColor(String)}.
     */
    private String color;

    /**
     * Contrast color, used for text and other elements drawn on the entry color. FullCalendar sets it on each
     * entry's element as the CSS variable {@code --fc-event-contrast-color}.
     */
    private String contrastColor;

    /** CSS class names applied to all entries from this source. */
    private List<String> classNames;

    /**
     * Whether entries from this source can be dragged and resized.
     * {@code null} means "use the calendar's {@code editable} option".
     */
    private Boolean editable;

    /** Whether the start time of entries can be dragged. */
    private Boolean startEditable;

    /** Whether the duration of entries can be resized. */
    private Boolean durationEditable;

    /**
     * Where the entries of this source may be dragged or resized, or {@code null} for no constraint of the source.
     */
    private ConstraintValue constraint;

    /** Whether entries from this source can overlap with other entries. */
    private Boolean overlap;

    /**
     * Display mode: {@code "block"}, {@code "list-item"}, {@code "background"},
     * {@code "inverse-background"}, or {@code "none"}.
     */
    private String display;

    /** Whether entries from this source can be moved between resources (Scheduler only). */
    private Boolean resourceEditable;

    /** Whether entries from this source default to all-day. */
    private Boolean defaultAllDay;

    /**
     * Per-source {@code allow} JS callback (the source counterpart of the calendar-wide {@code eventAllow}). Receives
     * {@code (dropInfo, draggedEvent)} and returns a boolean.
     */
    private JsCallback allow;

    /**
     * Per-source {@code success} JS callback. Called when the source successfully fetches events.
     */
    private JsCallback success;

    /**
     * Per-source {@code failure} JS callback. Called when the source fails to fetch events.
     */
    private JsCallback failure;

    /**
     * Per-source {@code eventDataTransform} JS callback. Transforms each raw event record before FullCalendar parses
     * it.
     */
    private JsCallback eventDataTransform;

    @SuppressWarnings("unchecked")
    protected S self() {
        return (S) this;
    }

    /**
     * Sets the developer-assigned id for this source.
     * Use a meaningful id if you plan to handle {@link RemoteEntryDroppedEvent} / {@link RemoteEntryResizedEvent}
     * for entries from this source.
     *
     * @param id id
     * @return this
     */
    public S withId(String id) {
        this.id = id;
        return self();
    }

    /**
     * Sets the color for all entries from this source. FullCalendar sets it on each entry's element as the CSS
     * variable {@code --fc-event-color}. The theme's styles read it, so where the color shows depends on the
     * theme. See {@link Entry#setColor(String)}.
     *
     * @param color color string (CSS color value or FullCalendar named color)
     * @return this
     */
    public S withColor(String color) {
        this.color = color;
        return self();
    }

    /**
     * Sets the contrast color for all entries from this source, used for text and other elements drawn on
     * the entry color. FullCalendar sets it on each entry's element as the CSS variable
     * {@code --fc-event-contrast-color}. The theme's styles read it, so where the color shows depends on the theme.
     *
     * @param contrastColor contrast color
     * @return this
     */
    public S withContrastColor(String contrastColor) {
        this.contrastColor = contrastColor;
        return self();
    }

    /**
     * Former name of {@link #withContrastColor(String)}: sets the contrast color for all entries from this
     * source. Delegates to it.
     *
     * @param textColor contrast color
     * @return this
     * @deprecated use {@link #withContrastColor(String)}. FullCalendar 7 renamed the text color to contrast color.
     */
    @Deprecated(since = "8.0.0", forRemoval = true)
    public S withTextColor(String textColor) {
        return withContrastColor(textColor);
    }

    /**
     * Sets CSS class names applied to all entries from this source.
     * @param classNames list of CSS class names
     * @return this
     */
    public S withClassNames(List<String> classNames) {
        this.classNames = classNames;
        return self();
    }

    /**
     * Sets whether entries from this source can be dragged and resized. Without it, the calendar's {@code editable}
     * option applies. Handle persistence in
     * {@link FullCalendar#addRemoteEntryDroppedListener} / {@link FullCalendar#addRemoteEntryResizedListener}.
     *
     * @param editable editable flag
     * @return this
     */
    public S withEditable(boolean editable) {
        this.editable = editable;
        return self();
    }

    /**
     * Sets whether the start time of entries can be dragged.
     * @param startEditable startEditable flag
     * @return this
     */
    public S withStartEditable(boolean startEditable) {
        this.startEditable = startEditable;
        return self();
    }

    /**
     * Sets whether the duration of entries can be resized.
     * @param durationEditable durationEditable flag
     * @return this
     */
    public S withDurationEditable(boolean durationEditable) {
        this.durationEditable = durationEditable;
        return self();
    }

    /**
     * Limits where the user can drag or resize the entries of this source, for example to the entries of a group,
     * the business hours of the calendar, windows of time or resources. It applies in addition to the constraint of
     * the calendar ({@code options().setEntryConstraint(…)}). The value takes the same forms as the constraint of the
     * calendar.
     *
     * @param constraint the constraint, or {@code null} to remove it
     * @return this
     * @see <a href="https://fullcalendar.io/docs/eventConstraint">eventConstraint</a>
     */
    public S withConstraint(ConstraintValue constraint) {
        this.constraint = constraint;
        return self();
    }

    /**
     * Sets the constraint for drag/drop of entries from this source.
     *
     * @param constraint either {@code "businessHours"} or a group id. Null or a blank string removes the constraint.
     * @return this
     * @deprecated use {@link #withConstraint(ConstraintValue)} with {@link ConstraintValue#ofGroupId(String)} or
     * {@link ConstraintValue#BUSINESS_HOURS}.
     */
    @Deprecated(since = "8.0.0", forRemoval = true)
    public S withConstraint(String constraint) {
        String trimmed = StringUtils.trimToNull(constraint);
        if (trimmed == null) {
            return withConstraint((ConstraintValue) null);
        }
        return withConstraint(trimmed.equals("businessHours") ? ConstraintValue.BUSINESS_HOURS : ConstraintValue.ofGroupId(trimmed));
    }

    /**
     * Sets whether entries from this source can overlap with other entries.
     * @param overlap overlap flag
     * @return this
     */
    public S withOverlap(boolean overlap) {
        this.overlap = overlap;
        return self();
    }

    /**
     * Sets the display mode for entries from this source.
     * @param display display mode string — valid values: {@code "block"}, {@code "list-item"},
     *                {@code "background"}, {@code "inverse-background"}, {@code "none"}
     * @return this
     * @see <a href="https://fullcalendar.io/docs/eventDisplay">eventDisplay</a>
     */
    public S withDisplay(String display) {
        this.display = display;
        return self();
    }

    /**
     * Sets whether entries from this source can be moved between resources (Scheduler only).
     * @param resourceEditable resourceEditable flag
     * @return this
     */
    public S withResourceEditable(boolean resourceEditable) {
        this.resourceEditable = resourceEditable;
        return self();
    }

    /**
     * Sets whether entries from this source default to all-day.
     * @param defaultAllDay defaultAllDay flag
     * @return this
     */
    public S withDefaultAllDay(boolean defaultAllDay) {
        this.defaultAllDay = defaultAllDay;
        return self();
    }

    /**
     * Sets a per-source {@code allow} JS callback that controls where entries from this source can be dropped.
     * @param jsFunction JS function string
     * @return this
     */
    public S withAllow(String jsFunction) {
        this.allow = JsCallback.of(jsFunction);
        return self();
    }

    /**
     * Sets a per-source {@code allow} JS callback that controls where entries from this source can be dropped.
     * @param callback JsCallback
     * @return this
     */
    public S withAllow(JsCallback callback) {
        this.allow = JsCallback.forProperty(callback, "allow");
        return self();
    }

    /**
     * Sets a per-source {@code success} JS callback called when the source successfully fetches events.
     * @param jsFunction JS function string
     * @return this
     */
    public S withSuccess(String jsFunction) {
        this.success = JsCallback.of(jsFunction);
        return self();
    }

    /**
     * Sets a per-source {@code success} JS callback.
     * @param callback JsCallback
     * @return this
     */
    public S withSuccess(JsCallback callback) {
        this.success = JsCallback.forProperty(callback, "success");
        return self();
    }

    /**
     * Sets a per-source {@code failure} JS callback called when the source fails to fetch events. It runs before
     * the {@link RemoteEntrySourceFailureEvent} is sent to the server.
     * @param jsFunction JS function string
     * @return this
     */
    public S withFailure(String jsFunction) {
        this.failure = JsCallback.of(jsFunction);
        return self();
    }

    /**
     * Sets a per-source {@code failure} JS callback, see {@link #withFailure(String)}.
     * @param callback JsCallback
     * @return this
     */
    public S withFailure(JsCallback callback) {
        this.failure = JsCallback.forProperty(callback, "failure");
        return self();
    }

    /**
     * Sets a per-source {@code eventDataTransform} JS callback that transforms each raw event record.
     * @param jsFunction JS function string
     * @return this
     */
    public S withEventDataTransform(String jsFunction) {
        this.eventDataTransform = JsCallback.of(jsFunction);
        return self();
    }

    /**
     * Sets a per-source {@code eventDataTransform} JS callback.
     * @param callback JsCallback
     * @return this
     */
    public S withEventDataTransform(JsCallback callback) {
        this.eventDataTransform = JsCallback.forProperty(callback, "eventDataTransform");
        return self();
    }

    /**
     * Serializes common properties shared by all remote entry sources into the given JSON object.
     * Subclasses should call this and then add their own properties.
     *
     * @param json target JSON object
     */
    protected void addCommonToJson(ObjectNode json) {
        json.put("id", id);
        if (color != null) json.put("color", color);
        if (contrastColor != null) json.put("contrastColor", contrastColor);
        if (editable != null) json.put("editable", editable);
        if (startEditable != null) json.put("startEditable", startEditable);
        if (durationEditable != null) json.put("durationEditable", durationEditable);
        if (constraint != null) json.set("constraint", CONSTRAINT_CONVERTER.toClientModel(constraint, null));
        if (overlap != null) json.put("overlap", overlap);
        if (display != null) json.put("display", display);
        if (resourceEditable != null) json.put("resourceEditable", resourceEditable);
        if (defaultAllDay != null) json.put("defaultAllDay", defaultAllDay);
        if (allow != null) json.set("allow", allow.toMarkerJson());
        if (success != null) json.set("success", success.toMarkerJson());
        if (failure != null) json.set("failure", failure.toMarkerJson());
        if (eventDataTransform != null) json.set("eventDataTransform", eventDataTransform.toMarkerJson());
        if (classNames != null && !classNames.isEmpty()) {
            json.put("className", String.join(" ", classNames));
        }
    }

    /**
     * Serializes this entry source to a JSON object suitable for passing to FullCalendar's {@code eventSources} config.
     *
     * @return JSON object
     */
    public abstract ObjectNode toJson();
}
