# UC-024: Component Resource Columns

**As a** Vaadin application developer, **I want to** define resource columns that render Vaadin components (e.g., DatePicker, TextField) per resource **so that** end users can interact with custom input fields directly in the resource sidebar — similar to Vaadin Grid's ComponentColumn.

**Status:** Draft
**Date:** 2026-03-23

---

## Scope

**Addon module:** addon-scheduler
**Related Options:** `resourceColumns`
**Related Events:** none (leverages existing entry/resource events for reading component state)
**Related Classes:** `ResourceColumn`, `Resource`, `FullCalendarScheduler`, `Scheduler`

---

## User-Facing Behavior

- The resource area sidebar shows additional columns that contain Vaadin input components (DatePicker, TextField, ComboBox, etc.)
- Each resource row has its own component instance in that column
- Components are fully interactive — the user can type, select, open dropdowns, etc.
- Components survive FullCalendar view changes and re-renders (they are re-injected after each FullCalendar re-render cycle)
- Components are visually integrated into the resource area cells
- Works in all resource-capable views: timeline views (resourceTimelineDay/Week/Month/Year) and vertical resource views (resourceTimeGridDay/Week)

---

## Java API Usage

### Basic: Component column with callback

```java
FullCalendarScheduler scheduler = new FullCalendarScheduler();
scheduler.options().setSchedulerLicenseKey(Scheduler.AGPL_V3_LICENSE_KEY);

// Define a component column — callback receives Resource, returns Component.
// The "field" parameter serves as a unique column key. FullCalendar still looks up the field
// value internally, but cellContent is suppressed so it is not displayed.
// The callback must not return null and must return a unique instance per call.
ComponentResourceColumn<DatePicker> dateColumn = new ComponentResourceColumn<>(
    "deadline", "Deadline",
    resource -> {
        DatePicker picker = new DatePicker();
        picker.setWidth("130px");
        picker.setValue(LocalDate.now());
        return picker;
    }
);

// Mix with regular columns — withWidth() returns ComponentResourceColumn<DatePicker>
scheduler.options().setResourceColumns(List.of(
    new ResourceColumn("title", "Name").withWidth(200),
    dateColumn.withWidth(160)
));
```

### Runtime access to components (type-safe)

```java
// Access a specific resource's component at any time — no cast needed
scheduler.addEntryResizedListener(event -> {
    Resource resource = event.getEntry().getResource();

    dateColumn.getComponent(resource).ifPresent(picker -> {
        picker.setValue(event.getEntry().getEnd().toLocalDate());
    });
});

// Iterate all resource components (unmodifiable copy, keyed by resource ID)
dateColumn.getComponents().forEach((resourceId, picker) -> {
    // read or update — picker is already typed as DatePicker
});
```

### Updating components when resources change

```java
// When resources are added/removed, components are automatically created/destroyed
scheduler.addResource(newResource);   // triggers component creation via callback
scheduler.removeResource(oldResource); // component is removed and detached

// Force re-creation of all components (e.g., after bulk data change)
// Note: this destroys and re-creates — component state is lost.
// To update without losing state, use getComponent() directly.
dateColumn.refreshAll();

// Re-create a single resource's component (no-op if resource not registered)
dateColumn.refresh(resource);
```

---

## Architecture

### DOM Teleportation Pattern

This feature uses the same principle as Vaadin Grid's `ComponentRenderer`: components live in the Vaadin component tree but their DOM elements are physically moved into FullCalendar-managed cells.

```
Vaadin Component Tree (logical):          FullCalendar DOM (physical):

FullCalendarScheduler                     <vaadin-full-calendar-scheduler>
  +-- [hidden container div]                +-- .fc-resource-area
  +-- DatePicker (res-A)                    |     +-- <td> (res-A, col "deadline")
  +-- DatePicker (res-B)                    |     |     +-- DatePicker DOM <-- moved here
  +-- DatePicker (res-C)                    |     +-- <td> (res-B, col "deadline")
  |                                         |     |     +-- DatePicker DOM <-- moved here
  ...                                       ...
```

**Why this works:** Vaadin's server-client protocol identifies elements by **state node IDs**, not DOM position. A DatePicker moved into a FullCalendar `<td>` still fires its `change` events with the correct node ID. The server-side logical tree (calendar element as parent) remains consistent — only the physical DOM position changes. This is transport-independent — works with both HTTP polling and Push/WebSocket.

### Flow

1. **Server**: `ComponentResourceColumn<T>` stores `SerializableFunction<Resource, T>` callback
2. **Server**: When `setResourceColumns()` is called (and when resources are added/removed), the callback is invoked per resource, components are created and appended as direct children of the calendar element. FullCalendar's init wipes the light DOM children of the calendar element, so the server does not put them into the hidden container. The client's `initCalendar` takes them out before that init and puts them into the hidden container afterwards
3. **Server**: Each component's root element gets attributes: `data-rc-resource-id="{resourceId}"` and `data-rc-column-key="{columnKey}"`
4. **Server**: `cellContent` is set to `function() { return { domNodes: [] } }` to suppress FullCalendar's default field-value rendering in the cell (returns empty DOM array — cleaner than empty string, avoids FullCalendar generating wrapper elements)
5. **Client (TS)**: The column's `cellDidMount` callback finds the matching component element by attribute selector (with `CSS.escape()` on resource ID) and moves (`appendChild`) it from wherever it is (calendar element or hidden container) into the FullCalendar cell
6. **Client (TS)**: The column's `cellWillUnmount` callback moves the element back into the hidden container before FullCalendar destroys the cell
7. **Server**: A `Map<String, T>` (resource ID → component) is maintained for runtime access

### Integration with addResources() / removeResources() / removeAllResources()

`FullCalendarScheduler` must be aware of active `ComponentResourceColumn` instances to create/destroy components when resources change.

**Key field:** `FullCalendarScheduler` holds a `private List<ComponentResourceColumn<?>> activeComponentColumns` field (initially empty). This list is updated by `setResourceColumns()`.

**Implementation approach:**

- `options().setResourceColumns()` detects `ComponentResourceColumn` instances via `instanceof`. It unbinds and destroys components of previously active columns, then binds new columns and creates components for all currently registered resources. Updates `activeComponentColumns`.
- `addResources()` iterates `activeComponentColumns` and calls each column's `createComponent(resource)` for each new resource. Component creation happens immediately (even before attach — Vaadin tracks server-side element tree). Components are appended to the calendar element.
- `removeResources()` iterates `activeComponentColumns` and calls each column's `destroyComponent(resource)` for each removed resource. **This UC also fixes the pre-existing gap in `removeResources()`:** child resources must be recursively removed from `this.resources` map when their parent is removed. This ensures component cleanup and resource map stay consistent.
- `removeAllResources()` iterates `activeComponentColumns` and calls each column's `destroyAllComponents()`
- Child resources added via `Resource.addChild()` → `registerResourcesInternally()` must trigger the same creation logic
- When `setResourceColumns()` is called again (replacing columns), old columns' components are destroyed and columns are unbound, new columns' components are created for all existing resources
- `setResourceColumns(List.of())` (empty list): destroys all components, unbinds all columns, sets the `resourceColumns` FullCalendar option to `null` (removes it — FullCalendar falls back to default single-column resource label display). An empty array `[]` is NOT sent to FullCalendar as its behaviour is undefined.

### Multiple Calendar Instances

### Hidden Container Lifecycle

The hidden container `Element` is created **lazily** on the first `setResourceColumns()` call that contains at least one `ComponentResourceColumn`. It is held as a `private Element hiddenContainer` field on `FullCalendarScheduler`.

- **Creation:** `hiddenContainer = new Element("div")` with attribute `data-fc-component-container` and style `display:none`. Appended to the calendar element via `getElement().appendChild(hiddenContainer)`. This works even before `onAttach()` — Vaadin tracks it in the server-side state tree.
- **Pre-attach:** Components created before attach are appended to the calendar element. Vaadin sends the full subtree on initial attach.
- **Reattach:** The same `hiddenContainer` field survives detach and stays a child of the calendar element. On reattach (Step 2), only the component elements are re-appended to the calendar element. When FullCalendar's init wiped the container from the DOM, the client creates a new one (`ensureComponentContainer`).
- **Not re-created:** The container is created once and reused across column replacements and detach/reattach cycles.

### Bind / Unbind Mechanism

`ComponentResourceColumn<T>` holds a `private FullCalendarScheduler boundCalendar` field (initially `null`).

- **`bind(FullCalendarScheduler)`** (private, through `getInternals()`): Sets `boundCalendar`. Throws `IllegalStateException` if already bound to a different calendar.
- **`unbind()`** (private, through `getInternals()`): Clears `boundCalendar` to `null`. Called by `setResourceColumns()` when a column is removed from the active set.
- **`isBound()`**: Returns `boundCalendar != null`.
- **`refresh()` / `refreshAll()`**: Check `boundCalendar != null && boundCalendar.isAttached()`. If not attached, silently return (no JS call, complete no-op — BR-25).
- **`createComponent(resource)`** / **`destroyComponent(resource)`** / **`destroyAllComponents()`**: Private methods that `FullCalendarScheduler` calls through `getInternals()`, which returns the public, internal-only `ComponentResourceColumn.Internals` (like Vaadin's `UI.getInternals()`); the column classes live in `org.vaadin.stefan.fullcalendar.option`. These manage the `Map<String, T> components` field and the component elements under the calendar element.

### Multiple Calendar Instances

Each `FullCalendarScheduler` instance maintains its own independent hidden container and component pool. A `ComponentResourceColumn` instance is bound to one specific calendar — the binding happens when `setResourceColumns()` is called. Columns are unbound when removed from the active column list via a subsequent `setResourceColumns()` call.

**Implications:**
- The same `Resource` object can be used in multiple calendars. Each calendar creates its own component instances via the callback — they are fully independent.
- A `ComponentResourceColumn` instance must NOT be shared across multiple calendars simultaneously. If the same column configuration is needed, create separate instances (the callback can be shared as a variable).
- A column that was unbound (removed from active set) can be reused with a different calendar.
- `getComponent(resource)` always returns the component for the calendar this column is bound to.

```java
// OK: separate column instances, shared callback
SerializableFunction<Resource, DatePicker> factory = res -> new DatePicker();

var col1 = new ComponentResourceColumn<>("deadline", "Deadline", factory);
var col2 = new ComponentResourceColumn<>("deadline", "Deadline", factory);

scheduler1.options().setResourceColumns(List.of(col1));
scheduler2.options().setResourceColumns(List.of(col2));

// NOT OK: same instance in two calendars simultaneously
// scheduler1.options().setResourceColumns(List.of(sharedCol));
// scheduler2.options().setResourceColumns(List.of(sharedCol)); // IllegalStateException — already bound

// OK: reuse after unbind
scheduler1.options().setResourceColumns(List.of(new ResourceColumn("title"))); // col1 unbound
scheduler2.options().setResourceColumns(List.of(col1)); // col1 now bound to scheduler2
```

### Type Parameter

`ComponentResourceColumn<T extends Component>` provides type-safe access:

```java
// Typed column — getComponent() returns Optional<DatePicker>, no casting needed
ComponentResourceColumn<DatePicker> dateCol = new ComponentResourceColumn<>(...);
Optional<DatePicker> picker = dateCol.getComponent(resource);

// getComponents() returns Map<String, DatePicker>
Map<String, DatePicker> all = dateCol.getComponents();
```

### Fluent Method Return Types

`ComponentResourceColumn<T>` overrides all inherited `withXxx()` fluent methods from `ResourceColumn` to return `ComponentResourceColumn<T>` (covariant return types). This preserves the specific type through chaining:

```java
// Returns ComponentResourceColumn<DatePicker>, not ResourceColumn
dateColumn.withWidth(160).withHeaderClass("bold");
```

The three managed methods (`withCellContent()`, `withCellDidMount()`, `withCellWillUnmount()`) throw `UnsupportedOperationException` — all overloads (String and JsCallback variants, 6 methods total).

### Component Lifecycle

| Event | Action |
|-------|--------|
| `setResourceColumns()` | Bind column to calendar, create components for all currently registered resources |
| `setResourceColumns()` (replacing) | Unbind old columns, destroy old components, bind new columns, create new components. The client removes the old elements and moves the new components into their cells, also after a column reorder |
| `setResourceColumns(List.of())` | Unbind all columns, destroy all components, remove FullCalendar option |
| `addResource(res)` | Create component for `res`, append to the calendar element, FullCalendar's `cellDidMount` moves it into the cell |
| `removeResource(res)` | Remove component from map (incl. children recursively), detach from Vaadin tree. `removeComponents` removes its element in the browser |
| `removeAllResources()` | Destroy all components from all active component columns. `removeComponents` removes their elements in the browser |
| `updateResource(res)` | Component is NOT re-created (update only changes FullCalendar display props). Use `refresh(res)` if component must change. |
| `refreshAll()` | Server-side: destroy all, re-create. Client-side: `removeComponents` removes the old elements and moves each new one into its cell. |
| `refresh(resource)` | Server-side: destroy + re-create. Client-side: `removeComponents` removes the old element and moves the new one into its cell. No-op if resource not registered. |
| FullCalendar view change | `cellWillUnmount` → move back; `cellDidMount` → move to new cell |
| Calendar `detach` | `onDetach()` calls JS to return all teleported components to hidden container. Components kept in server-side map. |
| Calendar `reattach` | Components re-appended to the calendar element; FullCalendar `cellDidMount` re-injects them |
| Resources added before `onAttach()` | Components created immediately and appended to the calendar element; Flow sends them on attach |

### Detach / Reattach

The existing `onAttach()` pattern in `FullCalendarScheduler` restores resources via `addResources()` on reattach. Component columns must follow the same pattern:

**On detach (`onDetach()`):**
- **An explicit `onDetach()` override calls a JS function (`returnAllComponentsToContainer()`) to move all teleported components back to the hidden container.** When the browser removes the client element and a later attach creates a new one, the call can run on the new element before its calendar exists. `initCalendar` then parks them across the first render and puts them back into the container (see the FullCalendar 7 note below). FullCalendar does not fire `cellWillUnmount` when the whole element goes, so the cells do not return their components themselves.
- The server-side `Map<String, T>` is **preserved** — component instances and their state survive detach
- The hidden container `Element` object is held as a server-side field and survives detach

**On reattach (every `onAttach` after the first):**

The check is not `isInitialAttach()`. Flow also reports the move of a view kept with `@PreserveOnRefresh` to a new UI and a client resync as initial attach, and the new client element needs the resources and components too (#499).

Executed as three sequential `beforeClientResponse` steps. All three use the synchronous `runWhenAttached` → `beforeClientResponse` pattern, registered in this exact order within the `onAttach()` method body to guarantee FIFO execution:

1. **Step 1** (`super.onAttach()`): The option sync brings the `resourceColumns` option with the auto-generated JS callbacks (`cellDidMount`/`cellWillUnmount`/`cellContent`). A new client element gets them from the element property `initialOptions`. On this reattach, `restoreStateFromServer` also restores the current view and date, and `restoreEventSources` the remote entry sources (#503).
2. **Step 2** (component re-append, registered in `FullCalendarScheduler.onAttach()` BEFORE Step 3): Re-append all component elements to the calendar element. The hidden container `Element` is a server-side child of the calendar element and comes back with it; the client re-creates it if FullCalendar wiped it (`ensureComponentContainer`).
3. **Step 3** (`FullCalendarScheduler.onAttach()` → `addResources`, registered AFTER Step 2): Re-adds resources to FullCalendar → FullCalendar renders resource rows → `cellDidMount` fires → components are moved into their cells

Component state (e.g., DatePicker value, TextField text) is preserved because the Vaadin component instances were never destroyed — Vaadin sends full state via UIDL on reattach.

**Key invariant:** The component _instances_ survive detach/reattach. Only the DOM attachment changes. This is consistent with how Vaadin handles all child components on detach/reattach.

```
Timeline:
  attach    → components created, appended to the calendar element, injected into cells
  onDetach  → JS returns all teleported components to hidden container
  detach    → DOM removed, components still in server-side map
  reattach  → Step 1: option sync, Step 2: re-append components, Step 3: addResources → cellDidMount
```

### Client-Side Implementation (full-calendar-scheduler.ts)

The TypeScript side needs the following new functionality:

1. **Hidden container**: Created as `<div style="display:none" data-fc-component-container>` inside the calendar element. The attribute is scoped per calendar instance (no ID needed — `cellDidMount` traverses up from `info.el` to find its own calendar's container).

2. **cellDidMount generation**: For each `ComponentResourceColumn`, the cell callbacks (`cellContent`, `cellDidMount`, `cellWillUnmount`) are snippets of the add-on (`ComponentResourceColumnSnippets`), so they work under a strict Content Security Policy. The column key is their parameter `$0`. Resource IDs are escaped with `CSS.escape()` to prevent selector injection. `cellDidMount` searches the calendar element for the component with the resource id and column key and moves it into the cell cushion; `cellWillUnmount` parks it in the hidden container again.

3. **cellWillUnmount generation**: Move element back. The cell holds only its own component, so it selects by column key:
   ```javascript
   function(info) {
     var calendarEl = info.el.closest('vaadin-full-calendar-scheduler');
     if (!calendarEl) return;
     var container = calendarEl.querySelector('[data-fc-component-container]');
     if (!container) return;
     // $0 is the column key, the snippet parameter
     var component = info.el.querySelector('[data-rc-resource-id][data-rc-column-key="' + $0 + '"]');
     if (component) {
       component.style.display = 'none';
       container.appendChild(component);
     }
   }
   ```

4. **cellContent suppression**: Auto-set to `function() { return { domNodes: [] } }` to prevent FullCalendar from rendering any default content in the cell.

5. **`removeComponents(instanceIds)` method**: Callable method on the TS web component. Each component element carries a unique `data-rc-instance` attribute, set by the server on creation. Whenever the server destroys components (resource removed, all resources removed, columns replaced, `refresh()`, `refreshAll()`), it calls this method with their instance ids. Flow cannot remove these elements itself, because they are no longer direct children of the calendar element. The method removes exactly those elements, so a new component of the same resource and column stays. Then it moves each component into the cell of its resource and current column position (`mountComponents`). The client does the same after the server set new columns. FullCalendar keeps the cells of a row by position, so `cellDidMount` does not run again for a kept cell, and after a column reorder a kept cell belongs to another column. The cell is found by the resource id and the column position (`aria-colindex`) FullCalendar writes on each datagrid cell. FullCalendar renders group columns first, so the position counts them before the other columns.

6. **`returnAllComponentsToContainer()` method**: New callable method on the TS web component. Uses a **flat `querySelectorAll('[data-rc-resource-id]')` on the calendar element** (NOT per-cell queries) to find ALL teleported components regardless of their current DOM position — they may be in FullCalendar cells, in the hidden container, or in limbo if FullCalendar has partially destroyed cells. Moves each found element back to the hidden container.

### Refresh and removal on the client

**Problem:** A component that `cellDidMount` moved into a cell, or `cellWillUnmount` into the hidden container, is no longer a direct child of the calendar element. When the server removes it, Flow does not remove it in the browser. It stays in the DOM, and `cellDidMount` would mount it again for a resource re-added with the same id. A new component created by `refresh()`, `refreshAll()` or new columns is appended to the calendar element, and FullCalendar keeps the cell, so `cellDidMount` does not move it in. After a column reorder, a kept cell belongs to another column.

**Solution:** The server destroys and re-creates the components right away, in the call of `refresh()` or `refreshAll()`, so later changes in the same request see the result. It calls `removeComponents(instanceIds)` for the destroyed components (client item 5). The client removes the old elements by instance id and moves each component into the cell of its resource and current column position (`mountComponents`), also after the server set new columns.

### Integration with existing ResourceColumn

`ComponentResourceColumn<T extends Component>` **extends** `ResourceColumn`:
- Inherits `field`, `width`, `group`, `headerClass`, etc.
- `field` serves as a unique column key; the default FullCalendar cell rendering is suppressed via an auto-generated empty `cellContent` callback. FullCalendar still looks up the field value internally, but the suppressed `cellContent` prevents it from being displayed.
- Overrides all `withXxx()` fluent methods to return `ComponentResourceColumn<T>` (covariant return)
- Overrides `withCellContent()`, `withCellDidMount()`, `withCellWillUnmount()` (all 6 overloads: String + JsCallback per method) to throw `UnsupportedOperationException` — these are managed internally
- Overrides `toJson()`: calls `super.toJson()` for inherited properties (field, width, group, headerClass, etc.) then **adds** the `cellContent`, `cellDidMount`, and `cellWillUnmount` JSON entries with auto-generated JsCallback markers. (The parent does not write these entries since its fields are null — the override adds, not replaces.)

---

## Error Handling

| Scenario | Behavior |
|----------|----------|
| **Null callback** in constructor | `NullPointerException` (constructor parameter annotated `@NonNull`) |
| **Callback returns null** | `IllegalStateException("Component callback returned null for resource '" + resource.getId() + "'")` — fail fast with clear message |
| **Callback throws exception** | The exception is caught and not passed to the caller. The resource is still added to FullCalendar but has no component (no entry in the component map). `getComponent(resource)` returns `Optional.empty()` for this resource. `refresh(resource)` and `refreshAll()` skip it, because they only re-create existing components. Setting the columns again calls the callback again. |
| **Callback fails during `refreshAll()`** | A callback that throws is skipped like in `addResource()`. A callback that returns null or an already-attached component is a failure: `refreshAll()` continues with the remaining resources, then throws an `IllegalStateException` wrapping the first failure. Successfully re-created components are in the map. Failed resources have no component, because all old ones are destroyed first. |
| **Callback returns already-attached component** (same instance for two resources) | `IllegalStateException("Component returned by callback is already attached — each resource must receive a unique component instance")` — detected by checking `component.getParent().isPresent()` before append |
| **`getComponent(null)`** | `NullPointerException` |
| **`refresh(null)`** | `NullPointerException` |
| **`refresh(resource)` for unregistered resource** | No-op (silent, no exception) |
| **`refreshAll()` with no resources** | No-op (safe) |
| **`refresh()` called while calendar is detached** | Complete no-op — no JS call, no map change. The old component remains in the map and will be re-injected on reattach. The user must call `refresh()` again after reattach if re-creation is needed. Implementation: guard with `boundCalendar.isAttached()` at the top of `refresh()`/`refreshAll()`. |
| **Duplicate column keys** in `setResourceColumns()` | `IllegalArgumentException("Duplicate column field key: 'xxx'")` — two columns (component or regular) with the same `field` value cause selector collisions and are rejected. |
| **Component column marked as group column** in `setResourceColumns()` | `IllegalArgumentException("Component column 'xxx' cannot be a group column")` — thrown before any column is unbound, so the columns set before stay (BR-22). |

---

## Business Rules

| ID | Rule |
|----|------|
| BR-01 | Each resource gets exactly one component instance per `ComponentResourceColumn` |
| BR-02 | The component callback is invoked on the server thread (UI access is available). `getComponent()`, `getComponents()`, `refresh()`, and `refreshAll()` must only be called from the UI thread. |
| BR-03 | Components are full Vaadin Flow components — all server-side features (listeners, data binding, validation) work |
| BR-04 | User must NOT manually set `cellContent`, `cellDidMount`, or `cellWillUnmount` on a `ComponentResourceColumn` — these are managed internally. All 6 overloads of `withCellContent()`, `withCellDidMount()`, `withCellWillUnmount()` (String + JsCallback) throw `UnsupportedOperationException`. |
| BR-05 | `getComponent(resource)` returns `Optional.empty()` for resources that do not have a component in this column (either not registered in the scheduler, or callback failed during creation) |
| BR-06 | When a resource is removed, its component is detached from the Vaadin tree and its element removed in the browser through `removeComponents` (preventing memory leaks and a stale component being mounted for a re-added resource with the same id). This includes recursive cleanup of child resources. |
| BR-07 | `ComponentResourceColumn` and regular `ResourceColumn` can be freely mixed in `setResourceColumns()` |
| BR-08 | If `setResourceColumns()` is called again, all previous component columns are unbound and their components destroyed. New component columns are bound and components created for all existing resources. |
| BR-09 | Components must survive FullCalendar view changes (e.g., switching from `resourceTimelineDay` to `resourceTimelineWeek`) without losing state |
| BR-10 | The hidden container div is a raw `Element` (not a Vaadin `Component`) — just a DOM parking spot. Created as `new Element("div")`. |
| BR-11 | A `ComponentResourceColumn` instance is bound to one calendar at a time. Passing it to a second calendar's `setResourceColumns()` while still bound throws `IllegalStateException`. |
| BR-12 | On calendar detach, `onDetach()` calls `returnAllComponentsToContainer()` JS to return teleported components to the hidden container. Component instances and their state are preserved in the server-side map. On reattach, they are re-appended to the calendar element, parked in the hidden container by `initCalendar`, and moved into FullCalendar cells again by `cellDidMount`. |
| BR-13 | Multiple `FullCalendarScheduler` instances on the same page each maintain independent component pools — no shared state, no cross-calendar interference |
| BR-14 | JS callbacks use `info.el.closest('vaadin-full-calendar-scheduler')` for DOM traversal — naturally scoped to the owning scheduler element. Resource IDs are escaped with `CSS.escape()` in selectors to prevent injection. |
| BR-15 | `updateResource()` does NOT re-create the component. The existing component survives resource property changes. Use `refresh(resource)` to force re-creation. |
| BR-16 | `getComponents()` returns an unmodifiable copy of the `Map<String, T>`, keyed by **resource ID** (String). It does not follow later changes, so `refresh()` can be called while iterating over it. Modifications throw `UnsupportedOperationException`. |
| BR-17 | Components of resources added before the calendar is attached to the UI are created immediately. Flow sends them on attach. |
| BR-18 | After `refresh()`, `refreshAll()` and new columns, every new component sits in the cell of its resource and current column position, also when the columns were reordered. |
| BR-19 | `removeAllResources()` destroys all components from all active component columns. |
| BR-20 | The callback must return a non-null, unique (not already attached) component instance per invocation. Violations are detected and throw `IllegalStateException` with a descriptive message. |
| BR-21 | Columns are unbound when removed from the active set via `setResourceColumns()`. An unbound column can be reused with a different calendar. |
| BR-22 | `setResourceColumns()` validates that all column `field` keys are unique across the provided list. Duplicate keys throw `IllegalArgumentException`. A `ComponentResourceColumn` marked as group column (`withGroup(true)`) also throws `IllegalArgumentException`, because a group cell belongs to a group of resources and has no resource for `cellDidMount` (#492). The `cellDidMount` snippet also ignores a cell without a resource, which covers a column marked with `withGroup(true)` after the columns were set. |
| BR-23 | If the callback throws during `addResource()`, the resource is added to FullCalendar but has no component. `getComponent()` returns empty. `refresh()` and `refreshAll()` skip it. Setting the columns again calls the callback again. |
| BR-24 | `refreshAll()` continues on partial callback failures: successful re-creations are applied, failed ones have no component (the old one is already destroyed). A callback that throws is skipped silently (BR-23). A null or already-attached result counts as a failure. After iteration, an `IllegalStateException` wrapping the first failure is thrown. |
| BR-25 | `refresh()` / `refreshAll()` called while the calendar is detached are complete no-ops (no JS call, no map change). Guard: `boundCalendar.isAttached()`. The existing components remain and are re-injected on reattach. |
| BR-26 | Removing a resource before the client calendar exists does not create it. The client call `removeComponents` can arrive before the calendar exists; `mountComponents` then does nothing, and `cellDidMount` mounts the components after the first render. |

---

## Risks & Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| FullCalendar destroys cells on view change → components lose DOM parent | Components become orphaned, Vaadin loses connection | `cellWillUnmount` moves them back to hidden container BEFORE FullCalendar removes the cell |
| FullCalendar does NOT fire `cellWillUnmount` during full calendar detach/destruction | Components orphaned in non-existent FullCalendar cells | Explicit `onDetach()` override calls `returnAllComponentsToContainer()` JS. On a new client element, `initCalendar` parks all component elements. Both use a flat `querySelectorAll` on the calendar element, not per-cell queries. |
| Large number of resources → many component instances | Memory/performance degradation | Document recommended limit (~100-200 resources with component columns); consider lazy creation for collapsed child resources. Implementation note: consider logging a warning when component count exceeds 200. |
| Component focus lost on FullCalendar re-render | User experience degradation (e.g., typing in TextField, FullCalendar re-renders, focus lost) | Accept as known limitation; document it. FullCalendar re-renders are typically user-initiated (navigation) |
| Keyboard event propagation to FullCalendar | Enter/Arrow keys in TextField could trigger FullCalendar navigation (FullCalendar listens at calendar container level) | E2E test for keyboard events in components. FullCalendar typically checks `event.target` and skips form elements, but verify per view type. Document as potential issue. |
| Thread safety — component creation on resource add | Race condition if resources added from background thread | Components are created in the UI access context (same as Vaadin's `access()` pattern). Document that `getComponent()`/`getComponents()` must be called from UI thread only. |
| Components added before calendar is attached | Components not rendered, `appendChild` has no effect | Components are created immediately and appended to the calendar element; Flow sends them on attach and `cellDidMount` moves them into the cells |
| Detach/reattach: hidden container DOM is lost on detach | Components no longer visible after reattach | Hidden container Element held as field and server-side child of the calendar element; the client re-creates the container if FullCalendar wiped it (`ensureComponentContainer`) |
| Multiple calendars: DOM selector collisions | Wrong component injected into wrong calendar's cell | Use `info.el.closest('vaadin-full-calendar-scheduler')` — naturally scoped, no global selectors |
| ComponentResourceColumn shared across calendars | Component belongs to two parents → Vaadin exception | Throw `IllegalStateException` on second bind; document "create separate instances" pattern |
| Removed component stays in the browser DOM | Leak; a re-added resource with the same id gets the old, disconnected component | `removeComponents` removes the element by its instance id, and `mountComponents` moves the new component into its cell (see *Refresh and removal on the client*) |
| CSS selector injection via resource IDs | Malicious resource ID breaks querySelector, matches wrong element | All resource IDs escaped with `CSS.escape()` before embedding in attribute selectors. Column keys are server-controlled (baked into generated JS at generation time). |
| `setResourceColumns()` called with no component columns after previous call had them | Orphaned components, memory leak | Explicitly destroy all components from previous component columns and unbind them when `setResourceColumns()` replaces the column list |
| Removing parent resource does not clean up child components | Memory leak, stale components in map | `removeResources()` recursively destroys child resource components |
| Callback returns null or duplicate component | NPE deep in DOM logic or silent component theft | Explicit validation after callback invocation: null → `IllegalStateException`, already-attached → `IllegalStateException` (see Error Handling) |
| `display:none` container affects initial component rendering | Vaadin web components may not fully initialize while hidden | E2E tests verify that DatePicker and TextField work correctly after being moved from the hidden container to a visible cell. |

**Confirmed non-issues (from Vaadin Expert review):**
- **Overlay positioning**: Vaadin 25 uses the native Popover API (`popover="manual"`, top layer rendering). CSS `transform` on FullCalendar ancestors does NOT affect overlay positioning. This was a concern in older Vaadin versions but is resolved.
- **Push/WebSocket**: Pattern is transport-independent; node IDs work identically with Push.
- **Lit component `appendChild` move**: Safe — Lit guards against full re-initialization on reconnect. `connectedCallback`/`disconnectedCallback` fire but state is preserved.
- **`evaluateCallbacks()` in full-calendar.ts**: Correctly handles nested `__jsCallback` and `__jsSnippet` markers in arrays (recurses into `resourceColumns` array elements).

- FullCalendar 7 replaces the content of the calendar element on its first render, which removes elements attached from the server. The scheduler client parks the component elements across that first render and puts them back afterwards. It collects them anywhere inside the element, the component container included (#497).

---

## Acceptance Criteria

- [ ] A `ComponentResourceColumn<T>` can be created with a `SerializableFunction<Resource, T>` callback
- [ ] `getComponent(resource)` returns `Optional<T>` (type-safe, no casting needed)
- [ ] `getComponents()` returns `Map<String, T>` (unmodifiable, keyed by resource ID)
- [ ] Components render visually inside the resource area cells in timeline views
- [ ] Components render visually inside the resource area cells in vertical resource views (resourceTimeGrid)
- [ ] Components are interactive (e.g., DatePicker opens calendar popup, TextField accepts input)
- [ ] Components survive FullCalendar view changes without losing state (e.g., a DatePicker value persists)
- [ ] Adding a resource creates a component; removing a resource destroys its component
- [ ] Removing a parent resource also destroys child resources' components
- [ ] Child resources (added via `Resource.addChild()`) also get components created
- [ ] `removeAllResources()` destroys all components
- [ ] `refresh(resource)` destroys and re-creates a single resource's component (state is lost — documented). No-op for unregistered resources.
- [ ] `refreshAll()` destroys and re-creates all components, and moves each new one into its cell
- [ ] `updateResource()` does NOT destroy/re-create the component
- [ ] Component columns and regular columns can be mixed freely
- [ ] All 6 overloads of `withCellContent()`/`withCellDidMount()`/`withCellWillUnmount()` throw `UnsupportedOperationException`
- [ ] All inherited `withXxx()` fluent methods return `ComponentResourceColumn<T>` (covariant)
- [ ] Components are properly detached when the calendar is removed from the UI
- [ ] No memory leaks — removed resources' components are garbage-collectible
- [ ] Replacing component columns via second `setResourceColumns()` call cleans up old components and unbinds old columns
- [ ] `setResourceColumns(List.of())` cleans up everything
- [ ] Unbound columns can be reused with a different calendar
- [ ] **Error handling**: Null callback → NPE; callback returns null → ISE; callback returns duplicate → ISE; duplicate column keys → IAE; component column with `withGroup(true)` → IAE
- [ ] **Callback throws**: Resource added to FullCalendar but no component; `getComponent()` returns empty; `refresh()` skips it
- [ ] **refreshAll() partial failure**: Continues iterating, applies successful re-creations, throws ISE after completion
- [ ] **refresh() while detached**: Silently ignored, old component retained
- [ ] **Detach/Reattach**: `onDetach()` returns teleported components to container; after reattach, components are functional (values preserved, listeners still fire)
- [ ] **Multiple calendars**: Two `FullCalendarScheduler` instances on one page with component columns do not interfere with each other
- [ ] **Column binding**: Passing the same `ComponentResourceColumn` instance to two calendars simultaneously throws `IllegalStateException`
- [ ] **Pre-attach resources**: Resources added before calendar attach get their components immediately, and the components appear in the cells after attach
- [ ] **CSS.escape()**: Resource IDs with special characters in selectors are handled correctly
- [ ] **Keyboard events**: TextField inside component column accepts Enter/Arrow keys without triggering FullCalendar navigation

---

## Tests

### Unit Tests

- [ ] `ComponentResourceColumnTest` — callback invocation, component map management, JSON serialization (incl. auto-generated `cellContent`/`cellDidMount`/`cellWillUnmount` in `toJson()`), refresh logic
- [ ] `ComponentResourceColumnTest` — all 6 overloads of `withCellContent()`/`withCellDidMount()`/`withCellWillUnmount()` throw `UnsupportedOperationException`
- [ ] `ComponentResourceColumnTest` — `IllegalStateException` on double-bind to two calendars
- [ ] `ComponentResourceColumnTest` — unbound column can be reused with different calendar
- [ ] `ComponentResourceColumnTest` — `getComponents()` returns unmodifiable `Map<String, T>`
- [ ] `ComponentResourceColumnTest` — type-safe `getComponent()` returns `Optional<T>`
- [ ] `ComponentResourceColumnTest` — callback returns null → `IllegalStateException`
- [ ] `ComponentResourceColumnTest` — callback returns already-attached component → `IllegalStateException`
- [ ] `ComponentResourceColumnTest` — callback receives correct Resource instance (same object reference, with extendedProps)
- [ ] `ComponentResourceColumnTest` — `refresh(unregisteredResource)` is no-op
- [ ] `ComponentResourceColumnTest` — fluent `withXxx()` methods return `ComponentResourceColumn<T>`
- [ ] `ComponentResourceColumnTest` — null callback in constructor → `NullPointerException`
- [ ] `ComponentResourceColumnTest` — callback throws exception → resource has no component, `getComponent()` returns empty
- [ ] `ComponentResourceColumnTest` — `refreshAll()` partial failure: successful re-creations applied, ISE thrown
- [ ] `ComponentResourceColumnTest` — `getComponent(null)` → NPE, `refresh(null)` → NPE
- [ ] `ComponentResourceColumnTest` — `refreshAll()` with no resources → safe no-op
- [ ] `FullCalendarSchedulerTest` — `addResource`/`removeResource` triggers component creation/destruction on active component columns
- [ ] `FullCalendarSchedulerTest` — `updateResource()` does NOT trigger component re-creation
- [ ] `FullCalendarSchedulerTest` — `removeResource` with children recursively destroys child components
- [ ] `FullCalendarSchedulerTest` — `removeAllResources()` destroys all components
- [ ] `FullCalendarSchedulerTest` — `setResourceColumns()` replacing columns cleans up old components and unbinds old columns
- [ ] `FullCalendarSchedulerTest` — `setResourceColumns(List.of())` cleans up everything
- [ ] `FullCalendarSchedulerTest` — set columns → add resources → set columns again (re-creation for existing resources)
- [ ] `FullCalendarSchedulerTest` — duplicate column field keys in `setResourceColumns()` → `IllegalArgumentException`
- [ ] `FullCalendarSchedulerTest` — mixed regular + component columns produce correct `toJson()` output

### E2E Tests

- [ ] `component-resource-columns.spec.js` — DatePicker renders in resource cell, is interactive, survives view change, value persists after navigation
- [ ] `component-resource-columns.spec.js` — Resource added after column setup gets component rendered
- [ ] `component-resource-columns.spec.js` — Resource removed cleans up component from DOM
- [ ] `component-resource-columns.spec.js` — Two calendars on same page with component columns are independent
- [ ] `component-resource-columns.spec.js` — Detach/reattach preserves component state
- [ ] `component-resource-columns.spec.js` — Keyboard events in TextField (Enter, Arrow keys) don't trigger FullCalendar navigation
- [ ] `component-resource-columns.spec.js` — DatePicker overlay opens at correct position in timeline view
- [ ] `component-resource-columns.spec.js` — Component rendered from hidden container is fully functional (not broken by initial `display:none`)

---

## Open Questions

1. **Should collapsed child resources eagerly create components?** Lazy creation would save memory but adds complexity. Recommendation: eager creation initially, optimize later if needed.
2. **Should the header cell also support a component?** (e.g., a "Select All" checkbox in the header). This could be a separate `withHeaderComponent(Component)` method. Recommendation: defer to a follow-up UC. Current API does not preclude it.
3. **What about ComponentRenderer-style reuse (like Grid)?** Grid reuses component instances when scrolling. FullCalendar resource lists are typically small enough that reuse isn't needed. Recommendation: one component per resource, no reuse pool.
4. **Lazy-loaded resources**: Currently not supported server-side (resources are always eagerly added). If lazy resource loading is added later, component creation must hook into the lazy-load arrival point. Not a concern for the initial implementation.

---

## Related FullCalendar Docs

- [resourceColumns](https://fullcalendar.io/docs/resourceColumns)
- [Content Injection](https://fullcalendar.io/docs/content-injection)
- [cellDidMount / cellWillUnmount (render hooks)](https://fullcalendar.io/docs/resourceColumns)
