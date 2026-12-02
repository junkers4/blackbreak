// Builds the extension into build/ (Chromium) and build-firefox/: its own files, the shared rules (usage.js) and pixel font of the
// GNOME extension, and the eye icon as PNGs. `node build.mjs pack <version>` also zips both into dist/.
import {cpSync, mkdirSync, readFileSync, rmSync, writeFileSync, readdirSync} from 'node:fs';
import {deflateSync, crc32} from 'node:zlib';
import {execFileSync} from 'node:child_process';

const here = new URL('.', import.meta.url).pathname;
const gnome = `${here}../linux/blackbreak@junkers4.github.io`;
// build/ is for Chromium (Chrome, Edge, Brave), build-firefox/ for Firefox and Firefox for Android
const out = `${here}build`, fox = `${here}build-firefox`;
for (const d of [out, fox])
    rmSync(d, {recursive: true, force: true});
mkdirSync(out, {recursive: true});
cpSync(`${here}src`, out, {recursive: true});
cpSync(`${gnome}/usage.js`, `${out}/usage.js`);
// the font draws through three Cairo calls (setSourceRGB, rectangle, fill); the browser files give it
// a canvas with the same three, so only the GNOME import goes
const font = readFileSync(`${gnome}/pixelfont.js`, 'utf8').replace(/^import Cairo from 'gi:\/\/cairo';\n/m, '');
if (font.includes('gi://'))
    throw new Error('pixelfont.js imports more of GNOME than Cairo');
writeFileSync(`${out}/pixelfont.js`, font);
// the same font as a plain script for the page notices (content scripts are not modules): BBFont
writeFileSync(`${out}/font.js`, `// built from linux/.../pixelfont.js by build.mjs\nvar BBFont = (() => {\n${
    font.replace(/^export \* from .*$/mg, '').replace(/^export (const|function) /mg, '$1 ')
}\nreturn {PAL, ROWS, rect, drawText, textWidth};\n})();\n`);

// the eye, 16 x 16 pixels, scaled 1, 3 and 8 times
const {drawIcon} = await import(`${out}/pixelfont.js`);
function png(f) {
    const n = 16 * f, px = Buffer.alloc(n * n * 4);
    let color = [0, 0, 0], rects = [];
    const cr = {
        setSourceRGB: (r, g, b) => { color = [r, g, b].map(v => Math.round(v * 255)); },
        rectangle: (x, y, w, h) => rects.push([x, y, w, h]),
        fill: () => {
            for (const [x, y, w, h] of rects)
                for (let j = y; j < y + h; j++)
                    for (let i = x; i < x + w; i++)
                        px.set([...color, 255], (j * n + i) * 4);
            rects = [];
        },
    };
    drawIcon(cr, 0, 0, f);
    const raw = Buffer.alloc(n * (n * 4 + 1));
    for (let j = 0; j < n; j++)
        px.copy(raw, j * (n * 4 + 1) + 1, j * n * 4, (j + 1) * n * 4);
    const chunk = (type, data) => {
        const b = Buffer.alloc(12 + data.length);
        b.writeUInt32BE(data.length, 0);
        b.write(type, 4, 'latin1');
        data.copy(b, 8);
        b.writeUInt32BE(crc32(b.subarray(4, 8 + data.length)), 8 + data.length);
        return b;
    };
    const ihdr = Buffer.alloc(13);
    ihdr.writeUInt32BE(n, 0);
    ihdr.writeUInt32BE(n, 4);
    ihdr.set([8, 6, 0, 0, 0], 8);
    return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr),
        chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}
for (const [size, f] of [[16, 1], [48, 3], [128, 8]])
    writeFileSync(`${out}/icon${size}.png`, png(f));

// Firefox: an event page from `scripts` (no service_worker), its id, and no data collected
cpSync(out, fox, {recursive: true});
const fm = JSON.parse(readFileSync(`${fox}/manifest.json`, 'utf8'));
fm.background = {scripts: ['background.js'], type: 'module'};
fm.browser_specific_settings = {
    gecko: {id: 'blackbreak@junkers4.github.io', strict_min_version: '121.0', data_collection_permissions: {required: ['none']}},
    gecko_android: {strict_min_version: '121.0'},
};
writeFileSync(`${fox}/manifest.json`, `${JSON.stringify(fm, null, 2)}\n`);

if (process.argv[2] === 'pack') {
    const version = process.argv[3] ?? '0.0.0';
    mkdirSync(`${here}dist`, {recursive: true});
    for (const [dir, name] of [[out, 'chromium'], [fox, 'firefox']]) {
        const m = JSON.parse(readFileSync(`${dir}/manifest.json`, 'utf8'));
        m.version = version.replace(/-.*$/, '');
        writeFileSync(`${dir}/manifest.json`, `${JSON.stringify(m, null, 2)}\n`);
        const zip = `${here}dist/blackbreak-${name}-v${version}.zip`;
        rmSync(zip, {force: true});
        execFileSync('zip', ['-q', '-X', '-r', zip, ...readdirSync(dir)], {cwd: dir});
        console.log(zip);
    }
}
console.log(`built ${out}`);
