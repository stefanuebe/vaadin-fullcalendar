// @ts-check
const { test, expect } = require('@playwright/test');
const { waitForVaadin } = require('./fixtures');

/**
 * Regression test for issue #202: FullCalendar exposes the server-side entry id as
 * id="entry-<entryId>" on the rendered DOM element for the start segment of each entry
 * by default, so server-side components such as Popover can anchor to a specific entry
 * via document.getElementById.
 *
 * Verifies:
 *  - default on → single-day entry has id="entry-simple"
 *  - default on → multi-day (3 days) entry has exactly one DOM element with id="entry-multi"
 *    (the start segment; continuation segments remain id-free to preserve HTML uniqueness)
 *
 * Toggle behaviour is covered by unit tests (setter roundtrip + buildEntryDidMount
 * side effect); DOM-level removal only takes effect on re-mount, which is FullCalendar's standard
 * behaviour and not an API guarantee worth pinning down in an E2E.
 */
test.describe('Auto-provide entry id on client (#202)', () => {
    test.beforeEach(async ({ page }) => {
        await page.goto('/test/auto-provide-entry-id-on-client');
        await page.waitForSelector('.fc', { timeout: 15000 });
        await page.waitForSelector('.fc-event', { timeout: 15000 });
        await waitForVaadin(page);
    });

    test('default-on: start segment gets id, continuation segments do not', async ({ page }) => {
        const simple = page.locator('#entry-simple');
        await expect(simple).toHaveCount(1);

        // Multi-day entry spans 3 days in month view → 3 DOM segments, but only 1 carries the id.
        const multi = page.locator('#entry-multi');
        await expect(multi).toHaveCount(1);
    });

    test('the drag preview gets no id', async ({ page }) => {
        // the time grid renders the preview as an entry of its own, which runs eventDidMount
        await page.evaluate(() => document.querySelector('vaadin-full-calendar').calendar.changeView('timeGridWeek', '2025-03-05'));
        const entry = page.locator('.fc-timegrid-event#entry-simple');
        await expect(entry).toBeVisible();

        // a drag that starts while the view still settles shows no preview, so the gesture is repeated until it does
        await expect(async () => {
            await page.mouse.up();
            const box = await entry.boundingBox();
            await page.mouse.move(box.x + box.width / 2, box.y + 5);
            await page.mouse.down();
            await page.mouse.move(box.x + box.width / 2, box.y + 155, { steps: 15 });
            await expect(page.locator('.fc-event-mirror').first()).toBeAttached({ timeout: 1000 });
        }).toPass({ timeout: 10000 });

        // the id stays on the entry only
        await expect(page.locator('.fc-event-mirror[id]')).toHaveCount(0);
        // FullCalendar may append a copy that follows the pointer to the body, so only the calendar is counted
        await expect(page.locator('vaadin-full-calendar #entry-simple')).toHaveCount(1);

        await page.mouse.up();
    });
});
