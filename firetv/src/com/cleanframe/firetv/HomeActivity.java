package com.cleanframe.firetv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/** The home screen. HomeGuard brings this to the front whenever the remote's Home button is pressed. */
public final class HomeActivity extends Activity implements HomeView.Actions, Weather.Listener {
    private HomeView view;
    private Weather weather;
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

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        view = new HomeView(this, this);
        setContentView(view);
        hideBars();
        loadWallpaper(Wallpapers.current(this));
        weather = new Weather(this, this);
        view.setWeather(weather.cached());
        handlePlace(getIntent());
        view.requestFocus();
    }

    @Override
    public void onWeather(String line) {
        view.setWeather(line);
    }

    /** adb: am start -n com.cleanframe.firetv/.HomeActivity --es place "Austin, TX"  (or "auto") */
    private void handlePlace(Intent intent) {
        if (intent == null || !intent.hasExtra("place")) return;
        String place = intent.getStringExtra("place");
        intent.removeExtra("place");
        Weather.setPlace(this, place, new Runnable() {
            @Override public void run() {
                view.setWeather("");
                weather.refresh();
            }
        });
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void loadWallpaper(final int i) {
        new Thread(new Runnable() {
            @Override public void run() {
                final android.graphics.Bitmap photo = Wallpapers.photo(HomeActivity.this, i);
                final android.graphics.Bitmap glass = Wallpapers.glass(HomeActivity.this, i);
                handler.post(new Runnable() {
                    @Override public void run() { view.setWallpaper(photo, glass); }
                });
            }
        }, "wallpaper").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideBars();
        handler.removeCallbacks(ticker);
        ticker.run();
        handler.removeCallbacks(weatherTick);
        long age = System.currentTimeMillis() - Ui.prefs(this).getLong("wxAt", 0);
        handler.postDelayed(weatherTick, age >= Weather.REFRESH_MS ? 0 : Weather.REFRESH_MS - age);
        view.requestFocus();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(weatherTick);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handlePlace(intent);
        view.requestFocus();
    }

    @Override
    public void onTile(int index) {
        switch (index) {
            case 0: Launch.app(this, Launch.APPLE_TV, "Apple TV"); break;
            case 1: Launch.app(this, Launch.YOUTUBE_TV, "YouTube TV"); break;
            case 2: startActivity(new Intent(this, ArtActivity.class)); break;
            case 3: startActivity(new Intent(this, ShareActivity.class)); break;
            default: break;
        }
    }

    @Override
    public void onControl(int index) {
        switch (index) {
            case 0: loadWallpaper(Wallpapers.next(this)); break;
            case 1: startActivity(new Intent(this, AppsActivity.class)); break;
            case 2: Launch.settings(this); break;
            default: break;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // This is home: Back stays here. Menu changes the photograph.
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) return true;
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            loadWallpaper(Wallpapers.next(this));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        // Stay on the home screen.
    }
}
