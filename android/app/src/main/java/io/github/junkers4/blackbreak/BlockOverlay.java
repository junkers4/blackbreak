// The limit screen, `TIME'S UP`: a pixel screen over everything for a few seconds after a used-up app
// was sent home and closed. A tap takes it away at once; nothing under it is reached.
package io.github.junkers4.blackbreak;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

final class BlockOverlay {
    private final WindowManager wm;
    private final Screen view;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hide = this::hide;
    private String title = "", line1 = "", line2 = "";
    private boolean shown;

    BlockOverlay(Context context, WindowManager wm) {
        this.wm = wm;
        this.view = new Screen(context);
    }

    boolean isShown() {
        return shown;
    }

    void show(String title, String line1, String line2, long ms) {
        this.title = title;
        this.line1 = line1;
        this.line2 = line2;
        view.invalidate();
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, ms);
        if (shown)
            return;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.OPAQUE);
        if (android.os.Build.VERSION.SDK_INT >= 28)
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try {
            wm.addView(view, p);
            shown = true;
        } catch (RuntimeException e) {
            shown = false; // no "show over other apps": the app is closed all the same
        }
    }

    void hide() {
        handler.removeCallbacks(hide);
        if (!shown)
            return;
        shown = false;
        try {
            wm.removeViewImmediate(view);
        } catch (RuntimeException ignored) {
        }
    }

    private final class Screen extends View {
        private final Paint paint = new Paint();

        Screen(Context context) {
            super(context);
            paint.setAntiAlias(false);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP)
                hide();
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            Pixel.rect(c, paint, Pixel.BG, 0, 0, w, h);
            int longest = Math.max(line1.length(), line2.length());
            int px = Math.max(2, Math.min(h / 150, w * 8 / 10 / (Math.max(1, longest) * Pixel.CELL)));
            int big = Math.max(px, Math.min(px * 2, w * 8 / 10 / (Math.max(1, title.length()) * Pixel.CELL)));
            int pe = Math.max(4, w / 40);
            Pixel.eyeAnim(c, paint, (w - 16 * pe) / 2f, h * 0.16f, pe, 0, 0, true);
            float y = h * 0.40f;
            Pixel.text(c, paint, title, (w - Pixel.width(title, big)) / 2f, y, big, Pixel.GOLD, true);
            y += (Pixel.ROWS + 6) * big;
            for (String l : new String[] {line1, line2}) {
                Pixel.text(c, paint, l, (w - Pixel.width(l, px)) / 2f, y, px, Pixel.WHITE, true);
                y += (Pixel.ROWS + 5) * px;
            }
            int frame = Math.max(2, px), inset = w * 3 / 100;
            Pixel.rect(c, paint, Pixel.RED, inset, inset, w - 2 * inset, frame);
            Pixel.rect(c, paint, Pixel.RED, inset, h - inset - frame, w - 2 * inset, frame);
            Pixel.rect(c, paint, Pixel.RED, inset, inset, frame, h - 2 * inset);
            Pixel.rect(c, paint, Pixel.RED, w - inset - frame, inset, frame, h - 2 * inset);
        }
    }
}
