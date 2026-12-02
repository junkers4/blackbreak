import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {Usage, parseUrl, targetKey, covers, KEEP_DAYS}
    from '../blackbreak@junkers4.github.io/usage.js';

const cases = JSON.parse(
    readFileSync(new URL('../../spec/usage.json', import.meta.url), 'utf8'));
const dayKey = ms => String(Math.floor(ms / 86_400_000));

// The runner for spec/usage.json, as described in spec/README.md.
function run(sc) {
    const start = sc.start ?? 0;
    const u = new Usage(start, {dayKey, state: sc.state ?? null, never: sc.never ?? []});
    let last = start;
    let result, notices = [], blocked = null;
    const step = (now, ev) => {
        const r = u.update({now, idleMs: ev.idle ?? 0, app: ev.app ?? null, url: ev.url ?? null,
            covered: ev.covered ?? false});
        notices.push(...r.notices);
        blocked = r.blocked;
        last = now;
    };
    step(start, {});
    sc.events.forEach((ev, i) => {
        const where = `${sc.name} #${i}`;
        const actions = ['now', 'walk', 'set', 'check'].filter(k => ev[k] !== undefined);
        assert.ok(actions.length <= 1, `${where}: more than one action`);
        notices = [];
        if (ev.now !== undefined)
            step(ev.now, ev);
        else if (ev.walk !== undefined) {
            const every = ev.every ?? 1000;
            for (let n = last + every; n < ev.walk; n += every)
                step(n, ev);
            step(ev.walk, ev);
        } else if (ev.set !== undefined) {
            assert.ok(ev.at !== undefined && ev.minutes !== undefined, `${where}: set needs at and minutes`);
            result = u.setLimit(ev.set, ev.minutes, ev.at);
            blocked = u.blockedBy();
        } else if (ev.check !== undefined) {
            assert.ok(ev.at !== undefined, `${where}: check needs at`);
            blocked = u.blockedAt({app: ev.check.app ?? null, url: ev.check.url ?? null}, ev.at);
        }
        for (const [k, v] of Object.entries(ev.expect ?? {})) {
            if (k === 'used')
                for (const [key, ms] of Object.entries(v))
                    assert.equal(u.used(key), ms, `${where} used ${key}`);
            else if (k === 'left')
                for (const [key, ms] of Object.entries(v))
                    assert.equal(u.left(key), ms, `${where} left ${key}`);
            else if (k === 'notices')
                assert.deepEqual(notices, v, `${where} notices`);
            else if (k === 'blocked')
                assert.equal(blocked, v, `${where} blocked`);
            else if (k === 'result') {
                assert.ok(result !== undefined, `${where}: no set yet`);
                assert.equal(result, v, `${where} result`);
            } else if (['today', 'limits', 'pending', 'history'].includes(k))
                assert.deepEqual(u[k], v, `${where} ${k}`);
            else
                assert.fail(`${where}: unknown expect ${k}`);
        }
    });
}

for (const sc of cases)
    test(`usage: ${sc.name}`, () => run(sc));

test('parseUrl: http(s) only, host without www, path lower case', () => {
    assert.deepEqual(parseUrl('https://WWW.YouTube.com/Shorts/x?a=1#b'), {host: 'youtube.com', path: '/shorts/x'});
    assert.deepEqual(parseUrl('http://user:pw@example.org:8080'), {host: 'example.org', path: '/'});
    assert.equal(parseUrl('about:blank'), null);
    assert.equal(parseUrl('chrome://settings'), null);
    assert.equal(parseUrl(null), null);
});

test('targetKey: what a user may type', () => {
    assert.equal(targetKey('APP: Firefox'), 'app:firefox');
    assert.equal(targetKey('site:https://www.YouTube.com'), 'site:youtube.com');
    assert.equal(targetKey('site:youtube.com/'), 'site:youtube.com');
    assert.equal(targetKey('page:youtube.com/shorts//'), 'page:youtube.com/shorts');
    assert.equal(targetKey('Web'), 'web');
    assert.equal(targetKey('web:x'), null);
    assert.equal(targetKey('ftp:x'), null);
    assert.equal(targetKey(''), null);
});

test('covers: a site is not a suffix of another name', () => {
    assert.ok(covers('site:tube.com', {url: 'https://a.tube.com/'}));
    assert.ok(!covers('site:tube.com', {url: 'https://youtube.com/'}));
    assert.ok(!covers('web', {app: 'firefox'}));
    assert.ok(covers('web', {url: 'http://x.org'}));
});

test(`history keeps the last ${KEEP_DAYS} days`, () => {
    const u = new Usage(0, {dayKey});
    for (let d = 0; d < 40; d++) {
        u.update({now: d * 86_400_000 + 1000, app: 'x'});
        u.update({now: d * 86_400_000 + 2000, app: 'x'});
    }
    const days = Object.keys(u.history);
    assert.equal(days.length, KEEP_DAYS);
    assert.ok(!days.includes('8') && days.includes('9') && days.includes('38'));
    assert.deepEqual(u.today, {'app:x': 1000});
});

test('state round trip', () => {
    const a = new Usage(0, {dayKey});
    a.setLimit('site:youtube.com', 5, 0);
    a.update({now: 1000, url: 'https://youtube.com'});
    a.update({now: 2000, url: 'https://youtube.com'});
    const b = new Usage(3000, {dayKey, state: JSON.parse(JSON.stringify(a.state))});
    assert.deepEqual(b.state, a.state);
});
