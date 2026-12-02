// The app in front for usage and limits: the exe of the foreground window ("steam" for steam.exe), its
// name for the screens, and closing every visible top-level window of a process (WM_CLOSE, as its X does).
using System.Diagnostics;

namespace BlackBreak;

internal static unsafe class Foreground
{
    static readonly Dictionary<string, string> Names = [];
    static uint _closePid;

    /// (window, process id, app id) of the window in front, or null.
    public static (nint hwnd, uint pid, string app)? Now()
    {
        var hwnd = Native.GetForegroundWindow();
        if (hwnd == 0) return null;
        uint pid;
        Native.GetWindowThreadProcessId(hwnd, &pid);
        if (pid == 0 || Native.ExePath(pid) is not string path) return null;
        var app = Path.GetFileNameWithoutExtension(path).ToLowerInvariant();
        if (!Names.ContainsKey(app))
        {
            string? n = null;
            try { n = FileVersionInfo.GetVersionInfo(path).FileDescription; }
            catch { }
            Names[app] = string.IsNullOrWhiteSpace(n) ? Path.GetFileNameWithoutExtension(path) : n.Trim();
        }
        return (hwnd, pid, app);
    }

    /// The name of an app id: the exe's description ("Notepad"), or the id.
    public static string Name(string app) => Names.TryGetValue(app, out var n) ? n : app;

    /// Every visible top-level window of the process is asked to close.
    public static void Close(uint pid)
    {
        _closePid = pid;
        Native.EnumWindows((nint)(delegate* unmanaged<nint, nint, int>)&CloseOne, 0);
    }

    [System.Runtime.InteropServices.UnmanagedCallersOnly]
    static int CloseOne(nint hwnd, nint data)
    {
        uint pid;
        Native.GetWindowThreadProcessId(hwnd, &pid);
        if (pid == _closePid && Native.IsWindowVisible(hwnd) != 0)
            Native.PostMessageW(hwnd, Native.WM_CLOSE, 0, 0);
        return 1;
    }
}
