# Requirements

Every requirement has an automated test on every platform it applies to. A dash means the
requirement does not apply there; "manual" means no automated test is possible and the item
is in that platform's `test/manual-checklist.md`.

How to run:

| suite | what | where it runs |
|---|---|---|
| **S** shared scenarios + traces | `spec/*.json` against each scheduler: the JS one (Linux) and the two assembler cores, x86-64 (Windows) and AArch64 (Android) | `make -C linux test`; `make -C core test` (the AArch64 core under qemu-aarch64); `dotnet test windows/Core.Tests` runs them again through the C# layer over the x86-64 core; all in CI |
| **C** assembler core units | `core/test/run_core.py`: menu rule, call rule, time zone, seconds text; on AArch64 also the Android controller (warning, break, phone call, VoIP, screen off) | `make -C core test`; CI `core-asm` |
| **LD** Linux detector | `make -C linux test-detector` (gjs) | locally; CI `gnome-pack` |
| **LH** Linux headless | `make -C linux test-headless`: two isolated GNOME Shell 50 sessions, two virtual monitors, synthetic keyboard and mouse, real PipeWire | locally (needs GNOME Shell 50) |
| **WU** Windows unit | `dotnet test windows/Core.Tests` (Menu, CallSettings, Copy, Store, BreakResume, CallUsage) | everywhere; CI |
| **WE** Windows end-to-end | `windows/test/e2e.ps1` on a real Windows session: synthetic keys and clicks, registry, screenshots | CI `windows` (windows-latest) |
| **AU** Android controller | the controller cases in **C** (they run against the AArch64 assembler; `:app:testDebugUnitTest` keeps only the text lines) | `make -C core test-aarch64`; CI |
| **U** shared usage cases | `spec/usage.json` against each port of the usage rules: the JS one (`usage.js`, Linux and the browser extension), the Java one (`Usage.java`, Android) and the C# one (`Usage.cs`, Windows) | `make -C linux test` (`linux/test/usage.test.mjs`); `android/test/usage-spec.sh`; `dotnet test windows/Core.Tests` (UsageSpecTests); all in CI |
| **B** browser extension | `make -C browser test` (texts, the same `usage.js`); `make -C browser test-e2e`: Chromium with the extension under Xvfb, a local server for the sites; `web-ext lint` of the Firefox build | locally; CI `browser` |
| **LL** Linux limits headless | session C of `make -C linux test-headless` (`test/headless/session-limits.sh`): a real GTK app with a desktop file, counted, warned, closed | locally (needs GNOME Shell) |
| **AI** Android instrumented | `./gradlew :app:connectedDebugAndroidTest` on a device | a connected phone (Pixel 9a, Android 17) |

## Timing

| REQ | requirement | Linux | Windows | Android |
|---|---|---|---|---|
| REQ-001 | Work interval is 20 minutes. | S basic cycle; LH "a break comes after the work interval" | S basic cycle; WE CALLS "nothing in use: the break comes" | S basic cycle; AI scheduledBreakComesAndGoes |
| REQ-002 | A warning `Break in 10 s` shows 10 s before a break; it takes no input. | S basic cycle; LH WARNING | S basic cycle; WE smoke "phase warning" | S basic cycle; AU warning shows notice |
| REQ-003 | A break lasts 30 s and covers every monitor / the whole display, bars included. | S basic cycle; LH "covers every monitor", "ends by itself"; LH pixels second monitor | S basic cycle; WE INPUT "ends by itself"; WE smoke | S basic cycle; AI breakCoversWholeDisplay, rotationDuringBreakStillCovers, scheduledBreakComesAndGoes |
| REQ-005 | Idle of 5 minutes or more restarts the interval. | S idle resets | S idle resets | S idle resets; AU screen off 5 min is rest / 4 min is not |
| REQ-006 | Fail-safe: the break screen is gone 35 s after it appeared, whatever else happens. | LH FAIL-SAFE (stuck scheduler) | WE INPUT "within 35 s", KILL "not past breakStart + 35 s", RESCUE | AI failsafeRemovesStuckBreak |
| REQ-007 | A restart or login begins a fresh interval. | S restart is fresh; LH START | S restart is fresh; WU BreakResume | S restart is fresh; AI serviceStartsFresh |
| REQ-015 | Clock jumps (suspend, backward step) count as rest. | S traces suspend/backward | S traces | S traces |
| REQ-020 | Screen off for 5 minutes or more counts as idle. | — | — | AU screen off 5 min is rest, 4 min is not |

## No way out

| REQ | requirement | Linux | Windows | Android |
|---|---|---|---|---|
| REQ-004 | Nothing the user presses or taps during a break reaches anything else. | LH BREAK keys + click | WE INPUT | AI tapsDoNotReachAppDuringBreak, volumeKeysDoNothingDuringBreak |
| REQ-021 | The app offers no way to stop a break, skip it or turn BlackBreak off. Only a reboot or the pre-set pause gets rid of breaks. | LH "no menu item turns BlackBreak off" | WU "no item stops a break or quits"; WE KILL (killed app and watchdog come back) | AI appScreenHasNoOffAndSwitchWorks |
| REQ-022 | During a break, shortcuts do nothing: Super/Win, Alt+Tab, Alt+F2, Alt+F4, Ctrl+Esc, Escape, Back, Home, Recents, volume. | LH Super, Alt+F2, Alt+Tab, Escape | WE INPUT Win, Alt+Tab, Alt+F4, Ctrl+Esc | AI navigationDoesNotEndBreak, volumeKeysDoNothingDuringBreak |
| REQ-023 | During a break, clicks and taps do nothing underneath. | LH "a click on the top bar does not open the menu" | WE INPUT clicks | AI tapsDoNotReachAppDuringBreak |
| REQ-016 | A killed app is relaunched; a relaunch never extends a break. | — (a GNOME extension cannot be killed apart from the shell) | WU BreakResume; WE KILL | — (a killed service takes its overlay with it) |
| REQ-018 | The app starts at login. | — (GNOME starts enabled extensions) | WE INPUT "Run key is set" | — (Android binds enabled accessibility services) |
| REQ-032 | No black screen and no notice over the lock screen. | LH LOCK | manual (the break desktop is never shown over the secure desktop) | — |

## Pause

| REQ | requirement | Linux | Windows | Android |
|---|---|---|---|---|
| REQ-008 | Pause for 30 min, 1, 2 or 3 h, only in the work phase. | S pause cases; LH PAUSE | S pause cases; WU Menu "warning and break: nothing can be changed" | S pause cases; AI pauseAndCancelFromScreen |
| REQ-009 | One pause per calendar day; it survives a restart. | S one per day; LH "still no second pause after the extension restarts" | S one per day; WU "after the day's pause, pause stays off"; WU Store round trip | S one per day; AI pauseAndCancelFromScreen (after a service restart) |
| REQ-010 | Cancelling a pause starts a fresh interval and still uses the day. | S cancel; LH "Cancel pause starts a fresh interval" | S cancel; WU Menu paused | S cancel; AU cancel only while paused; AI pauseAndCancelFromScreen |

## Calls and settings

| REQ | requirement | Linux | Windows | Android |
|---|---|---|---|---|
| REQ-026 | Defaults: everything off: call exemption, microphone, camera, fullscreen window, chosen app (Android: one switch, off). | LH DEFAULTS | WU "defaults" | AI appScreenHasNoOffAndSwitchWorks |
| REQ-011 | With the exemption off, a call never holds a break. | S call cases; LD; LH CALLS | S; WU; WE CALLS | S; AU VoIP mode ignored when exemption off; AI voipCallIgnoredWhenSwitchOff |
| REQ-027 | Exemption on: microphone use holds the break when "Microphone in use" is on, not when it is off. | LD matrix; LH CALLS; LH MIC (real PipeWire recording) | WU CallSettings; WE CALLS (registry) | AU VoIP mode holds when on and seen before due; AI voipCallHoldsBreakWhenSwitchOn (real communication mode + voice stream) |
| REQ-028 | Exemption on: camera use holds the break when "Camera in use" is on, not when it is off. | LD matrix + camera scan of a fake /proc; LH CALLS | WU CallSettings; WE CALLS (registry) | — (no camera rule on Android) |
| REQ-012 | A break waits for a call at most 3 h; when the call ends the warning starts. | S call cap; LH "the break comes once the call ends" | S call cap | S call cap; AI voipCallHoldsBreakWhenSwitchOn (comes after the call) |
| REQ-013 | A phone call always holds a due break (Android). | — | — | S phone call uncapped; AU phone call holds without exemption |
| REQ-019 | The dialer is never covered: a phone call removes the break screen for the rest of that break. | — | — | AU ringing during break hides overlay (a real phone call is not placed by the tests) |
| REQ-014 | Settings and pause cannot be changed in the warning or the break; a change counts from the next work interval. | LD snapshot; LH warning/break "settings are disabled" | WU Menu locked | AU call switch only in work and not while held; AI switch enabled in work |
| REQ-017 | During the warning and the break every menu item is disabled. | LH "pause items are disabled", "settings are disabled" | WU Menu locked | — (the app screen is covered) |

## Look

| REQ | requirement | Linux | Windows | Android |
|---|---|---|---|---|
| REQ-030 | The break is a pixel-art Wolfenstein-style screen on warm black (#0D0C0B): a red pixel frame with three pixel-font lines, the middle one ending in a gold second row, the seconds left and a 15-segment progress bar; English, or Slovak when the system is Slovak. | LH "three lines", "the seconds left are shown"; LH pixels | WU Copy; WE SCREEN pixels | AU Copy; AI breakCoversWholeDisplay (texts) |

## Usage and limits

Design: `docs/superpowers/specs/2026-12-01-usage-limits-design.md`. **U** runs the shared cases against all
three ports. Entries in *italics* are planned tests, not written yet (Android needs the phone).
WU here also means `LimitsMenuTests`; WE means the LIMITS section of `windows/test/e2e.ps1`.

| REQ | requirement | Linux | Windows | Android | B (browser) |
|---|---|---|---|---|---|
| REQ-040 | Time is counted per app while it is in focus (Linux: focused window's app, Windows: foreground exe, Android: foreground package); app ids ignore case; the first update after a start adds nothing. | U "the focused app is counted"; LL COUNTING | U; WE LIMITS "Notepad in front … is closed" | U; *AI usageCountsForegroundApp* | — |
| REQ-041 | Time is not counted while idle for 60 s or more (Android: screen off), across a gap over 5 s (suspend), or while a break or block screen covers the screen. | U "a minute of idle", "a gap over 5 s", "nothing is counted while a break covers" | U | U | U; B "a tab in the background is not counted" |
| REQ-042 | Web time is counted per site (host without `www.`, every host on its own) and as a web total, from the active tab of the focused window; only http and https. | — | — | — | U "sites: host without www"; B COUNTING |
| REQ-043 | Limit targets: `app:<id>`, `site:<host>` (and its subdomains, not other names ending the same), `page:<host>/<path>` (that path and below, on a segment boundary), `web` (every site). | U "a site limit covers its subdomains…"; U covers | U | U | U; B texts; B BLOCK "a subdomain…", PAGE LIMIT |
| REQ-044 | A daily limit is 1 to 1440 minutes (no weekly limit). At 5 min and 1 min left a notice without input says `<name>: N min left`; a limit under 5 min gives only the 1 min notice. | U "notices at 5 and 1 minute left", "a limit under 5 minutes"; LL NOTICE | U | U; *AI limitNoticeShows* | U; B NOTICE |
| REQ-045 | A used-up limit closes its app (Linux and Windows: its windows are closed; Android: home screen, then its process is ended; browser: its tabs turn into the block page, also before a page loads) and shows the pixel `TIME'S UP` screen (5 s for an app); opening it again closes it again until midnight; no button gives more time; a blocked target counts no more time; the strictest covering limit names the screen; nothing is closed during a break. | U "notices … then the block", "the strictest of several limits", "a check before a page loads"; LL CLOSE | U; WE LIMITS "closed", "TIME'S UP covers the monitor", "its process ends", "opened again" | U; *AI limitClosesApp* | U; B BLOCK |
| REQ-046 | Decided in advance: a new or lower limit holds at once (blocking at once if today's use is over it); a higher limit or removing one holds from the next day; wrong targets and minutes are refused. | U "lower holds now…", "a new limit over today's use", "wrong targets"; LL LIMITS | U; WU LimitsMenu "limits show today and tomorrow" | U; *AU limits* | U; B LIMITS |
| REQ-047 | The day starts at local midnight at zero; the last 30 days are kept; a restart keeps today's use, limits and pending changes and applies what is due. | U "a new day starts at zero", "a restart keeps…", "a restart on a later day…"; LL RESTART | U; WU "usage is saved and loaded"; WE "today's use is saved" | U; *AI usageSurvivesServiceRestart* | U; B SAVED |
| REQ-048 | The user can always leave: closing a used-up app takes no grab and covers nothing else for longer than 5 s; a site's block page replaces only that tab. | LL CLOSE "there is no grab" | manual (the screen takes no focus) | manual (a tap takes the screen away) | B "another site loads" |
| REQ-049 | Never closed and never offered as a target: system settings, the shell or home screen, BlackBreak itself; on Windows also Task Manager, the lock and sign-in screens and UAC; on Android also the dialer and the call services. On Android nothing is closed during a call. | U "what the platform never blocks"; LL LIMITS | WU "the shell never gets a limit"; WE "the shell (explorer) has no limit" | U; manual (dialer, call) | — |
| REQ-050 | Counting is off by default (one switch); no limits by default; with counting off nothing is counted or closed; nothing leaves the device. | LL DEFAULTS, OFF | WU "counting is off by default" | manual | B DEFAULTS, OFF |
| REQ-051 | The settings show the limits (with today's use and what holds from tomorrow) and today's apps or sites, longest first, in the pixel look. | LL SETTINGS PAGE (screenshot `usage-prefs-linux.png`) | WU LimitsMenu (the tray menu's texts) | manual | B (screenshot `browser-options.png`) |
| REQ-052 | Android: websites without a browser extension. An optional accessibility service (off until turned on in Settings, Accessibility) reads only the address bar of the browser in front (Vanadium, Chrome, Firefox, Tor Browser, Brave, Edge, Samsung, DuckDuckGo...) and which app is in front; time is counted per site and as a web total; a search being typed is not an address; limits on `site:`, `page:` and `web` are set in the app (today's sites, or typed in), minutes 5 to 180. | — | — | **BS** (`fromBar`); manual (Pixel, Vanadium) | — |
| REQ-053 | Android: a used-up site is left as soon as its address shows (before the page has loaded): the browser goes back one page (only that tab, the browser stays open) and `TIME'S UP` shows for 5 s; if going back lands on used-up pages four times within 10 s, the home screen. Nothing during a break. | — | — | manual (Pixel, Vanadium) | — |
| REQ-054 | Android: when a permission screen is refused as a "Restricted setting" (an app installed from a file), the app screen says how to allow it (App info, menu, Allow restricted settings) and opens App info. | — | — | manual | — |

Requirements without an automated test on a platform where they apply: REQ-032 on Windows (manual).
**BS** = `BarSpec` in `android/test/usage-spec.sh`.
REQ-040 to REQ-051: Linux by **U** and **LL**; the browser by **U** and **B**; Windows by **U**, **WU** and
**WE**; Android by **U** (the Java port) and the manual checklist until the instrumented tests are written.
