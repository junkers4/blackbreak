// The one screen, in pixels: status, the pause buttons, the call switch, the apps a break never
// covers, and the setup steps.
package io.github.junkers4.blackbreak;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public final class MainActivity extends Activity {
    private static final long MENU_PAUSE = 1, MENU_CANCEL = 2, MENU_SETTINGS = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Item status, setup, cancel, call, media, apps, usage, test, today;
    private LinearLayout appList, limitList, pickList, siteList, minuteList;
    private Item countSwitch, todayUse, todaySites, addLimit, addSite, limitNote, webSetup, restricted, appInfo;
    private android.widget.EditText siteField;
    private String limitsShown = "", picked;
    private final List<Item> appRows = new ArrayList<>();
    private final List<Item> toggles = new ArrayList<>();
    private final List<Item> pauses = new ArrayList<>();
    private int unit;
    private boolean updatingSwitch, asked;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getActionBar() != null)
            getActionBar().hide(); // the screen draws its own title
        getWindow().setStatusBarColor(Pixel.NAVY);
        getWindow().setNavigationBarColor(Pixel.NAVY);
        float d = getResources().getDisplayMetrics().density;
        unit = Math.max(2, Math.round(d * 2.2f));
        int gap = Math.round(d * 12);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(gap, Math.round(d * 40), gap, gap * 2);
        column.addView(new Banner(this));

        status = new Item(this, "", Pixel.WHITE, Item.CARD);
        column.addView(status, lp(gap));
        setup = new Item(this, "Allow BlackBreak to show over other apps", Pixel.GOLD, Item.ROW);
        setup.pos = Item.SINGLE;
        setup.action = () -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            android.net.Uri.parse("package:" + getPackageName())));
        column.addView(setup, lp(gap));

        column.addView(new Item(this, "Pause", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        String[] labels = {"Pause 30 min", "Pause 1 hour", "Pause 2 hours", "Pause 3 hours"};
        int[] minutes = {30, 60, 120, 180};
        for (int i = 0; i < 4; i++) {
            final int min = minutes[i];
            Item b = new Item(this, labels[i], Pixel.WHITE, Item.ROW);
            b.pos = i == 0 ? Item.FIRST : Item.MIDDLE;
            b.action = () -> {
                BreakService s = BreakService.instance;
                if (s != null)
                    s.pause(min);
                refresh();
            };
            pauses.add(b);
            column.addView(b, lp(0));
        }
        cancel = new Item(this, "Cancel pause", Pixel.WHITE, Item.ROW);
        cancel.pos = Item.LAST;
        cancel.action = () -> {
            BreakService s = BreakService.instance;
            if (s != null)
                s.cancelPause();
            refresh();
        };
        column.addView(cancel, lp(gap / 2));
        column.addView(new Item(this, "One pause per day, up to 3 hours.", Pixel.DIM, Item.PLAIN), lp(gap));

        column.addView(new Item(this, "Calls", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        call = toggle(Options.CALL, "Wait with the break during a call", Item.SINGLE);
        column.addView(call, lp(gap / 2));
        column.addView(new Item(this, "A break waits at most 3 hours. Phone calls always wait.", Pixel.DIM, Item.PLAIN), lp(gap));

        column.addView(new Item(this, "Busy", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        media = toggle(Options.MEDIA, "Wait while music or video is playing", Item.SINGLE);
        column.addView(media, lp(gap));

        column.addView(new Item(this, "Apps", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        apps = new Item(this, "", Pixel.WHITE, Item.ROW);
        apps.pos = Item.SINGLE;
        apps.action = () -> {
            if (appList.getVisibility() == View.VISIBLE) {
                appList.setVisibility(View.GONE);
            } else {
                if (appList.getChildCount() == 0)
                    listApps();
                appList.setVisibility(View.VISIBLE);
            }
            refresh();
        };
        column.addView(apps, lp(gap / 2));
        appList = new LinearLayout(this);
        appList.setOrientation(LinearLayout.VERTICAL);
        appList.setVisibility(View.GONE);
        column.addView(appList, lp(gap / 2));
        usage = new Item(this, "Allow usage access, so BlackBreak knows which app is on screen", Pixel.GOLD, Item.ROW);
        usage.pos = Item.SINGLE;
        usage.action = () -> {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            }
        };
        column.addView(usage, lp(gap / 2));
        restrictedHint(column, gap);
        column.addView(new Item(this, "While a chosen app is on screen, the break waits for it and never covers it. Good for navigation.", Pixel.DIM, Item.PLAIN), lp(gap));

        limitsSection(column, gap);

        column.addView(new Item(this, "Reminders", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        column.addView(toggle(Options.WARNING, "Show Break in 10 s before a break", Item.FIRST), lp(0));
        column.addView(toggle(Options.VIBRATE, "Short buzz when a break ends", Item.LAST), lp(gap));

        column.addView(new Item(this, "Try it", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        test = new Item(this, "Test break, 5 s", Pixel.WHITE, Item.ROW);
        test.pos = Item.SINGLE;
        test.action = () -> {
            BreakService s = BreakService.instance;
            if (s != null) {
                long now = System.currentTimeMillis();
                s.showTestBreak(now + 5000, now + 8000);
            }
        };
        column.addView(test, lp(gap));

        column.addView(new Item(this, "Today", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        today = new Item(this, "", Pixel.WHITE, Item.ROW);
        today.pos = Item.SINGLE;
        column.addView(today, lp(gap));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Pixel.NAVY);
        scroll.addView(column);
        setContentView(scroll);
    }

    // A switch row bound to a preference; off unless the option defaults to on.
    private Item toggle(String key, String label, int pos) {
        Item t = new Item(this, label, Pixel.WHITE, Item.SWITCH);
        t.pos = pos;
        t.key = key;
        t.action = () -> {
            if (updatingSwitch)
                return;
            t.checked = !t.checked;
            Options.prefs(this).edit().putBoolean(key, t.checked).apply();
            t.invalidate();
        };
        toggles.add(t);
        return t;
    }

    // A switch row per app with a launcher icon, navigation apps first.
    private void listApps() {
        List<String> pkgs = Apps.listable(this);
        for (int i = 0; i < pkgs.size(); i++) {
            final String pkg = pkgs.get(i);
            Item t = new Item(this, Apps.label(this, pkg), Pixel.WHITE, Item.SWITCH);
            t.pos = pkgs.size() == 1 ? Item.SINGLE : i == 0 ? Item.FIRST : i == pkgs.size() - 1 ? Item.LAST : Item.MIDDLE;
            t.key = pkg;
            t.action = () -> {
                t.checked = !t.checked;
                Apps.choose(this, pkg, t.checked);
                t.invalidate();
                refresh();
            };
            appRows.add(t);
            appList.addView(t, lp(0));
        }
    }

    // Limits: count the time per app, today's apps, the limits, and adding one (app, then minutes).
    private void limitsSection(LinearLayout column, int gap) {
        column.addView(new Item(this, "Limits", Pixel.GOLD, Item.HEAD), lp(gap / 2));
        countSwitch = toggle(Limits.ON, tr("Count time per app and website", "Počítať čas v appkách a na weboch"), Item.SINGLE);
        column.addView(countSwitch, lp(gap / 2));
        todayUse = new Item(this, "", Pixel.WHITE, Item.CARD);
        column.addView(todayUse, lp(gap / 2));
        todaySites = new Item(this, "", Pixel.WHITE, Item.CARD);
        column.addView(todaySites, lp(gap / 2));
        webSetup = new Item(this, tr("Allow BlackBreak to read the browser's address (Accessibility), for websites",
            "Povoľ BlackBreaku čítať adresu v prehliadači (Dostupnosť), kvôli webom"), Pixel.GOLD, Item.ROW);
        webSetup.pos = Item.SINGLE;
        webSetup.action = () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        column.addView(webSetup, lp(gap / 2));
        limitList = new LinearLayout(this);
        limitList.setOrientation(LinearLayout.VERTICAL);
        column.addView(limitList, lp(gap / 2));
        addLimit = new Item(this, "Add a limit", Pixel.WHITE, Item.ROW);
        addLimit.pos = Item.FIRST;
        addLimit.action = () -> {
            boolean open = pickList.getVisibility() == View.VISIBLE;
            closePickers();
            if (!open) {
                if (pickList.getChildCount() == 0)
                    listPick();
                pickList.setVisibility(View.VISIBLE);
            }
            refresh();
        };
        column.addView(addLimit, lp(0));
        addSite = new Item(this, "", Pixel.WHITE, Item.ROW);
        addSite.pos = Item.LAST;
        addSite.action = () -> {
            boolean open = siteList.getVisibility() == View.VISIBLE;
            closePickers();
            if (!open) {
                listSites();
                siteList.setVisibility(View.VISIBLE);
            }
            refresh();
        };
        column.addView(addSite, lp(gap / 2));
        pickList = new LinearLayout(this);
        pickList.setOrientation(LinearLayout.VERTICAL);
        pickList.setVisibility(View.GONE);
        column.addView(pickList, lp(gap / 2));
        siteList = new LinearLayout(this);
        siteList.setOrientation(LinearLayout.VERTICAL);
        siteList.setVisibility(View.GONE);
        column.addView(siteList, lp(gap / 2));
        minuteList = new LinearLayout(this);
        minuteList.setOrientation(LinearLayout.VERTICAL);
        minuteList.setVisibility(View.GONE);
        String[] labels = {"5 min a day", "15 min a day", "30 min a day", "1 hour a day", "2 hours a day", "3 hours a day"};
        long[] minutes = {5, 15, 30, 60, 120, 180};
        for (int i = 0; i < labels.length; i++) {
            final long min = minutes[i];
            Item m = new Item(this, labels[i], Pixel.WHITE, Item.ROW);
            m.pos = i == 0 ? Item.FIRST : i == labels.length - 1 ? Item.LAST : Item.MIDDLE;
            m.action = () -> {
                String r = Limits.setTarget(this, picked, min);
                limitNote.setText("tomorrow".equals(r) ? "Higher than today's limit: it holds from tomorrow."
                    : r == null ? "This cannot get a limit." : "The limit holds now.");
                minuteList.setVisibility(View.GONE);
                refresh();
            };
            minuteList.addView(m, lp(0));
        }
        column.addView(minuteList, lp(gap / 2));
        limitNote = new Item(this, "When the minutes of a limit are used up, the app is closed until midnight, "
            + "a website is left (the browser goes back a page). A lower limit holds at once, a higher one, or removing one, from tomorrow. Tap a limit to remove it.",
            Pixel.DIM, Item.PLAIN);
        column.addView(limitNote, lp(gap));
    }

    // The launcher apps, without those a limit never closes (the dialer, Settings, the home screen).
    private void listPick() {
        List<String> pkgs = new ArrayList<>(Apps.listable(this));
        pkgs.removeAll(Limits.never(this));
        for (int i = 0; i < pkgs.size(); i++) {
            final String pkg = pkgs.get(i);
            Item t = new Item(this, Apps.label(this, pkg), Pixel.WHITE, Item.ROW);
            t.pos = pkgs.size() == 1 ? Item.SINGLE : i == 0 ? Item.FIRST : i == pkgs.size() - 1 ? Item.LAST : Item.MIDDLE;
            t.action = () -> {
                picked = "app:" + pkg;
                pickList.setVisibility(View.GONE);
                minuteList.setVisibility(View.VISIBLE);
                limitNote.setText("A limit for " + Apps.label(this, pkg) + ":");
                refresh();
            };
            pickList.addView(t, lp(0));
        }
    }

    private static String tr(String en, String sk) {
        return Limits.slovak() ? sk : en;
    }

    private void closePickers() {
        pickList.setVisibility(View.GONE);
        siteList.setVisibility(View.GONE);
        minuteList.setVisibility(View.GONE);
        hideKeyboard();
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager im =
            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null && siteField != null)
            im.hideSoftInputFromWindow(siteField.getWindowToken(), 0);
    }

    // "Restricted setting": Android refuses usage access and accessibility to an app installed from a
    // file until it is allowed in App info, menu, "Allow restricted settings".
    private void restrictedHint(LinearLayout column, int gap) {
        restricted = new Item(this, tr("Android says Restricted setting? Open App info, tap the menu (three dots) "
            + "at the top, Allow restricted settings, then try again.",
            "Android píše Obmedzené nastavenie? Otvor Info o aplikácii, hore ponuku (tri bodky), "
            + "Povoliť obmedzené nastavenia, potom to skús znova."), Pixel.DIM, Item.PLAIN);
        column.addView(restricted, lp(gap / 2));
        appInfo = new Item(this, tr("Open App info", "Otvoriť Info o aplikácii"), Pixel.WHITE, Item.ROW);
        appInfo.pos = Item.SINGLE;
        appInfo.action = () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:" + getPackageName())));
        column.addView(appInfo, lp(gap / 2));
    }

    // A website limit: the whole web, today's sites, or a site typed in.
    private void listSites() {
        siteList.removeAllViews();
        List<String> keys = new ArrayList<>();
        keys.add("web");
        keys.addAll(Limits.siteKeys(this, 12));
        for (int i = 0; i < keys.size(); i++) {
            final String key = keys.get(i);
            Item t = new Item(this, Limits.name(this, key), Pixel.WHITE, Item.ROW);
            t.pos = i == 0 ? Item.FIRST : Item.MIDDLE;
            t.action = () -> pickMinutes(key);
            siteList.addView(t, lp(0));
        }
        siteField = new android.widget.EditText(this);
        siteField.setSingleLine(true);
        siteField.setHint(tr("or type: youtube.com", "alebo napíš: youtube.com"));
        siteField.setTextColor(Pixel.WHITE);
        siteField.setHintTextColor(Pixel.LOW_BLUE);
        siteField.setTypeface(android.graphics.Typeface.MONOSPACE);
        siteField.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        siteField.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        box.setColor(Pixel.BG);
        box.setStroke(unit, Pixel.BLUE);
        siteField.setBackground(box);
        siteField.setPadding(unit * 5, unit * 4, unit * 5, unit * 4);
        siteList.addView(siteField, lp(0));
        Item ok = new Item(this, tr("Limit this site", "Limit pre tento web"), Pixel.WHITE, Item.ROW);
        ok.pos = Item.LAST;
        Runnable typed = () -> {
            String text = siteField.getText().toString().trim();
            String v = text.replaceFirst("^[a-zA-Z]+://", "").replaceFirst("/+$", "");
            String key = v.isEmpty() ? null : Usage.targetKey((v.contains("/") ? "page:" : "site:") + v);
            if (key == null) {
                limitNote.setText(tr("Type a site like youtube.com.", "Napíš web, napríklad youtube.com."));
                return;
            }
            hideKeyboard();
            pickMinutes(key);
        };
        ok.action = typed;
        siteField.setOnEditorActionListener((v, id, ev) -> {
            typed.run();
            return true;
        });
        siteList.addView(ok, lp(0));
    }

    private void pickMinutes(String key) {
        picked = key;
        siteList.setVisibility(View.GONE);
        minuteList.setVisibility(View.VISIBLE);
        limitNote.setText(tr("A limit for ", "Limit pre ") + Limits.name(this, key) + ":");
        refresh();
    }

    private void refreshLimits() {
        boolean on = Limits.on(this);
        addLimit.setEnabled(on);
        addSite.setEnabled(on);
        addLimit.setText(pickList.getVisibility() == View.VISIBLE ? "Cancel" : "Add an app limit");
        addSite.setText(siteList.getVisibility() == View.VISIBLE ? tr("Cancel", "Zrušiť")
            : tr("Add a website limit", "Pridať limit na web"));
        boolean web = WebWatch.on(this);
        webSetup.setVisibility(on && !web ? View.VISIBLE : View.GONE);
        todayUse.setVisibility(on ? View.VISIBLE : View.GONE);
        todaySites.setVisibility(on && web ? View.VISIBLE : View.GONE);
        if (!on)
            return;
        List<String> top = Limits.today(this, 5);
        todayUse.setText(top.isEmpty() ? "Today: nothing counted yet" : "Today: " + android.text.TextUtils.join(", ", top));
        List<String> sites = Limits.sites(this, 5);
        todaySites.setText(sites.isEmpty() ? tr("Websites today: none yet", "Weby dnes: zatiaľ nič")
            : tr("Websites today: ", "Weby dnes: ") + android.text.TextUtils.join(", ", sites));
        Usage u = Limits.usage(this);
        java.util.Map<String, Long> lim = u.limits();
        java.util.Map<String, Usage.Pending> pend = u.pending();
        java.util.Set<String> keys = new java.util.TreeSet<>(lim.keySet());
        keys.addAll(pend.keySet());
        List<String> texts = new ArrayList<>();
        List<String> pkgs = new ArrayList<>();
        for (String k : keys) {
            if (k.startsWith("app:") && Limits.never(this).contains(k.substring(4)))
                continue;
            String pkg = k;
            Long min = lim.get(k);
            Usage.Pending p = pend.get(k);
            String t = Limits.name(this, k) + ": " + (min == null ? "no limit yet" : min + " min a day")
                + ", used " + Limits.duration(u.used(k));
            if (p != null)
                t += p.minutes == null ? ", no limit from tomorrow" : ", " + p.minutes + " min from tomorrow";
            texts.add(t);
            pkgs.add(pkg);
        }
        String sig = android.text.TextUtils.join("|", texts);
        if (sig.equals(limitsShown))
            return;
        limitsShown = sig;
        limitList.removeAllViews();
        for (int i = 0; i < texts.size(); i++) {
            final String pkg = pkgs.get(i);
            Item row = new Item(this, texts.get(i), Pixel.WHITE, Item.ROW);
            row.pos = texts.size() == 1 ? Item.SINGLE : i == 0 ? Item.FIRST : i == texts.size() - 1 ? Item.LAST : Item.MIDDLE;
            row.action = () -> {
                Limits.setTarget(this, pkg, null);
                limitNote.setText("Removed from tomorrow. Today the limit still holds.");
                refresh();
            };
            limitList.addView(row, lp(0));
        }
    }

    private static LinearLayout.LayoutParams lp(int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = bottom;
        return p;
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    // The break is a window over other apps; that is the one permission it needs.
    private boolean allowed() {
        return Settings.canDrawOverlays(this);
    }

    private void refresh() {
        // the service starts with the app once it is allowed, and again after a restart
        if (allowed() && BreakService.instance == null)
            startForegroundService(new Intent(this, BreakService.class));
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED && !asked) {
            asked = true;
            requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        BreakService svc = BreakService.instance;
        DateFormat clock = DateFormat.getTimeInstance(DateFormat.SHORT);
        setup.setVisibility(allowed() ? View.GONE : View.VISIBLE);
        List<String> names = new ArrayList<>();
        for (String pkg : Apps.chosen(this))
            names.add(Apps.label(this, pkg));
        java.util.Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        apps.setText(appList.getVisibility() == View.VISIBLE ? "Done"
            : names.isEmpty() ? "Choose apps a break never covers" : "Never covers: " + android.text.TextUtils.join(", ", names));
        usage.setVisibility((!names.isEmpty() || Limits.on(this)) && !Apps.allowed(this) ? View.VISIBLE : View.GONE);
        refreshLimits();
        boolean blocked = usage.getVisibility() == View.VISIBLE || webSetup.getVisibility() == View.VISIBLE;
        restricted.setVisibility(blocked ? View.VISIBLE : View.GONE);
        appInfo.setVisibility(blocked ? View.VISIBLE : View.GONE);
        if (svc == null) {
            status.setText(allowed() ? "BlackBreak is starting" : "BlackBreak is off");
            for (Item p : pauses)
                p.setEnabled(false);
            cancel.setEnabled(false);
            call.setEnabled(false);
            media.setEnabled(false);
            test.setEnabled(false);
            syncSwitches();
            return;
        }
        Scheduler s = svc.scheduler();
        long phase = Native.get(s.buf, 0);
        if (phase == 3)
            status.setText("Paused until " + clock.format(new Date(Native.get(s.buf, 5))));
        else if (phase == 2)
            status.setText("Break in progress");
        else if (svc.held() && Options.busy != null)
            status.setText("The break waits for " + Options.busy);
        else
            status.setText("Next break at " + clock.format(new Date(Native.get(s.buf, 2))));
        long menu = Native.menu(s.buf);
        for (Item p : pauses)
            p.setEnabled((menu & MENU_PAUSE) != 0);
        cancel.setEnabled((menu & MENU_CANCEL) != 0);
        // the switches that change what the next break waits for are fixed while a break is on
        boolean settings = (menu & MENU_SETTINGS) != 0;
        call.setEnabled(settings && !svc.held());
        media.setEnabled(settings && !svc.held());
        test.setEnabled(phase == 0);
        for (Item a : appRows)
            a.setEnabled(settings);
        syncSwitches();
    }

    private void syncSwitches() {
        SharedPreferences prefs = Options.prefs(this);
        updatingSwitch = true;
        for (Item t : toggles) {
            boolean on = prefs.getBoolean(t.key, t.key.equals(Options.WARNING));
            if (t.checked != on) {
                t.checked = on;
                t.invalidate();
            }
        }
        updatingSwitch = false;
        java.util.Set<String> chosen = Apps.chosen(this);
        for (Item a : appRows) {
            boolean on = chosen.contains(a.key);
            if (a.checked != on) {
                a.checked = on;
                a.invalidate();
            }
        }
        today.setText("Breaks taken: " + Options.breaksToday(this));
    }

    // The title: the eye, the name and the rule.
    private final class Banner extends View {
        private final Paint paint = new Paint();

        Banner(Context context) {
            super(context);
            paint.setAntiAlias(false);
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), unit * 46);
        }

        @Override
        protected void onDraw(Canvas c) {
            int eye = unit * 2;
            Pixel.eye(c, paint, 0, unit * 2, eye);
            int title = Math.max(2, (getWidth() - eye * 16 - unit * 4) / (10 * Pixel.CELL));
            title = Math.min(title, unit * 2);
            int x = eye * 16 + unit * 4;
            Pixel.text(c, paint, "BlackBreak", x, unit * 2, title, Pixel.GOLD, true);
            int sub = Math.max(1, title / 2);
            Pixel.text(c, paint, "30 s every 20 min.", x, unit * 2 + Pixel.ROWS * title + unit * 2, sub, Pixel.DIM, false);
            Pixel.text(c, paint, "No skip.", x, unit * 2 + Pixel.ROWS * title + unit * 2 + Pixel.LEADING * sub, sub, Pixel.DIM, false);
        }
    }

    // A block of pixel text: plain, a heading, the status card, or a row of a group (a button or a switch).
    private final class Item extends View {
        static final int PLAIN = 0, HEAD = 1, CARD = 2, ROW = 3, SWITCH = 4;
        static final int SINGLE = 0, FIRST = 1, MIDDLE = 2, LAST = 3;

        private final Paint paint = new Paint();
        private final int color, kind;
        private String text;
        private List<String> lines = new ArrayList<>();
        Runnable action;
        String key;
        int pos = SINGLE;
        boolean checked;
        private boolean down;

        Item(Context context, String text, int color, int kind) {
            super(context);
            this.text = text;
            this.color = color;
            this.kind = kind;
            paint.setAntiAlias(false);
            if (kind == ROW || kind == SWITCH)
                setClickable(true);
            setDefaultFocusHighlightEnabled(false); // the pressed row turns red itself
        }

        void setText(String t) {
            if (t.equals(text))
                return;
            text = t;
            requestLayout();
            invalidate();
        }

        @Override
        public void setEnabled(boolean e) {
            if (e != isEnabled()) {
                super.setEnabled(e);
                invalidate();
            }
        }

        private int pad() {
            return kind == PLAIN || kind == HEAD ? 0 : unit * 5;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int reserve = kind == SWITCH ? unit * 16 : 0;
            int cols = Math.max(4, (w - 2 * pad() - reserve) / (Pixel.CELL * unit));
            lines = Pixel.wrap(text, cols);
            int rows = lines.size() * (Pixel.ROWS + 2) - 2;
            int extra = kind == PLAIN ? 0 : kind == HEAD ? unit * 4 : unit * 2;
            setMeasuredDimension(w, rows * unit + 2 * pad() + extra);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!isClickable() || !isEnabled())
                return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = true;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    down = false;
                    invalidate();
                    if (e.getX() >= 0 && e.getX() <= getWidth() && e.getY() >= 0 && e.getY() <= getHeight() && action != null)
                        action.run();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    down = false;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            boolean on = isEnabled();
            int ink = on ? color : Pixel.LOW_BLUE;
            if (kind == CARD) {
                Pixel.box(c, paint, 0, 0, w, h, unit, Pixel.BG, Pixel.BLUE, Pixel.BLUE);
            } else if (kind == ROW || kind == SWITCH) {
                int t = unit;
                Pixel.rect(c, paint, down ? Pixel.RED : Pixel.BG, 0, 0, w, h);
                Pixel.rect(c, paint, Pixel.BLUE, 0, 0, t, h);
                Pixel.rect(c, paint, Pixel.BLUE, w - t, 0, t, h);
                if (pos == SINGLE || pos == FIRST)
                    Pixel.rect(c, paint, Pixel.BLUE, 0, 0, w, t);
                if (pos == SINGLE || pos == LAST)
                    Pixel.rect(c, paint, Pixel.BLUE, 0, h - t, w, t);
                else
                    Pixel.rect(c, paint, 0xFF1C1C6C, t, h - t, w - 2 * t, t);
            }
            float y = pad() + (kind == PLAIN || kind == HEAD ? 0 : unit);
            for (String line : lines) {
                Pixel.text(c, paint, line, pad(), y - unit * 2, unit, down && kind == ROW ? Pixel.GOLD : ink, kind == HEAD && on);
                y += (Pixel.ROWS + 2) * unit;
            }
            if (kind == HEAD)
                Pixel.rect(c, paint, Pixel.BLUE, 0, h - unit, w, unit);
            if (kind == SWITCH) {
                int sw = unit * 12, sh = unit * 6;
                float x = w - pad() - sw, top = (h - sh) / 2f;
                Pixel.box(c, paint, x, top, sw, sh, unit, Pixel.NAVY, Pixel.BLUE, Pixel.BLUE);
                int knob = on ? (checked ? Pixel.GREEN : 0xFF8C8C9C) : Pixel.LOW_BLUE;
                Pixel.rect(c, paint, knob, checked ? x + sw - unit * 6 : x + unit * 2, top + unit * 2, unit * 4, sh - unit * 4);
            }
        }
    }
}
