package com.cleanframe.firetv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import java.util.Random;

/**
 * The live weather, drawn as motion over the art.
 *
 * Each kind of weather sets a mood (a colour grade over the picture) and its own scene:
 * layered clouds drifting at different speeds, rain in two depths with splashes, snow in
 * three depths blown by gusts, a sun with turning rays, lens flare and floating motes, stars
 * with the odd shooting star at night, rolling fog, and storms with real lightning bolts.
 * A small animated icon sits beside the temperature on the home screen.
 *
 * Kinds follow Open-Meteo's WMO weather codes (see kindOf). Everything is drawn on the
 * 1920 x 1080 stage with simple shapes; per-frame drawing allocates nothing.
 */
final class WeatherSky extends View {
    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, DRIZZLE = 4, RAIN = 5, HEAVY_RAIN = 6, SNOW = 7, STORM = 8;

    private static final float W = 1920f;
    private static final int MAX_DROPS = 340, MAX_FLAKES = 260, STARS = 150, CLOUDS = 9, MOTES = 36, SPLASHES = 64;
    private static final float SUN_X = 1700, SUN_Y = 90;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tintPaint = new Paint();
    private final Random rnd = new Random(7);

    // Rain: near drops (odd indices) are long, bright and fast; far drops are fine and slow.
    private final float[] dx = new float[MAX_DROPS], dy = new float[MAX_DROPS], dl = new float[MAX_DROPS], dv = new float[MAX_DROPS], dg = new float[MAX_DROPS];
    private final float[] spx = new float[SPLASHES], spy = new float[SPLASHES], spt = new float[SPLASHES];
    private int nextSplash;
    // Snow, in three depths (i % 3).
    private final float[] fx = new float[MAX_FLAKES], fy = new float[MAX_FLAKES], fr = new float[MAX_FLAKES], fv = new float[MAX_FLAKES], fp = new float[MAX_FLAKES];
    private final float[] sx = new float[STARS], sy = new float[STARS], sp = new float[STARS], sz = new float[STARS];
    private final float[] cx = new float[CLOUDS], cy = new float[CLOUDS], cs = new float[CLOUDS], cv = new float[CLOUDS], cd = new float[CLOUDS];
    private final float[] mx = new float[MOTES], my = new float[MOTES], mp = new float[MOTES];

    private final Path icon = new Path();
    private final Path bolt = new Path();
    private final Path branch = new Path();
    // Unit (radius 100, centred at 0,0) gradients made once; size and strength come from
    // canvas scale and paint alpha.
    private final RadialGradient dayPuff = new RadialGradient(0, 0, 100,
            new int[]{0xFFFAFAFC, 0xB3F2F3F5, 0x00F0F1F3}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient greyPuff = new RadialGradient(0, 0, 100,
            new int[]{0xFFB4BAC2, 0xB3A8AEB6, 0x00A0A6AE}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient stormPuff = new RadialGradient(0, 0, 100,
            new int[]{0xFF4A525C, 0xB3485058, 0x00464E56}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient nightPuff = new RadialGradient(0, 0, 100,
            new int[]{0xFF6A7080, 0xB3646A78, 0x00606674}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient haze = new RadialGradient(0, 0, 100,
            new int[]{0xFFE4E7EA, 0x00E4E7EA}, null, Shader.TileMode.CLAMP);
    private final RadialGradient sunGlow = new RadialGradient(0, 0, 100,
            new int[]{0xFFFFF4D6, 0xAAFFD88E, 0x33FFC070, 0x00FFB060}, new float[]{0f, 0.18f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient moonGlow = new RadialGradient(0, 0, 100,
            new int[]{0xFFDCE6FF, 0x40B4C8F0, 0x00A0B4E6}, new float[]{0f, 0.3f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient softDot = new RadialGradient(0, 0, 100,
            new int[]{0xFFFFFFFF, 0x66FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
    private final RectF oval = new RectF();
    private final RectF cloudDst = new RectF();
    private final Paint spritePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    // Each cloud is four soft puffs; they are painted once into a small sprite per shade and
    // drawn as one scaled image, which costs the TV's GPU a quarter of the work.
    private static final float SPRITE_L = -380, SPRITE_T = -165, SPRITE_W = 790, SPRITE_H = 390, SPRITE_K = 1 / 3f;
    private Bitmap daySprite, greySprite, stormSprite, nightSprite;
    // Rain lines go to the GPU in one call per depth.
    private final float[] lines = new float[MAX_DROPS * 2];
    // Thin streaks need no edge smoothing, which the TV would otherwise work out on its CPU.
    private final Paint rainPaint = new Paint();
    private Bitmap ringSprite;

    private int kind = -1;
    private boolean day = true;
    private float strength = 1f;     // 1 with the home screen showing, a little softer in Art Mode
    private float iconAlpha = 1f;
    private float iconX = -1, iconY;  // stage position of the icon's centre; -1 hides it
    private long last;
    private long nextFlash, flashAt = -1;
    private long nextShoot, shootAt = -1;
    private float shootX, shootY, shootDx, shootDy;
    private boolean running;
    private float tintHeight = -1;
    private int tintKind = -2;
    private boolean tintDay;

    WeatherSky(Context c) {
        super(c);
        for (int i = 0; i < MAX_DROPS; i++) resetDrop(i, true);
        for (int i = 0; i < MAX_FLAKES; i++) {
            int d = i % 3;
            fx[i] = rnd.nextFloat() * W; fy[i] = rnd.nextFloat() * 1080;
            fr[i] = d == 0 ? 1.4f + rnd.nextFloat() * 1.2f : d == 1 ? 2.8f + rnd.nextFloat() * 1.8f : 5.5f + rnd.nextFloat() * 4f;
            fv[i] = d == 0 ? 35 + rnd.nextFloat() * 25 : d == 1 ? 70 + rnd.nextFloat() * 35 : 130 + rnd.nextFloat() * 70;
            fp[i] = rnd.nextFloat() * 6.28f;
        }
        for (int i = 0; i < STARS; i++) {
            sx[i] = rnd.nextFloat() * W; sy[i] = (float) Math.pow(rnd.nextFloat(), 1.4) * 620;
            sp[i] = rnd.nextFloat() * 6.28f; sz[i] = rnd.nextFloat() < 0.12f ? 2.6f : 1.1f + rnd.nextFloat() * 1.1f;
        }
        for (int i = 0; i < CLOUDS; i++) {
            cd[i] = i / (float) (CLOUDS - 1);                 // 0 far … 1 near
            cx[i] = rnd.nextFloat() * 2600 - 400;
            cy[i] = 30 + rnd.nextFloat() * 260 + cd[i] * 60;
            cs[i] = 0.6f + cd[i] * 0.9f + rnd.nextFloat() * 0.2f;
            cv[i] = 14 + cd[i] * 46 + rnd.nextFloat() * 8;
        }
        for (int i = 0; i < MOTES; i++) { mx[i] = rnd.nextFloat() * W; my[i] = rnd.nextFloat() * 1080; mp[i] = rnd.nextFloat() * 6.28f; }
        for (int i = 0; i < SPLASHES; i++) spt[i] = -10;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        rainPaint.setStyle(Paint.Style.STROKE);
    }

    /** A splash ring painted once; drawn scaled and faded for every splash. */
    private Bitmap ring() {
        if (ringSprite != null) return ringSprite;
        ringSprite = Bitmap.createBitmap(96, 30, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(ringSprite);
        Paint r = new Paint(Paint.ANTI_ALIAS_FLAG);
        r.setStyle(Paint.Style.STROKE);
        r.setStrokeWidth(3f);
        r.setColor(0xFFD7E4F5);
        k.drawOval(new RectF(3, 3, 93, 27), r);
        return ringSprite;
    }

    private void resetDrop(int i, boolean anywhere) {
        boolean near = (i & 1) == 1;
        dx[i] = rnd.nextFloat() * 2300 - 380;
        dy[i] = anywhere ? rnd.nextFloat() * 1080 : -80 - rnd.nextFloat() * 300;
        dl[i] = near ? 46 + rnd.nextFloat() * 40 : 18 + rnd.nextFloat() * 16;
        dv[i] = near ? 2000 + rnd.nextFloat() * 700 : 1150 + rnd.nextFloat() * 450;
        dg[i] = near && rnd.nextFloat() < 0.6f ? 760 + rnd.nextFloat() * 300 : 99999;   // where near drops splash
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
        long now = SystemClock.uptimeMillis();
        nextFlash = now + 2500;
        nextShoot = now + 5000;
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
        float s = getWidth() / W;
        c.save();
        c.scale(s, s);
        float h = getHeight() / s;

        mood(c, h);
        switch (kind) {
            case CLEAR:
                if (day) { sun(c, t, 1f); motes(c, dt, t, h); } else { moon(c); stars(c, t); shootingStar(c, now); }
                break;
            case PARTLY:
                if (day) sun(c, t, 0.8f); else { moon(c); stars(c, t); }
                clouds(c, dt, 5, 0.55f, day ? dayPuff : nightPuff);
                break;
            case CLOUDY:
                clouds(c, dt, CLOUDS, 0.62f, day ? greyPuff : nightPuff);
                break;
            case FOG:
                fog(c, t, h);
                break;
            case DRIZZLE:
                clouds(c, dt, 6, 0.5f, day ? greyPuff : nightPuff);
                rain(c, dt, t, h, 110, 0.75f);
                break;
            case RAIN:
                clouds(c, dt, CLOUDS, 0.6f, stormPuff);
                rain(c, dt, t, h, 220, 0.9f);
                break;
            case HEAVY_RAIN:
                clouds(c, dt, CLOUDS, 0.7f, stormPuff);
                rain(c, dt, t, h, MAX_DROPS, 1f);
                break;
            case SNOW:
                clouds(c, dt, 6, 0.45f, day ? greyPuff : nightPuff);
                snow(c, dt, t, h);
                break;
            case STORM:
                clouds(c, dt, CLOUDS, 0.75f, stormPuff);
                rain(c, dt, t, h, MAX_DROPS, 1f);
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

    // ---------- Mood: a colour grade over the art for each kind of weather ----------

    private void mood(Canvas c, float h) {
        if (tintKind != kind || tintDay != day || tintHeight != h) {
            int top, bottom;
            switch (kind) {
                case CLEAR:      top = day ? 0x40FFC878 : 0x80081430; bottom = day ? 0x00FFC878 : 0x1A081430; break;
                case PARTLY:     top = day ? 0x33FFD9A0 : 0x660A1428; bottom = 0x00000000; break;
                case CLOUDY:     top = 0x73505862; bottom = 0x1F505862; break;
                case FOG:        top = 0x59D2D7DC; bottom = 0x80D2D7DC; break;
                case DRIZZLE:    top = 0x73343E4A; bottom = 0x26343E4A; break;
                case RAIN:       top = 0x991E2834; bottom = 0x401E2834; break;
                case HEAVY_RAIN: top = 0xB3141C26; bottom = 0x59141C26; break;
                case SNOW:       top = 0x66B4C3D2; bottom = 0x40E6EEF6; break;
                case STORM:      top = 0xC00E141C; bottom = 0x660E141C; break;
                default:         top = 0; bottom = 0; break;
            }
            tintPaint.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
            tintKind = kind;
            tintDay = day;
            tintHeight = h;
        }
        tintPaint.setAlpha(a(1f));
        c.drawRect(0, 0, W, h, tintPaint);
    }

    // ---------- Sun, moon, stars ----------

    private void sun(Canvas c, float t, float k) {
        float pulse = 0.92f + 0.08f * (float) Math.sin(t * 0.7);
        glowPaint.setShader(sunGlow);
        glowPaint.setAlpha(a(0.75f * k));
        c.save();
        c.translate(SUN_X, SUN_Y);
        c.scale(5.6f * pulse, 5.6f * pulse);
        c.drawCircle(0, 0, 100, glowPaint);
        c.restore();

        // Turning rays.
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 12; i++) {
            double ang = Math.toRadians(70 + i * 11 + t * 1.6 + 5 * Math.sin(t * 0.21 + i * 1.7));
            float flicker = 0.55f + 0.45f * (float) Math.sin(t * (0.35 + (i % 4) * 0.12) + i);
            p.setStrokeWidth(40 + (i % 3) * 34);
            p.setColor(Color.argb(a(0.075f * flicker * k), 255, 230, 180));
            c.drawLine(SUN_X, SUN_Y, SUN_X + (float) Math.cos(ang) * 1500, SUN_Y + (float) Math.sin(ang) * 1500, p);
        }
        p.setStyle(Paint.Style.FILL);

        // Lens flare along the line from the sun through the centre of the screen.
        float vx = 960 - SUN_X, vy = 540 - SUN_Y;
        float[] at = {0.35f, 0.62f, 0.85f, 1.25f, 1.55f};
        float[] r = {26, 60, 18, 95, 40};
        int[] col = {0xFFE0A0, 0xA0D8FF, 0xFFFFFF, 0xFFB070, 0xC0FFC8};
        for (int i = 0; i < at.length; i++) {
            float f = 0.75f + 0.25f * (float) Math.sin(t * 0.8 + i);
            p.setColor(Color.argb(a(0.10f * f * k), (col[i] >> 16) & 255, (col[i] >> 8) & 255, col[i] & 255));
            c.drawCircle(SUN_X + vx * at[i], SUN_Y + vy * at[i], r[i], p);
        }
    }

    private void motes(Canvas c, float dt, float t, float h) {
        glowPaint.setShader(softDot);
        for (int i = 0; i < MOTES; i++) {
            my[i] -= (8 + (i % 5) * 4) * dt;
            mx[i] += (float) Math.sin(t * 0.4 + mp[i]) * 10 * dt;
            if (my[i] < -10) { my[i] = h + 10; mx[i] = rnd.nextFloat() * W; }
            float tw = 0.5f + 0.5f * (float) Math.sin(t * 1.3 + mp[i]);
            glowPaint.setAlpha(a(0.55f * tw));
            float r = 2.5f + (i % 4) * 1.5f;
            c.save();
            c.translate(mx[i], my[i]);
            c.scale(r / 100f * 2.2f, r / 100f * 2.2f);
            c.drawCircle(0, 0, 100, glowPaint);
            c.restore();
        }
    }

    private void moon(Canvas c) {
        glowPaint.setShader(moonGlow);
        glowPaint.setAlpha(a(0.55f));
        c.save();
        c.translate(SUN_X, SUN_Y + 20);
        c.scale(3.2f, 3.2f);
        c.drawCircle(0, 0, 100, glowPaint);
        c.restore();
    }

    private void stars(Canvas c, float t) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < STARS; i++) {
            float tw = 0.25f + 0.75f * (0.5f + 0.5f * (float) Math.sin(t * (0.7 + (i % 7) * 0.35) + sp[i]));
            p.setColor(Color.argb(a(0.9f * tw), 235, 240, 255));
            c.drawCircle(sx[i], sy[i], sz[i], p);
            if (sz[i] > 2.5f) {
                p.setColor(Color.argb(a(0.35f * tw), 220, 230, 255));
                c.drawCircle(sx[i], sy[i], sz[i] * 3, p);
            }
        }
    }

    private void shootingStar(Canvas c, long now) {
        if (shootAt < 0 && now > nextShoot) {
            shootAt = now;
            nextShoot = now + 9000 + rnd.nextInt(14000);
            shootX = 200 + rnd.nextFloat() * 1200;
            shootY = 40 + rnd.nextFloat() * 220;
            shootDx = 900 + rnd.nextFloat() * 500;
            shootDy = 260 + rnd.nextFloat() * 200;
        }
        if (shootAt < 0) return;
        float e = (now - shootAt) / 1000f;
        if (e > 1.1f) { shootAt = -1; return; }
        float fade = e < 0.15f ? e / 0.15f : Math.max(0f, 1f - (e - 0.6f) / 0.5f);
        float hx = shootX + shootDx * e, hy = shootY + shootDy * e;
        p.setStyle(Paint.Style.STROKE);
        for (int k = 0; k < 6; k++) {
            float f0 = k / 6f, f1 = (k + 1) / 6f;
            p.setStrokeWidth(3.2f * (1 - f0));
            p.setColor(Color.argb(a(0.95f * fade * (1 - f0)), 240, 245, 255));
            c.drawLine(hx - shootDx * 0.22f * f0, hy - shootDy * 0.22f * f0, hx - shootDx * 0.22f * f1, hy - shootDy * 0.22f * f1, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    // ---------- Clouds and fog ----------

    private void clouds(Canvas c, float dt, int n, float alpha, RadialGradient shade) {
        Bitmap sprite = sprite(shade);
        // Far clouds first so near ones pass in front.
        int first = CLOUDS - n;
        for (int i = first; i < CLOUDS; i++) {
            cx[i] += cv[i] * dt;
            float sc = cs[i];
            if (cx[i] + SPRITE_L * sc > W) { cx[i] = -(SPRITE_L + SPRITE_W) * sc; cy[i] = 30 + rnd.nextFloat() * 260 + cd[i] * 60; }
            spritePaint.setAlpha(a(alpha * (0.6f + 0.4f * cd[i])));
            cloudDst.set(cx[i] + SPRITE_L * sc, cy[i] + SPRITE_T * sc,
                    cx[i] + (SPRITE_L + SPRITE_W) * sc, cy[i] + (SPRITE_T + SPRITE_H) * sc);
            c.drawBitmap(sprite, null, cloudDst, spritePaint);
        }
    }

    private Bitmap sprite(RadialGradient shade) {
        if (shade == dayPuff) return daySprite != null ? daySprite : (daySprite = makeSprite(shade));
        if (shade == greyPuff) return greySprite != null ? greySprite : (greySprite = makeSprite(shade));
        if (shade == stormPuff) return stormSprite != null ? stormSprite : (stormSprite = makeSprite(shade));
        return nightSprite != null ? nightSprite : (nightSprite = makeSprite(shade));
    }

    private Bitmap makeSprite(RadialGradient shade) {
        Bitmap b = Bitmap.createBitmap(Math.round(SPRITE_W * SPRITE_K), Math.round(SPRITE_H * SPRITE_K), Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        k.scale(SPRITE_K, SPRITE_K);
        k.translate(-SPRITE_L, -SPRITE_T);
        cloudPaint.setShader(shade);
        spritePuff(k, 0, 0, 200, 1f);
        spritePuff(k, 180, 26, 165, 1f);
        spritePuff(k, -175, 38, 150, 1f);
        spritePuff(k, 40, 70, 190, 0.8f);
        return b;
    }

    private void spritePuff(Canvas k, float x, float y, float r, float alpha) {
        cloudPaint.setAlpha(Math.round(255 * alpha));
        k.save();
        k.translate(x, y);
        k.scale(r / 100f, r / 100f * 0.78f);
        k.drawCircle(0, 0, 100, cloudPaint);
        k.restore();
    }

    private void fog(Canvas c, float t, float h) {
        cloudPaint.setShader(haze);
        for (int i = 0; i < 7; i++) {
            float y = h * (0.12f + i * 0.13f);
            float speed = 22 + i * 7;
            float x = (float) ((t * speed + i * 530) % 2800) - 440;
            float breathe = 0.75f + 0.25f * (float) Math.sin(t * 0.3 + i);
            cloudPaint.setAlpha(a(0.32f * breathe));
            for (int k = -1; k <= 1; k++) {
                c.save();
                c.translate(x + k * 1400, y);
                c.scale(8.5f, 8.5f * 0.26f);
                c.drawCircle(0, 0, 100, cloudPaint);
                c.restore();
            }
        }
    }

    // ---------- Rain ----------

    private void rain(Canvas c, float dt, float t, float h, int n, float alpha) {
        float slant = 0.2f + 0.07f * (float) Math.sin(t * 0.35) + (kind == STORM ? 0.08f : 0f);
        for (int pass = 0; pass < 2; pass++) {          // far drops, then near drops
            boolean near = pass == 1;
            rainPaint.setStrokeWidth(near ? 3f : 1.5f);
            rainPaint.setColor(Color.argb(a(alpha * (near ? 0.62f : 0.38f)), 205, 220, 240));
            int m = 0;
            for (int i = pass; i < n; i += 2) {
                dy[i] += dv[i] * dt;
                dx[i] += dv[i] * slant * dt;
                if (dy[i] > dg[i]) {
                    splash(dx[i], dg[i], t);
                    resetDrop(i, false);
                } else if (dy[i] > h + 90) {
                    resetDrop(i, false);
                }
                lines[m++] = dx[i]; lines[m++] = dy[i];
                lines[m++] = dx[i] - dl[i] * slant; lines[m++] = dy[i] - dl[i];
            }
            c.drawLines(lines, 0, m, rainPaint);
        }
        // Splashes: small rings that open and fade.
        Bitmap ring = ring();
        for (int i = 0; i < SPLASHES; i++) {
            float e = t - spt[i];
            if (e < 0 || e > 0.38f) continue;
            float k = e / 0.38f;
            float r = 5 + k * 34;
            spritePaint.setAlpha(a(alpha * 0.55f * (1 - k)));
            oval.set(spx[i] - r, spy[i] - r * 0.3f, spx[i] + r, spy[i] + r * 0.3f);
            c.drawBitmap(ring, null, oval, spritePaint);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < SPLASHES; i++) {
            float e = t - spt[i];
            if (e < 0 || e > 0.3f) continue;
            float k = e / 0.3f;
            p.setColor(Color.argb(a(alpha * 0.6f * (1 - k)), 220, 232, 248));
            float up = 26 * k - 60 * k * k;
            c.drawCircle(spx[i] - 10 - 12 * k, spy[i] - 6 + up, 2f, p);
            c.drawCircle(spx[i] + 10 + 12 * k, spy[i] - 6 + up, 2f, p);
        }
    }

    private void splash(float x, float y, float t) {
        spx[nextSplash] = x;
        spy[nextSplash] = y;
        spt[nextSplash] = t;
        nextSplash = (nextSplash + 1) % SPLASHES;
    }

    // ---------- Snow ----------

    private void snow(Canvas c, float dt, float t, float h) {
        float gust = 34 * (float) Math.sin(t * 0.23) + 16 * (float) Math.sin(t * 0.81 + 1);
        p.setStyle(Paint.Style.FILL);
        glowPaint.setShader(softDot);
        for (int i = 0; i < MAX_FLAKES; i++) {
            int d = i % 3;
            float depth = 0.5f + d * 0.5f;
            fy[i] += fv[i] * dt;
            fx[i] += ((float) Math.sin(t * (0.7 + d * 0.3) + fp[i]) * (18 + d * 16) + gust * depth) * dt;
            if (fy[i] > h + 14) { fy[i] = -14; fx[i] = rnd.nextFloat() * (W + 400) - 200; }
            if (fx[i] > W + 30) fx[i] -= W + 60;
            if (fx[i] < -30) fx[i] += W + 60;
            if (d == 2) {
                glowPaint.setAlpha(a(0.85f));
                float r = fr[i] * 1.9f;
                c.save();
                c.translate(fx[i], fy[i]);
                c.scale(r / 100f, r / 100f);
                c.drawCircle(0, 0, 100, glowPaint);
                c.restore();
            } else {
                p.setColor(Color.argb(a(d == 0 ? 0.55f : 0.8f), 255, 255, 255));
                c.drawCircle(fx[i], fy[i], fr[i], p);
            }
        }
    }

    // ---------- Lightning ----------

    private void lightning(Canvas c, long now, float h) {
        if (flashAt < 0 && now > nextFlash) {
            flashAt = now;
            nextFlash = now + 3500 + rnd.nextInt(6500);
            makeBolt(h);
        }
        if (flashAt < 0) return;
        float e = (now - flashAt) / 1000f;
        float f = e < 0.07f ? 1f : (e < 0.14f ? 0.25f : (e < 0.22f ? 0.9f : Math.max(0f, 0.9f - (e - 0.22f) * 2.4f)));
        if (f <= 0f) { flashAt = -1; return; }
        c.drawColor(Color.argb(a(0.42f * f), 225, 232, 255));
        if (e < 0.45f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(18);
            p.setColor(Color.argb(a(0.22f * f), 190, 205, 255));
            c.drawPath(bolt, p);
            p.setStrokeWidth(5);
            p.setColor(Color.argb(a(0.95f * f), 250, 252, 255));
            c.drawPath(bolt, p);
            p.setStrokeWidth(2.5f);
            p.setColor(Color.argb(a(0.7f * f), 235, 240, 255));
            c.drawPath(branch, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** A new jagged bolt from the clouds, with one branch. Runs once per flash. */
    private void makeBolt(float h) {
        bolt.reset();
        branch.reset();
        float x = 300 + rnd.nextFloat() * 1300, y = 60;
        bolt.moveTo(x, y);
        float end = h * (0.55f + rnd.nextFloat() * 0.3f);
        int forkAt = 3 + rnd.nextInt(3);
        int step = 0;
        while (y < end) {
            x += rnd.nextFloat() * 90 - 45;
            y += 40 + rnd.nextFloat() * 50;
            bolt.lineTo(x, y);
            if (++step == forkAt) {
                float bx = x, by = y;
                branch.moveTo(bx, by);
                float dir = rnd.nextBoolean() ? 1 : -1;
                for (int k = 0; k < 4; k++) {
                    bx += dir * (25 + rnd.nextFloat() * 45);
                    by += 30 + rnd.nextFloat() * 40;
                    branch.lineTo(bx, by);
                }
            }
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
                iconCloud(c, x - 2 + 2 * (float) Math.sin(t * 0.8), y + 6, 0.8f, ink, true);
                break;
            case FOG:
                for (int i = 0; i < 3; i++) {
                    float off = 5 * (float) Math.sin(t * 1.1 + i);
                    c.drawLine(x - 20 + off, y - 10 + i * 10, x + 20 + off, y - 10 + i * 10, p);
                }
                break;
            case DRIZZLE: case RAIN: case HEAVY_RAIN: case STORM:
                iconCloud(c, x, y - 6, 1f, ink, false);
                if (kind == STORM && ((int) (t * 2.5f)) % 3 == 0) {
                    icon.reset();
                    icon.moveTo(x + 2, y + 2); icon.lineTo(x - 6, y + 14); icon.lineTo(x + 2, y + 14); icon.lineTo(x - 4, y + 26);
                    p.setColor(Color.argb(Math.round(255 * iconAlpha), 255, 236, 150));
                    c.drawPath(icon, p);
                    p.setColor(ink);
                } else {
                    for (int i = 0; i < 3; i++) {
                        float ph = ((t * 2f) + i * 0.33f) % 1f;
                        float dyy = y + 6 + ph * 18;
                        p.setColor(Color.argb(Math.round(235 * iconAlpha * (1 - ph)), 190, 215, 245));
                        c.drawLine(x - 12 + i * 12, dyy, x - 15 + i * 12, dyy + 7, p);
                    }
                    p.setColor(ink);
                }
                break;
            case SNOW:
                iconCloud(c, x, y - 6, 1f, ink, false);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) {
                    float ph = ((t * 0.8f) + i * 0.33f) % 1f;
                    p.setColor(Color.argb(Math.round(235 * iconAlpha * (1 - ph)), 255, 255, 255));
                    c.drawCircle(x - 12 + i * 12 + 3 * (float) Math.sin(t * 2 + i), y + 8 + ph * 18, 2.6f, p);
                }
                p.setColor(ink);
                break;
            default:
                iconCloud(c, x + 4 * (float) Math.sin(t * 0.8), y, 1f, ink, false);
                break;
        }
        p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL);
    }

    private void iconSun(Canvas c, float x, float y, float sc, float t) {
        int ink = p.getColor();
        p.setColor(Color.argb(Math.round(255 * iconAlpha), 255, 214, 120));
        c.drawCircle(x, y, 9 * sc, p);
        float rot = t * 0.6f;
        float grow = 1f + 0.12f * (float) Math.sin(t * 2);
        for (int i = 0; i < 8; i++) {
            double ang = rot + i * Math.PI / 4;
            float r1 = 15 * sc, r2 = 21 * sc * grow;
            c.drawLine(x + (float) Math.cos(ang) * r1, y + (float) Math.sin(ang) * r1,
                    x + (float) Math.cos(ang) * r2, y + (float) Math.sin(ang) * r2, p);
        }
        p.setColor(ink);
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
