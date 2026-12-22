// @ts-check
const { test, expect } = require('@playwright/test');
const { waitForVaadin } = require('./fixtures');

/**
 * Issue #479: the calendar works under a Content Security Policy that forbids eval and new Function, as Vaadin's
 * vaadin.content-security-policy=strict sends it. The test app runs without that mode, because other test views send
 * string JavaScript. So the spec adds such a policy to the page itself. 'unsafe-inline' keeps the bootstrap scripts
 * of the page running but does not allow eval.
 *
 * The violations the browser reports are collected on the page. A view that only uses snippets and the add-on's own
 * code reports none. The string callback view proves that the policy is in force.
 */
const POLICY = "script-src 'self' 'unsafe-inline'";

async function gotoUnderPolicy(page, path, selector) {
    await page.route('**/*', async route => {
        if (route.request().resourceType() !== 'document') {
            return route.continue();
        }
        const response = await route.fetch();
        await route.fulfill({response, headers: {...response.headers(), 'content-security-policy': POLICY}});
    });
    await page.addInitScript(() => {
        window.__cspViolations = [];
        document.addEventListener('securitypolicyviolation',
            e => window.__cspViolations.push(`${e.violatedDirective} ${e.blockedURI}`));
    });
    await page.goto(path);
    await page.waitForSelector(selector, { timeout: 15000 });
    await waitForVaadin(page);
}

function violations(page) {
    return page.evaluate(() => window.__cspViolations);
}

test.describe('Strict Content Security Policy (#479)', () => {

    test('snippet callbacks and the add-on\'s own callbacks run without a violation', async ({ page }) => {
        await gotoUnderPolicy(page, '/test/strict-csp', '.fc-event');

        const entry = page.locator('.fc-event:has-text("Hello")').first();
        // JsCallback.of(Class) for entryDidMount
        await expect(entry).toHaveAttribute('data-did-mount', 'true');
        // JsCallback.of(JsFunction) with a parameter for entryClass
        await expect(entry).toHaveClass(/csp-len-5/);
        // the automatic entry id
        await expect(entry).toHaveAttribute('id', 'entry-csp-entry');
        // the native listener from a snippet
        await entry.click();
        await expect(page.locator('#click-count')).toHaveText('1');
        await expect(page.locator('#clicked-title')).toHaveText('Hello');

        expect(await violations(page)).toEqual([]);
    });

    test('component resource columns move their components without a violation', async ({ page }) => {
        await gotoUnderPolicy(page, '/test/component-resource-columns', '.fc-timeline');

        await expect(page.locator('[data-testid="datepicker-res-a"]')).toBeVisible();
        await expect(page.locator('[data-testid="textfield-res-b"]')).toBeVisible();

        expect(await violations(page)).toEqual([]);
    });

    // #486: each way the add-on sends a callback
    test('snippet callbacks in options, entry sources, resources and draggables arrive without a violation', async ({ page }) => {
        await gotoUnderPolicy(page, '/test/snippet-send-paths', '.fc-timeline');
        const arrived = () => page.evaluate(() => window.__snippetsArrived ?? []);
        const count = async name => (await arrived()).filter(n => n === name).length;

        await expect.poll(arrived).toEqual(expect.arrayContaining(
            ['option-initial', 'resource-add', 'resource-add-hall', 'source-add', 'draggable']));
        // the calls queued before attach ran on the calendar created with the snippets of the initial options
        await expect(page.locator('.fc-resourceTimelineWeek-view')).toBeVisible();

        await page.click('#set-option');
        await expect.poll(() => count('option-set')).toBe(1);

        await page.click('#update-resource');
        await expect.poll(() => count('resource-update')).toBe(1);

        await page.click('#remove-resource');
        await expect(page.locator('.fc-datagrid-cell:has-text("Hall")')).toHaveCount(0);
        await expect(page.locator('.fc-datagrid-cell:has-text("Room")').first()).toBeVisible();

        await page.click('#set-sources');
        await expect.poll(() => count('source-set')).toBe(1);

        // a reattach sends the entry sources, the resources and the draggables again
        const draggableBefore = await count('draggable');
        await page.click('#toggle');
        await expect(page.locator('.fc-timeline')).toHaveCount(0);
        await page.click('#toggle');
        await expect(page.locator('.fc-timeline')).toBeVisible();
        await expect.poll(() => count('source-set')).toBe(2);
        await expect.poll(() => count('draggable')).toBe(draggableBefore + 1);

        expect(await violations(page)).toEqual([]);
    });

    test('a string callback is refused, so the policy is in force, and the calendar still renders', async ({ page }) => {
        await gotoUnderPolicy(page, '/test/native-event-listener', '.fc-event');

        await expect.poll(() => violations(page)).toContainEqual(expect.stringContaining('script-src'));
        // the entry is there, without what the refused entryDidMount string would have set
        const entry = page.locator('.fc-event:has-text("Click Me")');
        await expect(entry).toBeVisible();
        await expect(entry).not.toHaveAttribute('data-did-mount', 'true');
        // the refused viewDidMount callback leaves the add-on's own handler in place, so the server keeps its event
        await expect(page.locator('#view-mounted')).toHaveText('mounted');
    });
});
