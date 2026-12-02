import Cairo from 'gi://cairo';
import GLib from 'gi://GLib';
import St from 'gi://St';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';

import {drawBlock} from './pixel.js';
import {unredirect} from './notice.js';

// The limit screen: `TIME'S UP` over one monitor for a few seconds after a blocked app was closed.
// Clicks on it go nowhere, but there is no grab: the keyboard, Alt+Tab and other monitors keep working.
export class BlockScreen {
    get visible() {
        return this._widget !== null && this._widget !== undefined;
    }

    show(monitorIndex, title, lines, ms) {
        this.hide();
        if (Main.sessionMode.isLocked)
            return;
        const lm = Main.layoutManager;
        const m = lm.monitors[monitorIndex] ?? lm.primaryMonitor;
        if (!m)
            return;
        unredirect(true);
        this._widget = new St.Widget({reactive: true});
        const canvas = new St.DrawingArea({width: m.width, height: m.height});
        canvas.connect('repaint', () => {
            const cr = canvas.get_context();
            cr.setAntialias(Cairo.Antialias.NONE);
            drawBlock(cr, 0, 0, m.width, m.height, title, lines);
            cr.$dispose();
        });
        this._widget.add_child(canvas);
        this._widget.set_position(m.x, m.y);
        this._widget.set_size(m.width, m.height);
        lm.addTopChrome(this._widget);
        this._drawn = {title, lines, monitor: monitorIndex}; // for the headless tests
        this._timeoutId = GLib.timeout_add(GLib.PRIORITY_DEFAULT, ms, () => {
            this._timeoutId = 0;
            this.hide();
            return GLib.SOURCE_REMOVE;
        });
    }

    hide() {
        if (this._timeoutId)
            GLib.source_remove(this._timeoutId);
        this._timeoutId = 0;
        if (this._widget) {
            unredirect(false);
            this._widget.destroy();
        }
        this._widget = null;
    }

    destroy() {
        this.hide();
    }
}
