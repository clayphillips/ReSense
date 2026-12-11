package com.cleanframe.firetv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * The home screen: the art slideshow as the background, the live-weather layer, and the
 * clock, weather and four tiles on top. The home layer can be hidden to leave just the art
 * (Art Mode tile or Back) and comes back with any button. Menu switches between always
 * showing the home layer and hiding it after a minute without input.
 *
 * HomeGuard brings this to the front whenever the remote's Home button is pressed.
 */
public final class HomeActivity extends Activity implements HomeView.Actions, Weather.Listener {
    private static final long AUTO_HIDE_MS = 60000;

    private ArtView art;
    private WeatherSky sky;
    private HomeView view;
    private Weather weather;
    private boolean uiShown = true;
    static final String EXTRA_ART = "art";
    private boolean artNext, resumed, visible;
    private int artVersion;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable weatherTick = new Runnable() {
        @Override public void run() {
            weather.refresh();
            handler.postDelayed(this, Weather.REFRESH_MS);
        }
    };
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            view.tick();
            long now = System.currentTimeMillis();
            handler.postDelayed(this, 60000 - (now % 60000) + 50);
        }
    };
    private final Runnable autoHide = new Runnable() {
        @Override public void run() { setUiShown(false); }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout root = new FrameLayout(this);
        art = new ArtView(this);
        sky = new WeatherSky(this);
        view = new HomeView(this, this);
        root.addView(art, new FrameLayout.LayoutParams(-1, -1));
        root.addView(sky, new FrameLayout.LayoutParams(-1, -1));
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        hideBars();

        art.setGlass(view.dockRect(), view.dockRadius());
        art.setClockAllowed(false);
        sky.setIconAt(HomeView.WX_ICON_X, HomeView.WX_ICON_Y);

        artVersion = Ui.prefs(this).getInt(ArtView.VERSION, 0);
        weather = new Weather(this, this);
        view.setWeather(weather.cached());
        applySky();
        handleExtras(getIntent());
        view.requestFocus();
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void applySky() {
        int code = Ui.prefs(this).getInt("wxPreview", Ui.prefs(this).getInt("wxCode", -1));
        sky.setWeather(code, Ui.prefs(this).getBoolean("wxDay", true));
    }

    @Override
    public void onWeather(String line) {
        view.setWeather(line);
        applySky();
    }

    /**
     * adb extras:  --es place "Austin, TX" (or "auto")   set the weather location
     *              --ei wxcode 63 (or -1 to stop)        preview a weather animation
     */
    private void handleExtras(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra(EXTRA_ART, false)) {
            intent.removeExtra(EXTRA_ART);
            // TV button: Art Mode, or back to the home screen if Art Mode is already showing.
            artNext = !(visible && !uiShown);
        }
        if (intent.hasExtra("wxcode")) {
            int code = intent.getIntExtra("wxcode", -1);
            if (code < 0) Ui.prefs(this).edit().remove("wxPreview").apply();
            else Ui.prefs(this).edit().putInt("wxPreview", code).apply();
            intent.removeExtra("wxcode");
            applySky();
        }
        if (intent.hasExtra("place")) {
            String place = intent.getStringExtra("place");
            intent.removeExtra("place");
            Weather.setPlace(this, place, new Runnable() {
                @Override public void run() {
                    view.setWeather("");
                    weather.refresh();
                }
            });
        }
    }

    private boolean autoHideOn() {
        return Ui.prefs(this).getBoolean("autoHide", false);
    }

    private void setUiShown(boolean show) {
        handler.removeCallbacks(autoHide);
        if (show && autoHideOn()) handler.postDelayed(autoHide, AUTO_HIDE_MS);
        if (show == uiShown) return;
        uiShown = show;
        view.animate().alpha(show ? 1f : 0f).setDuration(show ? 250 : 600).start();
        art.setGlass(show ? view.dockRect() : null, view.dockRadius());
        art.setClockAllowed(!show);
        art.setMatte(!show, true);
        Ui.artBrightness(getWindow(), !show);
        // Art Mode is just the art: the weather fades out and stops animating.
        sky.animate().cancel();
        if (show) { sky.start(); sky.animate().alpha(1f).setDuration(250).start(); }
        else sky.animate().alpha(0f).setDuration(600).withEndAction(new Runnable() {
            @Override public void run() { if (!uiShown) sky.stop(); }
        }).start();
        if (show) view.requestFocus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override
    protected void onStop() {
        visible = false;
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideBars();
        int v = Ui.prefs(this).getInt(ArtView.VERSION, 0);
        if (v != artVersion) {
            artVersion = v;
            art.reload();
        }
        art.start();
        if (uiShown) sky.start();
        handler.removeCallbacks(ticker);
        ticker.run();
        handler.removeCallbacks(weatherTick);
        long age = System.currentTimeMillis() - Ui.prefs(this).getLong("wxAt", 0);
        handler.postDelayed(weatherTick, age >= Weather.REFRESH_MS ? 0 : Weather.REFRESH_MS - age);
        resumed = true;
        setUiShown(!artNext);
        artNext = false;
        view.requestFocus();
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(weatherTick);
        handler.removeCallbacks(autoHide);
        art.stop();
        sky.stop();
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleExtras(intent);
        if (resumed) {
            setUiShown(!artNext);
            artNext = false;
        }
        view.requestFocus();
    }

    @Override
    public void onTile(int index) {
        switch (index) {
            case 0: Launch.hdmi(this, 1, "Apple TV"); break;   // the Apple TV box on HDMI 1
            case 1: Launch.app(this, Launch.YOUTUBE_TV, "YouTube TV"); break;
            case 2: setUiShown(false); break;
            case 3: startActivity(new Intent(this, ShareActivity.class)); break;
            default: break;
        }
    }

    @Override
    public void onControl(int index) {
        switch (index) {
            case 0: startActivity(new Intent(this, ArtPickerActivity.class)); break;
            case 1: startActivity(new Intent(this, AppsActivity.class)); break;
            case 2: Launch.settings(this); break;
            default: break;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (!uiShown) {
            // Art only: Left/Right change the picture; any other button brings the home screen back.
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) art.step(-1);
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) art.step(1);
                else if (e.getRepeatCount() == 0) setUiShown(true);
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            setUiShown(true); // restarts the auto-hide timer
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
                setUiShown(false);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MENU) {
                boolean on = !autoHideOn();
                Ui.prefs(this).edit().putBoolean("autoHide", on).apply();
                art.flash(on ? "Home hides after a minute" : "Home stays on screen");
                setUiShown(true);
                return true;
            }
        } else if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE || k == KeyEvent.KEYCODE_MENU) {
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        // Handled in dispatchKeyEvent: Back hides the home layer.
    }
}
