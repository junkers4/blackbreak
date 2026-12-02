// The extension in a real Chromium: a local server answers for videos.example (its www. and m.) and
// news.example (made-up hosts: videos.example itself is on Chromium's HTTPS-only list).
// Counting, the notice, the block page (while open and before load), page limits, the higher-limit rule,
// the switch. Screenshots in /tmp/bbt/. Run: make -C browser test-e2e
import {createServer} from 'node:http';
import {createRequire} from 'node:module';
import {mkdirSync, mkdtempSync, rmSync} from 'node:fs';
import {tmpdir} from 'node:os';

const {chromium} = createRequire(import.meta.url)('playwright');
const ext = new URL('../build', import.meta.url).pathname;
const PORT = 8077;
let failed = 0;
const check = (what, ok, got = '') => {
    console.log(`  ${ok ? 'ok  ' : 'FAIL'} ${what}${ok ? '' : ` (got: ${got})`}`);
    if (!ok)
        failed++;
};
const sleep = ms => new Promise(r => setTimeout(r, ms));
async function until(ms, fn) {
    const end = Date.now() + ms;
    while (Date.now() < end) {
        try {
            if (await fn())
                return true;
        } catch {}
        await sleep(200);
    }
    return false;
}

const server = createServer((req, res) => {
    const host = (req.headers.host ?? '').split(':')[0];
    res.writeHead(200, {'content-type': 'text/html'});
    res.end(`<!DOCTYPE html><title>${host}${req.url}</title><body style="background:#fff"><h1>${host}${req.url}</h1></body>`);
}).listen(PORT);
const url = (host, path = '/') => `http://${host}:${PORT}${path}`;

mkdirSync('/tmp/bbt', {recursive: true});
const profile = mkdtempSync(`${tmpdir()}/bb-browser-`);
const ctx = await chromium.launchPersistentContext(profile, {
    channel: 'chromium',
    // headless Chromium calls every tab visible and focused; with a display (xvfb-run) tabs are real
    headless: !process.env.DISPLAY,
    viewport: {width: 1100, height: 620},
    args: [`--disable-extensions-except=${ext}`, `--load-extension=${ext}`, '--no-proxy-server',
        '--host-resolver-rules=MAP *.example 127.0.0.1'],
});
try {
    const sw = ctx.serviceWorkers()[0] ?? await ctx.waitForEvent('serviceworker');
    const id = new URL(sw.url()).host;
    const bg = (fn, arg) => sw.evaluate(fn, arg);
    await bg(() => bbTest.ready);
    const options = await ctx.newPage();
    await options.goto(`chrome-extension://${id}/options.html`);
    const page = await ctx.newPage();
    const visit = async u => {
        await page.goto(u).catch(() => {}); // a navigation the extension replaces is aborted
        await page.bringToFront();
    };

    console.log('DEFAULTS (REQ-050)');
    check('counting is off', await bg(() => bbTest.on === false));
    check('no limits', await bg(() => Object.keys(bbTest.usage.limits).length === 0));
    await visit(url('www.videos.example', '/watch?v=1'));
    await sleep(2500);
    check('with counting off nothing is counted', await bg(() => bbTest.usage.used('site:videos.example') === 0));

    console.log('COUNTING (REQ-042)');
    await options.bringToFront();
    await options.click('#on');
    check('the switch turns counting on', await until(3000, () => options.$eval('#on', b => b.classList.contains('on'))));
    await page.bringToFront();
    await sleep(3200);
    const used = await bg(() => bbTest.usage.used('site:videos.example'));
    check('the site in front is counted, host without www', used >= 1500 && used <= 4500, used);
    check('and the web total', await bg(() => bbTest.usage.used('web') >= 1500));
    // a second tab in the same window, so this one is really hidden (Playwright opens pages as windows
    // and has every page it drives think it is focused and visible, unless told not to)
    const cdp = await ctx.newCDPSession(page);
    await cdp.send('Emulation.setFocusEmulationEnabled', {enabled: false});
    const other = await bg(async () => {
        const [t] = await chrome.tabs.query({url: '*://*.videos.example/*'});
        const o = await chrome.tabs.create({windowId: t.windowId, url: 'http://news.example:8077/other', active: true});
        return {tab: t.id, other: o.id};
    });
    await sleep(500);
    console.log(`  (the tab in the background reports ${await page.evaluate(() => `${document.visibilityState}, focus ${document.hasFocus()}`)})`);
    const before = await bg(() => bbTest.usage.used('site:videos.example'));
    await sleep(2500);
    const after = await bg(() => bbTest.usage.used('site:videos.example'));
    check('a tab in the background is not counted', after === before, after - before);
    check('the tab in front is', await bg(() => bbTest.usage.used('site:news.example') >= 1000));
    await bg(o => chrome.tabs.remove(o.other), other);

    console.log('LIMITS (REQ-043, REQ-046)');
    await options.fill('#target', 'videos.example');
    await options.selectOption('#minutes', '15');
    await options.click('#add');
    check('a site limit holds now', await until(3000, async () =>
        (await options.textContent('#said')) === 'The limit holds now.'));
    check('it is listed', await until(3000, async () =>
        (await options.textContent('#limits')).includes('videos.example: 15 min a day')));
    await options.fill('#target', 'videos.example');
    await options.selectOption('#minutes', '60');
    await options.click('#add');
    check('a higher limit holds from tomorrow', await until(3000, async () =>
        (await options.textContent('#said')).includes('from tomorrow')));
    check('and the list says so', await until(3000, async () =>
        (await options.textContent('#limits')).includes('60 min from tomorrow')));
    await options.fill('#target', 'you tube');
    await options.click('#add');
    check('a wrong target is refused', await until(3000, async () =>
        (await options.textContent('#said')).startsWith('Not a site')));

    console.log('NOTICE (REQ-044)');
    await visit(url('videos.example', '/watch?v=2'));
    await bg(() => { bbTest.usage._used['site:videos.example'] = 14 * 60_000 - 1500; });
    check('at 1 min left a notice shows on the page', await until(5000, () =>
        page.evaluate(() => document.querySelector('[data-blackbreak-notice]')?.dataset.blackbreakNotice === 'videos.example: 1 min left')));
    await page.screenshot({path: '/tmp/bbt/notice-browser.png'});

    console.log('BLOCK (REQ-045, REQ-048)');
    await bg(() => { bbTest.usage._used['site:videos.example'] = 15 * 60_000 - 1500; });
    check('an open tab turns into the block page', await until(6000, () => page.url().startsWith(`chrome-extension://${id}/blocked.html`)), page.url());
    check('the block page says why', await until(3000, () => page.evaluate(() =>
        JSON.parse(document.body.dataset.drawn ?? '{}').lines?.[0] === 'videos.example: 15 min today')));
    await page.screenshot({path: '/tmp/bbt/limit-browser.png'});
    await visit(url('m.videos.example', '/feed'));
    check('a subdomain never loads: the block page comes first', await until(4000, () => page.url().includes('/blocked.html')), page.url());
    const usedBlocked = await bg(() => bbTest.usage.used('site:videos.example'));
    await sleep(1500);
    check('a blocked site counts no more time', await bg(u => bbTest.usage.used('site:videos.example') === u, usedBlocked));
    await visit(url('news.example', '/'));
    await sleep(800);
    check('another site loads', page.url() === url('news.example', '/'), page.url());

    console.log('PAGE LIMIT (REQ-043)');
    await options.fill('#target', 'news.example/news');
    await options.selectOption('#minutes', '15');
    await options.click('#add');
    await until(3000, async () => (await options.textContent('#limits')).includes('news.example/news'));
    await bg(() => { bbTest.usage._used['page:news.example/news'] = 15 * 60_000; });
    await visit(url('news.example', '/news/today'));
    check('a page below the limited path is blocked', await until(4000, () => page.url().includes('/blocked.html')), page.url());
    await visit(url('news.example', '/newsletter'));
    await sleep(800);
    check('a path that only starts the same loads', page.url() === url('news.example', '/newsletter'), page.url());

    console.log('SAVED (REQ-047)');
    check('the state is in storage.local', await bg(async () => {
        await bbTest.save();
        const s = await chrome.storage.local.get('state');
        return s.state.limits['site:videos.example'] === 15 && s.state.pending['site:videos.example'].minutes === 60;
    }));

    console.log('OFF (REQ-050)');
    await options.bringToFront();
    await options.screenshot({path: '/tmp/bbt/browser-options.png', fullPage: true});
    await options.click('#on');
    await until(3000, () => options.$eval('#on', b => !b.classList.contains('on')));
    await visit(url('videos.example', '/watch?v=3'));
    await sleep(800);
    check('with counting off a used-up site loads', page.url() === url('videos.example', '/watch?v=3'), page.url());
} finally {
    await ctx.close();
    server.close();
    rmSync(profile, {recursive: true, force: true});
}
console.log(`browser e2e: ${failed} failed`);
process.exit(failed ? 1 : 0);
