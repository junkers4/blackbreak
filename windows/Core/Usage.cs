// The usage rules, a port of linux/.../usage.js, pinned by spec/usage.json (UsageSpecTests): time per
// app today, daily limits, notices at 5 and 1 min left, what blocks now. A lower limit holds at once,
// a higher one or removing one from the next day.
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace BlackBreak.Core;

public sealed record UsageNotice(string Key, long LeftMs);

public sealed record UsageResult(IReadOnlyList<UsageNotice> Notices, string? Blocked);

/// <summary>A limit change waiting for the next day: minutes, or null to remove; After = the day it was set.</summary>
public sealed record PendingLimit(long? Minutes, string After);

public sealed partial class Usage
{
    public const long TickMaxMs = 5000, ActiveIdleMs = 60_000;
    public static readonly long[] NoticeLeftMs = [300_000, 60_000];
    public const int KeepDays = 30;

    public static string LocalDay(long ms) =>
        DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("yyyy-MM-dd");

    [GeneratedRegex(@"^https?://(?:[^/?#@]*@)?([^/?#:]+)(?::\d+)?([^?#]*)", RegexOptions.IgnoreCase)]
    private static partial Regex UrlRx();

    /// <summary>(host, path) of an http(s) address, host lower case without "www.", path lower case.</summary>
    public static (string host, string path)? ParseUrl(string? url)
    {
        if (url is null) return null;
        var m = UrlRx().Match(url);
        if (!m.Success) return null;
        var host = m.Groups[1].Value.ToLowerInvariant();
        if (host.StartsWith("www.")) host = host[4..];
        if (host.EndsWith('.')) host = host[..^1];
        var path = m.Groups[2].Value.Length == 0 ? "/" : m.Groups[2].Value.ToLowerInvariant();
        return host.Length == 0 ? null : (host, path);
    }

    /// <summary>"app:x", "site:host", "page:host/path" or "web", normalised; null when it is none of them.</summary>
    public static string? TargetKey(string? text)
    {
        if (text is null) return null;
        var t = text.Trim();
        if (t.Equals("web", StringComparison.OrdinalIgnoreCase)) return "web";
        var i = t.IndexOf(':');
        if (i < 0) return null;
        var kind = t[..i].ToLowerInvariant();
        var v = t[(i + 1)..].Trim().ToLowerInvariant();
        if (kind is not ("app" or "site" or "page") || v.Length == 0) return null;
        if (kind == "app") return "app:" + v;
        v = Regex.Replace(v, "^[a-z]+://", "");
        if (v.StartsWith("www.")) v = v[4..];
        var slash = v.IndexOf('/');
        var host = slash < 0 ? v : v[..slash];
        var path = slash < 0 ? "" : v[slash..].TrimEnd('/');
        if (!Regex.IsMatch(host, "^[a-z0-9.-]+$")) return null;
        if (kind == "site") return slash < 0 || path.Length == 0 ? "site:" + host : null;
        return path.Length == 0 ? null : "page:" + host + path;
    }

    static bool HostMatches(string host, string rule) => host == rule || host.EndsWith("." + rule);

    /// <summary>Does the target key cover what is in front of the user now?</summary>
    public static bool Covers(string key, string? app, string? url)
    {
        if (key.StartsWith("app:")) return app != null && app.ToLowerInvariant() == key[4..];
        if (ParseUrl(url) is not var (host, path)) return false;
        if (key == "web") return true;
        if (key.StartsWith("site:")) return HostMatches(host, key[5..]);
        if (key.StartsWith("page:"))
        {
            var rest = key[5..];
            var slash = rest.IndexOf('/');
            var prefix = rest[slash..];
            return HostMatches(host, rest[..slash]) && (path == prefix || path.StartsWith(prefix + "/"));
        }
        return false;
    }

    readonly Func<long, string> _dayKey;
    readonly HashSet<string> _never = [];
    string _day;
    Dictionary<string, long> _used = [];
    readonly Dictionary<string, Dictionary<string, long>> _history = [];
    readonly Dictionary<string, long> _limits = [];
    readonly Dictionary<string, PendingLimit> _pending = [];
    long? _last;
    string? _inApp, _inUrl;

    /// <param name="state">what State returned before (JSON), or null</param>
    /// <param name="never">targets that can never get a limit (a saved limit on one is dropped)</param>
    /// <remarks>The first update after construction counts nothing: a restart never adds time.</remarks>
    public Usage(long now, Func<long, string>? dayKey = null, JsonObject? state = null, IEnumerable<string>? never = null)
    {
        _dayKey = dayKey ?? LocalDay;
        foreach (var t in never ?? [])
            if (TargetKey(t) is string k) _never.Add(k);
        _day = state?["day"]?.GetValue<string>() ?? _dayKey(now);
        _used = Longs(state?["used"]);
        if (state?["history"] is JsonObject h)
            foreach (var (d, v) in h) _history[d] = Longs(v);
        foreach (var (k, v) in Longs(state?["limits"])) _limits[k] = v;
        if (state?["pending"] is JsonObject p)
            foreach (var (k, v) in p)
                _pending[k] = new PendingLimit(v?["minutes"] is JsonNode m ? Num(m) : null, v?["after"]?.GetValue<string>() ?? "");
        foreach (var k in _never)
        {
            _limits.Remove(k);
            _pending.Remove(k);
        }
        RollDay(_dayKey(now));
    }

    /// <summary>A whole number from JSON, whether it was parsed (any number) or written here (long).</summary>
    public static long Num(JsonNode n) =>
        n is JsonValue v && v.TryGetValue<long>(out var l) ? l
        : n.GetValueKind() == System.Text.Json.JsonValueKind.Number ? (long)n.GetValue<double>() : 0;

    static Dictionary<string, long> Longs(JsonNode? o)
    {
        var d = new Dictionary<string, long>();
        if (o is JsonObject obj)
            foreach (var (k, v) in obj)
                if (v != null) d[k] = Num(v);
        return d;
    }

    static JsonObject Obj(Dictionary<string, long> d)
    {
        var o = new JsonObject();
        foreach (var (k, v) in d) o[k] = v;
        return o;
    }

    /// <summary>JSON-safe; the platform saves it and hands it back to the constructor.</summary>
    public JsonObject State
    {
        get
        {
            var h = new JsonObject();
            foreach (var (d, v) in _history) h[d] = Obj(v);
            return new JsonObject
            {
                ["day"] = _day, ["used"] = Obj(_used), ["history"] = h, ["limits"] = Obj(_limits), ["pending"] = PendingJson,
            };
        }
    }

    public JsonObject PendingJson
    {
        get
        {
            var p = new JsonObject();
            foreach (var (k, v) in _pending) p[k] = new JsonObject { ["minutes"] = v.Minutes, ["after"] = v.After };
            return p;
        }
    }

    public string Day => _day;
    public IReadOnlyDictionary<string, long> Limits => new Dictionary<string, long>(_limits);
    public IReadOnlyDictionary<string, PendingLimit> Pending => new Dictionary<string, PendingLimit>(_pending);
    public IReadOnlyDictionary<string, long> Today => new Dictionary<string, long>(_used);
    public IReadOnlyDictionary<string, Dictionary<string, long>> History => new Dictionary<string, Dictionary<string, long>>(_history);

    public long Used(string key) => _used.TryGetValue(key, out var v) ? v : 0;

    /// <summary>Milliseconds left today under the limit, or null without a limit.</summary>
    public long? Left(string key) => _limits.TryGetValue(key, out var min) ? Math.Max(0, min * 60_000 - Used(key)) : null;

    public bool IsOver(string key) => Left(key) == 0;

    public string? BlockedBy() => BlockedBy(_inApp, _inUrl);

    public string? BlockedBy(string? app, string? url)
    {
        string? best = null;
        foreach (var key in _limits.Keys.Order(StringComparer.Ordinal))
            if (IsOver(key) && Covers(key, app, url) && (best is null || _limits[key] < _limits[best]))
                best = key;
        return best;
    }

    /// <summary>The same, for an input that is not counted, with the day rolled to now first.</summary>
    public string? BlockedAt(string? app, string? url, long now)
    {
        RollDay(_dayKey(now));
        return BlockedBy(app, url);
    }

    /// <summary>"now", "tomorrow", or null when the target or the minutes are refused. minutes null removes.</summary>
    public string? SetLimit(string text, long? minutes, long now)
    {
        if (TargetKey(text) is not string key || _never.Contains(key) || minutes is < 1 or > 1440) return null;
        RollDay(_dayKey(now));
        var has = _limits.TryGetValue(key, out var cur);
        if (minutes is long m && (!has || m <= cur))
        {
            _limits[key] = m;
            _pending.Remove(key);
            return "now";
        }
        if (minutes is null && !has)
        {
            _pending.Remove(key);
            return "now";
        }
        _pending[key] = new PendingLimit(minutes, _day);
        return "tomorrow";
    }

    /// <summary>One step; the time since the previous update is counted for this input.</summary>
    public UsageResult Update(long now, long idleMs = 0, string? app = null, string? url = null, bool covered = false)
    {
        RollDay(_dayKey(now));
        var dt = _last is long l ? now - l : 0;
        _last = now;
        _inApp = app;
        _inUrl = url;
        var notices = new List<UsageNotice>();
        if (dt > 0 && dt <= TickMaxMs && idleMs < ActiveIdleMs && !covered)
        {
            foreach (var key in Keys(app, url))
            {
                if (IsOver(key)) continue; // a blocked target does not run up time behind its screen
                var before = Used(key);
                var after = before + dt;
                _used[key] = after;
                if (!_limits.TryGetValue(key, out var min)) continue;
                var limit = min * 60_000;
                foreach (var leftMs in NoticeLeftMs)
                    if (limit > leftMs && before < limit - leftMs && after >= limit - leftMs)
                        notices.Add(new UsageNotice(key, leftMs));
            }
        }
        return new UsageResult(notices, BlockedBy(app, url));
    }

    List<string> Keys(string? app, string? url)
    {
        var keys = new List<string>();
        void Add(string k) { if (!keys.Contains(k)) keys.Add(k); }
        if (!string.IsNullOrEmpty(app)) Add("app:" + app.ToLowerInvariant());
        if (ParseUrl(url) is var (host, _))
        {
            Add("web");
            Add("site:" + host);
        }
        foreach (var key in _limits.Keys)
            if (Covers(key, app, url)) Add(key);
        return keys;
    }

    static int CompareDays(string a, string b) =>
        long.TryParse(a, out var x) && long.TryParse(b, out var y) ? x.CompareTo(y) : string.CompareOrdinal(a, b);

    void RollDay(string d)
    {
        if (d == _day) return;
        if (_used.Count > 0) _history[_day] = _used;
        var days = _history.Keys.ToList();
        days.Sort(CompareDays);
        for (var i = 0; i < days.Count - KeepDays; i++) _history.Remove(days[i]);
        _used = [];
        _day = d;
        foreach (var key in _pending.Keys.ToList())
        {
            var p = _pending[key];
            if (p.After == d) continue;
            if (p.Minutes is long m) _limits[key] = m;
            else _limits.Remove(key);
            _pending.Remove(key);
        }
    }
}
