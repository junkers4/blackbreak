using System.Text.Json;
using System.Text.Json.Nodes;
using BlackBreak.Core;
using Xunit;

namespace BlackBreak.Core.Tests;

/// spec/usage.json against Usage.cs, as linux/test/usage.test.mjs runs it against usage.js.
public class UsageSpecTests
{
    public static IEnumerable<object[]> Cases() => Spec.Names("usage.json");

    static string Canon(JsonNode? n) => n switch
    {
        JsonObject o => "{" + string.Join(",", o.OrderBy(p => p.Key, StringComparer.Ordinal).Select(p => $"\"{p.Key}\":{Canon(p.Value)}")) + "}",
        JsonArray a => "[" + string.Join(",", a.Select(Canon)) + "]",
        null => "null",
        _ => n.GetValueKind() == JsonValueKind.Number ? (Usage.Num(n)).ToString() : n.ToJsonString(),
    };

    [Theory, MemberData(nameof(Cases))]
    public void Case(string name)
    {
        var sc = JsonNode.Parse(Spec.Find("usage.json", name).GetRawText())!.AsObject();
        long start = sc["start"] is JsonNode st ? Usage.Num(st) : 0;
        var never = sc["never"]?.AsArray().Select(x => x!.GetValue<string>()).ToList();
        var u = new Usage(start, ms => Math.Floor(ms / 86_400_000.0).ToString("0"), sc["state"]?.AsObject(), never);
        long last = start;
        object? result = null;
        string? blocked = null;
        var notices = new JsonArray();
        void Step(long now, JsonObject ev)
        {
            var r = u.Update(now, ev["idle"] is JsonNode i ? Usage.Num(i) : 0, ev["app"]?.GetValue<string>(),
                ev["url"]?.GetValue<string>(), ev["covered"]?.GetValue<bool>() ?? false);
            foreach (var n in r.Notices) notices.Add(new JsonObject { ["key"] = n.Key, ["leftMs"] = n.LeftMs });
            blocked = r.Blocked;
            last = now;
        }
        Step(start, []);
        var events = sc["events"]!.AsArray();
        for (var i = 0; i < events.Count; i++)
        {
            var ev = events[i]!.AsObject();
            var where = $"{name} #{i}";
            notices = [];
            if (ev["now"] is JsonNode now) Step(Usage.Num(now), ev);
            else if (ev["walk"] is JsonNode walk)
            {
                long every = ev["every"] is JsonNode e ? Usage.Num(e) : 1000, to = Usage.Num(walk);
                for (var n = last + every; n < to; n += every) Step(n, ev);
                Step(to, ev);
            }
            else if (ev.ContainsKey("set"))
            {
                var m = ev["minutes"];
                if (m is JsonValue mv && !mv.TryGetValue<long>(out _)) result = false; // whole minutes only, as the type says
                else result = (object?)u.SetLimit(ev["set"]!.GetValue<string>(), m is null ? null : Usage.Num(m), Usage.Num(ev["at"]!)) ?? false;
                blocked = u.BlockedBy();
            }
            else if (ev["check"] is JsonObject chk)
                blocked = u.BlockedAt(chk["app"]?.GetValue<string>(), chk["url"]?.GetValue<string>(), Usage.Num(ev["at"]!));
            if (ev["expect"] is not JsonObject ex) continue;
            foreach (var (k, want) in ex)
            {
                switch (k)
                {
                    case "used":
                        foreach (var (key, ms) in want!.AsObject()) Assert.True(Usage.Num(ms!) == u.Used(key), $"{where} used {key}: {u.Used(key)}");
                        break;
                    case "left":
                        foreach (var (key, ms) in want!.AsObject()) Assert.True((ms is null ? null : (long?)Usage.Num(ms)) == u.Left(key), $"{where} left {key}: {u.Left(key)}");
                        break;
                    case "notices": Assert.True(Canon(want) == Canon(notices), $"{where} notices: {Canon(notices)}"); break;
                    case "blocked": Assert.True(want?.GetValue<string>() == blocked, $"{where} blocked: {blocked}"); break;
                    case "result":
                        Assert.NotNull(result);
                        Assert.True(Canon(want) == (result is string s ? $"\"{s}\"" : "false"), $"{where} result: {result}");
                        break;
                    case "today": Assert.True(Canon(want) == Canon(u.State["used"]), $"{where} today: {Canon(u.State["used"])}"); break;
                    case "limits": Assert.True(Canon(want) == Canon(u.State["limits"]), $"{where} limits: {Canon(u.State["limits"])}"); break;
                    case "pending": Assert.True(Canon(want) == Canon(u.PendingJson), $"{where} pending: {Canon(u.PendingJson)}"); break;
                    case "history": Assert.True(Canon(want) == Canon(u.State["history"]), $"{where} history: {Canon(u.State["history"])}"); break;
                    default: Assert.Fail($"{where}: unknown expect {k}"); break;
                }
            }
        }
    }

    [Fact]
    public void StateRoundTrip()
    {
        var a = new Usage(0, ms => (ms / 86_400_000).ToString());
        a.SetLimit("app:game", 5, 0);
        a.Update(1000, app: "game");
        a.Update(2000, app: "game");
        var b = new Usage(3000, ms => (ms / 86_400_000).ToString(), JsonNode.Parse(a.State.ToJsonString())!.AsObject());
        Assert.Equal(a.State.ToJsonString(), b.State.ToJsonString());
    }
}
