// The phone's address bar text (WebWatch) read as an address: Usage.fromBar.
import io.github.junkers4.blackbreak.Usage;

public final class BarSpec {
    private static int failed;

    private static void is(String bar, String want) {
        String got = Usage.fromBar(bar);
        if (want == null ? got != null : !want.equals(got)) {
            System.out.println("FAIL fromBar(" + bar + ") = " + got + ", want " + want);
            failed++;
        }
    }

    public static void main(String[] a) {
        is("example.com", "https://example.com");
        is("en.wikipedia.org/wiki/Slovakia", "https://en.wikipedia.org/wiki/Slovakia");
        is("https://m.youtube.com/watch?v=1", "https://m.youtube.com/watch?v=1");
        is("http://192.168.1.240:8787/", "http://192.168.1.240:8787/");
        is("  youtube.com  ", "https://youtube.com");
        is("how to cook rice", null);      // a search being typed
        is("youtube", null);               // no dot: a search
        is("", null);
        is(null, null);
        is("about:blank", null);
        is("chrome://settings", null);
        // what the address counts as: a site, with www. dropped
        String[] u = Usage.parseUrl(Usage.fromBar("www.youtube.com/shorts/x"));
        if (u == null || !u[0].equals("youtube.com") || !Usage.covers("site:youtube.com", null, Usage.fromBar("m.youtube.com"))) {
            System.out.println("FAIL www/subdomain");
            failed++;
        }
        if (failed > 0)
            System.exit(1);
        System.out.println("address bar (Java): 12 cases passed");
    }
}
