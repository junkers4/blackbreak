// A plain GTK window with a desktop file, so GNOME Shell sees it as the app org.blackbreak.Probe.
import Gtk from 'gi://Gtk?version=4.0';

const app = new Gtk.Application({application_id: 'org.blackbreak.Probe'});
app.connect('activate', () => {
    const w = new Gtk.ApplicationWindow({application: app, title: 'Probe', default_width: 480, default_height: 320});
    w.present();
});
app.run([]);
