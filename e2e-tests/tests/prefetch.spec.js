// @ts-check
const { test } = require('@playwright/test');
const { expect, waitForVaadin } = require('./fixtures');

/**
 * Prefetch mode (issue #442): the client widens each entry fetch by one unit of the view on each side. The view shows
 * the range the server received last. Each view button also changes the date, so the library fetches again. The
 * calendar starts in the time grid week of Wednesday, June 4, 2025, which runs from Sunday, June 1, to Saturday,
 * June 7.
 */
test.describe('Prefetch mode (#442)', () => {
    test.beforeEach(async ({ page }) => {
        await page.goto('/test/prefetch');
        await page.waitForSelector('.fc', { timeout: 15000 });
        await waitForVaadin(page);
    });

    async function expectFetched(page, start, end) {
        await expect(page.locator('#fetched-start')).toHaveText(start);
        await expect(page.locator('#fetched-end')).toHaveText(end);
    }

    test('a week view fetches one week on each side', async ({ page }) => {
        await expectFetched(page, '2025-05-25T00:00', '2025-06-15T00:00');
    });

    test('a week view after a month view fetches one week on each side', async ({ page }) => {
        // the month grid of June shows June 1 to July 12; ends are exclusive, so its range ends on July 13
        await page.click('#view-month');
        await expectFetched(page, '2025-05-01T00:00', '2025-08-13T00:00');

        // the day grid week from August 10 to August 16, range end August 17
        await page.click('#view-day-grid-week');
        await expectFetched(page, '2025-08-03T00:00', '2025-08-24T00:00');
    });

    test('a custom view with a duration in weeks fetches one week on each side', async ({ page }) => {
        // the two weeks from January 12 to January 25, range end January 26
        await page.click('#view-two-weeks');
        await expectFetched(page, '2025-01-05T00:00', '2025-02-02T00:00');
    });

    test('day and month views keep their unit', async ({ page }) => {
        await page.click('#view-day');
        await expectFetched(page, '2025-07-15T00:00', '2025-07-18T00:00');

        await page.click('#view-month');
        await expectFetched(page, '2025-05-01T00:00', '2025-08-13T00:00');
    });
});
