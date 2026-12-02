// Opens the extension's settings window outside the Extensions app (which a headless session lacks a
// way to drive): prefs.js with ExtensionPreferences replaced by a small stand-in, then the given page.
// gjs -m prefs-probe.js <extension dir> <page: breaks|usage>
import Adw from 'gi://Adw?version=1';
import Gio from 'gi://Gio';
import GLib from 'gi://GLib';
import System from 'system';

const [dir, which] = ARGV;
const src = GLib.file_get_contents(`${dir}/prefs.js`)[1];
const text = new TextDecoder().decode(src).replace(
    /^import \{ExtensionPreferences\} from .*$/m,
    `import Gio from 'gi://Gio';
     const ExtensionPreferences = class {
         getSettings() {
             const s = Gio.SettingsSchemaSource.new_from_directory('${dir}/schemas', Gio.SettingsSchemaSource.get_default(), false);
             return new Gio.Settings({settings_schema: s.lookup('org.gnome.shell.extensions.blackbreak', false)});
         }
     };`.replace(/^import Gio .*$/m, ''));
const probe = `${dir}/prefs-probe-copy.js`;
GLib.file_set_contents(probe, text);
const {default: Prefs} = await import(`file://${probe}`);
GLib.unlink(probe);

const app = new Adw.Application({application_id: 'org.blackbreak.PrefsProbe'});
app.connect('activate', () => {
    const win = new Adw.PreferencesWindow({application: app, default_width: 720, default_height: 700, title: 'BlackBreak'});
    new Prefs().fillPreferencesWindow(win);
    if (which === 'usage')
        win.set_visible_page(win._usagePage);
    win.present();
});
app.run([]);
System.exit(0);
