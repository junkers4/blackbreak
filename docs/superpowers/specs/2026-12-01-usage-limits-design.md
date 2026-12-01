# BlackBreak: usage and limits (design)

Date: 2026-12-01
Status: draft. The owner asked for it; the open points at the end need the owner's answer.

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
- **The pause** (once a day, for the breaks) does not pause limits. *(Designer's call; see open points.)*

## The block screen

The same pixel look as the break (red frame, 5x7 font, warm black, gold and white), English or Slovak:

    TIME'S UP              /  ČAS VYPRŠAL
    YouTube: 30 min today  /  YouTube: dnes 30 min
    Back tomorrow.         /  Zajtra znova.

It never takes the whole device hostage: the user can always go somewhere else, only not into the blocked
target.

- **Android:** while a blocked app is in the foreground, a `TYPE_APPLICATION_OVERLAY` window (the break's
  permission, no new one) covers the screen with the block screen. A tap or Back sends the user to the home screen
  and the overlay goes; opening the app again shows it again. Never covered, never offered as a target: the
  dialer and a phone call, the lock screen, system Settings, the launcher, BlackBreak itself.
- **Linux (GNOME):** when a blocked app gets focus, its windows are minimised and the block screen is shown in
  the middle of that monitor for 5 s (no grab: other windows stay usable). Never a target: GNOME Shell,
  Settings, the lock screen, BlackBreak.
- **Windows:** the same as Linux: the foreground window of a blocked exe is minimised, the block screen shows
  for 5 s on that monitor. Never a target: Explorer's shell, Task Manager, the lock screen, BlackBreak.
- **Websites:** the browser extension (below) replaces the tab with its own block page before the site loads,
  and swaps a tab that runs out while open. Other tabs keep working.

## Websites: the BlackBreak browser extension

An app cannot see which page a browser shows without reading the screen or an accessibility service, both
ruled out. So websites are counted and blocked by a small WebExtension (Manifest V3) for Firefox and the
Chromium browsers (Chrome, Edge, Brave), and for Firefox on Android, which runs extensions.

- A content script sends a heartbeat every second while its page is visible and its window has focus
  (`document.visibilityState`, `document.hasFocus()`); the service worker feeds it to the same `usage.js`
  (`url` instead of `app`) and saves the state in `storage.local`. Idle comes from `chrome.idle` (60 s).
- `webNavigation.onBeforeNavigate` sends a blocked address to `blocked.html` before it loads; a heartbeat that
  answers "blocked" does the same for a tab that runs out while open.
- Web limits are set on the extension's options page, in the pixel look, with the same rules (lower now, higher
  tomorrow).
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

- Linux: `Settings` gets a `Usage` page: today per app and site, longest first, the 7-day total, and the limits
  (add: target and minutes; remove). The top bar menu shows `Today: 2 h 10 min on screen`.
- Windows: a `Usage…` item in the tray menu opens a small pixel window with the same list and limits.
- Android: a `Usage` section on the app screen: today per app, and the limits, the app picker of `Apps.java`.
- Browser: the extension's popup shows today per site; its options page holds the web limits.
- Off by default: a `Count time per app` switch turns counting on (Android also needs Usage access, which the
  apps a break never covers already ask for). No limits by default.

## Requirements and tests

`docs/requirements.md`, section "Usage and limits" (REQ-040 to REQ-051). The counting and limit rules are pure
logic in `linux/blackbreak@junkers4.github.io/usage.js`, pinned by `spec/usage.json` (format in `spec/README.md`)
and `linux/test/usage.test.mjs` (`make -C linux test`). The glue (focus tracking, minimising, the overlay, the
extension) gets headless and instrumented tests as the scheduler glue has, plus the manual checklists.

## Order of work

1. Core rules and shared cases (`usage.js`, `spec/usage.json`): done.
2. Linux: counting the focused app, the `Usage` settings page, notices, minimise and block screen; headless tests.
3. The browser extension (Firefox first, then Chromium), sharing `usage.js`.
4. Android: counting from the usage events, the `Usage` section, the block overlay.
5. Windows.

## Open points for the owner

1. Counting off by default with one switch, or on from the start?
2. Should the day's pause also pause the limits? (Proposed: no.)
3. Block on Linux and Windows: minimise and a 5 s screen (proposed), or close the window, or cover it until the
   user switches away?
4. Is a weekly cap needed, or different limits on weekdays and weekends? (Not in this draft.)
5. Should the browser extension get native messaging now, so the desktop app shows web time too and notices a
   browser without it?
