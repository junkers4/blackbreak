// Usage and limits on the phone: the time per app in front (from the usage events Apps.java reads),
// the notices at 5 and 1 min left, and closing an app whose minutes are used up: it is sent to the
// home screen, `TIME'S UP` shows for 5 s, and its process is ended. The rules are Usage.java.
// Called from Options.mode every tick of the service; the app screen sets limits through set().
package io.github.junkers4.blackbreak;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.telecom.TelecomManager;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Limits {
    static final String ON = "usageOn", STATE = "usageState";
    private static final long SAVE_MS = 60_000, NOTICE_MS = 6000, BLOCK_MS = 5000, CLOSE_AGAIN_MS = 3000;
    /** Never limited and never closed, besides the default dialer and the home screen apps found at start. */
    private static final List<String> NEVER = Arrays.asList("com.android.settings", "com.android.systemui",
        "com.android.phone", "com.android.server.telecom", "com.android.dialer", "com.google.android.dialer",
        "com.android.emergency", "com.google.android.apps.safetyhub", "com.android.permissioncontroller",
        "com.google.android.permissioncontroller");

    private static Usage usage;
    private static List<String> never;
    private static long savedAt, closedAt, noticeUntil, leftAt, firstLeftAt;
    private static int leaves;
    private static NoticeOverlay notice;
    private static BlockOverlay block;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private Limits() {}

    static boolean on(Context c) {
        return Options.prefs(c).getBoolean(ON, false);
    }

    static boolean slovak() {
        return Locale.getDefault().getLanguage().equals("sk");
    }

    /** The packages that can never get a limit. */
    static synchronized List<String> never(Context c) {
        if (never == null) {
            List<String> n = new ArrayList<>(NEVER);
            n.add(c.getPackageName());
            try {
                TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null && tm.getDefaultDialerPackage() != null)
                    n.add(tm.getDefaultDialerPackage());
            } catch (RuntimeException ignored) {
            }
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo r : c.getPackageManager().queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY))
                n.add(r.activityInfo.packageName);
            never = n;
        }
        return never;
    }

    @SuppressWarnings("unchecked")
    static synchronized Usage usage(Context c) {
        if (usage == null) {
            Map<String, Object> state = null;
            try {
                String s = Options.prefs(c).getString(STATE, "");
                if (!s.isEmpty())
                    state = (Map<String, Object>) Json.parse(s);
            } catch (RuntimeException ignored) {
                // a broken state starts empty
            }
            List<String> targets = new ArrayList<>();
            for (String pkg : never(c))
                targets.add("app:" + pkg);
            usage = new Usage(System.currentTimeMillis(), Usage.LOCAL, state, targets);
            savedAt = System.currentTimeMillis();
        }
        return usage;
    }

    /** A limit from the app screen: minutes, or null to remove. "now", "tomorrow" or null (refused). */
    static synchronized String set(Context c, String pkg, Long minutes) {
        String r = usage(c).setLimit("app:" + pkg, minutes, System.currentTimeMillis());
        save(c);
        return r;
    }

    /** A limit on any target ("site:youtube.com", "web", "app:pkg"); the same answers as set(). */
    static synchronized String setTarget(Context c, String target, Long minutes) {
        String r = usage(c).setLimit(target, minutes, System.currentTimeMillis());
        save(c);
        return r;
    }

    /** What a target key is called on screen: the app's name, the site, or "Whole web". */
    static String name(Context c, String key) {
        if (key.startsWith("app:"))
            return Apps.label(c, key.substring(4));
        if (key.equals("web"))
            return slovak() ? "Celý web" : "Whole web";
        return key.substring(key.indexOf(':') + 1);
    }

    static synchronized void save(Context c) {
        savedAt = System.currentTimeMillis();
        Options.prefs(c).edit().putString(STATE, Json.write(usage(c).state())).apply();
    }

    private static boolean breakOn() {
        try {
            BreakService s = BreakService.instance;
            return s != null && Native.get(s.scheduler().buf, 0) == 2;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** One tick of the service, on the main thread. mode: the audio mode (a call closes nothing). */
    static synchronized void tick(Context c, long now, int mode) {
        if (notice != null && now >= noticeUntil)
            notice.hide();
        if (!on(c))
            return;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive())
            return; // screen off: nothing in use (the next update after a gap counts nothing)
        Usage u = usage(c);
        String day = u.day();
        String pkg = Apps.foreground(c, now);
        if (pkg == null)
            pkg = WebWatch.front(); // no usage access: the accessibility service knows the app in front
        String url = WebWatch.url(pkg);
        boolean breakOn = breakOn();
        boolean covered = breakOn || (block != null && block.isShown());
        Usage.Result r = u.update(now, 0, pkg, url, covered);
        String name = pkg == null ? "" : Apps.label(c, pkg);
        for (Usage.Notice n : r.notices) {
            long min = Math.round(n.leftMs / 60_000.0);
            name = name(c, n.key);
            overlays(c);
            notice.show(slovak() ? name + ": ešte " + min + " min" : name + ": " + min + " min left");
            noticeUntil = now + NOTICE_MS;
        }
        boolean inCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
            || mode == AudioManager.MODE_RINGTONE;
        // never during a break or a call: the app is closed once they are over
        if (r.blocked != null && pkg != null && !inCall && !breakOn && now - closedAt >= CLOSE_AGAIN_MS) {
            if (r.blocked.startsWith("app:"))
                close(c, pkg, Apps.label(c, pkg), u.limits().get(r.blocked), now);
            else
                leave(c, r.blocked, now);
        }
        if (!day.equals(u.day()) || now - savedAt >= SAVE_MS)
            save(c);
    }

    /** A new address in the browser pkg (from WebWatch): a used-up site is left at once. */
    static synchronized void web(Context c, String pkg, String url, long now) {
        if (!on(c) || breakOn())
            return;
        String b = usage(c).blockedAt(pkg, url, now);
        if (b != null && !b.startsWith("app:"))
            leave(c, b, now);
    }

    // A used-up site or the whole web: the browser goes back a page (only that tab, the browser stays),
    // `TIME'S UP` shows; when going back keeps landing on used-up pages, the home screen.
    private static void leave(Context c, String key, long now) {
        if (now - leftAt < 1500)
            return; // one page load sends many events
        if (now - firstLeftAt > 10_000) {
            firstLeftAt = now;
            leaves = 0;
        }
        leaves++;
        leftAt = now;
        closedAt = now;
        WebWatch.leave(leaves > 3);
        overlays(c);
        notice.hide();
        Long minutes = usage(c).limits().get(key);
        long min = minutes == null ? 0 : minutes;
        String name = name(c, key);
        if (slovak())
            block.show("ČAS VYPRŠAL", name + ": dnes " + min + " min", "Stránka zavretá. Zajtra znova.", BLOCK_MS);
        else
            block.show("TIME'S UP", name + ": " + min + " min today", "Page left. Back tomorrow.", BLOCK_MS);
    }

    private static void overlays(Context c) {
        if (notice == null) {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            notice = new NoticeOverlay(c, wm, 1);
            block = new BlockOverlay(c, wm);
        }
    }

    // Home screen first, so the app goes to the background; then the screen; then its process ends.
    private static void close(Context c, String pkg, String name, Long minutes, long now) {
        closedAt = now;
        overlays(c);
        notice.hide();
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) {
        }
        long min = minutes == null ? 0 : minutes;
        if (slovak())
            block.show("ČAS VYPRŠAL", name + ": dnes " + min + " min", "Zatvorené. Zajtra znova.", BLOCK_MS);
        else
            block.show("TIME'S UP", name + ": " + min + " min today", "Closed. Back tomorrow.", BLOCK_MS);
        main.postDelayed(() -> {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null)
                am.killBackgroundProcesses(pkg);
        }, 1500);
    }

    /** Today in apps, longest first, as "Chrome 1 h 2 min". */
    static List<String> today(Context c, int max) {
        List<Map.Entry<String, Long>> e = new ArrayList<>(usage(c).today().entrySet());
        e.removeIf(x -> !x.getKey().startsWith("app:") || never(c).contains(x.getKey().substring(4)));
        e.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(max, e.size()); i++)
            out.add(Apps.label(c, e.get(i).getKey().substring(4)) + " " + duration(e.get(i).getValue()));
        return out;
    }

    /** Today on websites, longest first, as "youtube.com 12 min"; the whole web first. */
    static List<String> sites(Context c, int max) {
        Map<String, Long> t = usage(c).today();
        List<Map.Entry<String, Long>> e = new ArrayList<>(t.entrySet());
        e.removeIf(x -> !x.getKey().startsWith("site:"));
        e.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(max, e.size()); i++)
            out.add(e.get(i).getKey().substring(5) + " " + duration(e.get(i).getValue()));
        return out;
    }

    /** The sites seen today, longest first, as target keys. */
    static List<String> siteKeys(Context c, int max) {
        List<Map.Entry<String, Long>> e = new ArrayList<>(usage(c).today().entrySet());
        e.removeIf(x -> !x.getKey().startsWith("site:"));
        e.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(max, e.size()); i++)
            out.add(e.get(i).getKey());
        return out;
    }

    static String duration(long ms) {
        long m = ms / 60_000;
        return m >= 60 ? (m / 60) + " h " + (m % 60) + " min" : m + " min";
    }

    static SharedPreferences prefs(Context c) {
        return Options.prefs(c);
    }
}
