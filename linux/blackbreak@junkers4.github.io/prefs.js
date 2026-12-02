import Adw from 'gi://Adw';
import Gdk from 'gi://Gdk';
import Gio from 'gi://Gio';
import Cairo from 'gi://cairo';
import Gtk from 'gi://Gtk';

import {PAL, drawIcon, drawText} from './pixelfont.js';
import {localDayKey} from './usage.js';

function duration(ms) {
    const m = Math.floor(ms / 60_000);
    return m >= 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m} min`;
}

// lower-case app id (as usage.js keeps it) -> display name
function appNames() {
    const names = new Map();
    for (const info of Gio.AppInfo.get_all()) {
        const id = info.get_id();
        if (id)
            names.set(id.replace(/\.desktop$/i, '').toLowerCase(), info.get_display_name());
    }
    return names;
}
import {ExtensionPreferences} from 'resource:///org/gnome/Shell/Extensions/js/extensions/prefs.js';

export default class BlackBreakPrefs extends ExtensionPreferences {
    fillPreferencesWindow(window) {
        const css = new Gtk.CssProvider();
        css.load_from_string(`
            window, .background { background-color: #04042c; color: #f4f0e0; font-family: monospace; font-weight: bold; }
            headerbar { background-color: #1c1c6c; border-bottom: 3px solid #5c5cfc; border-radius: 0; box-shadow: none; }
            preferencesgroup label.heading, preferencesgroup label.title-4, preferencesgroup .title-4 { color: #fcc030; font-size: 13pt; }
            preferencesgroup label.dim-label, preferencesgroup .subtitle { color: #8c88a8; }
            list.boxed-list, .card { background-color: #0d0c0b; border: 3px solid #5c5cfc; border-radius: 0; box-shadow: 4px 4px 0 #000000; }
            row, row:hover, row:active { background-color: #0d0c0b; border-radius: 0; }
            row { border-bottom: 2px solid #1c1c6c; }
            row title, row .title { color: #f4f0e0; }
            entry, text { background-color: #04042c; color: #fcc030; border-radius: 0; }
            switch { background-color: #1d2a1d; border: 2px solid #5c5cfc; border-radius: 0; min-width: 52px; }
            switch:checked { background-color: #30c030; border-color: #fcc030; }
            button { background-color: #1c1c6c; background-image: none; color: #fcc030; border: 2px solid #5c5cfc; border-radius: 0; box-shadow: none; }
            button:hover { background-color: #b01818; color: #f4f0e0; }
            button:disabled { color: #5a5a8c; border-color: #1c1c6c; }
            spinbutton button { min-width: 28px; }
            switch slider { background-color: #f4f0e0; background-image: none; border-radius: 0; border: 2px solid #000000; min-width: 22px; min-height: 22px; }
        `);
        Gtk.StyleContext.add_provider_for_display(Gdk.Display.get_default(), css,
            Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION);
        const settings = this.getSettings();
        window._settings = settings; // keep it alive with the window
        const page = new Adw.PreferencesPage();
        // a banner: the eye, the name, and what the app is
        const banner = new Gtk.DrawingArea({content_height: 80, margin_top: 12, margin_bottom: 6});
        banner.set_draw_func((_a, cr, w) => {
            cr.setAntialias(Cairo.Antialias.NONE);
            drawIcon(cr, 12, 8, 4);
            drawText(cr, 'BlackBreak', 92, 10, 4, PAL.gold);
            drawText(cr, '30 s every 20 min. no skip.', 92, 52, 2, PAL.dim);
        });
        const bannerGroup = new Adw.PreferencesGroup();
        bannerGroup.add(banner);
        page.add(bannerGroup);
        const group = new Adw.PreferencesGroup({
            title: 'Calls',
            description: 'A break waits at most 3 hours.',
        });
        page.add(group);

        const main = new Adw.SwitchRow({title: "Wait with the break while I'm in a call"});
        settings.bind('call-exemption', main, 'active', Gio.SettingsBindFlags.DEFAULT);
        group.add(main);

        for (const [key, title] of [['exempt-mic', 'Microphone in use'],
            ['exempt-camera', 'Camera in use']]) {
            const row = new Adw.SwitchRow({title});
            settings.bind(key, row, 'active', Gio.SettingsBindFlags.DEFAULT);
            settings.bind('call-exemption', row, 'sensitive', Gio.SettingsBindFlags.GET);
            group.add(row);
        }

        const busy = new Adw.PreferencesGroup({
            title: 'Busy',
            description: 'The break waits (3 hours at most) while one of these is going on.',
        });
        page.add(busy);
        const full = new Adw.SwitchRow({title: 'A fullscreen window is in focus (games, video)'});
        settings.bind('exempt-fullscreen', full, 'active', Gio.SettingsBindFlags.DEFAULT);
        busy.add(full);
        const appOn = new Adw.SwitchRow({title: 'A chosen app is in focus'});
        settings.bind('exempt-app-on', appOn, 'active', Gio.SettingsBindFlags.DEFAULT);
        busy.add(appOn);
        const appRow = new Adw.ActionRow({title: 'App'});
        const show = () => {
            const id = settings.get_strv('exempt-apps')[0];
            appRow.subtitle = id ? (Gio.DesktopAppInfo.new(id)?.get_display_name() ?? id) : 'none chosen';
        };
        show();
        const pick = new Gtk.Button({label: 'Choose...', valign: Gtk.Align.CENTER});
        pick.connect('clicked', () => {
            const dlg = new Gtk.AppChooserDialog({transient_for: window, modal: true});
            dlg.connect('response', (_d, resp) => {
                const info = resp === Gtk.ResponseType.OK ? dlg.get_app_info() : null;
                if (info) {
                    settings.set_strv('exempt-apps', [info.get_id()]);
                    show();
                }
                dlg.destroy();
            });
            dlg.show();
        });
        appRow.add_suffix(pick);
        settings.bind('exempt-app-on', appRow, 'sensitive', Gio.SettingsBindFlags.GET);
        busy.add(appRow);


        const more = new Adw.PreferencesGroup({title: 'Reminders'});
        page.add(more);
        const warn = new Adw.SwitchRow({title: 'Show "Break in 10 s" before a break'});
        settings.bind('show-warning', warn, 'active', Gio.SettingsBindFlags.DEFAULT);
        more.add(warn);
        const snd = new Adw.SwitchRow({title: 'Soft sound when a break ends'});
        settings.bind('end-sound', snd, 'active', Gio.SettingsBindFlags.DEFAULT);
        more.add(snd);

        const today = new Adw.PreferencesGroup({title: 'Today'});
        page.add(today);
        const d = new Date();
        const p2 = n => String(n).padStart(2, '0');
        const key = `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
        const count = settings.get_string('stats-day') === key ? settings.get_int('stats-breaks') : 0;
        today.add(new Adw.ActionRow({title: 'Breaks taken', subtitle: String(count)}));

        page.title = 'Breaks';
        page.icon_name = 'preferences-system-time-symbolic';
        const usage = new Adw.PreferencesPage({title: 'Usage', icon_name: 'view-list-symbolic'});
        this._usagePage(window, usage, settings);

        window.add(page);
        window.add(usage);
        window._usagePage = usage; // for the headless tests
        window.connect('close-request', () =>
            Gtk.StyleContext.remove_provider_for_display(Gdk.Display.get_default(), css));
    }

    // Usage and limits: today's apps, the limits, and adding one. The extension applies the changes
    // (a lower limit at once, a higher one or removing it from tomorrow) and writes back usage-state.
    _usagePage(window, page, settings) {
        const head = new Adw.PreferencesGroup({
            title: 'Usage and limits',
            description: 'Time per app, counted while it is in focus. When the minutes of a limit are used up, ' +
                'the app is closed until midnight. A lower limit holds at once; a higher one, or removing it, ' +
                'from tomorrow.',
        });
        page.add(head);
        const on = new Adw.SwitchRow({title: 'Count time per app'});
        settings.bind('usage-on', on, 'active', Gio.SettingsBindFlags.DEFAULT);
        head.add(on);
        const minutes = new Adw.SpinRow({
            title: 'New limit, minutes a day',
            adjustment: new Gtk.Adjustment({lower: 1, upper: 1440, step_increment: 5, page_increment: 30, value: 30}),
        });
        head.add(minutes);
        const add = new Adw.ActionRow({title: 'Add a limit'});
        const pick = new Gtk.Button({label: 'Choose app...', valign: Gtk.Align.CENTER});
        pick.connect('clicked', () => {
            const dlg = new Gtk.AppChooserDialog({transient_for: window, modal: true});
            dlg.connect('response', (_d, resp) => {
                const info = resp === Gtk.ResponseType.OK ? dlg.get_app_info() : null;
                if (info?.get_id()) {
                    const id = info.get_id().replace(/\.desktop$/i, '');
                    settings.set_strv('usage-requests',
                        [...settings.get_strv('usage-requests'), `app:${id}=${minutes.get_value()}`]);
                }
                dlg.destroy();
            });
            dlg.show();
        });
        add.add_suffix(pick);
        head.add(add);
        for (const w of [minutes, add])
            settings.bind('usage-on', w, 'sensitive', Gio.SettingsBindFlags.GET);

        const limits = new Adw.PreferencesGroup({title: 'Limits'});
        const today = new Adw.PreferencesGroup({title: 'Today in apps'});
        page.add(limits);
        page.add(today);
        let rows = [];
        const names = appNames();
        const nameOf = key => names.get(key.slice(4)) ?? key.slice(4);
        const fill = () => {
            for (const [g, r] of rows)
                g.remove(r);
            rows = [];
            const put = (g, r) => {
                g.add(r);
                rows.push([g, r]);
            };
            let st = {};
            try {
                st = JSON.parse(settings.get_string('usage-state') || '{}');
            } catch (e) {
                logError(e);
            }
            const used = st.day === localDayKey(Date.now()) ? st.used ?? {} : {};
            const lim = st.limits ?? {}, pend = st.pending ?? {};
            const keys = [...new Set([...Object.keys(lim), ...Object.keys(pend)])].filter(k => k.startsWith('app:'));
            for (const k of keys.sort((a, b) => nameOf(a).localeCompare(nameOf(b)))) {
                const p = pend[k];
                let sub = `used today ${duration(used[k] ?? 0)}`;
                if (p)
                    sub += p.minutes === null ? '; from tomorrow: no limit' : `; from tomorrow: ${p.minutes} min`;
                const row = new Adw.ActionRow({
                    title: lim[k] !== undefined ? `${nameOf(k)}: ${lim[k]} min a day` : `${nameOf(k)}: no limit yet`,
                    subtitle: sub,
                });
                if (lim[k] !== undefined && !(p && p.minutes === null)) {
                    const rm = new Gtk.Button({label: 'Remove', valign: Gtk.Align.CENTER});
                    rm.connect('clicked', () => settings.set_strv('usage-requests',
                        [...settings.get_strv('usage-requests'), `${k}=`]));
                    row.add_suffix(rm);
                }
                put(limits, row);
            }
            if (!keys.length)
                put(limits, new Adw.ActionRow({title: 'No limits'}));
            const apps = Object.entries(used).filter(([k]) => k.startsWith('app:')).sort((a, b) => b[1] - a[1]);
            for (const [k, ms] of apps.slice(0, 10))
                put(today, new Adw.ActionRow({title: nameOf(k), subtitle: duration(ms)}));
            if (!apps.length)
                put(today, new Adw.ActionRow({title: 'Nothing counted yet'}));
        };
        fill();
        const id = settings.connect('changed::usage-state', fill);
        window.connect('close-request', () => settings.disconnect(id));
    }
}
