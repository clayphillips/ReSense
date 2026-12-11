package com.cleanframe.firetv;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Makes CleanFrame the screen the remote's Home button opens.
 *
 * Fire OS does not let another app become the home screen, so this accessibility service:
 *  1. catches a short press of Home and opens CleanFrame instead (a long press still opens
 *     Fire TV's quick menu: Settings, Display Mirroring, Sleep and so on);
 *  2. as a safety net, notices when Fire TV's own home screen comes to the front (power-on,
 *     after an update, or anything that bypasses the key) and replaces it with CleanFrame.
 *
 * Nothing is disabled or deleted. Turning this service off restores the Fire TV home screen.
 */
public final class HomeGuard extends AccessibilityService {
    private static final String TAG = "CleanFrameHome";
    private static final String FIRE_LAUNCHER = "com.amazon.tv.launcher";
    private static final long LONG_PRESS_MS = 600;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean homeDown;
    private boolean longPressSent;
    private long lastRedirect;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (!homeDown) return;
            longPressSent = true;
            openQuickMenu();
        }
    };

    private final BroadcastReceiver customHome = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            // Fire OS tells interested apps that Home was pressed; key filtering normally gets there first.
            if (SystemClock.uptimeMillis() - lastRedirect > 800) openHome("custom-home broadcast");
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        IntentFilter f = new IntentFilter("com.amazon.tv.action.CUSTOM_HOME");
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(customHome, f, Context.RECEIVER_EXPORTED);
            else registerReceiver(customHome, f);
        } catch (RuntimeException e) {
            Log.w(TAG, "custom-home receiver unavailable", e);
        }
        Log.i(TAG, "Home button guard connected");
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                homeDown = true;
                longPressSent = false;
                handler.postDelayed(longPress, LONG_PRESS_MS);
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            homeDown = false;
            handler.removeCallbacks(longPress);
            if (!longPressSent) openHome("home key");
            return true;
        }
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = e.getPackageName();
        CharSequence cls = e.getClassName();
        if (pkg == null || cls == null || !FIRE_LAUNCHER.contentEquals(pkg)) return;
        // Only the home screen itself. Fire TV Settings and other screens live in the same package.
        if (cls.toString().contains("HomeActivity")) openHome("fire home shown");
    }

    // Safety valve: if CleanFrame keeps failing to stay open, stop redirecting for a while
    // so the Fire TV home screen remains usable.
    private final long[] recent = new long[4];
    private int recentNext;
    private long pausedUntil;

    private void openHome(String why) {
        long now = SystemClock.uptimeMillis();
        boolean automatic = !why.equals("home key");
        if (automatic) {
            // Only automatic redirects count: pressing Home quickly several times is fine.
            if (now < pausedUntil) {
                Log.w(TAG, "Redirect paused; leaving Fire TV home in place (" + why + ")");
                return;
            }
            long oldest = recent[recentNext];
            recent[recentNext] = now;
            recentNext = (recentNext + 1) % recent.length;
            if (oldest != 0 && now - oldest < 8000) {
                pausedUntil = now + 5 * 60000L;
                Log.w(TAG, "Too many automatic redirects in 8s; pausing for 5 minutes");
                return;
            }
        }
        lastRedirect = now;
        Log.i(TAG, "Opening CleanFrame: " + why);
        Intent i = new Intent(this, HomeActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            startActivity(i);
        } catch (RuntimeException ex) {
            Log.w(TAG, "Could not open CleanFrame", ex);
        }
    }

    /** Fire TV's quick menu (normally a long press of Home). */
    private void openQuickMenu() {
        try {
            Intent i = new Intent("com.amazon.tv.action.HOME_LONGPRESSED");
            i.setPackage("com.amazon.tv.settings.v2");
            sendBroadcast(i);
        } catch (RuntimeException ex) {
            Log.w(TAG, "Quick menu unavailable", ex);
            Launch.settings(this);
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        try { unregisterReceiver(customHome); } catch (RuntimeException ignored) {}
        super.onDestroy();
    }
}
