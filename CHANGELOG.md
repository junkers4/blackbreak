# Changelog

All notable changes are listed here. The format follows Keep a Changelog,
and versions follow Semantic Versioning.

## [Unreleased]

## [0.5.0] - 2026-12-02

Usage and limits, and a browser extension for websites.

- Usage and limits: time per app per day and a daily limit per app; at 5 and 1 minute left a notice, then the app is closed with a `TIME'S UP` screen until midnight. A lower limit holds at once, a higher one from tomorrow. Off by default (`Count time per app`).
  - Linux: `Settings → Usage` tab, `Today in apps` in the menu; headless tests with a real app.
  - Android: `Limits` section; the app is sent home and ended; never during a call. Not yet tried on a phone.
  - Windows: `Count time per app`, `Limits` and `Add a limit` in the tray menu; the app's windows are closed.
  - Websites: the BlackBreak browser extension for Chrome, Edge, Brave, Firefox and Firefox for Android: time per site, limits per site, page or the whole web, `TIME'S UP` before the site loads.
  - The rules in JS (`usage.js`, shared by GNOME and the browser), Java and C#, all pinned by `spec/usage.json`.

## [0.4.0] - 2026-11-11

Pixel-art look on every platform: Linux, Windows 10 and 11, Android 8 or newer.

- Windows: the same pixel look (animated rest scene, pixel warning, eye icon); written without a Windows test run.
- Android: the same pixel look (animated rest screen with an eye and a horizon, warning, app screen, eye icon), built by `android/build.sh`. No accessibility service: a foreground service and a window over other apps. New options: wait while music or video plays, buzz when a break ends, hide the warning, test break, breaks taken today.
- Linux: pixel-art look in the manner of Doom and Wolfenstein 3D: pixel-framed break screen with a progress bar, pixel-font warning, eye icon, pixel menu and settings.

## [0.3.0] - 2026-10-24

Android 8 or newer.

- An accessibility service covers the whole screen, bars included, for 30 seconds every 20 minutes and swallows touches and keys.
- A phone call always waits, and the dialer is never covered.
- Screen off for 5 minutes counts as rest.

## [0.2.0] - 2026-10-24

Windows 10 and 11.

- Tray app with the same break, warning, pause and call rules as Linux.
- The break runs on its own Windows desktop, so Win, Alt+Tab and the taskbar do nothing.
- A watchdog copy relaunches a killed app and always gets the desktop back after 35 seconds.
- Starts with Windows.

## [0.1.0] - 2026-10-23

First release, for Linux (GNOME 50, Wayland).

- Break: every 20 minutes the screen goes black for 30 seconds and input is blocked.
- Warning: a small notice shows 10 seconds before a break.
- Pause: one pause per day, for 30 minutes or 1, 2 or 3 hours.
- Idle: 5 minutes idle counts as rest and the interval starts again.
- Call exemption: optionally, a break waits (at most 3 hours) while the microphone or camera is in use.
- Fail-safe: the break screen removes itself after 35 seconds if anything goes wrong.
