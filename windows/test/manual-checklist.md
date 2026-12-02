# Manual checklist (Windows)

Fast runs: set `BLACKBREAK_DEBUG_FAST=1` before starting `BlackBreak.exe`
(20 s work, 0.5 s break). Real timings: no variable.

## Break screen
- [ ] The break covers every monitor and the taskbar; solid black.
- [ ] The primary monitor shows the pixel scene: an eye that looks around and blinks, three white pixel-font lines (the middle one with a gold second row), the seconds left, a 15-segment bar and a drifting horizon in a red frame; other monitors are plain black.
- [ ] The break ends after 30 s and the normal desktop is back.

## No input
- [ ] Win, Alt+Tab, Alt+F4, Ctrl+Esc do nothing during a break.
- [ ] Mouse clicks do nothing during a break.
- [ ] Win+L locks the PC (allowed); after unlocking, the break is still black or already over.
- [ ] Ctrl+Alt+Del, then Cancel: black again within a second.

## Kill and fail-safe
- [ ] Kill `BlackBreak.exe` in Task Manager during a break (from behind Ctrl+Alt+Del): it comes back within about 2 s, black for the rest of the 30 s only.
- [ ] Kill both `BlackBreak.exe` processes during a break: the normal desktop is back after 35 s at the latest.
- [ ] Kill it when no break is running: it comes back after about 2 s.

## Monitors and power
- [ ] Plug or unplug a monitor during a break: every monitor is black.
- [ ] Sleep during a break, then wake: no black screen on wake.
- [ ] Reboot or sign in again: a fresh 20 min interval begins.

## Warning
- [ ] `Break in 10 s` appears 10 s before the break, top center.
- [ ] It has no buttons; clicks pass through it.
- [ ] It shows over a fullscreen video.

## Tray menu
- [ ] Left and right click open the same menu.
- [ ] `Next break at HH:MM` shows the right time.
- [ ] The pause items, the call items and `Quit` are greyed during the warning and the break (pause also outside the work phase).
- [ ] `Pause 30 min` works; the menu shows `Paused until HH:MM`; `Cancel pause` starts a fresh 20 min interval.
- [ ] A second pause the same day is greyed, also after a restart.
- [ ] `Quit` removes the icon and does not come back (the watchdog quits too).
- [ ] After a sign-in the app starts by itself (Run key).

## Calls
- [ ] By default a break comes during a Teams/Meet call.
- [ ] With `Wait with the break while I'm in a call` on, the break waits during a call with the microphone or the camera, and comes after it.
- [ ] `Microphone in use` off: a call with only the microphone does not hold.

## Usage and limits
- [ ] `Count time per app` in the tray menu is off by default; turned on, `Today in apps` shows and grows.
- [ ] `Add a limit` lists the apps used today, longest first; Notepad → `15 min a day`; `Limits` shows `Notepad: 15 min a day, used …`.
- [ ] Notepad at its limit: `Notepad: 1 min left` at the top, then Notepad closes and `TIME'S UP` covers its monitor for 5 s; the other monitor and Alt+Tab still work.
- [ ] Opening Notepad again: closed again at once.
- [ ] A higher limit (`30 min a day`) shows `30 min from tomorrow`; clicking the limit: `no limit from tomorrow`.
- [ ] Explorer, Task Manager and Settings never appear under `Add a limit`.
- [ ] Notepad with unsaved text at the limit: its "Save?" question appears; it closes once answered or after the next close (3 s).
