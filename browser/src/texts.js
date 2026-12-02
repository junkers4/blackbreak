// The words of the limit screens, in English or Slovak by the browser's language.
export const SK = (globalThis.navigator?.language ?? '').toLowerCase().startsWith('sk');

/** What a target key is called on screen: "youtube.com", "youtube.com/shorts", "Web". */
export function nameOf(key) {
    if (key === 'web')
        return SK ? 'Web' : 'The web';
    return key.slice(key.indexOf(':') + 1);
}

export function minutesLeft(key, n) {
    return SK ? `${nameOf(key)}: ešte ${n} min` : `${nameOf(key)}: ${n} min left`;
}

export function blockTexts(key, minutes) {
    return SK
        ? {title: 'ČAS VYPRŠAL', lines: [`${nameOf(key)}: dnes ${minutes} min`, 'Zajtra znova.']}
        : {title: "TIME'S UP", lines: [`${nameOf(key)}: ${minutes} min today`, 'Back tomorrow.']};
}

/** What the user typed into "Add a limit": "youtube.com", "youtube.com/shorts", "web". */
export function typedTarget(text) {
    const t = String(text ?? '').trim().toLowerCase().replace(/^[a-z]+:\/\//, '');
    if (t === 'web')
        return 'web';
    const slash = t.indexOf('/');
    return slash > 0 && t.slice(slash).replace(/\/+$/, '') ? `page:${t}` : `site:${t.replace(/\/+$/, '')}`;
}

export function duration(ms) {
    const m = Math.floor(ms / 60_000);
    return m >= 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m} min`;
}
