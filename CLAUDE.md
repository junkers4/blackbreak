# BlackBreak: notes for Claude

- The break is 30 s, every 20 min of work (the 20-20-20 idea, but a 30 s break).
- Visual style, whole app: old-school pixel art in the manner of Doom and
  Wolfenstein 3D (red pixel frame, segmented progress bar, pixel eye icon,
  gold and white 5x7 pixel font, no smoothing, no rounded corners).
  Palette: bg #0D0C0B, frame red #B01818, menu blue #5C5CFC on #04042C, gold #FCC030, white #F4F0E0, green #30C030.
  Linux is the reference: `linux/blackbreak@junkers4.github.io/pixel.js`.
- Order of work: Linux first (tested), the phone (Android, Pixel connected) and Windows afterwards.
- Linux checks: `make -C linux test-all`; the headless run leaves a screenshot in `/tmp/bbt/break-linux.png`. Always look at it after a visual change.
- Slovak texts need accents in the pixel font (see `SK` in pixel.js).
- Android: `android/build.sh debug` builds the APK without Gradle: the service, scheduler glue and
  text are smali (`app/src/main/smali`), the pixel screens (`BreakOverlay`, `NoticeOverlay`,
  `MainActivity`, `Pixel`) are Java in `app/src/main/java`, dexed as `classes2.dex`; `android/stubs`
  are compile-only stand-ins for the smali classes. The old Kotlin sources are not built any more.
- Android options (all off unless noted): wait during a call, wait while music/video plays, show
  "Break in 10 s" (on), short buzz at the end, Test break, breaks taken today, apps a break never
  covers (Waze, Maps...: `Apps.java`, Usage access; a chosen app on screen counts as a phone call).
  They live in `Options.java`; the smali service asks `Options` in `tick`. `Keep.java` saves the
  scheduler state so a service restart keeps the interval (5 min gap = rest, as the core says).
  Debug runs: `setprop debug.blackbreak.work 10` = a break after 10 s of work, 30 s break.
- smali: `const/16` and `const-wide/16` hold -32768..32767 only; 35000 needs `const-wide/32`
  (a wrong one made the fail-safe hide every break after 1 ms).
- Android breaks need no accessibility service: `BreakService` is a foreground service (quiet min-importance
  notification, `Notifier.java`) and the break is a `TYPE_APPLICATION_OVERLAY` window, so the one
  permission is "show over other apps". `BootReceiver` restarts it after boot and updates.
  The rest screen (BreakOverlay) has an eye that looks around and blinks, stars and a drifting horizon.
- Usage and limits (time per app/site/page, daily limits, `TIME'S UP` block screen): design in
  `docs/superpowers/specs/2026-12-01-usage-limits-design.md`, REQ-040..051. The rules are
  `linux/blackbreak@junkers4.github.io/usage.js` (pure JS, shared with the browser extension),
  pinned by `spec/usage.json`; ports must run that file (Java: `android/test/usage-spec.sh`). A lower limit holds
  now, a higher one tomorrow; a used-up app is closed (owner's decision), daily limits only.
  Linux glue: `limits.js` + `block.js`; settings send `usage-requests`, the shell writes `usage-state`.
  Headless session C (`BB_ONLY=limits` runs only it) leaves `/tmp/bbt/limit-linux.png` and `usage-prefs-linux.png`.
  Android glue: `Limits.java` (called from `Options.mode` each tick), `BlockOverlay.java`, `Json.java`.
  Windows: `Core/Usage.cs` + `Core/LimitsMenu.cs` (tested by `dotnet test`, after `make -C core windows`),
  glue `App/Foreground.cs`, `App/BlockScreen.cs`, the tray menu; LIMITS section in `windows/test/e2e.ps1`.
- Browser extension: `browser/src` (MV3); `make -C browser build` copies in `usage.js` and the pixel font
  (`font.js` is its plain-script copy for the page notices) and writes `build/` (Chromium) and
  `build-firefox/`. `make -C browser test-e2e` runs Chromium with it under Xvfb; youtube.com cannot be faked
  there (HTTPS-only list), the test uses `*.example` hosts. Playwright pages are windows with focus emulated:
  hidden-tab checks need a real second tab and `Emulation.setFocusEmulationEnabled` off.
- Android websites: `WebWatch.java`, an optional accessibility service (res/xml/webwatch.xml) that reads the browser's
  address bar by view id (`url_bar` for Chromium/Vanadium, `mozac_browser_toolbar_url_view` for Firefox/Tor...) and the
  app in front; `Usage.fromBar` turns the bar text into an address (tested by `BarSpec`). `Limits.web` leaves a used-up
  site at once (GLOBAL_ACTION_BACK, home after 4 tries in 10 s). Vanadium screenshots come out black (secure windows):
  read its address with `uiautomator dump`. An APK installed from a file gets "Restricted setting" for usage access and
  accessibility; on the test phone `adb shell appops set io.github.junkers4.blackbreak ACCESS_RESTRICTED_SETTINGS allow`.
