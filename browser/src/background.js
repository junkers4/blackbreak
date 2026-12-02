// Counts the time of the active tab in the focused window per site (the heartbeat of content.js),
// sends a used-up site to blocked.html before it loads and while it is open. The rules are usage.js,
// the same file as the GNOME extension's, pinned by spec/usage.json. Everything stays in storage.local.
import {Usage} from './usage.js';
import {minutesLeft} from './texts.js';

const api = globalThis.browser ?? globalThis.chrome;
const SAVE_MS = 10_000;
let usage = null, on = false, idle = false, savedAt = 0;

const ready = (async () => {
    const s = await api.storage.local.get(['state', 'on']);
    usage = new Usage(Date.now(), {state: s.state ?? null});
    on = s.on === true;
})();

api.idle.setDetectionInterval(60);
api.idle.onStateChanged.addListener(state => {
    idle = state !== 'active';
});

async function save(now = Date.now()) {
    savedAt = now;
    await api.storage.local.set({state: usage.state});
}

function blockPage(key) {
    return api.runtime.getURL(`blocked.html?k=${encodeURIComponent(key)}&m=${usage.limits[key] ?? 0}`);
}

// Every open tab that a limit covers now goes to its block page.
async function sweep() {
    if (!on)
        return;
    const now = Date.now();
    for (const tab of await api.tabs.query({})) {
        const key = tab.url ? usage.blockedAt({url: tab.url}, now) : null;
        if (key)
            await api.tabs.update(tab.id, {url: blockPage(key)});
    }
}

async function handle(msg, sender) {
    await ready;
    const now = Date.now();
    if (msg.beat !== undefined) {
        // only the top frame of a tab counts
        if (!on || (sender.frameId ?? 0) !== 0)
            return {};
        const day = usage.day;
        const r = usage.update({now, idleMs: idle ? 60_000 : 0, url: msg.beat});
        if (day !== usage.day || now - savedAt >= SAVE_MS || r.notices.length || r.blocked)
            await save(now);
        // used up while open: the tab goes to the block page (a web page may not open it itself)
        if (r.blocked && sender.tab)
            await api.tabs.update(sender.tab.id, {url: blockPage(r.blocked)});
        return {notices: r.notices.map(n => minutesLeft(n.key, Math.round(n.leftMs / 60_000)))};
    }
    if (msg.get)
        return {on, day: usage.day, today: usage.today, limits: usage.limits, pending: usage.pending};
    if (msg.setOn !== undefined) {
        on = msg.setOn === true;
        await api.storage.local.set({on});
        await sweep();
        return {on};
    }
    if (msg.set !== undefined) {
        const result = usage.setLimit(msg.set, msg.minutes, now);
        await save(now);
        await sweep();
        return {result};
    }
    return {};
}

api.runtime.onMessage.addListener((msg, sender, reply) => {
    handle(msg, sender).then(reply, e => reply({error: String(e)}));
    return true; // the answer comes later
});

// A used-up site never loads: the tab goes to the block page first.
api.webNavigation.onBeforeNavigate.addListener(async d => {
    if (d.frameId !== 0)
        return;
    await ready;
    const key = on ? usage.blockedAt({url: d.url}, Date.now()) : null;
    if (key)
        await api.tabs.update(d.tabId, {url: blockPage(key)});
});

// for the end-to-end test
globalThis.bbTest = {ready, get usage() { return usage; }, get on() { return on; }, save, sweep};
