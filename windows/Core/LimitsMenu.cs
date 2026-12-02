namespace BlackBreak.Core;

/// <summary>A limit as the tray menu lists it; a click removes it from tomorrow (when it can).</summary>
public sealed record LimitItem(string Key, string Text, bool CanRemove);

/// <summary>An app used today that has no limit yet, offered under "Add a limit".</summary>
public sealed record AddItem(string App, string Text);

public sealed record LimitsMenuState(bool On, string Today, IReadOnlyList<LimitItem> Limits, IReadOnlyList<AddItem> Add);

/// The tray menu's part for usage and limits, and what Windows never closes.
public static class LimitsMenu
{
    /// Exe names (lower case, no .exe) that never get a limit: the shell, Task Manager, the lock and
    /// sign-in screens, UAC, Settings, the input host, BlackBreak itself.
    public static readonly string[] Never =
    [
        "explorer", "taskmgr", "blackbreak", "lockapp", "logonui", "winlogon", "consent", "dwm", "sihost",
        "searchhost", "searchapp", "startmenuexperiencehost", "shellexperiencehost", "systemsettings",
        "applicationframehost", "textinputhost", "ctfmon", "credentialuibroker",
    ];

    public static IEnumerable<string> NeverTargets => Never.Select(n => "app:" + n);

    public static readonly (string label, int minutes)[] Minutes =
        [("15 min a day", 15), ("30 min a day", 30), ("1 hour a day", 60), ("2 hours a day", 120), ("3 hours a day", 180)];

    public static string Duration(long ms)
    {
        var m = ms / 60_000;
        return m >= 60 ? $"{m / 60} h {m % 60} min" : $"{m} min";
    }

    /// <param name="name">the name of an app id ("steam" -> "Steam")</param>
    public static LimitsMenuState For(Usage u, bool on, Func<string, string> name, int maxAdd = 12)
    {
        var today = u.Today.Where(p => p.Key.StartsWith("app:") && !Never.Contains(p.Key[4..])).ToList();
        var total = today.Sum(p => p.Value);
        var limits = new List<LimitItem>();
        var keys = u.Limits.Keys.Concat(u.Pending.Keys).Where(k => k.StartsWith("app:")).Distinct()
            .OrderBy(k => name(k[4..]), StringComparer.OrdinalIgnoreCase);
        foreach (var k in keys)
        {
            var has = u.Limits.TryGetValue(k, out var min);
            u.Pending.TryGetValue(k, out var p);
            var text = $"{name(k[4..])}: " + (has ? $"{min} min a day" : "no limit yet") + $", used {Duration(u.Used(k))}";
            if (p != null) text += p.Minutes is long pm ? $"; {pm} min from tomorrow" : "; no limit from tomorrow";
            limits.Add(new LimitItem(k, text, has && !(p != null && p.Minutes is null)));
        }
        var add = today.Where(p => !u.Limits.ContainsKey(p.Key)).OrderByDescending(p => p.Value).Take(maxAdd)
            .Select(p => new AddItem(p.Key[4..], $"{name(p.Key[4..])} ({Duration(p.Value)} today)")).ToList();
        return new LimitsMenuState(on, $"Today in apps: {Duration(total)}", limits, add);
    }
}
