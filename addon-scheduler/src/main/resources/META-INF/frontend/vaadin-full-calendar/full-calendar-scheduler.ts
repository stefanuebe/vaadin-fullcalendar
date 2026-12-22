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
import {FullCalendar, evaluateCallbacks} from "@vaadin/flow-frontend/vaadin-full-calendar/full-calendar";
import {createEventUi} from 'fullcalendar/protected-api';
import resourceTimelinePlugin from 'fullcalendar-scheduler/resource-timeline';
import resourceTimeGridPlugin from 'fullcalendar-scheduler/resource-timegrid';
import resourceDayGridPlugin from 'fullcalendar-scheduler/resource-daygrid';
import scrollgridPlugin from 'fullcalendar-scheduler/scrollgrid';
import adaptivePlugin from 'fullcalendar-scheduler/adaptive';
import legacyClassNamesSchedulerPlugin from './legacy-class-names-scheduler';

export class FullCalendarScheduler extends FullCalendar {

    private _componentContainer: HTMLElement | null = null;

    connectedCallback() {
        super.connectedCallback();
        // Ensure the component container exists after FC has rendered.
        // FC's Calendar(this) wipes all light DOM children during init,
        // so any server-appended container is lost. We re-create it here.
        this.ensureComponentContainer();
    }

    protected initCalendar() {
        if (this.createdCalendar()) {
            // The calendar exists already. Parking now would pull the components out of their cells.
            return;
        }
        // FullCalendar's first render replaces the element's content, which removes the component column
        // elements the server attached before. Park them and put them back into the component container. Some may
        // already be in the container, when returnAllComponentsToContainer ran before the calendar existed.
        const parked = Array.from(this.querySelectorAll('[data-rc-resource-id]'));
        parked.forEach(el => el.remove());
        super.initCalendar();
        const container = this.ensureComponentContainer();
        parked.forEach(el => container.appendChild(el));
    }

    private ensureComponentContainer(): HTMLElement {
        if (!this._componentContainer || !this.contains(this._componentContainer)) {
            this._componentContainer = document.createElement('div');
            this._componentContainer.setAttribute('data-fc-component-container', '');
            this._componentContainer.style.display = 'none';
            this.appendChild(this._componentContainer);
        }
        return this._componentContainer;
    }

    protected createInitOptions(initialOptions: any) {
        const options = super.createInitOptions(initialOptions);

        options.resources = options.resources ?? [];

        options.plugins.push(scrollgridPlugin, resourceTimeGridPlugin, resourceDayGridPlugin, resourceTimelinePlugin,
            adaptivePlugin, legacyClassNamesSchedulerPlugin);

        return options;
    }

    addResources(array: any[], scrollToLast: boolean) {
        let calendar = this.calendar;
        calendar.batchRendering(() => {
            for (let i = 0; i < array.length; i++) {
                calendar.addResource(evaluateCallbacks(array[i], this.createdCalendar), scrollToLast);
            }
        });
    }

    removeResources(array: any[]) {
        let calendar = this.calendar;
        calendar.batchRendering(function () {
            for (let i = 0; i < array.length; i++) {
                const resource = calendar.getResourceById(array[i].id);
                if (resource != null) {
                    resource.remove();
                }
            }
        });
    }

    removeAllResources() {
        let calendar = this.calendar;
        calendar.batchRendering(function () {
            calendar.getResources().forEach(r => r.remove());
        });
    }

    updateResource(data: any) {
        const resource = this.calendar.getResourceById(data.id);
        if (resource) {
            // one render for all changes instead of one per setProp / setExtendedProp
            this.calendar.batchRendering(() => {
                if (data.title !== undefined) resource.setProp('title', data.title);

                // FullCalendar derives the entry styles and rules of a resource (its internal ui) only when it
                // parses the resource. setProp stores a raw field alone and nothing reads the raw event* fields,
                // so the ui is built anew here and the ResourceApi getters read it as well. The sent
                // JSON is the complete resource state, so an absent key means the server removed the value.
                // The server does not send the editable flags, so they are kept.
                // _resource, _context and createEventUi are FullCalendar internals. Check them on a FullCalendar update.
                const internal = (resource as any)._resource;
                resource.setProp('ui', createEventUi({
                    startEditable: internal.ui.startEditable,
                    durationEditable: internal.ui.durationEditable,
                    constraint: data.eventConstraint,
                    overlap: data.eventOverlap,
                    allow: data.eventAllow !== undefined ? evaluateCallbacks(data.eventAllow, this.createdCalendar) : undefined,
                    className: data.eventClass,
                    color: data.eventColor,
                    contrastColor: data.eventContrastColor,
                } as any, (resource as any)._context));

                // Extended props: any top-level JSON key not covered above is treated as an extended prop.
                // Resource.toJson() serializes extended props flat at the top level (the FC Resource
                // constructor accepts them that way), so we mirror that shape here on update.
                const handled = new Set([
                    'id', 'title', 'parentId', 'children', 'businessHours',
                    'eventColor', 'eventContrastColor',
                    'eventConstraint', 'eventOverlap', 'eventAllow', 'eventClass'
                ]);
                for (const key of Object.keys(data)) {
                    if (!handled.has(key)) {
                        resource.setExtendedProp(key, data[key]);
                    }
                }

                // A key the server no longer sends was removed there. FC can only merge into extendedProps,
                // not delete from it, so the removed key is set to undefined.
                for (const key of Object.keys(resource.extendedProps)) {
                    if (!(key in data) && resource.extendedProps[key] !== undefined) {
                        resource.setExtendedProp(key, undefined);
                    }
                }
            });
        }
    }

    // ---- Component Resource Column support ----

    /**
     * Removes the elements of destroyed resource column components. Flow does not remove them itself, because they
     * were moved into a cell or the component container and are no longer direct children of this element. See
     * ComponentResourceColumn. The new components that replace them are then mounted, see mountComponents.
     */
    removeComponents(instanceIds: string[]) {
        for (const id of instanceIds) {
            this.querySelector(`[data-rc-instance="${CSS.escape(id)}"]`)?.remove();
        }
        this.mountComponents();
    }

    setOptions(options: any = {}) {
        super.setOptions(options);
        if ('resourceColumns' in options) {
            this.mountComponents();
        }
    }

    /**
     * Moves each resource column component into the cell of its resource and column, unless it is already there.
     * cellDidMount does this for a new cell. FullCalendar keeps the cells of a row by position when the columns
     * change or the resources are rendered again, so their cellDidMount does not run for a new component, and a
     * kept cell may now belong to another column.
     */
    private mountComponents() {
        // Before the calendar exists, there are no cells, and cellDidMount mounts the components later. this.calendar
        // would create the calendar too early, before initWithFunctions brings the callbacks (see full-calendar.ts).
        const calendar = this.createdCalendar();
        if (!calendar) {
            return;
        }

        const columns: { field?: string, group?: boolean }[] = calendar.getOption('resourceColumns') ?? [];
        // FullCalendar renders the group columns first, so the cell positions follow this order
        const ordered = [...columns.filter(c => c.group), ...columns.filter(c => !c.group)];
        ordered.forEach((column, index) => {
            if (!column.field) {
                return;
            }

            const components = this.querySelectorAll<HTMLElement>(
                `[data-rc-column-key="${CSS.escape(column.field)}"]`);
            for (const component of components) {
                // FC-UPDATE: relies on the resource id and the column position FullCalendar writes on each
                // datagrid cell. Check that the new library version still writes both.
                const cell = this.querySelector<HTMLElement>(
                    `.fc-datagrid-cell[data-resource-id="${CSS.escape(component.dataset.rcResourceId!)}"]`
                    + `[aria-colindex="${index + 1}"]`);
                if (cell && !cell.contains(component)) {
                    (cell.querySelector('.fc-datagrid-cell-cushion') ?? cell).appendChild(component);
                    component.style.display = '';
                }
            }
        });
    }

    returnAllComponentsToContainer() {
        const container = this.querySelector('[data-fc-component-container]');
        if (!container) return;
        const components = this.querySelectorAll('[data-rc-resource-id]');
        components.forEach((comp) => {
            (comp as HTMLElement).style.display = 'none';
            container.appendChild(comp);
        });
    }

    rerenderResources() {
        // before the calendar exists, there is nothing to render again. It waits for initWithFunctions, see full-calendar.ts
        this.createdCalendar()?.render();
    }
}

customElements.define("vaadin-full-calendar-scheduler", FullCalendarScheduler);