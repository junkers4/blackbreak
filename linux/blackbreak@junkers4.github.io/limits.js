import Shell from 'gi://Shell';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';

import {Usage} from './usage.js';
import {Notice} from './notice.js';
import {BlockScreen} from './block.js';
import {blockTexts, minutesLeft} from './copy.js';

// Never counted against a limit and never closed: the system settings, the extension settings, the shell.
export const NEVER = ['app:org.gnome.settings', 'app:gnome-control-center', 'app:org.gnome.shell.extensions',
    'app:org.gnome.extensions', 'app:org.gnome.shell'];
const SAVE_MS = 60_000; // today's use is saved once a minute, and at every change of limits or day
const NOTICE_MS = 6000;
const BLOCK_MS = 5000;
const CLOSE_AGAIN_MS = 3000; // an app that is still in focus after it was told to close is closed again

/** 'firefox' for firefox.desktop; null for a window without a desktop file. */
export function appId(app) {
    if (!app || app.is_window_backed())
        return null;
    const id = app.get_id();
    return id ? id.replace(/\.desktop$/i, '').toLowerCase() : null;
}

// Counts the focused app per day, shows the notices, closes an app whose minutes are used up.
// The settings page sends limits as `usage-requests` ("app:steam=30", "app:steam=" removes),
// applied here with the rules of usage.js; it reads the result from `usage-state`.
export class Limits {
    constructor(settings) {
        this._settings = settings;
        let state = null;
        try {
            state = JSON.parse(settings.get_string('usage-state') || 'null');
        } catch (e) {
            logError(e, 'BlackBreak: usage state');
        }
        this._usage = new Usage(Date.now(), {state, never: NEVER});
        this._notice = new Notice(1);
        this._block = new BlockScreen();
        this._savedAt = Date.now();
        this._noticeUntil = 0;
        this._closedAt = 0;
        this._reqId = settings.connect('changed::usage-requests', () => this._applyRequests());
        this._applyRequests();
    }

    get usage() { return this._usage; }
    get usageOn() { return this._settings.get_boolean('usage-on'); }

    /** Today's time in apps, all together. */
    get todayOnScreen() {
        return Object.entries(this._usage.today).filter(([k]) => k.startsWith('app:'))
            .reduce((sum, [, ms]) => sum + ms, 0);
    }

    tick({now, idleMs, covered}) {
        if (now >= this._noticeUntil)
            this._notice.hide();
        if (!this._settings.get_boolean('usage-on') || Main.sessionMode.isLocked)
            return;
        const app = Shell.WindowTracker.get_default().focus_app;
        const id = appId(app);
        const day = this._usage.day;
        const r = this._usage.update({now, idleMs, app: id, covered: covered || this._block.visible});
        const name = app?.get_name() ?? id;
        for (const n of r.notices) {
            this._notice.show(minutesLeft(name, Math.round(n.leftMs / 60_000)));
            this._noticeUntil = now + NOTICE_MS;
        }
        // never during a break: its screen stays on top; the app is closed once the break is over
        if (r.blocked && id && !covered && now - this._closedAt >= CLOSE_AGAIN_MS)
            this._close(app, name, r.blocked, now);
        if (day !== this._usage.day || now - this._savedAt >= SAVE_MS)
            this.save(now);
    }

    // Every window of the app is asked to close; the screen says why.
    _close(app, name, key, now) {
        this._closedAt = now;
        const windows = app.get_windows();
        const monitor = windows[0]?.get_monitor() ?? Main.layoutManager.primaryIndex;
        for (const w of windows)
            w.delete(global.get_current_time());
        this._notice.hide();
        const t = blockTexts(name, this._usage.limits[key]);
        this._block.show(monitor, t.title, t.lines, BLOCK_MS);
    }

    _applyRequests() {
        const reqs = this._settings.get_strv('usage-requests');
        if (!reqs.length)
            return;
        const now = Date.now();
        for (const r of reqs) {
            const i = r.lastIndexOf('=');
            const min = r.slice(i + 1).trim();
            if (i > 0)
                this._usage.setLimit(r.slice(0, i), min === '' ? null : Number(min), now);
        }
        this._settings.set_strv('usage-requests', []);
        this.save(now);
    }

    save(now = Date.now()) {
        this._savedAt = now;
        this._settings.set_string('usage-state', JSON.stringify(this._usage.state));
    }

    hideScreens() {
        this._notice.hide();
        this._block.hide();
    }

    destroy() {
        this._settings.disconnect(this._reqId);
        this.save();
        this._notice.destroy();
        this._block.destroy();
    }
}
