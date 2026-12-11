package com.cleanframe.firetv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import java.util.Calendar;

/**
 * The CleanFrame home screen drawn on one canvas: photograph, clock, three small controls
 * at the top right and a frosted dock with four large tiles. Everything is laid out on a
 * 1920 x 1080 stage and scaled, so it looks the same at any output size.
 */
final class HomeView extends View {
    interface Actions {
        void onTile(int index);
        void onControl(int index);
    }

    static final String[] LABELS = {"Apple TV", "YouTube TV", "Art Mode", "Screen Share"};
    private static final int[] ICONS = {R.drawable.ic_appletv, R.drawable.ic_youtube, R.drawable.ic_art, R.drawable.ic_share};
    /** Icon heights on the stage; brand marks are wide, so they are drawn a little shorter. */
    private static final float[] ICON_H = {62, 58, 64, 64};
    private static final int[] CONTROLS = {R.drawable.ic_wallpaper, R.drawable.ic_apps, R.drawable.ic_settings};

    // Stage geometry, in 1920 x 1080 units.
    /** Size of the dock relative to the original CleanFrame design (1.0 = 288 x 204 tiles). */
    private static final float DOCK_SCALE = 0.8f;
    private static final float S = DOCK_SCALE;
    private static final float TILE_W = 288 * S, TILE_H = 204 * S, GAP = 8 * S, PAD = 14 * S, DOCK_R = 40 * S, TILE_R = 28 * S;
    private static final float DOCK_W = 4 * TILE_W + 3 * GAP + 2 * PAD;
    private static final float DOCK_X = (Ui.STAGE_W - DOCK_W) / 2f;
    private static final float DOCK_H = TILE_H + 2 * PAD;
    private static final float DOCK_BOTTOM = 908;   // keeps the dock's bottom edge where it always was
    private static final float DOCK_Y = DOCK_BOTTOM - DOCK_H;
    private static final float[] CONTROL_X = {1606, 1686, 1766};
    private static final float CONTROL_Y = 104;

    private final Actions actions;
    private final Drawable[] icons = new Drawable[4];
    private final Drawable[] controls = new Drawable[3];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint weatherPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dock = new RectF(DOCK_X, DOCK_Y, DOCK_X + DOCK_W, DOCK_Y + DOCK_H);
    private final Path dockPath = new Path();
    private final RectF plate = new RectF();
    private final RectF from = new RectF();
    private final RectF to = new RectF();
    private ValueAnimator slide;

    /** Where the animated weather icon sits (stage units); the text starts to its right. */
    static final float WX_ICON_X = 170, WX_ICON_Y = 168, WX_TEXT_X = 218;

    /** 0..3 are dock tiles; 4..6 are the top-right controls. */
    private int focus = 0;
    private int lastTile = 0;
    private String time = "";
    private String weather = "";

    HomeView(Context c, Actions actions) {
        super(c);
        this.actions = actions;
        setFocusable(true);
        setFocusableInTouchMode(true);
        for (int i = 0; i < 4; i++) icons[i] = c.getDrawable(ICONS[i]).mutate();
        for (int i = 0; i < 3; i++) controls[i] = c.getDrawable(CONTROLS[i]).mutate();
        text.setColor(Ui.INK);
        text.setTypeface(Ui.face(c, 500));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(34 * S);
        clockPaint.setColor(Ui.INK);
        clockPaint.setTypeface(Ui.face(c, 500));
        clockPaint.setTextSize(58);
        clockPaint.setShadowLayer(14, 0, 2, 0x55000000);
        weatherPaint.setColor(Ui.INK_SOFT);
        weatherPaint.setTypeface(Ui.face(c, 400));
        weatherPaint.setTextSize(30);
        weatherPaint.setShadowLayer(12, 0, 2, 0x66000000);
        dockPath.addRoundRect(dock, DOCK_R, DOCK_R, Path.Direction.CW);
        tileRect(0, plate);
        lastTile = Math.max(0, Math.min(3, Ui.prefs(c).getInt("tile", 0)));
        focus = lastTile;
        tileRect(focus, plate);
        tick();
    }

    /** The dock outline on the stage, for the art view's frosted glass. */
    RectF dockRect() {
        return dock;
    }

    float dockRadius() {
        return DOCK_R;
    }

    void setWeather(String line) {
        weather = line == null ? "" : line;
        invalidate();
    }

    void tick() {
        String t = Ui.clock(Calendar.getInstance());
        if (!t.equals(time)) {
            time = t;
            invalidate();
        }
    }

    int focusedTile() {
        return focus < 4 ? focus : lastTile;
    }

    private void tileRect(int i, RectF out) {
        float x = DOCK_X + PAD + i * (TILE_W + GAP);
        out.set(x, DOCK_Y + PAD, x + TILE_W, DOCK_Y + PAD + TILE_H);
    }

    private void moveTo(int next) {
        if (next == focus) return;
        int prev = focus;
        focus = next;
        if (next < 4) {
            lastTile = next;
            getContext().getSharedPreferences("cleanframe", Context.MODE_PRIVATE).edit().putInt("tile", next).apply();
            if (slide != null) slide.cancel();
            tileRect(next, to);
            if (prev >= 4) {
                // Coming down from the top controls: the plate appears in place.
                plate.set(to);
                invalidate();
                return;
            }
            from.set(plate);
            slide = ValueAnimator.ofFloat(0f, 1f);
            slide.setDuration(180);
            slide.setInterpolator(new DecelerateInterpolator(1.6f));
            slide.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    float f = (Float) a.getAnimatedValue();
                    plate.set(from.left + (to.left - from.left) * f, from.top, from.right + (to.right - from.right) * f, from.bottom);
                    invalidate();
                }
            });
            slide.start();
        } else {
            invalidate();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (focus < 4) moveTo(Math.max(0, focus - 1));
                else moveTo(Math.max(4, focus - 1));
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (focus < 4) moveTo(Math.min(3, focus + 1));
                else moveTo(Math.min(6, focus + 1));
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (focus < 4) moveTo(6);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (focus >= 4) moveTo(lastTile);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                activate();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    private void activate() {
        if (focus < 4) actions.onTile(focus);
        else actions.onControl(focus - 4);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float s = Ui.STAGE_W / getWidth();
        float x = e.getX() * s, y = e.getY() * s;
        RectF r = new RectF();
        for (int i = 0; i < 4; i++) {
            tileRect(i, r);
            if (r.contains(x, y)) { moveTo(i); activate(); return true; }
        }
        for (int i = 0; i < 3; i++) {
            if (Math.abs(x - CONTROL_X[i]) < 40 && Math.abs(y - CONTROL_Y) < 40) { moveTo(4 + i); activate(); return true; }
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = getWidth() / Ui.STAGE_W;
        c.save();
        c.scale(s, getHeight() / Ui.STAGE_H);

        // The art (and its frosted dock glass) is drawn by ArtView underneath this view.
        // A soft scrim behind the clock and controls.
        paint.setShader(new LinearGradient(0, 0, 0, 320, 0x4D000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, Ui.STAGE_W, 320, paint);
        paint.setShader(null);

        // Clock.
        c.drawText(time, 142, 126, clockPaint);
        if (!weather.isEmpty()) c.drawText(weather, WX_TEXT_X, 179, weatherPaint);

        // Top-right controls.
        for (int i = 0; i < 3; i++) {
            boolean f = focus == 4 + i;
            if (f) {
                paint.setColor(0x5CFFFFFF);
                c.drawCircle(CONTROL_X[i], CONTROL_Y, 38, paint);
            }
            drawIcon(c, controls[i], CONTROL_X[i], CONTROL_Y, 34, f ? 255 : 225);
        }

        // Frosted dock: ArtView has drawn a blurred copy of the art here; add the veil.
        c.save();
        c.clipPath(dockPath);
        paint.setShader(new LinearGradient(0, dock.top, 0, dock.bottom, 0x24FFFFFF, 0x33000000, Shader.TileMode.CLAMP));
        c.drawRect(dock, paint);
        paint.setShader(null);
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x2EFFFFFF);
        c.drawRoundRect(dock, DOCK_R, DOCK_R, paint);
        paint.setStyle(Paint.Style.FILL);

        // Focus plate.
        if (focus < 4) {
            paint.setShader(new LinearGradient(0, plate.top, 0, plate.bottom,
                    new int[]{0x70FFFFFF, 0x45FFFFFF, 0x57FFFFFF}, new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(plate, TILE_R, TILE_R, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            paint.setColor(0x57FFFFFF);
            c.drawRoundRect(plate.left + 0.75f, plate.top + 0.75f, plate.right - 0.75f, plate.bottom - 0.75f, TILE_R, TILE_R, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // Tiles.
        RectF r = new RectF();
        for (int i = 0; i < 4; i++) {
            tileRect(i, r);
            boolean f = focus == i;
            drawIcon(c, icons[i], r.centerX(), r.top + 76 * S, ICON_H[i] * S, f ? 255 : 235);
            text.setAlpha(f ? 255 : 235);
            c.drawText(LABELS[i], r.centerX(), r.top + 166 * S, text);
        }
        c.restore();
    }

    private static void drawIcon(Canvas c, Drawable d, float cx, float cy, float h, int alpha) {
        float w = h * d.getIntrinsicWidth() / (float) d.getIntrinsicHeight();
        d.setBounds(Math.round(cx - w / 2), Math.round(cy - h / 2), Math.round(cx + w / 2), Math.round(cy + h / 2));
        d.setAlpha(alpha);
        d.draw(c);
    }
}
