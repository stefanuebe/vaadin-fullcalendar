/*
   Copyright 2023, Stefan Uebe

   Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
   documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
   rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
   permit persons to whom the Software is furnished to do so, subject to the following conditions:

   The above copyright notice and this permission notice shall be included in all copies or substantial portions
   of the Software.

   THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
   WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
   COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
   OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

   Exception of this license is the separately licensed part of the styles.
*/
import {Calendar, CalendarOptions, DateInput, DateRangeInput, DurationInput, PluginInput} from 'fullcalendar';
import interaction, {Draggable} from 'fullcalendar/interaction';
import dayGridPlugin from 'fullcalendar/daygrid';
import timeGridPlugin from 'fullcalendar/timegrid';
import listPlugin from 'fullcalendar/list';
import multiMonthPlugin from 'fullcalendar/multimonth';
import allLocales from 'fullcalendar/locales-all';
import rrulePlugin from '@fullcalendar/rrule';
import googleCalendarPlugin from '@fullcalendar/google-calendar';
import iCalendarPlugin from '@fullcalendar/icalendar';
import legacyClassNamesPlugin from './legacy-class-names';
import vaadinTheme from './vaadin-theme';

// @ts-ignore TypeScript knows no type of a plain CSS import
import 'fullcalendar/skeleton.css';

// Simple type, that allows JS object property access via ["xyz"]
export type IterableObject = {
    [key: string]: any,
    hasOwnProperty: (key: string) => boolean;
};

/**
 * Loads a FullCalendar theme and resolves to its theme plugin, or to a module whose default export is the plugin. The
 * loader also loads the theme's CSS.
 */
export type ThemeLoader = () => Promise<PluginInput | { default: PluginInput }>;

const stockThemes: Record<string, ThemeLoader> = {
    classic: () => loadStockTheme('classic', import('fullcalendar/themes/classic'),
        import('fullcalendar/themes/classic/theme.css?inline'), import('fullcalendar/themes/classic/palette.css?inline')),
    monarch: () => loadStockTheme('monarch', import('fullcalendar/themes/monarch'),
        import('fullcalendar/themes/monarch/theme.css?inline'),
        import('fullcalendar/themes/monarch/palettes/purple.css?inline')),
    breezy: () => loadStockTheme('breezy', import('fullcalendar/themes/breezy'),
        import('fullcalendar/themes/breezy/theme.css?inline'),
        import('fullcalendar/themes/breezy/palettes/indigo.css?inline')),
    forma: () => loadStockTheme('forma', import('fullcalendar/themes/forma'),
        import('fullcalendar/themes/forma/theme.css?inline'), import('fullcalendar/themes/forma/palettes/blue.css?inline')),
    pulse: () => loadStockTheme('pulse', import('fullcalendar/themes/pulse'),
        import('fullcalendar/themes/pulse/theme.css?inline'), import('fullcalendar/themes/pulse/palettes/red.css?inline')),
};

// The default theme comes with this module, so a calendar shows it without waiting for a load
const themeLoaders = new Map<string, ThemeLoader>([...Object.entries(stockThemes), ['vaadin', async () => vaadinTheme]]);

/** Loaded theme plugins by name. Each theme is loaded once per page, however many calendars use it. */
const loadedThemes = new Map<string, Promise<PluginInput>>();
/**
 * Plugins of themes that finished loading, so a calendar created later gets its theme without a second render. The
 * default theme is there from the start.
 */
const resolvedThemes = new Map<string, PluginInput>([['vaadin', vaadinTheme]]);

// The entry data of the last drag of each registered draggable element, as its eventData returned it at the start of
// the drag. Shared by all calendars, because an element registered on one calendar can be dropped on another.
const lastDragEventData = new WeakMap<HTMLElement, any>();

// The client side names of the entry events and of their counterparts for the entries of a remote entry source.
// Drop and resize are routed in addEventHandlersToOptions on their own.
const REMOTE_ENTRY_EVENT_NAMES: Record<string, string> = {
    eventClick: 'externalEntryClick',
    eventMouseEnter: 'externalEntryMouseEnter',
    eventMouseLeave: 'externalEntryMouseLeave',
    eventDragStart: 'externalEntryDragStart',
    eventDragStop: 'externalEntryDragStop',
    eventResizeStart: 'externalEntryResizeStart',
    eventResizeStop: 'externalEntryResizeStop',
    eventLeave: 'externalEntryLeave',
};

/**
 * Assigns id="entry-<entryId>" to the start segment of a rendered entry, with a "-<resourceId>" suffix when the
 * entry is assigned to more than one resource (Scheduler resource views). Drag previews (mirrors) and non-start
 * segments of multi-day entries are skipped, so the id stays unique. See FullCalendar#setAutoProvideEntryIdOnClient.
 */
function assignEntryId(info: any) {
    if (info.el?.classList?.contains('fc-event-mirror') || !info.event.id || !info.isStart) {
        return;
    }

    // The Scheduler plugin patches EventApi.getResources even for plain calendars when it is loaded. Its body
    // throws for entries that were never set up with resources, which then are plain entries.
    let resources: any[] = [];
    try {
        resources = info.event.getResources?.() ?? [];
    } catch (e) {
        resources = [];
    }
    const resourceId = info.el.closest?.('[data-resource-id]')?.getAttribute('data-resource-id');
    info.el.id = resources.length > 1 && resourceId
        ? `entry-${info.event.id}-${resourceId}`
        : `entry-${info.event.id}`;
}

/**
 * Turns a JsCallback marker into a producer of the function or value it stands for. Returns undefined for a value
 * that is no marker. The producer is called with the "this" and the arguments the place of the callback defines,
 * named by parameterNames for a string. Most places call it once without arguments. The native entry listeners call
 * it on each mount with the info of the mount, see createEntryDidMount.
 * <p>
 * A string marker ({@code __jsCallback}) is compiled with new Function, which a Content Security Policy without
 * unsafe-eval refuses. Only that callback is missing then, and the calendar still renders. A snippet marker
 * ({@code __jsSnippet}) names a function the build put into the bundle, registered by Flow in
 * window.Vaadin.Flow.jsSnippets. Called with the captures, it returns the producer, a function whose body is the
 * expression of the snippet method, "return function(...) {...}". Nothing is compiled from a string. See ADR 0005.
 */
function resolveProducer(value: any, parameterNames: string[] = []): ((...args: any[]) => any) | undefined {
    if (typeof value.__jsCallback === 'string') {
        try {
            return new Function(...parameterNames, "return " + value.__jsCallback) as (...args: any[]) => any;
        } catch (e) {
            if (!(e instanceof EvalError)) {
                throw e;
            }
            console.error('FullCalendar: the Content Security Policy refuses the JsCallback string. '
                + 'Declare the callback as a snippet, see JsCallback.', e);
            return () => undefined;
        }
    }

    const snippet = value.__jsSnippet;
    if (snippet != null && typeof snippet.id === 'string') {
        const registry = (window as any).Vaadin?.Flow?.jsSnippets;
        const factory = registry && Object.prototype.hasOwnProperty.call(registry, snippet.id)
            ? registry[snippet.id]
            : undefined;
        if (typeof factory !== 'function') {
            console.error(`FullCalendar: no JavaScript in the bundle for the JsCallback snippet ${snippet.id}. `
                + 'The build collects the JsDefinition interfaces it finds, but did not collect this one.');
            return () => undefined;
        }
        return factory(...(snippet.captures ?? []));
    }

    return undefined;
}

/**
 * Calls a producer of resolveProducer. A producer that throws, for instance a snippet written as a function body
 * instead of "return function(...) {...}", yields undefined, so only that callback is missing.
 */
function produceSafely(produce: ((...args: any[]) => any) | undefined, thisArg: any, args: any[]): any {
    try {
        return produce?.apply(thisArg, args);
    } catch (e) {
        console.error('FullCalendar: a JsCallback could not be created. A snippet has to return the function, as in '
            + '"return function(info) {...}".', e);
        return undefined;
    }
}

/**
 * Creates the eventDidMount function from the value FullCalendar#buildEntryDidMount composes: it assigns the entry
 * id, calls the user callback and registers the native entry listeners, in that order.
 * <p>
 * A listener is created on each mount. It gets the info of the mount as "info" and the calendar as "this", so it can
 * read the entry the element belongs to. The listener itself is not bound and gets the entry element as "this", as
 * any DOM listener.
 */
function createEntryDidMount(composed: any, getCalendar: () => Calendar | undefined) {
    const user = composed.user ? evaluateCallbacks(composed.user, getCalendar) : undefined;
    const listeners = Object.entries(composed.listeners ?? {})
        .map(([eventName, marker]) => [eventName, resolveProducer(marker, ['info'])] as [string, any]);

    return function (this: any, info: any) {
        if (composed.autoId) {
            assignEntryId(info);
        }
        if (typeof user === 'function') {
            user.apply(this, arguments);
        }
        listeners.forEach(([eventName, produce]) => {
            const listener = produceSafely(produce, getCalendar() ?? this, [info]);
            if (listener) {
                info.el.addEventListener(eventName, listener);
            }
        });
    };
}

/**
 * Recursively walks a value and evaluates any JsCallback markers, as string ({@code __jsCallback}) or as snippet
 * ({@code __jsSnippet}), see {@link resolveProducer}.
 * <p>
 * A callback that evaluates to a function is called with the calendar as "this". The calendar is looked up at
 * call time, because it does not exist yet while the initial options are evaluated. The library already calls
 * some callbacks while it creates the calendar, and those keep the "this" the library gives them. For a
 * validRange function that is the calendar as well. For a now or date format function it is an
 * internal object in that call, and later calls get the calendar.
 * An arrow function keeps its lexical "this", and a value that is not a function stays as it is.
 * <p>
 * IMPORTANT: This function must only be called on option/config objects, never on
 * entry/event data arrays, to prevent accidental code execution from user data.
 * @param value value to evaluate
 * @param getCalendar returns the calendar that becomes "this" of the callbacks, or undefined while it is created
 */
export function evaluateCallbacks(value: any, getCalendar: () => Calendar | undefined): any {
    if (value == null || typeof value !== 'object') return value;

    if (value.__entryDidMount != null && typeof value.__entryDidMount === 'object') {
        return createEntryDidMount(value.__entryDidMount, getCalendar);
    }

    const produce = resolveProducer(value);
    if (produce) {
        const callback = produceSafely(produce, undefined, []);
        if (typeof callback !== 'function') {
            return callback;
        }

        // FullCalendar may read the number of parameters of a callback, so the wrapper keeps it
        const bound = function (this: any, ...args: any[]) {
            return callback.apply(getCalendar() ?? this, args);
        };
        Object.defineProperty(bound, 'length', {value: callback.length});
        // getOption(...).toString() and debugging show the code of the application, not of the wrapper
        bound.toString = () => callback.toString();

        return bound;
    }

    // Array — recurse into elements
    if (Array.isArray(value)) {
        return value.map((item) => evaluateCallbacks(item, getCalendar));
    }

    // Plain object — recurse into properties
    const result: any = {};
    for (const key of Object.keys(value)) {
        result[key] = evaluateCallbacks(value[key], getCalendar);
    }
    return result;
}

/**
 * Loads a stock theme: its plugin, its stylesheet and its default palette. The palette goes into the cascade layer
 * "fc-palette", so that any unlayered palette or color variable of the application wins, regardless of load order
 * (ADR 0002). The CSS is imported as text and wrapped here, so the layer does not depend on the frontend build.
 */
async function loadStockTheme(name: string, plugin: Promise<any>, themeCss: Promise<any>, paletteCss: Promise<any>) {
    const [pluginModule, theme, palette] = await Promise.all([plugin, themeCss, paletteCss]);

    const style = document.createElement('style');
    style.dataset.fcTheme = name;
    // Vaadin's build turns "?inline" CSS into a Lit CSSResult, not a string. String() gives the CSS text of either.
    style.textContent = `${String(theme.default)}\n@layer fc-palette {\n${String(palette.default)}\n}`;
    document.head.append(style);

    return pluginModule.default;
}

export class FullCalendar extends HTMLElement {

    private _calendar!: Calendar;
    /** The calendar, or undefined before it exists. Unlike the getter "calendar", it never creates one. */
    protected createdCalendar = (): Calendar | undefined => this._calendar;
    private _draggables: Map<HTMLElement, Draggable> = new Map();

    /** IDs of entries fetched from the server-side EntryProvider. Used to distinguish external-source entries. */
    private serverEntryIds: Set<string> = new Set();

    protected noDatesRenderEvent = false;
    protected noDatesRenderEventOnOptionSetting = true;
    /**
     * Value of the moreLinkClick option: a string like "popover" or "day", or a function. The option is not passed
     * to FullCalendar, our own handler stays registered so the server keeps receiving the click.
     */
    protected moreLinkClickAction: any = "popover";
    protected prefetchEnabled = false;

    /** Pending revert functions from eventDrop/eventResize, keyed by entry ID. */
    private _pendingReverts: Map<string, () => void> = new Map();
    /**
     * Set by the server: whether a drop or resize is reverted here right away, because auto-revert is on and no
     * server-side listener exists for the gesture.
     */
    protected eventDropRevertsOnClient = false;
    protected eventResizeRevertsOnClient = false;

    /** The options the server set, from which the calendar is created. Later changes come with setOptions. */
    protected initialOptions = {};

    /** Theme selected by the server, see {@link fcTheme}. */
    private _fcTheme: string | undefined;
    /** Plugins of the calendar without the theme plugin. */
    private _basePlugins: PluginInput[] = [];
    /** The options last passed to FullCalendar, see {@link applyOptions}. FullCalendar cannot return them. */
    private _optionOverrides: Record<string, any> = {};
    /**
     * The add-on's own event handlers, by option name. A removed option that has one gets it back, so the server keeps
     * receiving the event. Any other removed option gets FullCalendar's default.
     */
    private _addonHandlers: Record<string, any> = {};
    /** The last evaluated values of the views option, by view and option name, see {@link evaluateViews}. */
    private _evaluatedViews: Map<string, { json: string, value: any }> = new Map();
    /** The eventAdd function passed with the last removal of an option, see {@link applyOptions}. */
    private _optionRemovalMarker: ((arg: any) => void) | undefined;

    /**
     * Registers a FullCalendar theme under the given name, so that the server can select it with
     * {@code FullCalendar#setTheme(String)}. The loader runs when a calendar first uses the theme. Register before
     * the calendar selects the theme, e.g. at the top level of a module loaded with {@code @JsModule}.
     * <pre>
     * FullCalendar.registerTheme('corporate', () => import('./corporate-theme'));
     * </pre>
     * A name that is already registered, also a stock theme name, is replaced. Calendars that already show the
     * replaced theme keep it until they select a theme again.
     */
    static registerTheme(name: string, loader: ThemeLoader) {
        themeLoaders.set(name, loader);
        loadedThemes.delete(name);
        resolvedThemes.delete(name);
    }

    connectedCallback() {
        if (!this._calendar) {
            this.initCalendar();
        }
        try {
            (this as any).$server.setBrowserTimezone(Intl.DateTimeFormat().resolvedOptions().timeZone);
        } catch (e) {
            console.log("Could not obtain browsers time zone", e);
        }
    }

    /**
     * Called when the element is removed from the DOM. Cleans up resources.
     */
    disconnectedCallback() {
        // Clean up draggable instances to prevent listener leaks
        this._draggables.forEach(d => d.destroy());
        this._draggables.clear();

        // Clean up pending revert functions
        this._pendingReverts.clear();
    }

    protected initCalendar() {
        if (!this._calendar) {
            const initialOptions: any = this.initialOptions;
            this._addonHandlers = {};
            this.addEventHandlersToOptions(this._addonHandlers, this.createEventHandlers());
            // views are evaluated on their own, so a later change keeps the evaluated values that did not change
            let options = this.createInitOptions({...initialOptions, views: undefined});
            // the raw value, createInitOptions replaced it with our own handler before evaluating the callbacks
            this.setMoreLinkClickAction(initialOptions.moreLinkClick);
            options.views = this.evaluateViews(initialOptions.views);
            // the final list, including the plugins subclasses added in their createInitOptions
            this._basePlugins = options.plugins;
            const themePlugin = this._fcTheme ? resolvedThemes.get(this._fcTheme) : undefined;
            if (themePlugin) {
                options.plugins = [...this._basePlugins, themePlugin];
            }

            this._optionOverrides = options;
            this._calendar = new Calendar(this, options);

            this.initEventProviderCallbacks();

            // needed for method calls, that somehow access the calendar's internals.
            // FullCalendar resizes itself when the element changes size.
            this._calendar.render();

            // hidden, not unrendered, so the server's calls on the calendar work while the theme loads
            if (!themePlugin && this._fcTheme && loadedThemes.has(this._fcTheme)) {
                this.style.visibility = 'hidden';
            }
        }
    }

    protected createInitOptions(initialOptions = {}): any {
        let events = this.createEventHandlers();

        let options: CalendarOptions = {};

        // before the server's options, so a raw option replaces the add-on's handler, as it does in a later setOptions
        const handlers: Record<string, any> = {};
        this.addEventHandlersToOptions(handlers, events);
        // moreLinkClick keeps the add-on's handler, which runs the server's value as the link's action, see
        // setMoreLinkClickAction. initCalendar passes that value on.
        const {moreLinkClick, ...serverOptions} = initialOptions as any;
        Object.assign(options, handlers, serverOptions);

        // Subclasses push their own plugins into options.plugins. initCalendar keeps the final list for theme changes
        // and adds the theme plugin.
        options.plugins = [
            interaction,
            dayGridPlugin,
            timeGridPlugin,
            listPlugin,
            multiMonthPlugin,
            rrulePlugin,
            googleCalendarPlugin,
            iCalendarPlugin as PluginInput, // its typings do not match PluginInput
            legacyClassNamesPlugin
        ];

        // Evaluate any JsCallback markers in initial options before passing them to FullCalendar
        for (const key of Object.keys(options)) {
            (options as Record<string, any>)[key] = this.evaluateOption(key, (options as Record<string, any>)[key], handlers);
        }

        // after the evaluation, which would copy all locales, and contain no callbacks
        // @ts-ignore
        options['locales'] = allLocales;

        return options;
    }

    /**
     * Creates an object that maps client side event information to server side information.
     * The returned object contains keys, that will be interpreted as client and server side event names.
     * Each key is assigned a function that takes the event info object as parameter and returns the
     * set of information as an object.
     * <br><br>
     * Does also include navLinkDayClick, navLinkWeekClick, but here the parameters are different (date for day
     * and weekStart moment for week). See FullCalendar doc for details about these functions. Same for moreLinkClick.
     * <br><br>
     * Example of the returned object.
     * <pre>
     {
     select: (eventInfo) => {
     return {
     start: eventInfo.startStr,
     end: eventInfo.endStr,
     allDay: eventInfo.allDay,
     resource: eventInfo.resource ? eventInfo.resource.id : null
     }
     },
     eventClick: (eventInfo) => {
     return {
     id: eventInfo.event.id
     }
     }
     }
     * </pre>
     * @returns an eventhandler definition object
     */
    protected createEventHandlers() {
        // definition of the client to server event mapping
        return {
            dateClick: (eventInfo: any) => {
                return {
                    date: this.formatDate(eventInfo.date, eventInfo.allDay),
                    allDay: eventInfo.allDay,
                    resource: eventInfo.resource ? eventInfo.resource.id : null
                }
            },
            select: (eventInfo: any) => {
                return {
                    start: this.formatDate(eventInfo.start, eventInfo.allDay),
                    end: this.formatDate(eventInfo.end, eventInfo.allDay),
                    allDay: eventInfo.allDay,
                    resource: eventInfo.resource ? eventInfo.resource.id : null
                }
            },
            eventClick: (eventInfo: any) => {
                let event = eventInfo.event;
                return {
                    id: event.id, // we keep this for backward compatibility, but not used by us on server side
                    data: this.convertToEventData(event),
                    sourceId: event.source?.id ?? null,
                }
            },
            eventMouseEnter: (eventInfo: any) => {
                let event = eventInfo.event;
                return {
                    data: this.convertToEventData(event),
                    sourceId: event.source?.id ?? null,
                }
            },
            eventMouseLeave: (eventInfo: any) => {
                let event = eventInfo.event;
                return {
                    data: this.convertToEventData(event),
                    sourceId: event.source?.id ?? null,
                }
            },
            eventResize: (eventInfo: any) => {
                return {
                    data: this.convertToEventData(eventInfo.event),
                    delta: eventInfo.endDelta,
                    sourceId: eventInfo.event?.source?.id ?? null,
                }
            },
            eventDrop: (eventInfo: any) => {
                return {
                    data: this.convertToEventData(eventInfo.event, eventInfo.oldResource, eventInfo.newResource),
                    delta: eventInfo.delta,
                    sourceId: eventInfo.event?.source?.id ?? null,
                }
            },
            datesSet: (eventInfo: any) => {
                if (!this.noDatesRenderEvent) {
                    let view = eventInfo.view;
                    return {
                        name: view.type,
                        intervalStart: this.formatDate(view.currentStart, true),
                        intervalEnd: this.formatDate(view.currentEnd, true),
                        start: this.formatDate(view.activeStart, true),
                        end: this.formatDate(view.activeEnd, true)
                    }
                }

                return false;
            },
            navLinkDayClick: (date: any) => {
                return {
                    date: this.formatDate(date, true),
                    allDay: true
                }
            },
            navLinkWeekClick: (weekStart: any) => {
                return {
                    date: this.formatDate(weekStart, true),
                    allDay: true
                }
            },
            moreLinkClick: (eventInfo: any) => {
                const allSegs = eventInfo.allSegs || [];
                let events = allSegs.map((seg: { event: any; }) => {
                    return this.convertToEventData(seg.event);
                });
                return {
                    date: this.formatDate(eventInfo.date, true),
                    allSegs: events
                }
            },
            viewDidMount: (eventInfo: any) => {
                let view = eventInfo.view;
                return {
                    name: view.type,
                    intervalStart: this.formatDate(view.currentStart, true),
                    intervalEnd: this.formatDate(view.currentEnd, true),
                    start: this.formatDate(view.activeStart, true),
                    end: this.formatDate(view.activeEnd, true)
                }
            },

            // Drag/resize lifecycle events
            eventDragStart: (eventInfo: any) => {
                return {data: this.convertToEventData(eventInfo.event), sourceId: eventInfo.event?.source?.id ?? null};
            },
            eventDragStop: (eventInfo: any) => {
                return {data: this.convertToEventData(eventInfo.event), sourceId: eventInfo.event?.source?.id ?? null};
            },
            eventResizeStart: (eventInfo: any) => {
                return {data: this.convertToEventData(eventInfo.event), sourceId: eventInfo.event?.source?.id ?? null};
            },
            eventResizeStop: (eventInfo: any) => {
                return {data: this.convertToEventData(eventInfo.event), sourceId: eventInfo.event?.source?.id ?? null};
            },

            // Unselect
            unselect: (_eventInfo: any) => {
                return {};
            },

            // External drag-drop
            drop: (eventInfo: any) => {
                const draggable = this.findDraggableElement(eventInfo.draggedEl);
                const eventData = draggable ? lastDragEventData.get(draggable) : null;
                return {
                    date: this.formatDate(eventInfo.date, eventInfo.allDay),
                    allDay: eventInfo.allDay,
                    draggedElData: eventData && eventData.create !== false ? JSON.stringify(eventData) : null,
                    draggableId: draggable ? draggable.getAttribute('data-draggable-id') : null
                };
            },
            eventReceive: (eventInfo: any) => {
                const event = eventInfo.event;

                // Send full event data for received entries (not just id/start/end/allDay)
                let data: any = {
                    ...this.convertToEventData(event),
                    title: event.title || '',
                    color: event.color || '',
                    // FC-UPDATE: event.display returns 'auto' also for an event without a display of its own, which would turn
                    //  into an explicit AUTO on the server and override the calendar's eventDisplay. The raw value is only
                    //  on the internal _def. Check whether a new library version offers it publicly.
                    display: event._def?.ui?.display || '',
                    extendedProps: event.extendedProps,
                };

                // Remove the client-side phantom entry — the server will manage persistence
                event.remove();

                const draggable = this.findDraggableElement(eventInfo.draggedEl);
                return {
                    data,
                    draggableId: draggable ? draggable.getAttribute('data-draggable-id') : null
                };
            },
            eventLeave: (eventInfo: any) => {
                return {data: this.convertToEventData(eventInfo.event), sourceId: eventInfo.event?.source?.id ?? null};
            }

        };
    }

    protected convertToEventData(event: any, oldResourceInfo: any = undefined, newResourceInfo: any = undefined) {
        let allDay = event.allDay;

        let start = this.formatDate(event.start, allDay);
        let end = event.end;

        // TODO add allDay parameters?
        if (end != null) {
            end = this.formatDate(end, allDay);
        } else if (event.allDay) { // when moved from time slotted to all day
            // start is the wall date (yyyy-MM-dd), so one calendar day is added to it. Adding 24 hours to the
            // instant stays on the same date on a 25-hour day at the end of DST.
            const day = new Date(start + 'T00:00:00Z');
            day.setUTCDate(day.getUTCDate() + 1);
            end = day.toISOString().substring(0, 10);
        } else { // when moved from all day to time slotted
            end = this.formatDate(new Date(event.start.valueOf() + 3600000), allDay); // + 1 hour
        }

        let data = {
            id: event.id,
            start,
            end,
            allDay,
            // editable: event.extendedProps.editable // FIXME necessary? editable state should not be defined on client, but server only
        };

        if (oldResourceInfo) {
            // @ts-ignore
            data.oldResource = oldResourceInfo.id;
        }

        if (newResourceInfo) {
            // @ts-ignore
            data.newResource = newResourceInfo.id;
        }

        return data;
    }

    /**
     * Formats the given date as an iso string. Setting asDay to true returns the day in the calendar's time zone
     * (yyyy-MM-dd), for values the server side reads as a LocalDate. Otherwise the instant is
     * returned as UTC (yyyy-MM-ddTHH:mm:ssZ).
     * @param date date
     * @param asDay format as day iso string (optional)
     */
    protected formatDate(date: string | Date, asDay = false) {
        if (!(date instanceof Date)) {
            date = new Date(date);
        }

        if (asDay) {
            // formatIso drops the time only when it is exactly midnight. Otherwise (e.g. 23:00 at the end of a
            // 25-hour DST day) it appends the time, which is cut off here. The wall date comes first.
            return this.calendar.formatIso(date, true).substring(0, 10);
        }

        return date.toISOString().replace(/\.\d{3}Z$/, 'Z');
    }

    /**
     * Takes care of registering the events in the options object. Can be overriden for custom handling
     * of special events.
     * @see createInitOptions
     * @see createEventHandlers
     *
     * @param options options
     * @param events events
     */
    protected addEventHandlersToOptions(options: any, events: any) {
        for (let eventName in events) {
            if (events.hasOwnProperty(eventName)) {
                if (eventName === "eventDrop" || eventName === "eventResize") {
                    options[eventName] = (eventInfo: any) => {
                        const eventDetails = events[eventName](eventInfo);
                        if (eventDetails) {
                            const entryId: string = eventInfo.event?.id;
                            const isExternal = entryId != null && !this.serverEntryIds.has(entryId);
                            const revertsOnClient = eventName === "eventDrop"
                                ? this.eventDropRevertsOnClient
                                : this.eventResizeRevertsOnClient;
                            // no server-side listener would answer, so nobody can apply the change
                            if (!isExternal && revertsOnClient && typeof eventInfo.revert === 'function') {
                                eventInfo.revert();
                                return;
                            }
                            // Only store the revert for internal entries — auto-revert semantics
                            // apply to drag/resize of existing entries, not to external-source drops.
                            // Storing them for external entries would leak into _pendingReverts.
                            if (!isExternal && entryId != null && typeof eventInfo.revert === 'function') {
                                this._pendingReverts.set(entryId, eventInfo.revert);
                            }
                            const domEventName = isExternal
                                ? (eventName === "eventDrop" ? "externalEntryDrop" : "externalEntryResize")
                                : eventName;
                            this.dispatchEvent(new CustomEvent(domEventName, {detail: eventDetails}));
                        }
                    };
                } else {
                    options[eventName] = (eventInfo: any) => {
                        const eventDetails = events[eventName](eventInfo);
                        if (eventDetails) {
                            // An entry of a remote entry source is not known on the server, so its events go out under a
                            // name of their own, which the RemoteEntry...Event classes listen to.
                            const remoteName = REMOTE_ENTRY_EVENT_NAMES[eventName];
                            const isRemote = remoteName && eventInfo.event && !this.serverEntryIds.has(eventInfo.event.id);
                            this.dispatchEvent(new CustomEvent(isRemote ? remoteName : eventName, {
                                detail: eventDetails
                            }));

                            if (eventName === "moreLinkClick") {
                                return typeof this.moreLinkClickAction === "function"
                                    ? this.moreLinkClickAction(eventInfo)
                                    : this.moreLinkClickAction;
                            }
                        }

                        return undefined;
                    }
                }
            }
        }
    }

    /**
     * Sets the events callback (usage of server side event provider) to the calendar. Must be called after
     * this.calendar has been initialized, as it is necessary for the format date.
     * @private
     */
    protected initEventProviderCallbacks() {
        const fetchEntries = (info: any, successCallback: any, failureCallback: any) => {

            if (this.prefetchEnabled) {
                let rangeUnit = (this.calendar?.view as any)?.getCurrentData()?.dateProfile?.currentRangeUnit;
                if (!rangeUnit) {
                    console.warn("Could not prefetch, as the range unit could not be determined. If you " +
                        "see this warning, please create an issue about it at " +
                        "https://github.com/stefanuebe/vaadin_fullcalendar/issues")
                } else if (!(info.start instanceof Date) || !(info.end instanceof Date)) {
                    console.warn("View range is not of type Date. If you " +
                        "see this warning, please create an issue about it at " +
                        "https://github.com/stefanuebe/vaadin_fullcalendar/issues")

                } else {
                    let getter: (() => number) | undefined = undefined;
                    let setter: ((amount: number) => any) | undefined = undefined;
                    let amount = 1;

                    switch (rangeUnit) {
                        case 'week':
                            getter = Date.prototype.getDate;
                            setter = Date.prototype.setDate;
                            amount = 7;
                            break;
                        case 'day':
                            getter = Date.prototype.getDate;
                            setter = Date.prototype.setDate;
                            break;
                        case 'month':
                            getter = Date.prototype.getMonth;
                            setter = Date.prototype.setMonth;
                            break;
                        case 'year':
                            getter = Date.prototype.getFullYear;
                            setter = Date.prototype.setFullYear;
                            break;
                    }

                    if (setter && getter) {
                        setter.call(info.start, getter.call(info.start) - amount);
                        setter.call(info.end, getter.call(info.end) + amount);
                    }
                }
            }

            // @ts-ignore
            this.$server.fetchEntriesFromServer({
                start: this.formatDate(info.start),
                end: this.formatDate(info.end)
            }).then((array: any | any[]) => {
                if (Array.isArray(array)) {
                    this.serverEntryIds = new Set(array.map((e: any) => e.id));
                    successCallback(array);
                } else {
                    failureCallback("could not fetch");
                }
            }).catch((error: any) => {
                console.error("Failed to fetch entries from server:", error);
                failureCallback(error?.message || "Failed to fetch entries");
            })
        };
        // FullCalendar calls the events function while it computes its next state, so on a view change the view
        // still holds the range unit of the previous view. A microtask later it holds the committed state. When several
        // fetches start in one go, the earlier ones may use the unit of the latest view, but FullCalendar drops their
        // results anyway, as it only takes the result of a source's latest fetch.
        // FC-UPDATE: check that the view still reports the range unit of the fetched view a microtask later
        const callback = (info: any, successCallback: any, failureCallback: any) =>
            queueMicrotask(() => {
                try {
                    fetchEntries(info, successCallback, failureCallback);
                } catch (error: any) {
                    console.error("Failed to fetch entries from server:", error);
                    failureCallback(error?.message || "Failed to fetch entries");
                }
            });
        this.calendar?.setOption("events", callback);
    }

    /**
     * Restores view and date from the server after a reattach. The options come with the server's option sync. Both
     * values are optional and might be undefined.
     * @param view view name to set
     * @param date date to go to
     * @private
     */
    protected restoreStateFromServer(view: any, date: any) {
        this.calendar?.batchRendering(() => {
            if (view) {
                this.changeView(view, date);
            }
            if (date) {
                this.gotoDate(date);
            }
        });
    }

    /**
     * Allows to set a bunch of options at a time.
     * @param options options to set
     */
    setOptions(options: any = {}) {
        const changes: Record<string, any> = {};
        for (let key in options) {
            if (key === "moreLinkClick") {
                this.setMoreLinkClickAction(options[key]);
                continue;
            }
            const value = this.resolveOptionValue(key, options[key]);
            // Compared with the options passed before, not with getOption. Keep a value that equals the default. It
            // must still apply when the default changes later, for example with the locale.
            const changed = value === undefined
                ? key in this._optionOverrides
                : this._optionOverrides[key] !== value;
            if (changed) {
                changes[key] = value;
            }
        }
        if (Object.keys(changes).length === 0) {
            return;
        }

        this.noDatesRenderEvent = this.noDatesRenderEventOnOptionSetting;
        this.applyOptions(changes);
        this.noDatesRenderEvent = false;

        if ("timeZone" in changes) {
            this.handleTimeZoneChange(this.calendar, changes.timeZone);
        }
    }

    /**
     * Sets an option. Null removes it. The calendar then behaves as if the option had never been set.
     * @param key option name
     * @param value value
     */
    setOption(key: string, value: any) {
        this.setOptions({[key]: value});
    }

    /**
     * Returns the value to pass to FullCalendar for the given option value.
     * <p>
     * Null means that the server removed the option. Then the add-on's own handler for it applies. If there is none, the
     * result is undefined and FullCalendar's default applies.
     * <p>
     * The server sends the views option complete, custom views included. See {@link evaluateViews}.
     * @param key option name
     * @param value value, may contain JsCallback markers
     */
    private resolveOptionValue(key: string, value: any): any {
        if (key === "views") {
            if (value == null) {
                this._evaluatedViews.clear();
                return undefined;
            }
            return this.evaluateViews(value);
        }
        if (value == null) {
            return this._addonHandlers[key];
        }
        return this.evaluateOption(key, value, this._addonHandlers);
    }

    /**
     * Evaluates the JsCallback markers in an option value. The server marks the callback of a typed field for an option
     * the add-on has its own handler for (__afterClientHandler, see FullCalendar#contributeOptions). That callback runs
     * after the handler, so the server keeps receiving the event. An unmarked callback, from a raw option, replaces
     * the handler.
     * @param key option name
     * @param value value, may contain JsCallback markers
     * @param handlers the add-on's handlers by option name, as registered in the options
     */
    private evaluateOption(key: string, value: any, handlers: Record<string, any>): any {
        const callback = evaluateCallbacks(value, this.createdCalendar);
        const handler = handlers[key];
        if (value?.__afterClientHandler !== true || typeof handler !== 'function') {
            return callback;
        }
        if (typeof callback !== 'function') {
            // the callback was refused or is missing in the bundle, the add-on's handler stays
            return handler;
        }
        const chained = function (this: any, ...args: any[]) {
            handler.apply(this, args);
            return callback.apply(this, args);
        };
        Object.defineProperty(chained, 'length', {value: callback.length});
        return chained;
    }

    /**
     * Evaluates the callbacks of the views option. The server sends the whole object on every change of one view, so a
     * value whose JSON is the same as last time keeps its evaluated form. The code of its callback then runs only once,
     * and FullCalendar sees the same function.
     * @param views options by view name, may contain JsCallback markers
     */
    private evaluateViews(views: any): any {
        const previous = this._evaluatedViews;
        this._evaluatedViews = new Map();
        const result: any = {};
        for (const name in views) {
            result[name] = {};
            for (const key in views[name]) {
                const cacheKey = JSON.stringify([name, key]);
                const json = JSON.stringify(views[name][key]);
                const cached = previous.get(cacheKey);
                const value = cached?.json === json
                    ? cached.value
                    : evaluateCallbacks(views[name][key], this.createdCalendar);
                this._evaluatedViews.set(cacheKey, {json, value});
                result[name][key] = value;
            }
        }
        return result;
    }

    /**
     * Passes the given option values to FullCalendar. Undefined removes an option.
     * <p>
     * FullCalendar's setOption cannot remove an option, so this method calls resetOptions. resetOptions takes the
     * complete set of options. Unchanged options keep their object identity, so FullCalendar handles only the changed
     * ones, as with setOption. It does not refetch or re-render the unchanged parts.
     * <p>
     * FullCalendar only notices a removed option when another option changes in the same call. Otherwise an option
     * without a default keeps its old value. So a removal also passes a new eventAdd function, _optionRemovalMarker.
     * The marker calls the application's eventAdd option, if there is one. The add-on never adds entries through
     * FullCalendar, so the marker has no other effect.
     * @param changes option values by name
     */
    private applyOptions(changes: Record<string, any>) {
        const overrides = {...this._optionOverrides};
        let removed = false;
        for (const key in changes) {
            if (changes[key] === undefined) {
                removed ||= key in overrides;
                delete overrides[key];
            } else {
                overrides[key] = changes[key];
            }
        }
        this._optionOverrides = overrides;
        if (removed) {
            this._optionRemovalMarker = (arg: any) => this._optionOverrides.eventAdd?.(arg);
        }
        this.calendar.resetOptions(this._optionRemovalMarker
            ? {...overrides, eventAdd: this._optionRemovalMarker}
            : overrides);
    }

    // FC-UPDATE: check whether moreLinkClick still combines the action and the click callback. The special handling
    //  below is needed only while it does.
    /**
     * Stores the value of the moreLinkClick option for our own handler. Null restores FullCalendar's default.
     * <p>
     * In FullCalendar, moreLinkClick is both the action of the link and the click callback. The add-on puts its own
     * handler into this option, so the server gets every click. The application's value is stored here instead.
     * A removal cannot use resolveOptionValue, because its fallback for moreLinkClick is the add-on's handler.
     * @param value string, function or JsCallback marker
     */
    protected setMoreLinkClickAction(value: any) {
        this.moreLinkClickAction = evaluateCallbacks(value, this.createdCalendar) ?? "popover";
    }

    // FC-UPDATE: check that FullCalendar still refetches the entries when the timeZone option changes
    //  (reduceEventSourcesNewTimeZone). If not, call calendar.refetchEvents() here.
    /**
     * Tells listeners on the element that the time zone changed. FullCalendar refetches the entries for a new time
     * zone itself.
     * @param calendar calendar
     * @param value value
     */
    protected handleTimeZoneChange(calendar: Calendar, value: string) {
        this.dispatchEvent(new CustomEvent("timezone-changed", {
            detail: {
                timezone: value
            }
        }));
    }

    /**
     * Calls the getOption method of the calendar.
     * @param key key
     */
    getOption(key: string): unknown {
        if (key === "eventAdd" && this._calendar) {
            // FullCalendar returns the option removal marker of applyOptions. The application's value is in the
            // overrides.
            return this._optionOverrides.eventAdd;
        }
        // @ts-ignore
        return this.calendar ? this.calendar.getOption(key) : (this.initialOptions as any)[key];
    }

    /**
     * Name of the FullCalendar theme, set by the server. Until the initial theme is loaded, the calendar is rendered
     * but kept invisible, so it never shows unstyled. A later theme change keeps the previous theme until the new one
     * is loaded.
     */
    set fcTheme(name: string | undefined) {
        this._fcTheme = name;
        if (!name || resolvedThemes.has(name)) {
            this.applyTheme();
            return;
        }

        const loader = themeLoaders.get(name);
        if (!loader) {
            console.error(`FullCalendar: unknown theme "${name}". Registered themes: ${[...themeLoaders.keys()].join(', ')}`);
            this.style.removeProperty('visibility');
            return;
        }

        if (!loadedThemes.has(name)) {
            const started: Promise<PluginInput> = loader().then(module => {
                const plugin = (module as any).default ?? module;
                // registerTheme may have replaced the loader while this one ran, then its result is outdated
                if (loadedThemes.get(name) === started) {
                    resolvedThemes.set(name, plugin);
                }
                return plugin;
            });
            loadedThemes.set(name, started);
        }

        const loading = loadedThemes.get(name)!;
        // Only the theme still selected counts, a calendar switched to another theme meanwhile ignores this one.
        // Errors of applyTheme are not caught here, so they are not reported as a failed load.
        loading.then(() => {
            if (this._fcTheme !== name) {
                return;
            }
            if (resolvedThemes.has(name)) {
                this.applyTheme();
            } else {
                this.fcTheme = name; // the loader was replaced while loading, load with the new one
            }
        }, error => {
            if (themeLoaders.get(name) !== loader) {
                // the loader was replaced while loading, its failure does not count. The new loader is a different
                // function, so this re-run cannot end up here again for it.
                if (this._fcTheme === name) {
                    this.fcTheme = name;
                }
                return;
            }
            // the first of the calendars waiting for this load removes it, so the next selection tries again
            if (loadedThemes.get(name) === loading) {
                loadedThemes.delete(name);
            }
            console.error(`FullCalendar: could not load theme "${name}"`, error);
            if (this._fcTheme === name) {
                this.style.removeProperty('visibility');
            }
        });
    }

    get fcTheme(): string | undefined {
        return this._fcTheme;
    }

    /**
     * Gives the calendar the plugin of the current theme. Before the calendar exists, createInitOptions picks the
     * theme up. A theme that finishes loading after another one was selected is not applied.
     */
    private applyTheme() {
        const plugin = this._fcTheme ? resolvedThemes.get(this._fcTheme) : undefined;
        if (!this._calendar || (this._fcTheme && !plugin)) {
            return;
        }

        // plugins are read only at creation and by resetOptions, setOption ignores them
        const plugins = plugin ? [...this._basePlugins, plugin] : this._basePlugins;
        this._optionOverrides = {...this._optionOverrides, plugins};
        this.noDatesRenderEvent = this.noDatesRenderEventOnOptionSetting;
        this._calendar.resetOptions({plugins}, ['plugins']);
        this.noDatesRenderEvent = false;
        this.style.removeProperty('visibility');
    }

    next() {
        this.calendar.next();
    }

    previous() {
        this.calendar.prev();
    }

    today() {
        this.calendar.today();
    }

    gotoDate(date: DateInput) {
        this.calendar.gotoDate(date);
    }

    scrollToTime(duration: DurationInput) {
        this.calendar.scrollToTime(duration);
    }

    refreshAllEvents() {
        this.calendar.refetchEvents();
    }

    refreshSingleEvent(id: string) {
        console.debug(`refetch all events due to unsupported refresh single event ${id}`);
        this.calendar.refetchEvents();
    }

    /**
     * Reverts a pending drop/resize for the given entry ID.
     * Called from the server when applyChangesOnEntry() was not called.
     */
    revertEntry(entryId: string) {
        const revert = this._pendingReverts.get(entryId);
        if (revert) {
            revert();
            this._pendingReverts.delete(entryId);
        }
    }

    /**
     * Clears a pending revert for the given entry ID (changes were applied).
     */
    clearPendingRevert(entryId: string) {
        this._pendingReverts.delete(entryId);
    }

    changeView(viewName: string, date: DateInput | DateRangeInput | undefined) {
        this.calendar.changeView(viewName, date);
    }

    renderCalendar() {
        if (this.calendar) {
            this.calendar.render();
        }
    }

    // Navigation, size, and JS-only callback setters

    incrementDate(duration: string) {
        this.calendar.incrementDate(duration);
    }

    prevYear() {
        this.calendar.prevYear();
    }

    nextYear() {
        this.calendar.nextYear();
    }

    // --- Draggable management ---

    initDraggable(el: HTMLElement, itemSelector?: string, eventDataCallback?: any) {
        // Destroy existing if present (reattach or re-registration)
        this.destroyDraggable(el);

        const options: any = {};

        if (itemSelector) {
            options.itemSelector = itemSelector;
        }

        let eventData: (dragEl: HTMLElement) => any;
        if (eventDataCallback) {
            // eventDataCallback is a JsCallback marker — evaluate it
            eventData = evaluateCallbacks(eventDataCallback, this.createdCalendar);
        } else {
            // The server sets data-event on the registered element. With an itemSelector, that is the container,
            // not the dragged item. Without entry data, {create: false} keeps the library from creating an event
            // (and firing eventReceive), as its own default does.
            eventData = (dragEl: HTMLElement) => {
                const data = dragEl.getAttribute('data-event') || el.getAttribute('data-event');
                return data ? JSON.parse(data) : {create: false};
            };
        }
        // The library calls eventData once when the drag starts. The drop handler reuses that result instead of calling
        // a user callback a second time.
        options.eventData = (dragEl: HTMLElement) => {
            const data = eventData(dragEl);
            lastDragEventData.set(el, data);
            return data;
        };

        const d = new Draggable(el, options);
        this._draggables.set(el, d);
    }

    destroyDraggable(el: HTMLElement) {
        const existing = this._draggables.get(el);
        if (existing) {
            existing.destroy();
            this._draggables.delete(el);
        }
    }

    /**
     * Returns the element registered as draggable for a dragged element. With an itemSelector, the dragged element
     * is an item inside the registered container.
     */
    private findDraggableElement(draggedEl: HTMLElement | null | undefined): HTMLElement | null {
        return draggedEl ? draggedEl.closest('[data-draggable-id]') as HTMLElement | null : null;
    }

    // Event source management

    addEventSource(sourceJson: any) {
        const srcId = sourceJson.id;
        const config = evaluateCallbacks({...sourceJson}, this.createdCalendar);
        const userFailure = config.failure; // set by withFailure
        config.failure = (error: any) => {
            try {
                if (typeof userFailure === 'function') userFailure(error);
            } finally {
                this.dispatchEvent(new CustomEvent("eventSourceFailure", {
                    detail: {
                        sourceId: srcId,
                        message: (error && error.message) ? error.message : String(error)
                    }
                }));
            }
        };
        this.calendar?.addEventSource(config);
    }

    removeEventSource(id: string) {
        const sources = this.calendar?.getEventSources();
        if (sources) {
            const source = sources.find((s: any) => s.id === id);
            if (source) source.remove();
        }
    }

    setEventSources(sourcesJson: any[]) {
        // Remove all existing remote entry sources (but not the server-side events function)
        const sources = this.calendar?.getEventSources();
        if (sources) {
            sources.forEach((s: any) => { if (s.id !== undefined) s.remove(); });
        }
        sourcesJson.forEach((s: any) => this.addEventSource(s));
    }

    restoreEventSources(sourcesJson: any[]) {
        sourcesJson.forEach((s: any) => this.addEventSource(s));
    }

    refetchEvents() {
        this.calendar?.refetchEvents();
    }

    refetchEventSource(sourceId: string) {
        this.calendar?.getEventSourceById(sourceId)?.refetch();
    }

    unselect() {
        this.calendar?.unselect();
    }

    get calendar(): Calendar{
        if (!this._calendar) {
            this.initCalendar();
        }

        return this._calendar;
    }

}

customElements.define("vaadin-full-calendar", FullCalendar);
