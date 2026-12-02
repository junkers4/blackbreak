# Manual checklist (browser extension)

Build: `make -C browser build`. Chrome, Edge, Brave: `chrome://extensions`, Developer mode, `Load unpacked`,
`browser/build`. Firefox: `about:debugging`, This Firefox, `Load Temporary Add-on`, `browser/build-firefox/manifest.json`.
Firefox for Android: `web-ext run -t firefox-android` with the phone on USB.

## Each browser
- [ ] The toolbar eye opens the popup: `Count time on websites` is off; with it off nothing is counted.
- [ ] Turned on: a YouTube tab in front counts; a YouTube tab in the background, or a minimised window, does not.
- [ ] A minute away from the keyboard stops the count.
- [ ] `youtube.com` with `15 min`: `The limit holds now.`; the row says `youtube.com: 15 min a day, used …`.
- [ ] At 1 min left `YOUTUBE.COM: 1 MIN LEFT` shows at the top of the page, takes no clicks, goes after 6 s.
- [ ] At the limit the tab turns into `TIME'S UP`; typing `m.youtube.com` or a link to YouTube goes straight to it; Back too.
- [ ] Other sites still load; `youtube.com/shorts` as a page limit blocks only `/shorts`.
- [ ] `30 min` on youtube.com after the 15: `… 30 min from tomorrow`; `Remove`: `no limit from tomorrow`; both still block today.
- [ ] Closing and opening the browser keeps today's minutes and the limits.
- [ ] Slovak browser: `ČAS VYPRŠAL` and `ešte 1 min` with their accents.

## Firefox for Android
- [ ] The add-on installs; counting and the block page work as above.
