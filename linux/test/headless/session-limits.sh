# Session C: usage and limits with a real app window (REQ-040, REQ-044 to REQ-050).
. "$(dirname "$0")/lib.sh"
export GSETTINGS_SCHEMA_DIR=$XDG_DATA_HOME/gnome-shell/extensions/$UUID/schemas
S=org.gnome.shell.extensions.blackbreak
L="$X._limits"
U="$L._usage"
K="'app:org.blackbreak.probe'"
probe_open() { ev "Main.overview.hide()" >/dev/null; ev "imports.gi.Shell.AppSystem.get_default().lookup_app('org.blackbreak.Probe.desktop').activate()" >/dev/null; }
probe_up="(() => { const a = imports.gi.Shell.AppSystem.get_default().lookup_app('org.blackbreak.Probe.desktop'); return a.get_n_windows() > 0; })()"
probe_focused="imports.gi.Shell.WindowTracker.get_default().focus_app?.get_id() === 'org.blackbreak.Probe.desktop'"

check_wait 'the extension is active' 15 "Main.extensionManager.lookup('$UUID').state === 1"

# the day's pause keeps the fast breaks away; it does not pause the limits
ev "$X._scheduler.pause(10800000, Date.now())" >/dev/null

echo 'DEFAULTS (REQ-050)'
check 'counting is off' "$X._settings.get_boolean('usage-on') === false"
check 'no limits' "Object.keys($U.limits).length === 0"
probe_open
check_wait 'the probe app opens and has focus' 15 "$probe_focused"
sleep 2
check 'with counting off nothing is counted' "$U.used($K) === 0"

echo 'COUNTING (REQ-040)'
gsettings set $S usage-on true
sleep 3
check 'the app in focus is counted' "$U.used($K) >= 1500 && $U.used($K) <= 3500"
check 'the menu shows the time in apps' "($X._indicator.refresh(), $X._indicator._today.visible)"

echo 'LIMITS (REQ-046, REQ-049)'
gsettings set $S usage-requests "['app:org.blackbreak.Probe=2', 'app:org.gnome.Settings=5']"
check_wait 'a new limit holds at once' 3 "$U.limits[$K] === 2"
check 'the system settings get no limit' "$U.limits['app:org.gnome.settings'] === undefined"
check 'the requests are used up' "$X._settings.get_strv('usage-requests').length === 0"
check 'the state is saved for the settings page' "JSON.parse($X._settings.get_string('usage-state')).limits['app:org.blackbreak.probe'] === 2"
gsettings set $S usage-requests "['app:org.blackbreak.Probe=5']"
check_wait 'a higher limit waits for tomorrow' 3 "$U.limits[$K] === 2 && $U.pending[$K].minutes === 5"
check 'the probe is still open' "$probe_up"

echo 'NOTICE (REQ-044)'
ev "($U._used[$K] = 59000, true)" >/dev/null
check_wait 'at 1 min left a notice says so' 3 "$L._notice._label?.text === 'Probe: 1 min left'"
check 'the notice takes no input' "$L._notice._bin.reactive === false"
check_wait 'the notice goes after a few seconds' 9 "$L._notice._bin === null"

echo 'CLOSE (REQ-045, REQ-048)'
ev "($U._used[$K] = 119900, true)" >/dev/null
check_wait 'the used-up app is closed' 6 "!$probe_up"
check 'the screen says why' "$L._block._drawn.title === \"TIME'S UP\" && $L._block._drawn.lines[0] === 'Probe: 2 min today'"
check 'there is no grab: other windows still take input' "$L._block.visible && Main.modalCount === 0"
screenshot /tmp/bbt/limit-linux.png
ev "(globalThis._bbUsed = $U.used($K), true)" >/dev/null; sleep 1
check 'a closed app runs up no more time' "$U.used($K) === globalThis._bbUsed && $U.used($K) >= 120000"
check_wait 'the screen goes after 5 s' 7 "!$L._block.visible"
probe_open
check_wait 'opened again, it is closed again' 10 "$L._block.visible"
check_wait 'and stays closed' 5 "!$probe_up"

echo 'RESTART (REQ-047)'
ev "Main.extensionManager.disableExtension('$UUID')" >/dev/null; sleep 0.5
ev "Main.extensionManager.enableExtension('$UUID')" >/dev/null; sleep 0.5
check 'today and the limits survive a restart' "$U.used($K) >= 120000 && $U.limits[$K] === 2 && $U.pending[$K].minutes === 5"

echo 'SETTINGS PAGE (REQ-051)'
ext=$XDG_DATA_HOME/gnome-shell/extensions/$UUID
WAYLAND_DISPLAY=wayland-0 gjs -m "$(dirname "$0")/prefs-probe.js" "$ext" usage > "$XDG_RUNTIME_DIR/prefs.log" 2>&1 & PREFS=$!
check_wait 'the Usage page of the settings opens' 15 "global.get_window_actors().some(a => a.meta_window.get_title() === 'BlackBreak')"
sleep 2
screenshot /tmp/bbt/usage-prefs-linux.png
check 'the settings process runs without errors' "$(kill -0 $PREFS 2>/dev/null && ! grep -q 'JS ERROR\|Error' "$XDG_RUNTIME_DIR/prefs.log" && echo true || echo false)"
kill $PREFS 2>/dev/null
cat "$XDG_RUNTIME_DIR/prefs.log" | grep -i error | head -5

echo 'OFF'
gsettings set $S usage-on false
sleep 4
probe_open
check_wait 'with counting off the app opens' 10 "$probe_up"
sleep 4
check 'and stays open' "$probe_up"

echo "session-limits: $FAILED failed"
exit $FAILED
