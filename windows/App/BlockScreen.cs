// The limit screen, TIME'S UP: a topmost pixel window over one monitor for a few seconds after a used-up
// app was told to close. Clicks on it go nowhere; it takes no focus, so the keyboard and the other
// monitors keep working.
namespace BlackBreak;

internal sealed unsafe class BlockScreen : IDisposable
{
    const string ClassName = "BlackBreak.Block";
    static BlockScreen? _cur;
    static bool _registered;

    nint _hwnd;
    string _title = "", _line1 = "", _line2 = "";
    long _until;

    public bool Visible => _hwnd != 0 && _until > 0;

    public void Show(nint nearWindow, string title, string line1, string line2, long until)
    {
        _cur = this;
        (_title, _line1, _line2, _until) = (title, line1, line2, until);
        if (!_registered)
        {
            Native.RegisterClass(ClassName, (nint)(delegate* unmanaged<nint, uint, nint, nint, nint>)&WndProc, Native.CreateSolidBrush(PixelArt.Bg));
            _registered = true;
        }
        var mi = new MONITORINFO { CbSize = (uint)sizeof(MONITORINFO) };
        var mon = Native.MonitorFromWindow(nearWindow, Native.MONITOR_DEFAULTTONEAREST);
        RECT r = Native.GetMonitorInfoW(mon, &mi) != 0 ? mi.Monitor
            : new RECT { Right = Native.GetSystemMetrics(Native.SM_CXSCREEN), Bottom = Native.GetSystemMetrics(Native.SM_CYSCREEN) };
        if (_hwnd == 0)
            _hwnd = Native.CreateWindowExW(Native.WS_EX_TOPMOST | Native.WS_EX_NOACTIVATE | Native.WS_EX_TOOLWINDOW, ClassName, "BlackBreak",
                Native.WS_POPUP, 0, 0, 10, 10, 0, 0, Native.Instance, 0);
        Native.SetWindowPos(_hwnd, Native.HWND_TOPMOST, r.Left, r.Top, r.Right - r.Left, r.Bottom - r.Top, Native.SWP_NOACTIVATE | Native.SWP_SHOWWINDOW);
        Native.InvalidateRect(_hwnd, null, 1);
    }

    /// Called every tick: hides the screen once its time is over.
    public void Tick(long now)
    {
        if (_until > 0 && now >= _until) Hide();
    }

    public void Hide()
    {
        _until = 0;
        if (_hwnd != 0) Native.ShowWindow(_hwnd, Native.SW_HIDE);
    }

    public void Dispose()
    {
        if (_hwnd != 0) Native.DestroyWindow(_hwnd);
        _hwnd = 0;
    }

    void Paint(nint hwnd)
    {
        PAINTSTRUCT ps;
        var dc = Native.BeginPaint(hwnd, &ps);
        RECT r;
        Native.GetClientRect(hwnd, &r);
        int w = r.Right, h = r.Bottom;
        PixelArt.Rect(dc, PixelArt.Bg, 0, 0, w, h);
        var longest = Math.Max(1, Math.Max(_line1.Length, _line2.Length));
        var px = Math.Max(2, Math.Min(h / 150, w * 8 / 10 / (longest * PixelArt.Cell)));
        var big = Math.Max(px, Math.Min(px * 2, w * 8 / 10 / (Math.Max(1, _title.Length) * PixelArt.Cell)));
        var pe = Math.Max(4, h / 48);
        PixelArt.Eye(dc, (w - 16 * pe) / 2, h * 12 / 100, pe, 0, 0, true);
        var y = h * 42 / 100;
        PixelArt.Text(dc, _title, (w - PixelArt.TextWidth(_title, big)) / 2, y, big, PixelArt.Gold, true);
        y += (PixelArt.Rows + 6) * big;
        foreach (var l in new[] { _line1, _line2 })
        {
            PixelArt.Text(dc, l, (w - PixelArt.TextWidth(l, px)) / 2, y, px, PixelArt.White, true);
            y += (PixelArt.Rows + 5) * px;
        }
        int frame = Math.Max(2, px), inset = w * 2 / 100;
        PixelArt.Rect(dc, PixelArt.Red, inset, inset, w - 2 * inset, frame);
        PixelArt.Rect(dc, PixelArt.Red, inset, h - inset - frame, w - 2 * inset, frame);
        PixelArt.Rect(dc, PixelArt.Red, inset, inset, frame, h - 2 * inset);
        PixelArt.Rect(dc, PixelArt.Red, w - inset - frame, inset, frame, h - 2 * inset);
        Native.EndPaint(hwnd, &ps);
    }

    [System.Runtime.InteropServices.UnmanagedCallersOnly]
    static nint WndProc(nint hwnd, uint msg, nint w, nint l)
    {
        if (msg == Native.WM_PAINT && _cur != null)
        {
            _cur.Paint(hwnd);
            return 0;
        }
        return Native.DefWindowProcW(hwnd, msg, w, l);
    }
}
