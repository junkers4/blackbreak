using BlackBreak.Core;
using Xunit;

namespace BlackBreak.Core.Tests;

public class LimitsMenuTests
{
    static string Day(long ms) => (ms / 86_400_000).ToString();
    static string Name(string id) => id == "steam" ? "Steam" : id;

    static Usage Used()
    {
        var u = new Usage(0, Day, never: LimitsMenu.NeverTargets);
        for (var t = 0; t <= 120_000; t += 1000) u.Update(t, app: "steam");
        for (var t = 121_000; t <= 150_000; t += 1000) u.Update(t, app: "explorer");
        for (var t = 151_000; t <= 211_000; t += 1000) u.Update(t, app: "notepad");
        return u;
    }

    [Fact]
    public void DurationText()
    {
        Assert.Equal("0 min", LimitsMenu.Duration(59_999));
        Assert.Equal("2 h 10 min", LimitsMenu.Duration(130 * 60_000));
    }

    [Fact]
    public void TodayLeavesOutTheShell()
    {
        var m = LimitsMenu.For(Used(), true, Name);
        Assert.Equal("Today in apps: 3 min", m.Today); // steam 2 min + notepad 1 min, not explorer
    }

    [Fact]
    public void AddOffersAppsUsedTodayLongestFirstWithoutTheShellOrALimit()
    {
        var u = Used();
        Assert.Equal(["steam", "notepad"], LimitsMenu.For(u, true, Name).Add.Select(a => a.App));
        Assert.Equal("Steam (2 min today)", LimitsMenu.For(u, true, Name).Add[0].Text);
        u.SetLimit("app:steam", 30, 211_000);
        Assert.Equal(["notepad"], LimitsMenu.For(u, true, Name).Add.Select(a => a.App));
    }

    [Fact]
    public void LimitsShowTodayAndTomorrow()
    {
        var u = Used();
        u.SetLimit("app:steam", 30, 211_000);
        Assert.Equal("Steam: 30 min a day, used 2 min", LimitsMenu.For(u, true, Name).Limits.Single().Text);
        u.SetLimit("app:steam", 60, 211_000);
        var row = LimitsMenu.For(u, true, Name).Limits.Single();
        Assert.Equal("Steam: 30 min a day, used 2 min; 60 min from tomorrow", row.Text);
        Assert.True(row.CanRemove);
        u.SetLimit("app:steam", null, 211_000);
        row = LimitsMenu.For(u, true, Name).Limits.Single();
        Assert.Equal("Steam: 30 min a day, used 2 min; no limit from tomorrow", row.Text);
        Assert.False(row.CanRemove);
    }

    [Fact]
    public void TheShellNeverGetsALimit()
    {
        var u = Used();
        Assert.Null(u.SetLimit("app:explorer", 10, 211_000));
        Assert.Null(u.SetLimit("app:BlackBreak", 10, 211_000));
        Assert.Null(u.SetLimit("app:taskmgr", 10, 211_000));
    }

    [Fact]
    public void UsageIsSavedAndLoaded()
    {
        var dir = Path.Combine(Path.GetTempPath(), "bb-usage-" + Guid.NewGuid());
        try
        {
            Assert.Null(Store.LoadUsage(dir));
            var u = Used();
            u.SetLimit("app:steam", 30, 211_000);
            Store.SaveUsage(dir, u.State);
            var back = new Usage(212_000, Day, Store.LoadUsage(dir), LimitsMenu.NeverTargets);
            Assert.Equal(30, back.Limits["app:steam"]);
            Assert.Equal(120_000, back.Used("app:steam"));
        }
        finally { if (Directory.Exists(dir)) Directory.Delete(dir, true); }
    }

    [Fact]
    public void CountingIsOffByDefault() => Assert.False(new Settings().UsageOn);
}
