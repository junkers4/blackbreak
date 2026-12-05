// The usage rules, a port of linux/.../usage.js, pinned by spec/usage.json (android/test/usage-spec.sh):
// time per app and site today, daily limits, notices at 5 and 1 min left, and what blocks now.
// A lower limit holds at once, a higher one or removing one from the next day. Pure Java, no Android.
package io.github.junkers4.blackbreak;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Usage {
    public static final long TICK_MAX_MS = 5000, ACTIVE_IDLE_MS = 60_000;
    public static final long[] NOTICE_LEFT_MS = {300_000, 60_000};
    public static final int KEEP_DAYS = 30;

    public interface DayKey {
        String of(long ms);
    }

    public static final DayKey LOCAL = ms -> {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(ms);
        return String.format(Locale.ROOT, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1,
            k.get(Calendar.DAY_OF_MONTH));
    };

    /** A limit change waiting for the next day: minutes, or null to remove; after = the day it was set. */
    public static final class Pending {
        public final Long minutes;
        public final String after;

        Pending(Long minutes, String after) {
            this.minutes = minutes;
            this.after = after;
        }
    }

    public static final class Notice {
        public final String key;
        public final long leftMs;

        Notice(String key, long leftMs) {
            this.key = key;
            this.leftMs = leftMs;
        }
    }

    public static final class Result {
        public final List<Notice> notices;
        public final String blocked;

        Result(List<Notice> notices, String blocked) {
            this.notices = notices;
            this.blocked = blocked;
        }
    }

    private static final Pattern URL = Pattern.compile("^https?://(?:[^/?#@]*@)?([^/?#:]+)(?::\\d+)?([^?#]*)",
        Pattern.CASE_INSENSITIVE);

    /** {host, path} of an http(s) address, host lower case without "www.", path lower case; null otherwise. */
    public static String[] parseUrl(String url) {
        if (url == null)
            return null;
        Matcher m = URL.matcher(url);
        if (!m.find())
            return null;
        String host = m.group(1).toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "").replaceFirst("\\.$", "");
        String path = m.group(2).isEmpty() ? "/" : m.group(2).toLowerCase(Locale.ROOT);
        return host.isEmpty() ? null : new String[] {host, path};
    }

    /** A phone browser's address bar text as an address: "youtube.com/x" gets https://; a search being typed is none. */
    public static String fromBar(String text) {
        if (text == null)
            return null;
        String t = text.trim();
        if (t.isEmpty() || t.contains(" ") || t.startsWith("about:") || t.startsWith("chrome:"))
            return null;
        String low = t.toLowerCase(Locale.ROOT);
        if (low.startsWith("http://") || low.startsWith("https://"))
            return t;
        int slash = t.indexOf('/');
        String host = slash < 0 ? t : t.substring(0, slash);
        return host.contains(".") && host.matches("[A-Za-z0-9.:-]+") ? "https://" + t : null;
    }

    /** "app:x", "site:host", "page:host/path" or "web", normalised; null when the text is none of them. */
    public static String targetKey(String text) {
        if (text == null)
            return null;
        String t = text.trim();
        if (t.equalsIgnoreCase("web"))
            return "web";
        int i = t.indexOf(':');
        if (i < 0)
            return null;
        String kind = t.substring(0, i).toLowerCase(Locale.ROOT);
        String v = t.substring(i + 1).trim().toLowerCase(Locale.ROOT);
        if (!(kind.equals("app") || kind.equals("site") || kind.equals("page")) || v.isEmpty())
            return null;
        if (kind.equals("app"))
            return "app:" + v;
        v = v.replaceFirst("^[a-z]+://", "").replaceFirst("^www\\.", "");
        int slash = v.indexOf('/');
        String host = slash < 0 ? v : v.substring(0, slash);
        String path = slash < 0 ? "" : v.substring(slash).replaceFirst("/+$", "");
        if (!host.matches("[a-z0-9.-]+"))
            return null;
        if (kind.equals("site"))
            return slash < 0 || path.isEmpty() ? "site:" + host : null;
        return path.isEmpty() ? null : "page:" + host + path;
    }

    private static boolean hostMatches(String host, String rule) {
        return host.equals(rule) || host.endsWith("." + rule);
    }

    /** Does the target key cover what is in front of the user now? */
    public static boolean covers(String key, String app, String url) {
        if (key.startsWith("app:"))
            return app != null && app.toLowerCase(Locale.ROOT).equals(key.substring(4));
        String[] u = parseUrl(url);
        if (u == null)
            return false;
        if (key.equals("web"))
            return true;
        if (key.startsWith("site:"))
            return hostMatches(u[0], key.substring(5));
        if (key.startsWith("page:")) {
            String rest = key.substring(5);
            int slash = rest.indexOf('/');
            String prefix = rest.substring(slash);
            return hostMatches(u[0], rest.substring(0, slash))
                && (u[1].equals(prefix) || u[1].startsWith(prefix + "/"));
        }
        return false;
    }

    private final DayKey dayKey;
    private final Set<String> never = new HashSet<>();
    private String day;
    private Map<String, Long> used = new LinkedHashMap<>();
    private final Map<String, Map<String, Long>> history = new LinkedHashMap<>();
    private final Map<String, Long> limits = new LinkedHashMap<>();
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private Long last;
    private String inApp, inUrl;

    /**
     * state: what state() returned before, or null. never: targets that can never get a limit.
     * The first update after construction counts nothing: a restart never adds time.
     */
    @SuppressWarnings("unchecked")
    public Usage(long now, DayKey dayKey, Map<String, Object> state, List<String> neverTargets) {
        this.dayKey = dayKey;
        if (neverTargets != null)
            for (String t : neverTargets) {
                String k = targetKey(t);
                if (k != null)
                    never.add(k);
            }
        Map<String, Object> s = state == null ? Collections.<String, Object>emptyMap() : state;
        day = s.get("day") instanceof String ? (String) s.get("day") : dayKey.of(now);
        used = longs(s.get("used"));
        if (s.get("history") instanceof Map)
            for (Map.Entry<String, Object> e : ((Map<String, Object>) s.get("history")).entrySet())
                history.put(e.getKey(), longs(e.getValue()));
        limits.putAll(longs(s.get("limits")));
        if (s.get("pending") instanceof Map)
            for (Map.Entry<String, Object> e : ((Map<String, Object>) s.get("pending")).entrySet()) {
                Map<String, Object> p = (Map<String, Object>) e.getValue();
                Object min = p.get("minutes");
                pending.put(e.getKey(), new Pending(min == null ? null : ((Number) min).longValue(), (String) p.get("after")));
            }
        for (String k : never) {
            limits.remove(k);
            pending.remove(k);
        }
        rollDay(dayKey.of(now));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Long> longs(Object o) {
        Map<String, Long> m = new LinkedHashMap<>();
        if (o instanceof Map)
            for (Map.Entry<String, Object> e : ((Map<String, Object>) o).entrySet())
                m.put(e.getKey(), ((Number) e.getValue()).longValue());
        return m;
    }

    /** JSON-safe, as Json.write takes it; the platform saves it and hands it back. */
    public Map<String, Object> state() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("day", day);
        s.put("used", new LinkedHashMap<String, Object>(used));
        Map<String, Object> h = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Long>> e : history.entrySet())
            h.put(e.getKey(), new LinkedHashMap<String, Object>(e.getValue()));
        s.put("history", h);
        s.put("limits", new LinkedHashMap<String, Object>(limits));
        s.put("pending", pendingMap());
        return s;
    }

    public Map<String, Object> pendingMap() {
        Map<String, Object> p = new LinkedHashMap<>();
        for (Map.Entry<String, Pending> e : pending.entrySet()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("minutes", e.getValue().minutes);
            v.put("after", e.getValue().after);
            p.put(e.getKey(), v);
        }
        return p;
    }

    public String day() { return day; }
    public Map<String, Long> limits() { return new LinkedHashMap<>(limits); }
    public Map<String, Pending> pending() { return new LinkedHashMap<>(pending); }
    public Map<String, Long> today() { return new LinkedHashMap<>(used); }
    public Map<String, Map<String, Long>> history() { return new LinkedHashMap<>(history); }

    public long used(String key) {
        Long v = used.get(key);
        return v == null ? 0 : v;
    }

    /** Milliseconds left today under the limit, or null without a limit. */
    public Long left(String key) {
        Long min = limits.get(key);
        return min == null ? null : Math.max(0, min * 60_000 - used(key));
    }

    public boolean isOver(String key) {
        Long l = left(key);
        return l != null && l == 0;
    }

    /** The limit that blocks the latest input, or null. */
    public String blockedBy() {
        return blockedBy(inApp, inUrl);
    }

    public String blockedBy(String app, String url) {
        String best = null;
        for (String key : new TreeMap<>(limits).keySet())
            if (isOver(key) && covers(key, app, url) && (best == null || limits.get(key) < limits.get(best)))
                best = key;
        return best;
    }

    /** The same, for an input that is not counted (a page about to load), with the day rolled to now first. */
    public String blockedAt(String app, String url, long now) {
        rollDay(dayKey.of(now));
        return blockedBy(app, url);
    }

    /** "now", "tomorrow", or null when the target or the minutes are refused. minutes null removes. */
    public String setLimit(String text, Long minutes, long now) {
        String key = targetKey(text);
        if (key == null || never.contains(key) || (minutes != null && (minutes < 1 || minutes > 1440)))
            return null;
        rollDay(dayKey.of(now));
        Long cur = limits.get(key);
        if (minutes != null && (cur == null || minutes <= cur)) {
            limits.put(key, minutes);
            pending.remove(key);
            return "now";
        }
        if (minutes == null && cur == null) {
            pending.remove(key);
            return "now";
        }
        pending.put(key, new Pending(minutes, day));
        return "tomorrow";
    }

    /** One step; the time since the previous update is counted for this input. */
    public Result update(long now, long idleMs, String app, String url, boolean covered) {
        rollDay(dayKey.of(now));
        long dt = last == null ? 0 : now - last;
        last = now;
        inApp = app;
        inUrl = url;
        List<Notice> notices = new ArrayList<>();
        if (dt > 0 && dt <= TICK_MAX_MS && idleMs < ACTIVE_IDLE_MS && !covered) {
            for (String key : keys(app, url)) {
                if (isOver(key))
                    continue; // a blocked target does not run up time behind its screen
                long before = used(key), after = before + dt;
                used.put(key, after);
                Long min = limits.get(key);
                if (min == null)
                    continue;
                long limit = min * 60_000;
                for (long leftMs : NOTICE_LEFT_MS)
                    if (limit > leftMs && before < limit - leftMs && after >= limit - leftMs)
                        notices.add(new Notice(key, leftMs));
            }
        }
        return new Result(notices, blockedBy(app, url));
    }

    private Set<String> keys(String app, String url) {
        Set<String> keys = new LinkedHashSet<>();
        if (app != null && !app.isEmpty())
            keys.add("app:" + app.toLowerCase(Locale.ROOT));
        String[] u = parseUrl(url);
        if (u != null) {
            keys.add("web");
            keys.add("site:" + u[0]);
        }
        for (String key : limits.keySet())
            if (covers(key, app, url))
                keys.add(key);
        return keys;
    }

    private static int compareDays(String a, String b) {
        // numeric where both are numbers (the spec's day keys), else as text (YYYY-MM-DD)
        if (a.matches("\\d+") && b.matches("\\d+"))
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        return a.compareTo(b);
    }

    private void rollDay(String d) {
        if (d.equals(day))
            return;
        if (!used.isEmpty())
            history.put(day, used);
        List<String> days = new ArrayList<>(history.keySet());
        Collections.sort(days, Usage::compareDays);
        for (int i = 0; i < days.size() - KEEP_DAYS; i++)
            history.remove(days.get(i));
        used = new LinkedHashMap<>();
        day = d;
        for (String key : new ArrayList<>(pending.keySet())) {
            Pending p = pending.get(key);
            if (p.after.equals(d))
                continue;
            if (p.minutes == null)
                limits.remove(key);
            else
                limits.put(key, p.minutes);
            pending.remove(key);
        }
    }
}
