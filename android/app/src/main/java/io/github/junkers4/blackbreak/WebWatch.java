// Websites on the phone: an accessibility service that reads the address bar of the browser in front
// (Vanadium, Chrome, Firefox, Tor Browser, Brave, Edge, Samsung, DuckDuckGo...), so time is counted per
// site and a used-up site is left before its page has loaded. Chromium browsers on Android take no
// extensions, so this is the phone's stand-in for the browser extension. Off until the user turns it on
// in Settings > Accessibility; it reads only the address bar and the app in front, nothing leaves the phone.
package io.github.junkers4.blackbreak;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class WebWatch extends AccessibilityService {
    /** The address bar view ids, by browser; Chromium browsers share "url_bar". */
    private static final String[] BARS = {"url_bar", "mozac_browser_toolbar_url_view", "location_bar_edit_text",
        "url_field", "omnibarTextInput", "search_box", "address_bar_edit_text", "url"};
    /** Windows that are not "an app in front": the shade, keyboards, this app's own screens. */
    private static final List<String> NOT_FRONT = Arrays.asList("com.android.systemui", "android");

    static volatile WebWatch instance;
    private static volatile String front, url, urlPkg;
    private static volatile long seen;

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {}

    /** Is the service turned on in the system settings? */
    static boolean on(Context c) {
        String list = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null)
            return false;
        String me = new ComponentName(c, WebWatch.class).flattenToString();
        for (String s : TextUtils.split(list, ":"))
            if (s.equalsIgnoreCase(me))
                return true;
        return false;
    }

    /** The app in front as the accessibility events tell it, or null when the service is off. */
    static String front() {
        return instance == null ? null : front;
    }

    /** The address open in the browser pkg, or null when pkg is not a browser seen by the service. */
    static String url(String pkg) {
        return instance != null && pkg != null && pkg.equals(urlPkg) ? url : null;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null)
            return;
        String pkg = e.getPackageName().toString();
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !NOT_FRONT.contains(pkg)
            && !pkg.equals(getPackageName()) && !keyboard(pkg))
            front = pkg;
        AccessibilityNodeInfo root;
        try {
            root = getRootInActiveWindow();
        } catch (RuntimeException ex) {
            return;
        }
        if (root == null || root.getPackageName() == null || !pkg.equals(root.getPackageName().toString()))
            return;
        AccessibilityNodeInfo bar = bar(root, pkg);
        if (bar == null)
            return;
        if (bar.isFocused())
            return; // the user is typing: the bar holds a search or half an address
        String a = Usage.fromBar(bar.getText() == null ? null : bar.getText().toString());
        if (a == null)
            return;
        boolean changed = !a.equals(url) || !pkg.equals(urlPkg);
        url = a;
        urlPkg = pkg;
        seen = System.currentTimeMillis();
        if (changed)
            Limits.web(this, pkg, a, seen); // a used-up site is left before its page has loaded
    }

    private static AccessibilityNodeInfo bar(AccessibilityNodeInfo root, String pkg) {
        for (String id : BARS) {
            List<AccessibilityNodeInfo> found;
            try {
                found = root.findAccessibilityNodeInfosByViewId(pkg + ":id/" + id);
            } catch (RuntimeException ex) {
                continue;
            }
            if (found != null && !found.isEmpty())
                return found.get(0);
        }
        return null;
    }

    private boolean keyboard(String pkg) {
        String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return ime != null && ime.startsWith(pkg + "/");
    }

    /** Leaves a used-up site: back one page; home when going back has not helped (homeToo). */
    static void leave(boolean homeToo) {
        WebWatch s = instance;
        if (s == null)
            return;
        s.performGlobalAction(homeToo ? GLOBAL_ACTION_HOME : GLOBAL_ACTION_BACK);
        if (homeToo) {
            url = null;
            urlPkg = null;
        }
    }
}
