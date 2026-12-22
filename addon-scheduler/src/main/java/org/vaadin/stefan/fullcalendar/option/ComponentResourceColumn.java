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

import org.vaadin.stefan.fullcalendar.FullCalendarScheduler;
import org.vaadin.stefan.fullcalendar.JsonFactory;
import org.vaadin.stefan.fullcalendar.Resource;
import org.vaadin.stefan.fullcalendar.FullCalendarSchedulerOptions;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.function.SerializableFunction;
import lombok.NonNull;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.Serializable;
import java.util.*;

/**
 * A resource column that renders a Vaadin {@link Component} per resource, analogous to
 * Vaadin Grid's {@code ComponentColumn}. The component is created by a callback that receives
 * the {@link Resource} and returns a component instance.
 * <p>
 * Components are managed via a "DOM teleportation" pattern: they live in the Vaadin component
 * tree (hidden container) but their DOM elements are physically moved into FullCalendar cells
 * via {@code cellDidMount} / {@code cellWillUnmount} lifecycle hooks.
 * <p>
 * The column writes {@code cellContent}, {@code cellDidMount} and {@code cellWillUnmount} itself, so it has no
 * methods to set them. The other settings come from {@link AbstractResourceColumn}. The column cannot be a group
 * column, because each component belongs to one resource: setting the columns fails for a component column marked
 * with {@code withGroup(true)}.
 * <p>
 * Example:
 * <pre>{@code
 * var dateColumn = new ComponentResourceColumn<DatePicker>("deadline", "Deadline",
 *     resource -> {
 *         DatePicker picker = new DatePicker();
 *         picker.setWidth("130px");
 *         return picker;
 *     });
 * scheduler.options().setResourceColumns(List.of(
 *     new ResourceColumn("title", "Name").withWidth(200),
 *     dateColumn.withWidth(160)
 * ));
 *
 * // Type-safe access at runtime
 * dateColumn.getComponent(resource).ifPresent(picker -> picker.setValue(LocalDate.now()));
 * }</pre>
 *
 * @param <T> the component type returned by the factory callback
 * @see ResourceColumn
 * @see FullCalendarSchedulerOptions#setResourceColumns(java.util.List)
 */
public class ComponentResourceColumn<T extends Component> extends AbstractResourceColumn<ComponentResourceColumn<T>> {

    /** Holds a unique id per component instance, so the client can remove exactly that element. */
    private static final String INSTANCE_ATTRIBUTE = "data-rc-instance";

    private final SerializableFunction<Resource, T> componentFactory;
    private final Map<String, T> components = new LinkedHashMap<>();
    private FullCalendarScheduler boundCalendar;

    /**
     * Creates a component column with a field key, header text, and component factory.
     *
     * @param field            unique column key (not displayed — cell content is suppressed)
     * @param headerContent    header text for the column
     * @param componentFactory callback that creates a component per resource; must not return null
     *                         and must return a unique instance per call
     */
    public ComponentResourceColumn(@NonNull String field, String headerContent,
                                   @NonNull SerializableFunction<Resource, T> componentFactory) {
        super(field, headerContent);
        this.componentFactory = componentFactory;
    }

    /**
     * Creates a component column with a field key and component factory (no header text).
     *
     * @param field            unique column key
     * @param componentFactory callback that creates a component per resource
     */
    public ComponentResourceColumn(@NonNull String field,
                                   @NonNull SerializableFunction<Resource, T> componentFactory) {
        super(field);
        this.componentFactory = componentFactory;
    }

    /**
     * Internal: the methods the scheduler uses to manage the components of this column. They are not part of the
     * public API and may change without notice, like Vaadin's {@code UI.getInternals()}.
     *
     * @return the internals of this column
     */
    public Internals getInternals() {
        return new Internals();
    }

    /**
     * Internal: the component lifecycle of a {@link ComponentResourceColumn}, driven by {@link FullCalendarScheduler}.
     * See {@link ComponentResourceColumn#getInternals()}.
     */
    public final class Internals implements Serializable {

        private Internals() {
        }

        /**
         * Binds the column to the calendar its components are added to.
         *
         * @param calendar the calendar
         * @throws IllegalStateException when the column is bound to another calendar
         */
        public void bind(FullCalendarScheduler calendar) {
            ComponentResourceColumn.this.bind(calendar);
        }

        /** Releases the calendar binding. */
        public void unbind() {
            ComponentResourceColumn.this.unbind();
        }

        /**
         * Creates the component of the resource, if it has none yet.
         *
         * @param resource the resource
         */
        public void createComponent(Resource resource) {
            ComponentResourceColumn.this.createComponent(resource);
        }

        /**
         * Removes the component of the resource.
         *
         * @param resource the resource
         */
        public void destroyComponent(Resource resource) {
            ComponentResourceColumn.this.destroyComponent(resource);
        }

        /** Removes the components of all resources. */
        public void destroyAllComponents() {
            ComponentResourceColumn.this.destroyAllComponents();
        }
    }

    private void bind(FullCalendarScheduler calendar) {
        if (this.boundCalendar != null && this.boundCalendar != calendar) {
            throw new IllegalStateException(
                    "ComponentResourceColumn '" + getField() + "' is already bound to a different calendar");
        }
        this.boundCalendar = calendar;
    }

    private void unbind() {
        this.boundCalendar = null;
    }

    /**
     * Returns whether this column is currently bound to a calendar.
     *
     * @return true if bound
     */
    public boolean isBound() {
        return boundCalendar != null;
    }

    private void createComponent(Resource resource) {
        Objects.requireNonNull(resource);
        String id = resource.getId();
        if (components.containsKey(id)) {
            return; // already created
        }

        T component;
        try {
            component = componentFactory.apply(resource);
        } catch (Exception e) {
            // BR-23: callback throws → resource has no component, map stays consistent
            return;
        }

        if (component == null) {
            throw new IllegalStateException(
                    "Component callback returned null for resource '" + id + "'");
        }
        if (component.getParent().isPresent()) {
            throw new IllegalStateException(
                    "Component returned by callback is already attached — each resource must receive a unique component instance");
        }

        component.getElement().setAttribute("data-rc-resource-id", id);
        component.getElement().setAttribute("data-rc-column-key", getField());
        // identifies this instance on the client, see removeComponents
        component.getElement().setAttribute(INSTANCE_ATTRIBUTE, UUID.randomUUID().toString());
        component.getElement().getStyle().set("display", "none");

        if (boundCalendar != null) {
            // Append directly to calendar element. The TS-side cellDidMount callback
            // moves it into the FC cell and makes it visible. We don't use the hidden
            // container for initial attachment because FC's Calendar(el) wipes all
            // light DOM children during init. Vaadin re-sends components via UIDL.
            boundCalendar.getElement().appendChild(component.getElement());
        }

        components.put(id, component);
    }

    private void destroyComponent(Resource resource) {
        Objects.requireNonNull(resource);
        T component = components.remove(resource.getId());
        if (component != null) {
            removeComponents(List.of(component));
        }
    }

    private void destroyAllComponents() {
        removeComponents(components.values());
        components.clear();
    }

    /**
     * Removes the components on the server and in the browser. Flow alone cannot remove them in the browser, because
     * cellDidMount and cellWillUnmount moved them into a cell or the hidden container, so they are no longer direct
     * children of the calendar element, where Flow expects them. A component left in a cell or the container would be
     * mounted again for a resource re-added with the same id. The client finds each element by its instance attribute,
     * so a new component of the same resource and column is kept.
     */
    private void removeComponents(Collection<T> removed) {
        if (removed.isEmpty()) {
            return;
        }

        ArrayNode instanceIds = JsonFactory.createArray();
        for (T component : removed) {
            instanceIds.add(component.getElement().getAttribute(INSTANCE_ATTRIBUTE));
            component.getElement().removeFromParent();
        }
        if (boundCalendar != null) {
            boundCalendar.getElement().callJsFunction("removeComponents", instanceIds);
        }
    }

    /**
     * Returns the component for the given resource, or empty if none exists.
     *
     * @param resource the resource; must not be null
     * @return optional component
     */
    public Optional<T> getComponent(@NonNull Resource resource) {
        return Optional.ofNullable(components.get(resource.getId()));
    }

    /**
     * Returns an unmodifiable copy of all resource-component mappings, keyed by resource ID. It does not follow later
     * changes, so the caller can refresh components while iterating over it.
     *
     * @return unmodifiable map
     */
    public Map<String, T> getComponents() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(components));
    }

    /**
     * Destroys and re-creates the component for a single resource right away. The old component state is lost.
     * <p>
     * No-op if the resource has no component, for example because it is not registered or its callback threw, or
     * if the calendar is not attached. If the callback throws, the resource has no component afterwards.
     *
     * @param resource the resource to refresh; must not be null
     * @throws IllegalStateException when the callback returned null or an already attached component
     */
    public void refresh(@NonNull Resource resource) {
        if (boundCalendar == null || !boundCalendar.isAttached()) {
            return;
        }
        if (!components.containsKey(resource.getId())) {
            return;
        }

        // The client moves the new component into its cell, see removeComponents in the client
        destroyComponent(resource);
        createComponent(resource);
    }

    /**
     * Destroys and re-creates all components right away. Component state is lost for all resources.
     * <p>
     * A resource whose callback throws gets no component. A callback that returns null or an already attached
     * component is a failure: the remaining resources still get their components, and the first failure is thrown
     * afterwards.
     * <p>
     * No-op if the calendar is not attached.
     *
     * @throws IllegalStateException when a callback returned null or an already attached component
     */
    public void refreshAll() {
        if (boundCalendar == null || !boundCalendar.isAttached()) {
            return;
        }
        if (components.isEmpty()) {
            return;
        }

        // The client moves each new component into its cell, see removeComponents in the client
        List<String> resourceIds = new ArrayList<>(components.keySet());
        destroyAllComponents();

        RuntimeException firstFailure = null;
        for (String resourceId : resourceIds) {
            Optional<Resource> resource = boundCalendar.getResourceById(resourceId);
            if (resource.isEmpty()) {
                continue;
            }

            try {
                createComponent(resource.get());
            } catch (RuntimeException e) {
                if (firstFailure == null) {
                    firstFailure = e;
                }
            }
        }

        if (firstFailure != null) {
            throw new IllegalStateException("One or more component callbacks failed during refreshAll()", firstFailure);
        }
    }

    @Override
    public ObjectNode toJson() {
        ObjectNode json = super.toJson();

        // the cell content and its hooks move the component of the resource into the cell
        String columnKey = getField();

        ComponentResourceColumnSnippets snippets = ComponentResourceColumnSnippets.INSTANCE;
        json.set("cellContent", JsCallback.of(snippets.cellContent()).toMarkerJson());
        json.set("cellDidMount", JsCallback.of(snippets.cellDidMount(columnKey)).toMarkerJson());
        json.set("cellWillUnmount", JsCallback.of(snippets.cellWillUnmount(columnKey)).toMarkerJson());

        return json;
    }
}
