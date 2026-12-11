package com.cleanframe.firetv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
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
 * Art Mode: one picture at a time, full screen, changing slowly with a long cross-fade.
 * Uses the owner's own art folder when it has pictures, otherwise the CleanFrame photographs.
 * Shared by ArtActivity and the ArtDream screensaver.
 */
final class ArtView extends View {
    static final long[] INTERVALS = {5 * 60000L, 15 * 60000L, 60 * 60000L};
    private static final long FADE = 2500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint clockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint captionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    private final List<File> owner;
    private final int count;
    private int index;
    private Bitmap current, previous;
    private Rect currentSrc, previousSrc;
    private long fadeStart = -1;
    private String caption;
    private long captionUntil;
    private boolean showClock;
    private long interval;
    private volatile int loadToken;

    private final Runnable advance = new Runnable() {
        @Override public void run() {
            show(index + 1, false);
        }
    };
    private final Runnable minute = new Runnable() {
        @Override public void run() {
            invalidate();
            handler.postDelayed(this, 60000 - (System.currentTimeMillis() % 60000) + 50);
        }
    };

    ArtView(Context c) {
        super(c);
        owner = Wallpapers.ownerArt(c);
        count = owner.isEmpty() ? Wallpapers.IDS.length : owner.size();
        index = owner.isEmpty() ? Wallpapers.current(c) : Ui.prefs(c).getInt("artIndex", 0) % count;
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
        setFocusable(true);
    }

    void start() {
        show(index, false);
        handler.removeCallbacks(minute);
        minute.run();
    }

    void stop() {
        handler.removeCallbacksAndMessages(null);
        loadToken++;
    }

    void step(int delta) {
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
        flash("Changes every " + (interval >= 3600000 ? "hour" : (interval / 60000) + " minutes"));
        schedule();
    }

    private void flash(String text) {
        caption = text;
        captionUntil = SystemClock.uptimeMillis() + 3500;
        invalidate();
        postInvalidateDelayed(3600);
    }

    private void schedule() {
        handler.removeCallbacks(advance);
        handler.postDelayed(advance, interval);
    }

    private void show(int i, final boolean announce) {
        index = ((i % count) + count) % count;
        final int target = index;
        final int token = ++loadToken;
        if (!owner.isEmpty()) Ui.prefs(getContext()).edit().putInt("artIndex", index).apply();
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap b = owner.isEmpty() ? Wallpapers.photo(getContext(), target) : Wallpapers.file(owner.get(target));
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (token != loadToken) { return; }
                        if (b == null) { schedule(); return; }
                        if (previous != null && previous != current) previous.recycle();
                        previous = current;
                        previousSrc = currentSrc;
                        current = b;
                        currentSrc = Wallpapers.crop(b, getWidth() > 0 ? getWidth() / (float) getHeight() : 16f / 9f);
                        fadeStart = previous == null ? -1 : SystemClock.uptimeMillis();
                        if (announce) flash(name(target));
                        invalidate();
                        schedule();
                    }
                });
            }
        }, "art").start();
    }

    private String name(int i) {
        if (owner.isEmpty()) return Wallpapers.NAMES[i];
        String n = owner.get(i).getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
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
        if (previous != null && t < 1f && !previous.isRecycled()) {
            paint.setAlpha(255);
            c.drawBitmap(previous, previousSrc, dst, paint);
        }
        if (current != null) {
            paint.setAlpha(Math.round(255 * t));
            c.drawBitmap(current, currentSrc, dst, paint);
            paint.setAlpha(255);
        }
        if (t < 1f) {
            postInvalidateOnAnimation();
        } else if (previous != null) {
            previous.recycle();
            previous = null;
        }
        float s = getWidth() / Ui.STAGE_W;
        if (showClock) {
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
