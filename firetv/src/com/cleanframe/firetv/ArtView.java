package com.cleanframe.firetv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import java.io.File;
import java.util.Calendar;
import java.util.List;

/**
 * The art slideshow: one picture at a time, full screen, changing slowly with a long cross-fade.
 * It is the home screen's background, the full-screen Art Mode and the screensaver.
 *
 * Pictures come from today's seasonal/holiday collection on the TV (see Seasons), or the
 * bundled CleanFrame photographs when none have been copied over. For the home screen it
 * also draws a frosted copy of the picture inside the dock (setGlass), so the glass always
 * matches whatever art is showing.
 */
final class ArtView extends View {
    /** How often the art changes; 0 means it stays on the chosen picture. */
    static final long[] INTERVALS = {5 * 60000L, 15 * 60000L, 60 * 60000L, 0L};
    static final String VERSION = "artVersion";

    static String intervalLabel(long ms) {
        if (ms <= 0) return "Stays on this picture";
        return "Changes every " + (ms >= 3600000 ? "hour" : (ms / 60000) + " minutes");
    }
    private static final long FADE = 2500;
    private static final int GLASS_W = 240, GLASS_H = 135;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint clockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint captionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    private List<File> owner;
    private int count;
    private int index;
    private Bitmap current, previous, currentGlass, previousGlass;
    private Rect currentSrc, previousSrc;
    private long fadeStart = -1;
    private String caption;
    private long captionUntil;
    private boolean showClock;
    private long interval;
    private volatile int loadToken;
    private int playlistDay = -1;

    private RectF glassStage;
    private float glassRadius;
    private final Path glassPath = new Path();
    private final RectF glassDst = new RectF();
    private final Rect glassSrc = new Rect();

    private final Runnable advance = new Runnable() {
        @Override public void run() {
            reloadIfNewDay();
            show(index + 1, false);
        }
    };
    private final Runnable minute = new Runnable() {
        @Override public void run() {
            if (showClock) invalidate();
            handler.postDelayed(this, 60000 - (System.currentTimeMillis() % 60000) + 50);
        }
    };

    ArtView(Context c) {
        super(c);
        loadPlaylist();
        showClock = Ui.prefs(c).getBoolean("artClock", true);
        interval = Ui.prefs(c).getLong("artInterval", INTERVALS[1]);
        clockPaint.setTypeface(Ui.face(c, 300));
        clockPaint.setColor(0xB3F4F4F1);
        clockPaint.setTextSize(44);
        clockPaint.setTextAlign(Paint.Align.RIGHT);
        clockPaint.setShadowLayer(16, 0, 2, 0x66000000);
        captionPaint.setTypeface(Ui.face(c, 400));
        captionPaint.setColor(0xE6F4F4F1);
        captionPaint.setTextSize(30);
        captionPaint.setShadowLayer(16, 0, 2, 0x80000000);
        setKeepScreenOn(true);
    }

    private void loadPlaylist() {
        owner = Wallpapers.ownerArt(getContext());
        count = owner.isEmpty() ? Wallpapers.IDS.length : owner.size();
        int saved = Ui.prefs(getContext()).getInt(owner.isEmpty() ? "artBundled" : "artIndex", owner.isEmpty() ? Wallpapers.current(getContext()) : 0);
        index = ((saved % count) + count) % count;
        playlistDay = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
    }

    /** A new day can start a holiday collection. */
    private void reloadIfNewDay() {
        if (Calendar.getInstance().get(Calendar.DAY_OF_YEAR) != playlistDay) {
            List<File> before = owner;
            loadPlaylist();
            if (!before.equals(owner)) index = -1;
        }
    }

    /** Draw the small art clock (full-screen Art Mode) or leave it to the home screen. */
    void setClockAllowed(boolean allowed) {
        clockAllowed = allowed;
        invalidate();
    }
    private boolean clockAllowed = true;

    /** Ask for a frosted copy of the art inside a rounded rectangle on the 1920 x 1080 stage. */
    void setGlass(RectF stage, float radius) {
        glassStage = stage;
        glassRadius = radius;
        invalidate();
    }

    void start() {
        reloadIfNewDay();
        if (current == null) show(index, false);
        else schedule();
        handler.removeCallbacks(minute);
        minute.run();
    }

    void stop() {
        handler.removeCallbacks(advance);
        handler.removeCallbacks(minute);
    }

    /** The art picker changed the collection or picture: start showing it now. */
    void reload() {
        interval = Ui.prefs(getContext()).getLong("artInterval", INTERVALS[1]);
        loadPlaylist();
        show(index, true);
    }

    void step(int delta) {
        reloadIfNewDay();
        show(index + delta, true);
    }

    void toggleClock() {
        showClock = !showClock;
        Ui.prefs(getContext()).edit().putBoolean("artClock", showClock).apply();
        flash(showClock ? "Clock on" : "Clock off");
    }

    void cycleInterval() {
        int i = 0;
        while (i < INTERVALS.length && INTERVALS[i] != interval) i++;
        interval = INTERVALS[(i + 1) % INTERVALS.length];
        Ui.prefs(getContext()).edit().putLong("artInterval", interval).apply();
        flash(intervalLabel(interval));
        schedule();
    }

    void flash(String text) {
        caption = text;
        captionUntil = SystemClock.uptimeMillis() + 3500;
        invalidate();
        postInvalidateDelayed(3600);
    }

    private void schedule() {
        handler.removeCallbacks(advance);
        if (interval > 0) handler.postDelayed(advance, interval);
    }

    private void show(int i, final boolean announce) {
        index = ((i % count) + count) % count;
        final int target = index;
        final int token = ++loadToken;
        Ui.prefs(getContext()).edit().putInt(owner.isEmpty() ? "artBundled" : "artIndex", index).apply();
        final List<File> list = owner;
        final float aspect = getWidth() > 0 ? getWidth() / (float) getHeight() : 16f / 9f;
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap b = list.isEmpty() ? Wallpapers.photo(getContext(), target) : Wallpapers.file(list.get(target));
                Rect src = b == null ? null : Wallpapers.crop(b, aspect);
                final Bitmap pic = b;
                final Rect picSrc = src;
                final Bitmap glass = b == null ? null : Frost.make(b, src, GLASS_W, GLASS_H);
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (token != loadToken) return;
                        if (pic == null) { schedule(); return; }
                        if (previous != null && previous != current) previous.recycle();
                        previous = current;
                        previousSrc = currentSrc;
                        previousGlass = currentGlass;
                        current = pic;
                        currentSrc = picSrc;
                        currentGlass = glass;
                        fadeStart = previous == null ? -1 : SystemClock.uptimeMillis();
                        if (announce) flash(name(target, list));
                        invalidate();
                        schedule();
                    }
                });
            }
        }, "art").start();
    }

    private static String name(int i, List<File> list) {
        if (list.isEmpty()) return Wallpapers.NAMES[i];
        String n = list.get(i).getName();
        int dot = n.lastIndexOf('.');
        n = dot > 0 ? n.substring(0, dot) : n;
        // Files are named like "03-hunters-in-the-snow-bruegel"; show "Hunters in the snow bruegel".
        n = n.replaceFirst("^\\d+[-_ ]", "").replace('-', ' ').replace('_', ' ');
        return n.isEmpty() ? n : Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF000000);
        dst.set(0, 0, getWidth(), getHeight());
        float t = 1f;
        if (fadeStart >= 0) {
            t = Math.min(1f, (SystemClock.uptimeMillis() - fadeStart) / (float) FADE);
            t = t * t * (3 - 2 * t);
        }
        boolean fading = previous != null && t < 1f && !previous.isRecycled();
        if (fading) {
            paint.setAlpha(255);
            c.drawBitmap(previous, previousSrc, dst, paint);
        }
        if (current != null) {
            paint.setAlpha(Math.round(255 * t));
            c.drawBitmap(current, currentSrc, dst, paint);
            paint.setAlpha(255);
        }

        float s = getWidth() / Ui.STAGE_W;
        if (glassStage != null && currentGlass != null) {
            c.save();
            c.scale(s, s);
            glassPath.reset();
            glassPath.addRoundRect(glassStage, glassRadius, glassRadius, Path.Direction.CW);
            c.clipPath(glassPath);
            glassDst.set(0, 0, Ui.STAGE_W, getHeight() / s);
            if (fading && previousGlass != null) {
                paint.setAlpha(255);
                c.drawBitmap(previousGlass, null, glassDst, paint);
            }
            paint.setAlpha(Math.round(255 * t));
            c.drawBitmap(currentGlass, null, glassDst, paint);
            paint.setAlpha(255);
            c.restore();
        }

        if (t < 1f) {
            postInvalidateOnAnimation();
        } else if (previous != null) {
            previous.recycle();
            previous = null;
            previousGlass = null;
        }
        if (showClock && clockAllowed) {
            c.save();
            c.scale(s, s);
            c.drawText(Ui.clock(Calendar.getInstance()), Ui.STAGE_W - 96, getHeight() / s - 84, clockPaint);
            c.restore();
        }
        if (caption != null && SystemClock.uptimeMillis() < captionUntil) {
            c.save();
            c.scale(s, s);
            c.drawText(caption, 96, getHeight() / s - 84, captionPaint);
            c.restore();
        }
    }
}
