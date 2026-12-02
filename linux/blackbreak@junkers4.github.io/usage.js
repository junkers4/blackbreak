// Pure usage logic: how long each app, site and page was in use today, and the daily limits.
// No GNOME imports: runs under node, gjs and in the browser extension. Pinned by spec/usage.json.

export const TICK_MAX_MS = 5000; // a longer gap between updates (suspend, a stalled shell) counts nothing
export const ACTIVE_IDLE_MS = 60_000; // idle for a minute: the time is not counted
export const NOTICE_LEFT_MS = [300_000, 60_000]; // "5 min left", "1 min left"
export const KEEP_DAYS = 30;
const KINDS = ['app', 'site', 'page', 'web'];

export function localDayKey(ms) {
    const d = new Date(ms);
    const p = n => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/** {host, path} of an http(s) address, host lower case without "www.", path lower case; null otherwise. */
export function parseUrl(url) {
    const m = /^https?:\/\/(?:[^/?#@]*@)?([^/?#:]+)(?::\d+)?([^?#]*)/i.exec(url ?? '');
    if (!m)
        return null;
    const host = m[1].toLowerCase().replace(/^www\./, '').replace(/\.$/, '');
    const path = (m[2] || '/').toLowerCase();
    return host ? {host, path} : null;
}

/**
 * A target as typed by the user: "app:firefox", "site:youtube.com", "page:youtube.com/shorts", "web".
 * Returns the normalised key or null when it is not one.
 */
export function targetKey(text) {
    const t = String(text ?? '').trim();
    if (t.toLowerCase() === 'web')
        return 'web';
    const i = t.indexOf(':');
    const kind = t.slice(0, i).toLowerCase();
    let v = t.slice(i + 1).trim().toLowerCase();
    if (i < 0 || !KINDS.includes(kind) || kind === 'web' || !v)
        return null;
    if (kind === 'app')
        return `app:${v}`;
    v = v.replace(/^[a-z]+:\/\//, '').replace(/^www\./, '');
    const slash = v.indexOf('/');
    const host = slash < 0 ? v : v.slice(0, slash);
    const path = slash < 0 ? '' : v.slice(slash).replace(/\/+$/, '');
    if (!/^[a-z0-9.-]+$/.test(host))
        return null;
    if (kind === 'site')
        return slash < 0 || !path ? `site:${host}` : null;
    return path ? `page:${host}${path}` : null;
}

function hostMatches(host, rule) {
    return host === rule || host.endsWith(`.${rule}`);
}

/** Does the target key cover what is in front of the user now? */
export function covers(key, {app = null, url = null} = {}) {
    if (key.startsWith('app:'))
        return app !== null && app.toLowerCase() === key.slice(4);
    const u = parseUrl(url);
    if (!u)
        return false;
    if (key === 'web')
        return true;
    if (key.startsWith('site:'))
        return hostMatches(u.host, key.slice(5));
    if (key.startsWith('page:')) {
        const rest = key.slice(5);
        const slash = rest.indexOf('/');
        const prefix = rest.slice(slash);
        return hostMatches(u.host, rest.slice(0, slash)) &&
            (u.path === prefix || u.path.startsWith(`${prefix}/`));
    }
    return false;
}

export class Usage {
    /**
     * state: what `state` returned before (saved by the platform), or null for a first start.
     * The first update after construction counts nothing: a restart never adds time.
     * never: targets that can never get a limit (a saved limit on one is dropped).
     */
    constructor(nowMs, {dayKey = localDayKey, state = null, never = []} = {}) {
        this._dayKey = dayKey;
        // what the platform never lets be blocked: the dialer, system settings, BlackBreak itself
        this._never = new Set(never.map(targetKey).filter(k => k !== null));
        const s = state ?? {};
        this._day = s.day ?? dayKey(nowMs);
        this._used = {...(s.used ?? {})};
        this._history = {...(s.history ?? {})};
        this._limits = {...(s.limits ?? {})}; // key -> minutes
        this._pending = {...(s.pending ?? {})}; // key -> {minutes|null, after: day it was set}
        for (const k of this._never) {
            delete this._limits[k];
            delete this._pending[k];
        }
        this._last = null;
        this._input = {};
        this._rollDay(dayKey(nowMs));
    }

    /** JSON-safe; the platform saves it and hands it back to the constructor. */
    get state() {
        return {day: this._day, used: {...this._used}, history: {...this._history},
            limits: {...this._limits}, pending: {...this._pending}};
    }

    get day() { return this._day; }
    get limits() { return {...this._limits}; }
    get pending() { return {...this._pending}; }
    /** Today's milliseconds per key ("app:firefox", "site:youtube.com", "web", ...). */
    get today() { return {...this._used}; }
    get history() { return {...this._history}; }

    used(key) { return this._used[key] ?? 0; }

    /** Milliseconds left today under the limit, or null without a limit. */
    left(key) {
        const min = this._limits[key];
        return min === undefined ? null : Math.max(0, min * 60_000 - this.used(key));
    }

    isOver(key) { return this.left(key) === 0; }

    /** The limit that blocks what is in front of the user now, or null. */
    blockedBy(input = this._input) {
        let best = null;
        for (const key of Object.keys(this._limits).sort()) {
            if (this.isOver(key) && covers(key, input) && (best === null || this._limits[key] < this._limits[best]))
                best = key;
        }
        return best;
    }

    /** The same, for an input that is not counted (a page about to load), with the day rolled to now first. */
    blockedAt(input, nowMs) {
        this._rollDay(this._dayKey(nowMs));
        return this.blockedBy(input);
    }

    /**
     * Decided in advance, never in the moment: a new or lower limit holds at once; a higher limit
     * or removing one (minutes null) holds from the next day. Returns 'now', 'tomorrow' or false.
     */
    setLimit(text, minutes, nowMs) {
        const key = targetKey(text);
        if (key === null || this._never.has(key) || (minutes !== null && !(Number.isInteger(minutes) && minutes >= 1 && minutes <= 1440)))
            return false;
        this._rollDay(this._dayKey(nowMs));
        const cur = this._limits[key];
        if (minutes !== null && (cur === undefined || minutes <= cur)) {
            this._limits[key] = minutes;
            delete this._pending[key];
            return 'now';
        }
        if (minutes === null && cur === undefined) {
            delete this._pending[key];
            return 'now';
        }
        this._pending[key] = {minutes, after: this._day};
        return 'tomorrow';
    }

    /**
     * One step. input: the focused app id (platform side) and/or the active tab address (browser side),
     * the user's idle time, and `covered` while a break or a block screen hides everything.
     * The time since the previous update is counted for this input. Returns the notices crossed in this
     * step ([{key, leftMs}]) and the key that blocks the input now.
     */
    update({now, idleMs = 0, app = null, url = null, covered = false}) {
        this._rollDay(this._dayKey(now));
        const dt = this._last === null ? 0 : now - this._last;
        this._last = now;
        this._input = {app, url};
        const notices = [];
        if (dt > 0 && dt <= TICK_MAX_MS && idleMs < ACTIVE_IDLE_MS && !covered) {
            for (const key of this._keys({app, url})) {
                if (this.isOver(key))
                    continue; // a blocked target does not run up time behind its screen
                const before = this.used(key);
                const after = before + dt;
                this._used[key] = after;
                const min = this._limits[key];
                if (min === undefined)
                    continue;
                const limit = min * 60_000;
                for (const leftMs of NOTICE_LEFT_MS) {
                    if (limit > leftMs && before < limit - leftMs && after >= limit - leftMs)
                        notices.push({key, leftMs});
                }
            }
        }
        return {notices, blocked: this.blockedBy({app, url})};
    }

    // The keys this input counts for: its own app and host, the web total, and every limit that covers it.
    _keys(input) {
        const keys = new Set();
        if (input.app)
            keys.add(`app:${input.app.toLowerCase()}`);
        const u = parseUrl(input.url);
        if (u) {
            keys.add('web');
            keys.add(`site:${u.host}`);
        }
        for (const key of Object.keys(this._limits)) {
            if (covers(key, input))
                keys.add(key);
        }
        return keys;
    }

    _rollDay(day) {
        if (day === this._day)
            return;
        if (Object.keys(this._used).length)
            this._history[this._day] = this._used;
        const days = Object.keys(this._history).sort((a, b) => a.localeCompare(b, 'en', {numeric: true}));
        for (const d of days.slice(0, Math.max(0, days.length - KEEP_DAYS)))
            delete this._history[d];
        this._used = {};
        this._day = day;
        for (const [key, p] of Object.entries(this._pending)) {
            if (p.after === day)
                continue;
            if (p.minutes === null)
                delete this._limits[key];
            else
                this._limits[key] = p.minutes;
            delete this._pending[key];
        }
    }
}
