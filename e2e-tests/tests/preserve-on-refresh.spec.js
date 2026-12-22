// @ts-check
const { test, expect } = require('@playwright/test');
const { waitForVaadin } = require('./fixtures');

/**
 * A calendar in a view with @PreserveOnRefresh gets a new client element on a reload. It has to keep its view, its
 * date, its client-side event sources and the options set while attached (#503).
 */

async function open(page) {
    await page.goto('/test/calendar-preserve-on-refresh');
    await page.waitForSelector('.fc-view');
    await waitForVaadin(page);
}

async function reload(page) {
    await page.reload();
    await page.waitForSelector('.fc-view');
    await waitForVaadin(page);
}

async function click(page, id) {
    await page.click(`#${id}`);
    await waitForVaadin(page);
}

const remoteEntry = (page) => page.locator('.fc-event:has-text("Remote entry")');

test.describe('Calendar with @PreserveOnRefresh (#503)', () => {

    test('client-side event source is back after a reload', async ({ page }) => {
        await open(page);
        await expect(remoteEntry(page)).toBeVisible();

        await reload(page);

        await expect(remoteEntry(page)).toBeVisible();
    });

    test('navigated date is kept after a reload', async ({ page }) => {
        await open(page);
        await click(page, 'btn-next');
        await expect(page.locator('.fc-col-header-cell[data-date="2025-03-16"]')).toBeVisible();

        await reload(page);

        await expect(page.locator('.fc-col-header-cell[data-date="2025-03-16"]')).toBeVisible();
    });

    test('changed view is kept after a reload', async ({ page }) => {
        await open(page);
        await click(page, 'btn-month');
        await expect(page.locator('.fc-dayGridMonth-view')).toBeVisible();

        await reload(page);

        await expect(page.locator('.fc-dayGridMonth-view')).toBeVisible();
    });

    test('option set while attached is kept after a reload', async ({ page }) => {
        // the week view shows the week number in the axis cell above the time slots
        const weekNumber = page.locator('.fc-timegrid-axis-cushion', { hasText: 'W 11' });
        // the week numbers are on by default
        await open(page);
        await expect(weekNumber).toBeVisible();
        await click(page, 'btn-no-week-numbers');
        await expect(weekNumber).toHaveCount(0);

        await reload(page);

        // the entry of the feed comes back in the same restore step, after the options, so the options are set by now
        await expect(remoteEntry(page)).toBeVisible();
        await expect(weekNumber).toHaveCount(0);
    });

    test('changed view and navigated date are kept together after a reload', async ({ page }) => {
        await open(page);
        await click(page, 'btn-month');
        await click(page, 'btn-next');
        // April 2025, its first visible day is March 30
        await expect(page.locator('.fc-dayGridMonth-view .fc-daygrid-day[data-date="2025-04-15"]')).toBeVisible();

        await reload(page);

        await expect(page.locator('.fc-dayGridMonth-view .fc-daygrid-day[data-date="2025-04-15"]')).toBeVisible();
        await expect(page.locator('.fc-daygrid-day[data-date="2025-03-05"]')).toHaveCount(0);
    });
});
