package com.cleanframe.firetv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import java.util.Random;

/**
 * The live weather, drawn as quiet motion over the art: rain streaks, drifting snow, slow
 * clouds, a warm sun glow, fog bands, twinkling stars at night and the odd lightning flash.
 * It also draws a small animated weather icon beside the temperature on the home screen.
 *
 * Kinds follow Open-Meteo's WMO weather codes (see kindOf). Everything is drawn on the
 * 1920 x 1080 stage with simple shapes; there are no images and no allocations per frame.
 */
final class WeatherSky extends View {
    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, DRIZZLE = 4, RAIN = 5, HEAVY_RAIN = 6, SNOW = 7, STORM = 8;

    private static final int MAX_DROPS = 240, MAX_FLAKES = 160, STARS = 70, CLOUDS = 7;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(7);
    private final float[] dx = new float[MAX_DROPS], dy = new float[MAX_DROPS], dl = new float[MAX_DROPS], dv = new float[MAX_DROPS];
    private final float[] fx = new float[MAX_FLAKES], fy = new float[MAX_FLAKES], fr = new float[MAX_FLAKES], fv = new float[MAX_FLAKES], fp = new float[MAX_FLAKES];
    private final float[] sx = new float[STARS], sy = new float[STARS], sp = new float[STARS];
    private final float[] cx = new float[CLOUDS], cy = new float[CLOUDS], cs = new float[CLOUDS], cv = new float[CLOUDS];
    private final Path icon = new Path();
    // Unit (radius 100, centred at 0,0) gradients made once; size and strength come from
    // canvas scale and paint alpha, so nothing is allocated per frame.
    private final RadialGradient dayPuff = new RadialGradient(0, 0, 100,
            new int[]{0xFFF5F5FA, 0x80F5F5F5, 0x00F5F5F5}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient nightPuff = new RadialGradient(0, 0, 100,
            new int[]{0xFFBEBECE, 0x80BEBEBE, 0x00BEBEBE}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient haze = new RadialGradient(0, 0, 100,
            new int[]{0xFFE1E4E8, 0x00E1E4E8}, null, Shader.TileMode.CLAMP);
    private final RadialGradient sunGlow = new RadialGradient(0, 0, 100,
            new int[]{0xFFFFE2A0, 0x55FFD28C, 0x00FFD090}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
    private final RectF oval = new RectF();

    private int kind = -1;
    private boolean day = true;
    private float strength = 1f;     // 1 with the home screen showing, softer in full Art Mode
    private float iconAlpha = 1f;
    private float iconX = -1, iconY;  // stage position of the icon's centre; -1 hides it
    private long last;
    private long nextFlash, flashAt = -1;
    private boolean running;

    WeatherSky(Context c) {
        super(c);
        for (int i = 0; i < MAX_DROPS; i++) { dx[i] = rnd.nextFloat() * 2100 - 90; dy[i] = rnd.nextFloat() * 1080; dl[i] = 26 + rnd.nextFloat() * 34; dv[i] = 1500 + rnd.nextFloat() * 900; }
        for (int i = 0; i < MAX_FLAKES; i++) { fx[i] = rnd.nextFloat() * 1920; fy[i] = rnd.nextFloat() * 1080; fr[i] = 1.6f + rnd.nextFloat() * 3.4f; fv[i] = 40 + rnd.nextFloat() * 70; fp[i] = rnd.nextFloat() * 6.28f; }
        for (int i = 0; i < STARS; i++) { sx[i] = rnd.nextFloat() * 1920; sy[i] = rnd.nextFloat() * 420; sp[i] = rnd.nextFloat() * 6.28f; }
        for (int i = 0; i < CLOUDS; i++) { cx[i] = rnd.nextFloat() * 2400 - 240; cy[i] = 40 + rnd.nextFloat() * 300; cs[i] = 0.7f + rnd.nextFloat() * 0.8f; cv[i] = 6 + rnd.nextFloat() * 10; }
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Open-Meteo / WMO code to one of the kinds above. */
    static int kindOf(int code) {
        if (code < 0) return -1;
        if (code <= 1) return CLEAR;
        if (code == 2) return PARTLY;
        if (code == 3) return CLOUDY;
        if (code == 45 || code == 48) return FOG;
        if (code >= 51 && code <= 57) return DRIZZLE;
        if (code == 65 || code == 67 || code == 82) return HEAVY_RAIN;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if (code >= 95) return STORM;
        return CLOUDY;
    }

    void setWeather(int code, boolean isDay) {
        kind = kindOf(code);
        day = isDay;
        nextFlash = SystemClock.uptimeMillis() + 4000;
        invalidate();
    }

    /** Where the icon goes (stage units), or x < 0 for none. */
    void setIconAt(float x, float y) {
        iconX = x;
        iconY = y;
        invalidate();
    }

    void setStrength(float s, float icon) {
        strength = s;
        iconAlpha = icon;
        invalidate();
    }

    void start() {
        running = true;
        last = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    void stop() {
        running = false;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (kind < 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, (now - last) / 1000f);
        last = now;
        float t = now / 1000f;
        float s = getWidth() / Ui.STAGE_W;
        c.save();
        c.scale(s, s);
        float h = getHeight() / s;

        switch (kind) {
            case CLEAR:
                if (day) sun(c, t); else stars(c, t);
                break;
            case PARTLY:
                if (day) sun(c, t); else stars(c, t);
                clouds(c, dt, 3, 0.10f);
                break;
            case CLOUDY:
                clouds(c, dt, CLOUDS, 0.13f);
                break;
            case FOG:
                fog(c, t, h);
                break;
            case DRIZZLE:
                clouds(c, dt, 4, 0.10f);
                rain(c, dt, h, 70, 0.22f);
                break;
            case RAIN:
                clouds(c, dt, CLOUDS, 0.12f);
                rain(c, dt, h, 150, 0.28f);
                break;
            case HEAVY_RAIN:
                clouds(c, dt, CLOUDS, 0.14f);
                rain(c, dt, h, MAX_DROPS, 0.34f);
                break;
            case SNOW:
                clouds(c, dt, 4, 0.10f);
                snow(c, dt, t, h);
                break;
            case STORM:
                clouds(c, dt, CLOUDS, 0.16f);
                rain(c, dt, h, MAX_DROPS, 0.32f);
                lightning(c, now, h);
                break;
            default:
                break;
        }
        if (iconX >= 0 && iconAlpha > 0.01f) drawIcon(c, t);
        c.restore();
        if (running) postInvalidateOnAnimation();
    }

    private int a(float alpha) {
        return Math.max(0, Math.min(255, Math.round(255 * alpha * strength)));
    }

    private void sun(Canvas c, float t) {
        float pulse = 0.85f + 0.15f * (float) Math.sin(t * 0.6);
        glowPaint.setShader(sunGlow);
        glowPaint.setAlpha(a(0.30f));
        c.save();
        c.translate(1760, 60);
        c.scale(6.2f * pulse, 6.2f * pulse);
        c.drawCircle(0, 0, 100, glowPaint);
        c.restore();
        // Slow light shafts.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(70);
        for (int i = 0; i < 5; i++) {
            double ang = Math.toRadians(110 + i * 16 + 4 * Math.sin(t * 0.15 + i));
            p.setColor(Color.argb(a(0.035f), 255, 236, 190));
            c.drawLine(1760, 60, 1760 + (float) Math.cos(ang) * 1300, 60 + (float) Math.sin(ang) * 1300, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void stars(Canvas c, float t) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < STARS; i++) {
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(t * (0.8 + (i % 5) * 0.3) + sp[i]));
            p.setColor(Color.argb(a(0.55f * tw), 235, 240, 255));
            c.drawCircle(sx[i], sy[i], 1.2f + (i % 3) * 0.6f, p);
        }
    }

    private void clouds(Canvas c, float dt, int n, float alpha) {
        for (int i = 0; i < n; i++) {
            cx[i] += cv[i] * dt;
            if (cx[i] > 2200) { cx[i] = -420; cy[i] = 40 + rnd.nextFloat() * 300; }
            float sc = cs[i];
            int grey = day ? 245 : 190;
            puff(c, cx[i], cy[i], 210 * sc, alpha, grey);
            puff(c, cx[i] + 170 * sc, cy[i] + 30 * sc, 170 * sc, alpha, grey);
            puff(c, cx[i] - 160 * sc, cy[i] + 40 * sc, 150 * sc, alpha, grey);
        }
    }

    private void puff(Canvas c, float x, float y, float r, float alpha, int grey) {
        cloudPaint.setShader(grey > 200 ? dayPuff : nightPuff);
        cloudPaint.setAlpha(a(alpha));
        c.save();
        c.translate(x, y);
        c.scale(r / 100f, r / 100f);
        c.drawCircle(0, 0, 100, cloudPaint);
        c.restore();
    }

    private void fog(Canvas c, float t, float h) {
        for (int i = 0; i < 5; i++) {
            float y = h * (0.25f + i * 0.16f);
            float x = (float) ((t * (14 + i * 5) + i * 400) % 2600) - 340;
            cloudPaint.setShader(haze);
            cloudPaint.setAlpha(a(0.13f));
            for (int k = -1; k <= 1; k++) {
                c.save();
                c.translate(x + k * 1300, y);
                c.scale(7f, 7f * 0.28f);
                c.drawCircle(0, 0, 100, cloudPaint);
                c.restore();
            }
        }
    }

    private void rain(Canvas c, float dt, float h, int n, float alpha) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f);
        p.setColor(Color.argb(a(alpha), 210, 225, 245));
        float slant = 0.22f;
        for (int i = 0; i < n; i++) {
            dy[i] += dv[i] * dt;
            dx[i] += dv[i] * slant * dt;
            if (dy[i] > h + 60) { dy[i] = -60 - rnd.nextFloat() * 200; dx[i] = rnd.nextFloat() * 2100 - 300; }
            c.drawLine(dx[i], dy[i], dx[i] - dl[i] * slant, dy[i] - dl[i], p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void snow(Canvas c, float dt, float t, float h) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < MAX_FLAKES; i++) {
            fy[i] += fv[i] * dt;
            fx[i] += (float) Math.sin(t * 0.9 + fp[i]) * 22 * dt + 6 * dt;
            if (fy[i] > h + 10) { fy[i] = -10; fx[i] = rnd.nextFloat() * 1920; }
            p.setColor(Color.argb(a(0.45f + fr[i] * 0.08f), 255, 255, 255));
            c.drawCircle(fx[i], fy[i], fr[i], p);
        }
    }

    private void lightning(Canvas c, long now, float h) {
        if (flashAt < 0 && now > nextFlash) {
            flashAt = now;
            nextFlash = now + 6000 + rnd.nextInt(10000);
        }
        if (flashAt >= 0) {
            float e = (now - flashAt) / 1000f;
            float f = e < 0.08f ? 1f : (e < 0.16f ? 0.3f : (e < 0.24f ? 0.8f : Math.max(0f, 0.8f - (e - 0.24f) * 3f)));
            if (f <= 0f) flashAt = -1;
            else c.drawColor(Color.argb(a(0.22f * f), 230, 235, 255));
        }
    }

    // ---------- Icon, on a 48 x 48 box centred on (iconX, iconY) ----------

    private void drawIcon(Canvas c, float t) {
        float x = iconX, y = iconY;
        int ink = Color.argb(Math.round(235 * iconAlpha), 244, 244, 241);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3f);
        p.setColor(ink);
        p.setShadowLayer(10, 0, 2, Color.argb(Math.round(100 * iconAlpha), 0, 0, 0));
        switch (kind) {
            case CLEAR:
                if (day) iconSun(c, x, y, 1f, t); else iconMoon(c, x, y);
                break;
            case PARTLY:
                if (day) iconSun(c, x + 8, y - 8, 0.7f, t); else iconMoon(c, x + 8, y - 8);
                iconCloud(c, x - 2, y + 6, 0.8f, ink, true);
                break;
            case FOG:
                for (int i = 0; i < 3; i++) {
                    float off = 4 * (float) Math.sin(t * 0.8 + i);
                    c.drawLine(x - 20 + off, y - 10 + i * 10, x + 20 + off, y - 10 + i * 10, p);
                }
                break;
            case DRIZZLE: case RAIN: case HEAVY_RAIN: case STORM:
                iconCloud(c, x, y - 6, 1f, ink, false);
                if (kind == STORM) {
                    icon.reset();
                    icon.moveTo(x + 2, y + 2); icon.lineTo(x - 6, y + 14); icon.lineTo(x + 2, y + 14); icon.lineTo(x - 4, y + 26);
                    c.drawPath(icon, p);
                } else {
                    for (int i = 0; i < 3; i++) {
                        float ph = ((t * 1.6f) + i * 0.33f) % 1f;
                        float dyy = y + 6 + ph * 18;
                        p.setColor(Color.argb(Math.round(235 * iconAlpha * (1 - ph)), 210, 225, 245));
                        c.drawLine(x - 12 + i * 12, dyy, x - 15 + i * 12, dyy + 7, p);
                    }
                    p.setColor(ink);
                }
                break;
            case SNOW:
                iconCloud(c, x, y - 6, 1f, ink, false);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) {
                    float ph = ((t * 0.7f) + i * 0.33f) % 1f;
                    p.setColor(Color.argb(Math.round(235 * iconAlpha * (1 - ph)), 255, 255, 255));
                    c.drawCircle(x - 12 + i * 12 + 3 * (float) Math.sin(t * 2 + i), y + 8 + ph * 18, 2.6f, p);
                }
                p.setColor(ink);
                break;
            default:
                iconCloud(c, x + 4 * (float) Math.sin(t * 0.5), y, 1f, ink, false);
                break;
        }
        p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL);
    }

    private void iconSun(Canvas c, float x, float y, float sc, float t) {
        c.drawCircle(x, y, 9 * sc, p);
        float rot = t * 0.4f;
        for (int i = 0; i < 8; i++) {
            double ang = rot + i * Math.PI / 4;
            float r1 = 15 * sc, r2 = 21 * sc;
            c.drawLine(x + (float) Math.cos(ang) * r1, y + (float) Math.sin(ang) * r1,
                    x + (float) Math.cos(ang) * r2, y + (float) Math.sin(ang) * r2, p);
        }
    }

    private void iconMoon(Canvas c, float x, float y) {
        icon.reset();
        oval.set(x - 14, y - 14, x + 14, y + 14);
        icon.addArc(oval, 50, 260);
        oval.set(x - 6, y - 16, x + 18, y + 8);
        icon.arcTo(oval, 230, -230);
        c.drawPath(icon, p);
    }

    private void iconCloud(Canvas c, float x, float y, float sc, int ink, boolean fillBehind) {
        icon.reset();
        icon.moveTo(x - 18 * sc, y + 10 * sc);
        icon.lineTo(x + 16 * sc, y + 10 * sc);
        oval.set(x + 6 * sc, y - 6 * sc, x + 26 * sc, y + 10 * sc);
        icon.arcTo(oval, 90, -180);
        oval.set(x - 10 * sc, y - 16 * sc, x + 14 * sc, y + 8 * sc);
        icon.arcTo(oval, -20, -150);
        oval.set(x - 26 * sc, y - 4 * sc, x - 10 * sc, y + 10 * sc);
        icon.arcTo(oval, -90, -180);
        icon.close();
        if (fillBehind) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(Math.round(90 * iconAlpha), 20, 24, 28));
            c.drawPath(icon, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(ink);
        }
        c.drawPath(icon, p);
    }
}
