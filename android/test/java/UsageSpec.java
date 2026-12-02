// Runs spec/usage.json against Usage.java on the host JVM, as linux/test/usage.test.mjs does for usage.js.
import io.github.junkers4.blackbreak.Json;
import io.github.junkers4.blackbreak.Usage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class UsageSpec {
    static int failed;

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        List<Object> cases = (List<Object>) Json.parse(new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8));
        for (Object c : cases)
            run((Map<String, Object>) c);
        System.out.println(failed == 0 ? "usage spec (Java): " + cases.size() + " cases passed" : "usage spec (Java): " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static long num(Object o) {
        return ((Number) o).longValue();
    }

    static final class Run {
        Usage u;
        long last;
        Object result;
        boolean haveResult;
        List<Object> notices = new ArrayList<>();
        String blocked;

        void step(long now, Map<String, Object> ev) {
            Usage.Result r = u.update(now, ev.get("idle") == null ? 0 : num(ev.get("idle")), (String) ev.get("app"),
                (String) ev.get("url"), Boolean.TRUE.equals(ev.get("covered")));
            for (Usage.Notice n : r.notices) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("key", n.key);
                m.put("leftMs", n.leftMs);
                notices.add(m);
            }
            blocked = r.blocked;
            last = now;
        }
    }

    @SuppressWarnings("unchecked")
    static void run(Map<String, Object> sc) {
        String name = (String) sc.get("name");
        long start = sc.get("start") == null ? 0 : num(sc.get("start"));
        Run r = new Run();
        r.u = new Usage(start, ms -> String.valueOf(Math.floorDiv(ms, 86_400_000L)), (Map<String, Object>) sc.get("state"),
            (List<String>) (List<?>) sc.get("never"));
        r.step(start, new LinkedHashMap<>());
        List<Object> events = (List<Object>) sc.get("events");
        for (int i = 0; i < events.size(); i++) {
            Map<String, Object> ev = (Map<String, Object>) events.get(i);
            String where = name + " #" + i;
            r.notices = new ArrayList<>();
            if (ev.containsKey("now")) {
                r.step(num(ev.get("now")), ev);
            } else if (ev.containsKey("walk")) {
                long every = ev.get("every") == null ? 1000 : num(ev.get("every")), to = num(ev.get("walk"));
                for (long n = r.last + every; n < to; n += every)
                    r.step(n, ev);
                r.step(to, ev);
            } else if (ev.containsKey("set")) {
                Object m = ev.get("minutes");
                if (m instanceof Double && ((Double) m) % 1 != 0)
                    r.result = false; // Long minutes: a fraction cannot even be passed
                else {
                    String res = r.u.setLimit((String) ev.get("set"), m == null ? null : num(m), num(ev.get("at")));
                    r.result = res == null ? (Object) false : res;
                }
                r.haveResult = true;
                r.blocked = r.u.blockedBy();
            } else if (ev.containsKey("check")) {
                Map<String, Object> in = (Map<String, Object>) ev.get("check");
                r.blocked = r.u.blockedAt((String) in.get("app"), (String) in.get("url"), num(ev.get("at")));
            }
            Map<String, Object> ex = (Map<String, Object>) ev.getOrDefault("expect", new LinkedHashMap<>());
            for (Map.Entry<String, Object> e : ex.entrySet()) {
                String k = e.getKey();
                Object want = e.getValue();
                switch (k) {
                    case "used":
                        for (Map.Entry<String, Object> u : ((Map<String, Object>) want).entrySet())
                            eq(where + " used " + u.getKey(), num(u.getValue()), r.u.used(u.getKey()));
                        break;
                    case "left":
                        for (Map.Entry<String, Object> u : ((Map<String, Object>) want).entrySet())
                            eq(where + " left " + u.getKey(), u.getValue() == null ? null : num(u.getValue()), r.u.left(u.getKey()));
                        break;
                    case "notices": eq(where + " notices", Json.write(want), Json.write(r.notices)); break;
                    case "blocked": eq(where + " blocked", want, r.blocked); break;
                    case "result":
                        eq(where + " has a result", true, r.haveResult);
                        eq(where + " result", want, r.result);
                        break;
                    case "today": eq(where + " today", canon(want), canon(r.u.state().get("used"))); break;
                    case "limits": eq(where + " limits", canon(want), canon(r.u.state().get("limits"))); break;
                    case "pending": eq(where + " pending", canon(want), canon(r.u.pendingMap())); break;
                    case "history": eq(where + " history", canon(want), canon(r.u.state().get("history"))); break;
                    default: eq(where + " unknown expect " + k, true, false);
                }
            }
        }
    }

    // objects compared without their key order; numbers as whole numbers
    @SuppressWarnings("unchecked")
    static String canon(Object o) {
        return Json.write(sorted(o));
    }

    @SuppressWarnings("unchecked")
    static Object sorted(Object o) {
        if (o instanceof Map) {
            java.util.TreeMap<String, Object> t = new java.util.TreeMap<>();
            for (Map.Entry<String, Object> e : ((Map<String, Object>) o).entrySet())
                t.put(e.getKey(), sorted(e.getValue()));
            return t;
        }
        if (o instanceof Number)
            return ((Number) o).longValue();
        return o;
    }

    static void eq(String what, Object want, Object got) {
        if (want instanceof Number && got instanceof Number)
            want = ((Number) want).longValue();
        if (want instanceof Number && got instanceof Number ? ((Number) want).longValue() != ((Number) got).longValue() : !Objects.equals(want, got)) {
            failed++;
            System.out.println("  FAIL " + what + ": want " + want + ", got " + got);
        }
    }
}
