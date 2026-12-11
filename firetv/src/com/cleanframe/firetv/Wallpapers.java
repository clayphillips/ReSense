package com.cleanframe.firetv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The fifteen CleanFrame photographs (bundled from app/assets at build time) plus any
 * images the owner copies into the app's own "art" folder on the TV.
 */
final class Wallpapers {
    static final String[] IDS = {
        "misty", "cove", "forest", "valley", "night", "peaks", "bridge", "ridge",
        "golden", "summit", "goldcoast", "sydney", "amber", "mint", "alpine"
    };
    static final String[] NAMES = {
        "Misty coast", "Quiet cove", "Forest mist", "Mountain valley", "Desert stars",
        "Blue peaks", "Bridge at dusk", "Sunlit ridges", "Golden hour", "Sunlit summits",
        "Gold Coast dusk", "Sydney Harbour", "Amber hills", "Mint wave", "Alpine glow"
    };

    private static final String PREF = "wallpaper";

    private Wallpapers() {}

    static int current(Context c) {
        String id = Ui.prefs(c).getString(PREF, "cove");
        int i = Arrays.asList(IDS).indexOf(id);
        return i < 0 ? 1 : i;
    }

    static int next(Context c) {
        int i = (current(c) + 1) % IDS.length;
        Ui.prefs(c).edit().putString(PREF, IDS[i]).apply();
        return i;
    }

    /** Background photo; the source is 1920 x 1280 and CleanFrame uses its centred 1920 x 1080 crop. */
    static Bitmap photo(Context c, int i) {
        return asset(c, "wallpapers/" + IDS[i] + ".jpg", 1);
    }

    /** The pre-rendered "Dock Soft" glass field registered to the same centred crop. */
    static Bitmap glass(Context c, int i) {
        return asset(c, "materials/" + IDS[i] + "-study-soft.jpg", 1);
    }

    /** The source rectangle that gives the centred 16:9 crop of any bitmap. */
    static Rect crop(Bitmap b, float aspect) {
        int w = b.getWidth(), h = b.getHeight();
        if ((float) w / h > aspect) {
            int cw = Math.round(h * aspect);
            int x = (w - cw) / 2;
            return new Rect(x, 0, x + cw, h);
        }
        int ch = Math.round(w / aspect);
        int y = (h - ch) / 2;
        return new Rect(0, y, w, y + ch);
    }

    static Bitmap asset(Context c, String path, int sample) {
        InputStream in = null;
        try {
            in = c.getAssets().open(path);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    /** Owner art lives in /sdcard/Android/data/com.cleanframe.firetv/files/art (no permission needed). */
    static File artFolder(Context c) {
        File dir = c.getExternalFilesDir("art");
        if (dir != null && !dir.exists()) dir.mkdirs();
        return dir;
    }

    static List<File> ownerArt(Context c) {
        List<File> out = new ArrayList<File>();
        File dir = artFolder(c);
        if (dir == null) return out;
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName().toLowerCase();
            if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))) {
                out.add(f);
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Decodes an owner image at no more than roughly twice the 1920 x 1080 stage. */
    static Bitmap file(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int sample = 1;
        while (o.outWidth / (sample * 2) >= 1920 && o.outHeight / (sample * 2) >= 1080) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), d);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
