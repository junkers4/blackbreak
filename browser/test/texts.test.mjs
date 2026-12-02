import test from 'node:test';
import assert from 'node:assert/strict';
import {typedTarget, nameOf, blockTexts, minutesLeft, duration} from '../build/texts.js';
import {targetKey} from '../build/usage.js';

test('what is typed into "Add a limit" becomes a target usage.js takes', () => {
    for (const [typed, key] of [
        ['youtube.com', 'site:youtube.com'], [' YouTube.com/ ', 'site:youtube.com'],
        ['https://www.youtube.com', 'site:youtube.com'], ['youtube.com/shorts', 'page:youtube.com/shorts'],
        ['youtube.com/Shorts/', 'page:youtube.com/shorts'], ['web', 'web'], ['WEB', 'web'],
    ])
        assert.equal(targetKey(typedTarget(typed)), key, typed);
    assert.equal(targetKey(typedTarget('you tube')), null);
    assert.equal(targetKey(typedTarget('')), null);
});

test('names and words on the screens', () => {
    assert.equal(nameOf('site:youtube.com'), 'youtube.com');
    assert.equal(nameOf('page:youtube.com/shorts'), 'youtube.com/shorts');
    assert.equal(minutesLeft('site:youtube.com', 1), 'youtube.com: 1 min left');
    assert.deepEqual(blockTexts('site:x.org', 30), {title: "TIME'S UP", lines: ['x.org: 30 min today', 'Back tomorrow.']});
    assert.equal(duration(130 * 60_000), '2 h 10 min');
    assert.equal(duration(59_999), '0 min');
});

test('the extension uses the very rules of the GNOME extension', async () => {
    const {readFileSync} = await import('node:fs');
    const a = readFileSync(new URL('../build/usage.js', import.meta.url), 'utf8');
    const b = readFileSync(new URL('../../linux/blackbreak@junkers4.github.io/usage.js', import.meta.url), 'utf8');
    assert.equal(a, b);
});
