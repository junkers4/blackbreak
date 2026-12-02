// The options page and the toolbar popup: the switch, adding and removing limits, today's sites.
import {PAL, drawIcon, drawText} from './pixelfont.js';
import {duration, nameOf, typedTarget} from './texts.js';

const api = globalThis.browser ?? globalThis.chrome;
const $ = id => document.getElementById(id);
const ask = msg => api.runtime.sendMessage(msg);

const banner = $('banner').getContext('2d');
const cr = {
    setSourceRGB: (r, g, b) => { banner.fillStyle = `rgb(${r * 255},${g * 255},${b * 255})`; },
    rectangle: (x, y, w, h) => banner.rect(x, y, w, h),
    fill: () => { banner.fill(); banner.beginPath(); },
};
drawIcon(cr, 0, 6, 4);
drawText(cr, 'BlackBreak', 76, 8, 4, PAL.gold);
drawText(cr, 'time on websites', 76, 50, 2, PAL.dim);

function row(text, sub, button) {
    const r = document.createElement('div');
    r.className = 'row';
    const t = document.createElement('span');
    t.className = 'grow';
    t.textContent = text;
    if (sub) {
        const s = document.createElement('div');
        s.className = 'sub';
        s.textContent = sub;
        t.append(s);
    }
    r.append(t);
    if (button)
        r.append(button);
    return r;
}

let shown = '';
async function refresh() {
    const s = await ask({get: true});
    $('on').classList.toggle('on', s.on);
    for (const id of ['target', 'minutes', 'add'])
        $(id).disabled = !s.on;
    const sig = JSON.stringify(s);
    if (sig === shown)
        return;
    shown = sig;
    const limits = $('limits');
    limits.replaceChildren();
    const keys = [...new Set([...Object.keys(s.limits), ...Object.keys(s.pending)])]
        .filter(k => !k.startsWith('app:')).sort();
    for (const k of keys) {
        const p = s.pending[k];
        let sub = `used today ${duration(s.today[k] ?? 0)}`;
        if (p)
            sub += p.minutes === null ? '; no limit from tomorrow' : `; ${p.minutes} min from tomorrow`;
        const title = s.limits[k] !== undefined ? `${nameOf(k)}: ${s.limits[k]} min a day` : `${nameOf(k)}: no limit yet`;
        let rm = null;
        if (s.limits[k] !== undefined && !(p && p.minutes === null)) {
            rm = document.createElement('button');
            rm.textContent = 'Remove';
            rm.addEventListener('click', async () => {
                await ask({set: k, minutes: null});
                $('said').textContent = 'Removed from tomorrow; today the limit still holds.';
                refresh();
            });
        }
        limits.append(row(title, sub, rm));
    }
    if (!keys.length)
        limits.append(row('No limits'));
    const today = $('today');
    today.replaceChildren();
    const sites = Object.entries(s.today).filter(([k]) => k.startsWith('site:')).sort((a, b) => b[1] - a[1]);
    if (s.today.web)
        today.append(row(`All websites: ${duration(s.today.web)}`));
    for (const [k, ms] of sites.slice(0, 10))
        today.append(row(nameOf(k), duration(ms)));
    if (!sites.length)
        today.append(row('Nothing counted yet'));
}

$('on').addEventListener('click', async () => {
    const s = await ask({get: true});
    await ask({setOn: !s.on});
    refresh();
});

$('add').addEventListener('click', async () => {
    const text = $('target').value;
    if (!text.trim())
        return;
    const r = await ask({set: typedTarget(text), minutes: Number($('minutes').value)});
    $('said').textContent = r.result === 'now' ? 'The limit holds now.'
        : r.result === 'tomorrow' ? "Higher than today's limit: it holds from tomorrow."
            : 'Not a site, a page or "web".';
    if (r.result)
        $('target').value = '';
    refresh();
});

refresh();
setInterval(refresh, 2000);
