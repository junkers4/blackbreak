// Entry point: tray app, 1 s tick, the scheduler and the break screen.
using System.Runtime.InteropServices;
using Microsoft.Win32;
using BlackBreak.Core;

namespace BlackBreak;

internal static unsafe class Program
{
    const string ClassName = "BlackBreak.Main";

    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "BlackBreak");
    static string _exe = "";
    static Scheduler _sch = null!;
    static Settings _settings = new(), _snapshot = new();
    static BreakDesktop _desk = null!;
    static Notice _notice = null!, _limitNotice = null!;
    static BlockScreen _block = null!;
    static Usage _usage = null!;
    static long _usageSavedAt, _limitNoticeUntil, _closedAt;
    const long UsageSaveMs = 60_000, LimitNoticeMs = 6000, BlockMs = 5000, CloseAgainMs = 3000;
    static nint _hwnd;
    static Phase _phase = Phase.Work;
    static double _scale = 1;
    static bool _smoke;
    static string? _smokeLog;
    static long _smokeEnd, _bootMs;
    static uint _taskbarCreated;

    static int Main(string[] args)
    {
        _exe = Environment.ProcessPath ?? "";
        if (args.Length >= 2 && args[0] == "--watchdog")
            return Watchdog.Run(_exe, int.TryParse(args[1], out var pid) ? pid : 0, Dir);
        // CI helpers: stand in for a crashed app that holds the break desktop, and report the input desktop.
        if (args.Length >= 1 && args[0] == "--test-hold-desktop")
        {
            var d = Native.CreateDesktopW("BlackBreak", 0, 0, 0, Native.GENERIC_ALL, 0);
            Native.SwitchDesktop(d);
            Thread.Sleep(Timeout.Infinite);
        }
        if (args.Length >= 2 && args[0] == "--test-preview") // shows the break on this desktop for N seconds, for screenshots
        {
            using var preview = new BreakDesktop(null, preview: true);
            var now0 = Native.UnixNow();
            preview.Show(now0 + long.Parse(args[1]) * 1000, now0 + 60_000);
            Thread.Sleep(int.Parse(args[1]) * 1000 + 500);
            return 0;
        }
        if (args.Length >= 1 && args[0] == "--test-restore-desktop")
            return Native.SwitchToDefault() ? 0 : 1;
        if (args.Length >= 2 && args[0] == "--test-input-desktop")
        {
            File.WriteAllText(args[1], Native.InputDesktopName() ?? "(none)");
            return 0;
        }
        if (args.Length >= 2 && args[0] == "--smoke")
        {
            _smoke = true;
            _smokeEnd = Native.UnixNow() + long.Parse(args[1]) * 1000;
            _smokeLog = args.Length > 2 ? args[2] : null;
        }
        using var mutex = _smoke ? null : new Mutex(true, "Local\\BlackBreak.App", out _);
        if (!_smoke && !mutex!.WaitOne(0)) return 0; // another copy is running
        // "1" means 60x; any other number is the factor itself.
        var fast = Environment.GetEnvironmentVariable("BLACKBREAK_DEBUG_FAST");
        if (fast == "1") _scale = 60;
        else if (double.TryParse(fast, System.Globalization.CultureInfo.InvariantCulture, out var f) && f > 1) _scale = f;

        if (!_smoke) SetAutostart();
        _settings = _snapshot = Store.LoadSettings(Dir);
        var now = Native.UnixNow();
        _bootMs = now - Environment.TickCount64;
        _sch = new Scheduler(now, _scale, _settings.LastPauseDay, TzOffset(now));
        _notice = new Notice();
        _limitNotice = new Notice(1);
        _block = new BlockScreen();
        _usage = new Usage(now, null, Store.LoadUsage(Dir), LimitsMenu.NeverTargets);
        _usageSavedAt = now;
        _desk = new BreakDesktop(_smoke ? Log : null);

        Native.RegisterClass(ClassName, (nint)(delegate* unmanaged<nint, uint, nint, nint, nint>)&WndProc, 0);
        _hwnd = Native.CreateWindowExW(Native.WS_EX_TOOLWINDOW, ClassName, "BlackBreak", Native.WS_POPUP, 0, 0, 1, 1, 0, 0, Native.Instance, 0);
        _taskbarCreated = Native.RegisterWindowMessageW("TaskbarCreated");
        if (!_smoke) Tray.Add(_hwnd);

        // Relaunched in the middle of a break: show what is left of it, never past the fail-safe.
        var state = Store.LoadState(Dir);
        if (BreakResume.EndsAt(state?.BreakStartMs, state is null ? null : state.BootMs, now, _bootMs) is long resumeEnd)
            _desk.Show(resumeEnd, state!.BreakStartMs!.Value + Scheduler.FailsafeMs);

        Native.SetTimer(_hwnd, 1, _smoke && _scale > 1 ? 50u : 1000u, 0);
        Tick();
        MSG m;
        while (Native.GetMessageW(&m, 0, 0, 0) > 0)
        {
            Native.TranslateMessage(&m);
            Native.DispatchMessageW(&m);
        }
        _desk.Hide();
        _notice.Dispose();
        _limitNotice.Dispose();
        _block.Dispose();
        SaveUsage(Native.UnixNow());
        return 0;
    }

    static void Log(string line)
    {
        Console.WriteLine(line);
        if (_smokeLog != null)
            try { File.AppendAllText(_smokeLog, line + "\n"); }
            catch { }
    }

    static void SetAutostart()
    {
        try
        {
            using var run = Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run");
            run.SetValue("BlackBreak", $"\"{_exe}\"");
        }
        catch { }
    }

    static unsafe long IdleMs()
    {
        var li = new LASTINPUTINFO { CbSize = (uint)sizeof(LASTINPUTINFO) };
        return Native.GetLastInputInfo(&li) == 0 ? 0 : unchecked((uint)Environment.TickCount - li.Time);
    }

    static void Tick()
    {
        if (!_smoke) Watchdog.EnsureRunning(_exe);
        var now = Native.UnixNow();
        if (_smoke && now >= _smokeEnd)
        {
            Quit();
            return;
        }
        _sch.SetTimeZone(TzOffset(now)); // day numbers follow the local day, summer time too
        if (_phase == Phase.Work) _snapshot = _settings; // settings take effect in the next work interval
        // The call state matters from 60 s before the warning is due, and while a call holds the break.
        var inCall = false;
        if (_phase == Phase.Work && _sch.NextBreakAt is long next && now >= next - Scheduler.WarnMs - 60_000)
            inCall = CallDetector.InCall(_snapshot);
        var idle = _smoke ? 0 : IdleMs();
        var phase = _sch.Update(now, idle, inCall);
        try { UsageTick(now, idle, phase == Phase.Break); }
        catch (Exception e) { Log("usage: " + e.Message); }
        if (phase == _phase) return;
        _phase = phase;
        switch (phase)
        {
            case Phase.Warning:
                Log("phase warning");
                _notice.Show("Break in 10 s");
                break;
            case Phase.Break:
                Log("phase break");
                var ends = _sch.BreakEndsAt!.Value;
                var start = ends - (long)Math.Round(Scheduler.BreakMs / _scale);
                Store.Save(Dir, new BreakState(start, _bootMs));
                _notice.Hide();
                _desk.Show(ends, start + Scheduler.FailsafeMs);
                break;
            default:
                _notice.Hide();
                _desk.Hide();
                if (Store.LoadState(Dir) is { BreakStartMs: not null }) Store.Save(Dir, new BreakState(null, _bootMs));
                Log(phase == Phase.Paused ? "phase paused" : "phase work");
                break;
        }
    }

    // Usage and limits: the app in front is counted; at 5 and 1 min left a notice; a used-up app is closed
    // and TIME'S UP shows for 5 s on its monitor. Never during a break (its desktop is on top anyway).
    static void UsageTick(long now, long idle, bool inBreak)
    {
        _block.Tick(now);
        if (now >= _limitNoticeUntil) _limitNotice.Hide();
        if (!_settings.UsageOn) return;
        var fg = Foreground.Now();
        var day = _usage.Day;
        var r = _usage.Update(now, idle, fg?.app, null, inBreak || _block.Visible);
        foreach (var n in r.Notices)
        {
            var name = Foreground.Name(n.Key[4..]);
            var min = (n.LeftMs + 30_000) / 60_000;
            _limitNotice.Show(Locale.Slovak ? $"{name}: ešte {min} min" : $"{name}: {min} min left");
            _limitNoticeUntil = now + LimitNoticeMs;
            Log($"usage notice {n.Key} {min}");
        }
        if (r.Blocked != null && fg is var (hwnd, pid, app) && !inBreak && now - _closedAt >= CloseAgainMs)
        {
            _closedAt = now;
            Foreground.Close(pid);
            _limitNotice.Hide();
            var name = Foreground.Name(app);
            var min = _usage.Limits[r.Blocked];
            if (Locale.Slovak) _block.Show(hwnd, "ČAS VYPRŠAL", $"{name}: dnes {min} min", "Zatvorené. Zajtra znova.", now + BlockMs);
            else _block.Show(hwnd, "TIME'S UP", $"{name}: {min} min today", "Closed. Back tomorrow.", now + BlockMs);
            Log($"usage closed {app}");
        }
        if (day != _usage.Day || now - _usageSavedAt >= UsageSaveMs) SaveUsage(now);
    }

    static void SaveUsage(long now)
    {
        _usageSavedAt = now;
        try { Store.SaveUsage(Dir, _usage.State); }
        catch { }
    }

    static void SetLimit(string app, long? minutes)
    {
        var r = _usage.SetLimit("app:" + app, minutes, Native.UnixNow());
        Log($"usage limit {app} {minutes?.ToString() ?? "none"}: {r ?? "refused"}");
        SaveUsage(Native.UnixNow());
    }

    // Only the smoke run ends by itself; the app has no quit.
    static void Quit()
    {
        _desk.Hide();
        Tray.Remove(_hwnd);
        Native.PostQuitMessage(0);
    }

    static long TzOffset(long ms) =>
        (long)TimeZoneInfo.Local.GetUtcOffset(DateTimeOffset.FromUnixTimeMilliseconds(ms)).TotalMilliseconds;

    static string Clock(long ms) => DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("HH:mm");

    static void ShowMenu()
    {
        var m = Menu.For(_sch, _settings, Clock);
        var lm = LimitsMenu.For(_usage, _settings.UsageOn, Foreground.Name);
        var cmd = Tray.ShowMenu(_hwnd, m, lm);
        var now = Native.UnixNow();
        if (cmd is >= Tray.Pause30 and <= Tray.Pause180 && m.PauseEnabled)
            Pause(Menu.Pauses[cmd - Tray.Pause30].minutes, now);
        else if (cmd == Tray.CancelPause && m.CancelEnabled)
            _sch.CancelPause(now);
        else if (m.SettingsEnabled && cmd == Tray.CallExemption)
            SaveSettings(_settings with { CallExemption = !_settings.CallExemption });
        else if (m.SettingsEnabled && cmd == Tray.Mic)
            SaveSettings(_settings with { ExemptMic = !_settings.ExemptMic });
        else if (m.SettingsEnabled && cmd == Tray.Camera)
            SaveSettings(_settings with { ExemptCamera = !_settings.ExemptCamera });
        else if (m.SettingsEnabled && cmd == Tray.UsageOn)
            SaveSettings(_settings with { UsageOn = !_settings.UsageOn });
        else if (m.SettingsEnabled && cmd >= Tray.RemoveLimit && cmd < Tray.RemoveLimit + lm.Limits.Count && lm.Limits[cmd - Tray.RemoveLimit].CanRemove)
            SetLimit(lm.Limits[cmd - Tray.RemoveLimit].Key[4..], null);
        else if (m.SettingsEnabled && cmd >= Tray.AddLimit && (cmd - Tray.AddLimit) / 10 < lm.Add.Count && (cmd - Tray.AddLimit) % 10 < LimitsMenu.Minutes.Length)
            SetLimit(lm.Add[(cmd - Tray.AddLimit) / 10].App, LimitsMenu.Minutes[(cmd - Tray.AddLimit) % 10].minutes);
        if (cmd != 0) Tick();
    }

    static void Pause(int minutes, long now)
    {
        if (_sch.Pause(minutes * 60_000L, now))
            SaveSettings(_settings with { LastPauseDay = _sch.LastPauseDay });
    }

    static void SaveSettings(Settings s)
    {
        _settings = s;
        try { Store.Save(Dir, s); }
        catch { }
    }

    [UnmanagedCallersOnly]
    static nint WndProc(nint hwnd, uint msg, nint w, nint l)
    {
        try
        {
            if (hwnd == _hwnd)
            {
                if (msg == Native.WM_TIMER) { Tick(); return 0; }
                if (msg == Tray.Callback && ((uint)l is Native.WM_RBUTTONUP or Native.WM_LBUTTONUP)) { ShowMenu(); return 0; }
                if (msg == Native.WM_POWERBROADCAST && w is 0x12 or 0x7) { Tick(); return 1; } // resumed from sleep: tick before anything is painted
                if (msg == _taskbarCreated && !_smoke) { Tray.Add(hwnd); return 0; }
            }
        }
        catch { }
        return Native.DefWindowProcW(hwnd, msg, w, l);
    }
}
