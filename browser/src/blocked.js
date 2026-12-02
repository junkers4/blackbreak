// The block page: TIME'S UP in the pixel look of the break screen, drawn by the GNOME extension's font.
import {drawBlock} from './pixelfont.js';
import {blockTexts, nameOf} from './texts.js';

const q = new URLSearchParams(location.search);
const key = q.get('k') ?? 'web';
const t = blockTexts(key, Number(q.get('m') ?? 0));
document.title = `${t.title}: ${nameOf(key)}`;
const canvas = document.getElementById('screen');

function paint() {
    const w = Math.floor(innerWidth), h = Math.floor(innerHeight);
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d');
    const cr = {
        setSourceRGB: (r, g, b) => { ctx.fillStyle = `rgb(${r * 255},${g * 255},${b * 255})`; },
        rectangle: (x, y, rw, rh) => ctx.rect(x, y, rw, rh),
        fill: () => { ctx.fill(); ctx.beginPath(); },
    };
    drawBlock(cr, 0, 0, w, h, t.title, t.lines);
    document.body.dataset.drawn = JSON.stringify(t); // for the end-to-end test
}

addEventListener('resize', paint);
paint();
