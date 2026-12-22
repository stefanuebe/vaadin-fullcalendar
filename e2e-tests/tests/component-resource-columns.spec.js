// @ts-check
const { test: base, expect } = require('@playwright/test');
const { waitForVaadin } = require('./fixtures');

async function gotoTestView(page) {
    await page.goto('/test/component-resource-columns');
    await page.waitForSelector('.fc', { timeout: 15000 });
    await page.waitForSelector('.fc-timeline', { timeout: 15000 });
    await waitForVaadin(page);
}

base.describe('Component Resource Columns', () => {
    base.beforeEach(async ({ page }) => {
        await gotoTestView(page);
    });

    base.describe('Rendering', () => {
        base('DatePicker renders in resource cell', async ({ page }) => {
            const picker = page.locator('[data-testid="datepicker-res-a"]');
            await expect(picker).toBeVisible();
        });

        base('TextField renders in resource cell', async ({ page }) => {
            const field = page.locator('[data-testid="textfield-res-a"]');
            await expect(field).toBeVisible();
        });

        base('Multiple resources have independent components', async ({ page }) => {
            await expect(page.locator('[data-testid="datepicker-res-a"]')).toBeVisible();
            await expect(page.locator('[data-testid="datepicker-res-b"]')).toBeVisible();
        });

        base('the scheduler starts with an empty resource list and gets the resources the server added', async ({ page }) => {
            // The server sends no resources option, the client sets an empty list. The resources added on the server
            // arrive.
            const state = await page.evaluate(() => {
                const calendar = document.querySelector('vaadin-full-calendar-scheduler').calendar;
                return {
                    option: calendar.getOption('resources'),
                    ids: calendar.getTopLevelResources().map(resource => resource.id).sort(),
                };
            });
            expect(state.option).toEqual([]);
            expect(state.ids).toEqual(['res-a', 'res-b', 'res-parent']);
        });

        base('Child resource has components', async ({ page }) => {
            await expect(page.locator('[data-testid="datepicker-res-child"]')).toBeVisible();
        });
    });

    base.describe('Interactivity', () => {
        base('TextField accepts input', async ({ page }) => {
            const field = page.locator('[data-testid="textfield-res-a"]').locator('input');
            await field.fill('Hello');
            await waitForVaadin(page);

            // Read state via button
            await page.click('#btn-read-state');
            await waitForVaadin(page);
            const state = await page.locator('#component-state').textContent();
            expect(state).toContain('notes[res-a]=Hello');
        });

        base('DatePicker accepts date', async ({ page }) => {
            const picker = page.locator('[data-testid="datepicker-res-a"]').locator('input');
            await picker.fill('2025-03-03');
            await picker.press('Enter');
            await waitForVaadin(page);

            await page.click('#btn-read-state');
            await waitForVaadin(page);
            const state = await page.locator('#component-state').textContent();
            expect(state).toContain('date[res-a]=2025-03-03');
        });
    });

    base.describe('View change preserves state', () => {
        base('component value survives view change', async ({ page }) => {
            // Set a value
            const field = page.locator('[data-testid="textfield-res-a"]').locator('input');
            await field.fill('Persist me');
            await waitForVaadin(page);

            // Change view via JS API (no toolbar buttons configured)
            await page.evaluate(() => {
                document.querySelector('vaadin-full-calendar-scheduler').calendar.changeView('resourceTimelineDay');
            });
            await waitForVaadin(page);
            await page.waitForTimeout(500);

            await page.evaluate(() => {
                document.querySelector('vaadin-full-calendar-scheduler').calendar.changeView('resourceTimelineWeek');
            });
            await waitForVaadin(page);
            await page.waitForTimeout(500);

            // Read state
            await page.click('#btn-read-state');
            await waitForVaadin(page);
            const state = await page.locator('#component-state').textContent();
            expect(state).toContain('notes[res-a]=Persist me');
        });
    });

    base.describe('Resource add/remove', () => {
        base('adding resource creates component', async ({ page }) => {
            await page.click('#btn-add-resource');
            await waitForVaadin(page);
            await page.waitForTimeout(500);

            await expect(page.locator('[data-testid="datepicker-res-new"]')).toBeVisible();
            await expect(page.locator('[data-testid="textfield-res-new"]')).toBeVisible();
        });

        base('removing resource removes component', async ({ page }) => {
            await expect(page.locator('[data-testid="datepicker-res-b"]')).toBeVisible();

            await page.click('#btn-remove-resource');
            await waitForVaadin(page);
            await page.waitForTimeout(500);

            // not.toBeVisible() passes for a component the client only hid, so count the elements
            await expect(page.locator('[data-rc-resource-id="res-b"]')).toHaveCount(0);
        });

        for (const [name, button] of [
            ['a resource re-added in the same round trip gets new components', '#btn-replace-resource'],
            ['a resource re-added after another resource change in the same round trip gets new components',
                '#btn-add-then-replace-resource'],
        ]) {
            base(name, async ({ page }) => {
                const oldField = page.locator('[data-testid="textfield-res-b"]').locator('input');
                await oldField.fill('old value');
                await waitForVaadin(page);

                await page.click(button);
                await waitForVaadin(page);
                await page.waitForTimeout(500);

                const field = page.locator('.fc-datagrid-cell[data-resource-id="res-b"] [data-testid="textfield-res-b"]').locator('input');
                await expect(field).toBeVisible();
                await expect(field).toHaveValue('');
                await expect(page.locator('.fc-datagrid-cell[data-resource-id="res-b"] [data-testid="datepicker-res-b"]')).toBeVisible();
                // one element per component column, the removed ones are gone
                await expect(page.locator('[data-rc-resource-id="res-b"]')).toHaveCount(2);
            });
        }

        base('removing all resources removes all components', async ({ page }) => {
            await expect(page.locator('[data-testid="datepicker-res-child"]')).toBeVisible();

            await page.click('#btn-remove-all-resources');
            await waitForVaadin(page);

            // includes the components of the child resource
            await expect(page.locator('[data-rc-resource-id]')).toHaveCount(0);
        });

        base('refreshing a resource replaces its component', async ({ page }) => {
            const oldId = await page.locator('[data-testid="textfield-res-b"]').getAttribute('data-rc-instance');

            await page.click('#btn-refresh-resource');
            await waitForVaadin(page);

            const notes = page.locator('[data-rc-resource-id="res-b"][data-rc-column-key="notes"]');
            // wait for the new component first, because the count equals the start state
            await expect(page.locator('[data-testid="textfield-res-b"]')).not.toHaveAttribute('data-rc-instance', oldId);
            await expect(notes).toHaveCount(1);
            await expect(page.locator('.fc-datagrid-cell[data-resource-id="res-b"] [data-testid="textfield-res-b"]')).toBeVisible();
        });

        base('setting the columns again replaces the components and shows the new ones', async ({ page }) => {
            const oldId = await page.locator('[data-testid="textfield-res-a"]').getAttribute('data-rc-instance');

            await page.click('#btn-reset-columns');
            await waitForVaadin(page);

            // wait for the new components first, because the count equals the start state
            await expect(page.locator('[data-testid="textfield-res-a"]')).not.toHaveAttribute('data-rc-instance', oldId);
            await expect(page.locator('[data-rc-resource-id="res-a"]')).toHaveCount(2);
            await expect(page.locator('.fc-datagrid-cell[data-resource-id="res-a"] [data-testid="textfield-res-a"]')).toBeVisible();
            await expect(page.locator('.fc-datagrid-cell[data-resource-id="res-a"] [data-testid="datepicker-res-a"]')).toBeVisible();
        });

        base('refreshing all resources replaces all components of the column', async ({ page }) => {
            const before = await page.locator('[data-rc-column-key="notes"]').count();
            const oldId = await page.locator('[data-testid="textfield-res-a"]').getAttribute('data-rc-instance');

            await page.click('#btn-refresh-all');
            await waitForVaadin(page);

            // wait for the new components first, because the count equals the start state
            await expect(page.locator('[data-testid="textfield-res-a"]')).not.toHaveAttribute('data-rc-instance', oldId);
            await expect(page.locator('[data-rc-column-key="notes"]')).toHaveCount(before);
            // every new component sits in a cell, not only the first one
            await expect(page.locator('.fc-datagrid-cell [data-rc-column-key="notes"]')).toHaveCount(before);
            // each one in the row of its own resource
            for (const resourceId of ['res-a', 'res-b', 'res-parent', 'res-child']) {
                await expect(page.locator(`.fc-datagrid-cell[data-resource-id="${resourceId}"] [data-testid="textfield-${resourceId}"]`))
                    .toBeVisible();
            }
        });

        for (const [button, firstHeader, firstHeaderIndex] of [['#btn-swap-columns', 'Notes', 1], ['#btn-group-column', 'Dept', 0]]) {
            base(`${button} shows each component under its own header`, async ({ page }) => {
                const oldId = await page.locator('[data-testid="textfield-res-a"]').getAttribute('data-rc-instance');

                await page.click(button);
                await waitForVaadin(page);

                await expect(page.locator('[data-testid="textfield-res-a"]')).not.toHaveAttribute('data-rc-instance', oldId);
                await expect(page.locator('[role="columnheader"]').nth(firstHeaderIndex)).toHaveText(firstHeader);
                // FullCalendar keeps the cells by position, so the component must follow its column, not its old cell
                for (const [resourceId, testId, header] of [['res-a', 'textfield-res-a', 'Notes'],
                    ['res-a', 'datepicker-res-a', 'Deadline'], ['res-b', 'textfield-res-b', 'Notes']]) {
                    const componentInCell = page.locator(`.fc-datagrid-cell[data-resource-id="${resourceId}"] [data-testid="${testId}"]`);
                    await expect(componentInCell).toBeVisible();
                    const component = await componentInCell.boundingBox();
                    const head = await page.locator('[role="columnheader"]', { hasText: header }).boundingBox();
                    const center = component.x + component.width / 2;
                    expect(center).toBeGreaterThan(head.x);
                    expect(center).toBeLessThan(head.x + head.width);
                }
            });
        }
    });

    base.describe('Group cells', () => {
        base('cellDidMount ignores a cell without a resource', async ({ page }) => {
            // FullCalendar calls the hook without a resource for cells of group columns. The server rejects a component
            // group column, but withGroup(true) after setting the columns still reaches the client.
            const result = await page.evaluate(() => {
                const calendarEl = document.querySelector('vaadin-full-calendar-scheduler');
                const column = calendarEl.calendar.getOption('resourceColumns').find(c => c.field === 'notes');
                const groupCell = document.createElement('div');
                calendarEl.appendChild(groupCell);
                try {
                    column.cellDidMount({ el: groupCell });
                    return { error: null, children: groupCell.childElementCount };
                } catch (e) {
                    return { error: e.message, children: groupCell.childElementCount };
                } finally {
                    groupCell.remove();
                }
            });
            expect(result).toEqual({ error: null, children: 0 });
        });
    });

    base.describe('Detach / Reattach', () => {
        base('component state preserved after detach/reattach', async ({ page }) => {
            // Set value
            const field = page.locator('[data-testid="textfield-res-a"]').locator('input');
            await field.fill('Remember me');
            await waitForVaadin(page);

            // Detach
            await page.click('#btn-detach');
            await waitForVaadin(page);
            await page.waitForTimeout(500);

            // Verify calendar is gone
            await expect(page.locator('[data-testid="calendar"]')).not.toBeVisible();

            // Reattach
            await page.click('#btn-reattach');
            await waitForVaadin(page);
            await page.waitForTimeout(1000);

            // Verify calendar is back
            await expect(page.locator('[data-testid="calendar"]')).toBeVisible();
            // The component is back in its cell, not left in the hidden container
            const fieldInCell = page.locator('.fc-datagrid-cell[data-resource-id="res-a"] [data-testid="textfield-res-a"]')
                .locator('input');
            await expect(fieldInCell).toBeVisible();
            await expect(fieldInCell).toHaveValue('Remember me');

            // Read state — value should be preserved
            await page.click('#btn-read-state');
            await waitForVaadin(page);
            const state = await page.locator('#component-state').textContent();
            expect(state).toContain('notes[res-a]=Remember me');
        });
    });

    base.describe('Keyboard events', () => {
        base('Enter in TextField does not trigger FC navigation', async ({ page }) => {
            const field = page.locator('[data-testid="textfield-res-a"]').locator('input');
            await field.click();
            await field.fill('test');
            await field.press('Enter');
            await waitForVaadin(page);

            // Calendar should still be in the same view (timeline visible)
            await expect(page.locator('.fc-timeline')).toBeVisible();

            // Value should be preserved
            await page.click('#btn-read-state');
            await waitForVaadin(page);
            const state = await page.locator('#component-state').textContent();
            expect(state).toContain('notes[res-a]=test');
        });
    });
});

base.describe('Scheduler with @PreserveOnRefresh (#499)', () => {
    base('resources and column components are back after a reload', async ({ page }) => {
        await page.goto('/test/scheduler-preserve-on-refresh');
        await page.waitForSelector('.fc-timeline', { timeout: 15000 });
        await waitForVaadin(page);

        const fieldInCell = page.locator('.fc-datagrid-cell[data-resource-id="res-a"] [data-testid="textfield-res-a"]').locator('input');
        await fieldInCell.fill('Remember me');
        await fieldInCell.press('Tab');
        await waitForVaadin(page);

        await page.reload();
        await page.waitForSelector('.fc-timeline', { timeout: 15000 });
        await waitForVaadin(page);

        await expect(page.locator('.fc-datagrid-cell[data-resource-id="res-b"]').first()).toContainText('Bob');
        // the preserved component is back in its cell, with the value from before the reload
        await expect(fieldInCell).toBeVisible();
        await expect(fieldInCell).toHaveValue('Remember me');
    });
});
