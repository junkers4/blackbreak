# Shared spec

Platform-neutral cases that every port (GNOME/JS, Windows/C#, Android/Kotlin)
runs against its own scheduler. Times are milliseconds unless noted.

## Files

`scenarios.json` and `traces.json` pin the break scheduler; `usage.json` pins the
usage and limit rules (time per app and site, daily limits).

## scenarios.json (coarse, seconds, one step per second)

A list of `{name, req, start?, lastPauseDay?, steps, expect}`.
- `steps`: `{t, idle?, inCall?, inPhoneCall?, do?}`; `t` in seconds. `idle` is
  in seconds too (the runner multiplies by 1000 into `idleMs`). Inputs
  persist from the latest step at or before the current second.
- `do` is `pause:<s>` (seconds, times 1000) or `cancelPause`. It runs at that
  second, before that second's `update`; its boolean is `pauseResult`.
- Construct the scheduler as for traces: clock `start`*1000 (default 0), scale
  1, the same dayKey on ms, `lastPauseDay` from the scenario (default null).
- The runner calls `update` once per second, `t` from `start` to the last
  `expect` (clock `t`*1000).
- `expect`: `{t, phase, canPause?, pauseResult?}` checked after the update at `t`.

## traces.json (exact, milliseconds, arbitrary clock)

A list of `{name, req, scale, lastPauseDay, start, events}`.
- `req`: the REQ ids the trace covers; may be empty.
- Construct `Scheduler(start, scale, dayKey, lastPauseDay)`: `start` is the
  clock value at creation, `scale` divides all durations (1 = real time),
  `dayKey(ms) = floor(ms / 86400000)` as a decimal string, `lastPauseDay` is
  that string or null. The JS reference takes an options object instead;
  another language may use any equivalent constructor.
- Every time in `now`, `walk`, `at` and `expect` is a raw clock value, already
  scaled: nothing in them is divided by `scale`.

Events are applied in order. An event has at most one action (`now`, `walk` or
`do`; a runner must throw on more) and may add `expect`, checked after it.
- `{"now": t, "idle"?, "inCall"?, "inPhoneCall"?}`: one `update` at `t`.
  `idle` is the user's idle time in ms (becomes `idleMs`, default 0);
  `inCall` and `inPhoneCall` default to false.
- `{"walk": t, "every"?: 60000}`: `update` at `last+every, last+2*every, ...`
  below `t`, then at `t`, with no inputs. `last` is the `now` of the previous
  update, or `start` if there was none.
- `{"do": "pause:<ms>" | "cancelPause", "at": t}`: call the method with the
  clock time `at` (required) and record its boolean as `result`. It does not
  call `update`. `pause:<ms>` is an unscaled duration that the scheduler
  divides by `scale`: `pause:100000` at scale 10 gives `pauseEndsAt` 10000.
- `{"expect": {...}}`: assert on the current state. Any of `phase`, `canPause`,
  `result`, `nextBreakAt`, `breakEndsAt`, `warningEndsAt`, `pauseEndsAt`,
  `lastPauseDay`. `null` means absent. `phase` is one of `work`, `warning`,
  `break`, `paused`. `result` is the boolean from the most recent `do`;
  expecting it before any `do` is invalid.

Reference runner: `linux/test/scheduler.test.mjs`.

## usage.json (usage and limits, milliseconds)

A list of `{name, req, start?, state?, never?, events}`, run against the usage rules
(`Usage` in `linux/blackbreak@junkers4.github.io/usage.js`).
- Construct `Usage(start, dayKey, state, never)`: `start` defaults to 0, `dayKey` is the
  same as for traces (`floor(ms / 86400000)` as a decimal string), `state` is the
  saved state from the case or null, `never` the targets the platform never lets
  have a limit (default none).
- Before the first event the runner calls `update` once at `start` with no input.

Events are applied in order; an event has at most one action and may add `expect`.
- `{"now": t, "app"?, "url"?, "idle"?, "covered"?}`: one `update` at `t`. `app` is
  the focused app id, `url` the active tab address, `idle` the idle time in ms,
  `covered` true while a break or block screen covers everything. All default to
  absent / 0 / false.
- `{"walk": t, "every"?: 1000, ...inputs}`: `update` at `last+every, last+2*every, ...`
  below `t`, then at `t`, every one with this event's inputs.
- `{"set": target, "minutes": n | null, "at": t}`: `setLimit(target, n, t)`, recorded
  as `result` (`"now"`, `"tomorrow"` or `false`). It does not call `update`.
- `{"check": {"app"?, "url"?}, "at": t}`: `blockedAt(input, t)`, a page about to load:
  the day is rolled to `t`, nothing is counted; its key (or null) becomes `blocked`.

`expect` keys:
- `used`, `left`: `{key: ms}`, checked key by key (`left` is null without a limit);
- `today`, `limits`, `pending`, `history`: the whole object;
- `notices`: the `{key, leftMs}` list from the updates of this event (empty for `set`);
- `blocked`: the key that blocks the latest input, or null (after `set`, checked
  against the latest input again);
- `result`: the value of the most recent `set`.

Reference runner: `linux/test/usage.test.mjs`.
