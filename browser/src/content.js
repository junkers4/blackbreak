// The heartbeat: once a second, while this page is visible and its window has focus, the background
// counts a second for its site. The answer can carry a notice ("youtube.com: 1 min left"); a site
// that is used up is replaced by the block page from the background.
(() => {
    const api = globalThis.browser ?? globalThis.chrome;
    const font = globalThis.BBFont ?? null; // font.js, the GNOME extension's pixel font
    let host = null, timer = 0;

    function notice(text) {
        host?.remove();
        host = document.createElement('div');
        host.style.cssText = 'all:initial;position:fixed;top:16px;left:0;right:0;z-index:2147483647;' +
            'display:flex;justify-content:center;pointer-events:none';
        const root = host.attachShadow({mode: 'closed'});
        if (font) {
            const px = 3, w = font.textWidth(text, px) + px * 10, h = font.ROWS * px + px * 8;
            const c = document.createElement('canvas');
            c.width = w;
            c.height = h;
            c.style.cssText = `width:${w}px;height:${h}px;image-rendering:pixelated`;
            const ctx = c.getContext('2d');
            const cr = {
                setSourceRGB: (r, g, b) => { ctx.fillStyle = `rgb(${r * 255},${g * 255},${b * 255})`; },
                rectangle: (x, y, rw, rh) => ctx.rect(x, y, rw, rh),
                fill: () => { ctx.fill(); ctx.beginPath(); },
            };
            font.rect(cr, font.PAL.shadow, px, px, w - px, h - px);
            font.rect(cr, font.PAL.red, 0, 0, w - px, h - px);
            font.rect(cr, font.PAL.bg, px, px, w - 3 * px, h - 3 * px);
            font.drawText(cr, text, px * 4, px * 3, px, font.PAL.gold);
            root.append(c);
        } else {
            const b = document.createElement('div');
            b.textContent = text;
            b.style.cssText = 'background:#0d0c0b;color:#fcc030;border:3px solid #b01818;padding:8px 14px;' +
                'font:bold 15px monospace;text-transform:uppercase';
            root.append(b);
        }
        (document.body ?? document.documentElement).append(host);
        clearTimeout(timer);
        timer = setTimeout(() => host?.remove(), 6000);
        host.dataset.blackbreakNotice = text; // for the end-to-end test
    }

    function beat() {
        if (document.visibilityState !== 'visible' || !document.hasFocus())
            return;
        api.runtime.sendMessage({beat: location.href}).then(r => {
            for (const t of r?.notices ?? [])
                notice(t);
        }, () => {});
    }

    setInterval(beat, 1000);
})();
