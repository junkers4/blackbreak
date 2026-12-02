# BlackBreak: usage and limits (design)

Date: 2026-12-01
Status: approved by the owner 2026-12-02 (close the app, on the phone too; a daily limit only; the rest
as proposed). Linux and the browser extension built and tested; Windows built, its rules and menu tested
here, its end-to-end run in CI; Android written and compiled, not yet run on the phone.

## Intent

The owner wants to see how long each app and each website is in use per day, then cap the ones that eat the
day. Once a cap is used up, the app or the site is covered by a pixel screen in the style of the break, the way
the break covers the screen. As with the break, everything is decided in advance, never in the moment: when the
cap is used up, no button gives "5 more minutes".

## What is counted

- **App:** the app in focus. Linux: the focused window's app (`Shell.WindowTracker`, the desktop id without
  `.desktop`, e.g. `firefox`, `org.gnome.nautilus`). Windows: the exe of the foreground window (`firefox.exe` →
  `firefox`). Android: the package in the foreground (the usage events `Apps.java` already reads).
- **Site:** the host of the active tab in the focused browser window, without `www.` (`youtube.com`,
  `m.youtube.com`). Only `http` and `https`; `about:`, `chrome:`, `file:` are not web time.
- **Web:** all sites together.
- **Page:** only when a limit asks for it: a host plus a path prefix on a segment boundary
  (`youtube.com/shorts` covers `/shorts` and `/shorts/abc`, not `/shortsfeed`).

Time counts in steps of one update (1 s on every platform) and only while the user is there:
- idle for 60 s or more: not counted (the break's own idle rule stays 5 min);
- a gap over 5 s between two updates (suspend, a stalled shell): not counted;
- while a break or a block screen covers the screen: not counted;
- the first update after a start: not counted, so a restart never adds time.

The day starts at local midnight at zero. Today is kept per app, site, page and web; the last 30 days are kept
for the stats. Everything stays on the device: no network, no account, no sync.

## Limits

A limit is a target and minutes per day (1 to 1440):

| target | written as | covers |
|---|---|---|
| app | `app:steam` | that app |
| site | `site:youtube.com` | the host and every subdomain (`m.youtube.com`), not `notyoutube.com` |
| page | `page:youtube.com/shorts` | the host and its subdomains, that path and below |
| web | `web` | every site |

- **Notices:** at 5 min left and at 1 min left a small notice like `Break in 10 s` says `YouTube: 1 min left`.
  No buttons, no input. A limit under 5 min gives only the 1 min notice.
- **Used up:** the target is blocked until midnight. A blocked target runs up no more time. When several limits
  cover what is on screen (`web` and `site:youtube.com`), the one with fewer minutes names the screen.
- **Decided in advance:** a new limit, or a lower one, holds at once, also when today's use is already over it
  (then it blocks at once). A higher limit, or removing one, holds from the next day. The app screen shows
  `From tomorrow: 60 min` next to such a limit.
- **The pause** (once a day, for the breaks) does not pause limits.
- **Only a daily limit** (owner's decision): no weekly cap, no weekday or weekend limits.

## The block screen

The same pixel look as the break (red frame, 5x7 font, warm black, gold and white), English or Slovak:

    TIME'S UP              /  ČAS VYPRŠAL
    YouTube: 30 min today  /  YouTube: dnes 30 min
    Back tomorrow.         /  Zajtra znova.

**The app is closed (owner's decision).** It never takes the whole device hostage: the user can always go
somewhere else, only not into the blocked target. Opening it again closes it again.

- **Linux (GNOME, done):** when a blocked app is in focus, every window of it is asked to close
  (`Meta.Window.delete`, as the window's close button) and the block screen shows on that monitor for 5 s,
  without a grab: other windows, Alt+Tab and the keyboard keep working. An app that is still in focus 3 s later
  (a "save changes?" dialog) is closed again. Never a target: GNOME Settings, the Extensions app, the shell.
  Code: `limits.js` (counting and closing), `block.js` (the screen), `usage.js` (the rules).
- **Android (written, not yet run on the phone):** the service sends the user to the home screen, the block
  screen (`BlockOverlay`, a `TYPE_APPLICATION_OVERLAY` window, the break's permission) shows for 5 s or until a
  tap, and 1.5 s later the app's process is ended (`killBackgroundProcesses`, a normal permission). Nothing is
  closed during a phone or VoIP call; the block waits until the call ends. Never a target: the default dialer,
  the phone and call services, Settings, System UI, the permission screens, the home screen apps, BlackBreak.
  Code: `Limits.java`, `BlockOverlay.java`, `Usage.java` (the rules), `Json.java` (the saved state).
- **Windows (done, end-to-end in CI):** the exe of the foreground window is counted (`steam.exe` → `steam`,
  named by its file description); every visible window of a used-up app gets `WM_CLOSE` and `BlockScreen`
  shows on that monitor for 5 s, topmost, without taking focus. Never during a break. Never a target:
  Explorer, Task Manager, the lock and sign-in screens, UAC, Settings, the search and start hosts, BlackBreak
  (`LimitsMenu.Never`). Code: `App/Foreground.cs`, `App/BlockScreen.cs`, `Core/Usage.cs`, `Core/LimitsMenu.cs`.
- **Websites:** the browser extension (below) replaces the tab with its own block page before the site loads,
  and swaps a tab that runs out while open. Other tabs keep working.

## Websites: the BlackBreak browser extension

An app cannot see which page a browser shows without reading the screen or an accessibility service, both
ruled out. So websites are counted and blocked by a small WebExtension (Manifest V3) for Firefox and the
Chromium browsers (Chrome, Edge, Brave), and for Firefox on Android, which runs extensions.

- A content script sends a heartbeat every second while its page is visible and its window has focus
  (`document.visibilityState`, `document.hasFocus()`); the service worker feeds it to the same `usage.js`
  (`url` instead of `app`) and saves the state in `storage.local`. Idle comes from `chrome.idle` (60 s).
- `webNavigation.onBeforeNavigate` sends a blocked address to `blocked.html` before it loads (`blockedAt`:
  nothing counted, the day rolled first); when a heartbeat runs a site out, the background switches that tab
  to `blocked.html` (a web page may not open an extension page itself).
- The notices are drawn in the GNOME extension's pixel font: the build makes a plain-script copy (`font.js`)
  that loads with the content script, so no extension file is exposed to web pages.
- One source, two manifests: `build/` for Chromium (a service worker), `build-firefox/` for Firefox (an event
  page from `scripts`, its add-on id, "collects no data"). `web-ext lint` passes clean.
- Web limits are set on the extension's options page (also the toolbar popup), in the pixel look: a switch
  `Count time on websites` (off by default), `youtube.com`, `youtube.com/shorts` or `web` with the minutes,
  the limits with `Remove`, and today's sites with the web total.
- The same `usage.js` file runs in the GNOME extension and in the browser extension; Windows (C#) and Android
  (Java) port it and run `spec/usage.json`, as the scheduler ports run `spec/scenarios.json`.

Limits of this approach, accepted:
- Chrome on Android runs no extensions. There, the browser itself can be limited as an app (`app:com.android.chrome`),
  or Firefox with the add-on is used. Reading the address bar through an accessibility service and a local VPN
  that watches DNS were considered and dropped: the first is what the Android port moved away from, the second
  sees no time and no paths and replaces any real VPN.
- An extension can be removed in the browser's settings. On Linux and Windows a later step can let the app see
  the extension through native messaging, and count a browser without it against `web` as a whole.

## Where it is set and seen

- Linux: `Settings` has a `Usage` tab: `Count time per app`, minutes for a new limit and `Choose app...`, the
  limits (with today's use and what holds from tomorrow, `Remove`) and today's apps, longest first. The top bar
  menu shows `Today in apps: 2 h 10 min`. The settings window sends changes as `usage-requests`; the extension
  applies them with the rules and writes `usage-state` back.
- Windows: the tray menu: `Count time per app`, `Today in apps: …`, `Limits` (a click removes one from
  tomorrow) and `Add a limit` (the apps used today, longest first, each with 15 min to 3 hours a day).
- Android: a `Limits` section on the app screen: `Count time per app`, today's top five apps, the limits (a tap
  removes one from tomorrow), `Add a limit` (an app, then 15 min, 30 min, 1, 2 or 3 hours a day).
- Browser: the extension's popup shows today per site; its options page holds the web limits.
- Off by default: a `Count time per app` switch turns counting on (Android also needs Usage access, which the
  apps a break never covers already ask for). No limits by default.

## Requirements and tests

`docs/requirements.md`, section "Usage and limits" (REQ-040 to REQ-051). The counting and limit rules are pure
logic in `linux/blackbreak@junkers4.github.io/usage.js`, pinned by `spec/usage.json` (format in `spec/README.md`)
and `linux/test/usage.test.mjs` (`make -C linux test`). The glue (focus tracking, closing, the overlay, the
extension) gets headless and instrumented tests as the scheduler glue has, plus the manual checklists.

## Order of work

1. Core rules and shared cases (`usage.js`, `spec/usage.json`): done.
2. Linux: done, headless tests in `linux/test/headless/session-limits.sh`.
3. Android: `Usage.java` (runs `spec/usage.json` in `android/test/usage-spec.sh`), counting, the `Limits`
   section, closing: written and compiled; still to run on the Pixel (manual checklist, then instrumented tests).
4. The browser extension: done for Chromium (end-to-end in Chromium under Xvfb) and Firefox (built and linted;
   still to try in Firefox and Firefox for Android by hand).
5. Windows: done; `Usage.cs` runs `spec/usage.json` in `dotnet test`; the LIMITS section of `e2e.ps1` runs
   in CI on Windows.
6. Later: native messaging, so the desktop apps show web time too and notice a browser without the extension.

## Decisions (owner, 2026-12-02)

1. Counting is off by default, one switch turns it on. *(proposed, accepted)*
2. The day's pause does not pause the limits. *(proposed, accepted)*
3. A used-up app is closed, on Linux, Windows and the phone.
4. Only a daily limit.
5. Native messaging between the browser extension and the desktop app comes later.
