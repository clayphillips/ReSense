package com.cleanframe.firetv;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/** Helpers for the secondary screens, sized on the same 1920 x 1080 stage as the home screen. */
final class Screens {
    private Screens() {}

    static float k(Activity a) {
        return a.getResources().getDisplayMetrics().widthPixels / Ui.STAGE_W;
    }

    static int px(Activity a, float stage) {
        return Math.round(stage * k(a));
    }

    static void fullscreen(Activity a) {
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    /** The current photograph's frosted field, darkened, as a quiet backdrop. */
    static Drawable backdrop(Activity a) {
        Bitmap glass = Wallpapers.glass(a, Wallpapers.current(a));
        if (glass == null) return new ColorDrawable(0xFF15191B);
        BitmapDrawable b = new BitmapDrawable(a.getResources(), glass);
        return new LayerDrawable(new Drawable[]{b, new ColorDrawable(0x8C0C0E10)});
    }

    static TextView text(Activity a, String s, float size, int weight, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k(a));
        t.setTypeface(Ui.face(a, weight));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.18f);
        return t;
    }

    static GradientDrawable panel(Activity a, int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius * k(a));
        if (stroke != 0) g.setStroke(Math.max(1, px(a, 1.5f)), stroke);
        return g;
    }

    /** A remote-friendly pill button: light glass at rest, solid when focused. */
    static TextView button(Activity a, String label) {
        TextView b = text(a, label, 32, 500, Ui.INK);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setClickable(true);
        int padH = px(a, 44), padV = px(a, 22);
        b.setPadding(padH, padV, padH, padV);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, panel(a, Ui.SOLID, 0, 999));
        bg.addState(new int[]{}, panel(a, 0x29FFFFFF, 0x33FFFFFF, 999));
        b.setBackground(bg);
        b.setTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{Ui.SOLID_INK, Ui.INK}));
        return b;
    }
}
