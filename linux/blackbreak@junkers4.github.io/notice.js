import Clutter from 'gi://Clutter';
import Meta from 'gi://Meta';
import St from 'gi://St';
import {PixelText, PAL} from './pixel.js';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';

// Drawn over fullscreen windows too. GNOME 50 has it on global.compositor, older shells on Meta.
export function unredirect(off) {
    const c = global.compositor;
    if (typeof c?.disable_unredirect === 'function')
        off ? c.disable_unredirect() : c.enable_unredirect();
    else
        (off ? Meta.disable_unredirect_for_display : Meta.enable_unredirect_for_display)(global.display);
}

// A small label at the top center of the primary monitor; no input.
export class Notice {
    // row 1 sits under row 0, so a limit notice and `Break in 10 s` never overlap
    constructor(row = 0) {
        this._row = row;
    }

    show(text) {
        if (Main.sessionMode.isLocked)
            return;
        if (!this._bin) {
            // Drawn over fullscreen windows too, as Main.pushModal does.
            unredirect(true);
            this._label = new PixelText(3, PAL.gold);
            const box = new St.Bin({
                style_class: 'blackbreak-notice',
                child: this._label,
                x_align: Clutter.ActorAlign.CENTER,
                x_expand: true,
            });
            this._bin = new St.Bin({child: box, reactive: false});
            Main.layoutManager.addTopChrome(this._bin);
        }
        const m = Main.layoutManager.primaryMonitor;
        if (m) {
            this._bin.set_position(m.x, m.y + Main.panel.height + 12 + this._row * 48);
            this._bin.set_width(m.width);
        }
        this._label.text = text;
    }

    hide() {
        if (this._bin)
            unredirect(false);
        this._bin?.destroy();
        this._bin = this._label = null;
    }

    destroy() {
        this.hide();
    }
}
