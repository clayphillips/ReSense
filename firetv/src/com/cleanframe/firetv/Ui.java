package com.cleanframe.firetv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;

/** Shared look: the bundled Geist face at a few weights, CleanFrame's ink colours and preferences. */
final class Ui {
    static final int INK = 0xFFF4F4F1;
    static final int INK_SOFT = 0xCCF4F4F1;
    static final int INK_FAINT = 0x8CF4F4F1;
    static final int SOLID = 0xFFF3F3EF;
    static final int SOLID_INK = 0xFF141618;

    /** The UI is designed on a 1920 x 1080 stage and scaled to the real view size. */
    static final float STAGE_W = 1920f;
    static final float STAGE_H = 1080f;

    private static Typeface regular, medium, light;

    private Ui() {}

    static Typeface face(Context c, int weight) {
        if (weight >= 500) {
            if (medium == null) medium = load(c, 500);
            return medium;
        }
        if (weight <= 300) {
            if (light == null) light = load(c, 300);
            return light;
        }
        if (regular == null) regular = load(c, 400);
        return regular;
    }

    private static Typeface load(Context c, int weight) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Typeface t = new Typeface.Builder(c.getAssets(), "fonts/Geist-Variable.ttf")
                        .setFontVariationSettings("'wght' " + weight)
                        .build();
                if (t != null) return t;
            }
            return Typeface.createFromAsset(c.getAssets(), "fonts/Geist-Variable.ttf");
        } catch (RuntimeException e) {
            return Typeface.create(Typeface.SANS_SERIF, weight >= 500 ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("cleanframe", Context.MODE_PRIVATE);
    }

    /** The name iPhones and Windows show when they look for this TV. */
    static String tvName(Context c) {
        String name = null;
        try {
            name = Settings.Global.getString(c.getContentResolver(), "device_name");
        } catch (RuntimeException ignored) {
        }
        if (name == null || name.trim().isEmpty()) name = Build.MODEL;
        return name;
    }

    static String clock(java.util.Calendar now) {
        int h = now.get(java.util.Calendar.HOUR);
        if (h == 0) h = 12;
        int m = now.get(java.util.Calendar.MINUTE);
        return h + ":" + (m < 10 ? "0" : "") + m;
    }

    /** Art Mode turns the screen down (less power, gentler on the panel); home restores it. */
    static final float ART_BRIGHTNESS = 0.7f;   // share of the TV's own brightness setting
    static void artBrightness(android.view.Window w, boolean art) {
        if (w == null) return;
        android.view.WindowManager.LayoutParams lp = w.getAttributes();
        float level = 0.75f;
        try {
            level = android.provider.Settings.System.getInt(w.getContext().getContentResolver(),
                    android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (Exception ignored) { }
        lp.screenBrightness = art ? Math.max(0.15f, level * ART_BRIGHTNESS)
                : android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        w.setAttributes(lp);
    }
}
