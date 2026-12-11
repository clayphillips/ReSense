package com.cleanframe.firetv;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Makes CleanFrame the screen the remote's Home button opens.
 *
 * Fire OS does not let another app become the home screen, so this accessibility service:
 *  1. catches the Home button and opens CleanFrame instead;
 *  2. as a safety net, notices when Fire TV's own home screen comes to the front (power-on,
 *     after an update, or anything that bypasses the key) and replaces it with CleanFrame;
 *  3. switches HDMI inputs for CleanFrame's tiles. Fire OS only lets Amazon's own apps change
 *     the input, so it opens Fire TV's home screen and selects Inputs, then the HDMI tile, the
 *     same way the remote would.
 *
 * Nothing is disabled or deleted. Turning this service off restores the Fire TV home screen.
 */
public final class HomeGuard extends AccessibilityService {
    private static final String TAG = "CleanFrameHome";
    private static final String FIRE_LAUNCHER = "com.amazon.tv.launcher";
    private static final long INPUT_TIMEOUT_MS = 25000;

    private static volatile HomeGuard instance;

    /**
     * "Fire TV home" in CleanFrame's Apps screen: leave Amazon's home screen up until the next
     * press of Home (or half an hour), then take over again.
     */
    private static volatile long fireHomeUntil;

    static void allowFireHome() {
        fireHomeUntil = SystemClock.uptimeMillis() + 30 * 60000L;
    }

    static void openFireHome(Context c) {
        allowFireHome();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        i.setClassName(FIRE_LAUNCHER, FIRE_LAUNCHER + ".ui.HomeActivity_vNext");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!Launch.start(c, i)) fireHomeUntil = 0;
    }

    /**
     * Switches the TV to the input whose tile Fire TV labels {@code label} (for example "HDMI1").
     * Returns false when this service isn't running, so the caller can fall back.
     */
    static boolean selectInput(Context c, String label) {
        HomeGuard g = instance;
        if (g == null) return false;
        g.handler.post(new Runnable() {
            @Override public void run() { g.beginInput(label); }
        });
        return true;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastRedirect;

    private String pendingInput;
    private long inputDeadline;
    private long inputsClickedAt;

    private void beginInput(String label) {
        long now = SystemClock.uptimeMillis();
        pendingInput = label;
        inputDeadline = now + INPUT_TIMEOUT_MS;
        inputsClickedAt = 0;
        tilePressedAt = 0;
        fireHomeUntil = inputDeadline;
        Log.i(TAG, "Switching to " + label + " through Fire TV home");
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        i.setClassName(FIRE_LAUNCHER, FIRE_LAUNCHER + ".ui.HomeActivity_vNext");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (!Launch.start(this, i)) {
            pendingInput = null;
            fireHomeUntil = 0;
            return;
        }
        handler.removeCallbacks(inputStep);
        handler.postDelayed(inputStep, 300);
    }

    private long tilePressedAt;
    private long lastMoveAt;

    private final Runnable inputStep = new Runnable() {
        @Override public void run() {
            String label = pendingInput;
            if (label == null) return;
            long now = SystemClock.uptimeMillis();
            // This service only listens for screen changes, so its copy of the screen goes stale
            // as the selection moves: read it fresh each step.
            if (Build.VERSION.SDK_INT >= 33) clearCache();
            AccessibilityNodeInfo root = getRootInActiveWindow();
            CharSequence pkg = root == null ? null : root.getPackageName();
            boolean onFireHome = pkg != null && FIRE_LAUNCHER.contentEquals(pkg);
            if (tilePressedAt > 0 && pkg != null && !onFireHome) {
                Log.i(TAG, "Switched to " + label + " (" + pkg + ")");
                finishInput();
                return;
            }
            if (now > inputDeadline) {
                pendingInput = null;
                allowFireHome();   // leave Fire TV home up so the input can be picked by hand
                Log.w(TAG, "Couldn't select " + label + " on Fire TV home");
                Toast.makeText(HomeGuard.this, "Choose Inputs, then " + label + ".", Toast.LENGTH_LONG).show();
                return;
            }
            if (onFireHome && now - tilePressedAt > 1500 && now - lastMoveAt > 400) navigate(root, label, now);
            handler.postDelayed(this, 250);
        }
    };

    private void finishInput() {
        pendingInput = null;
        tilePressedAt = 0;
        fireHomeUntil = 0;
    }

    /**
     * One remote press, judged by what is selected right now: get to Inputs and press OK, then
     * down into the inputs row and across to the tile, then OK.
     */
    private void navigate(AccessibilityNodeInfo root, String label, long now) {
        lastMoveAt = now;
        AccessibilityNodeInfo cur = focused(root);
        String sel = cur == null ? "" : name(cur);
        if (sel.equalsIgnoreCase(label)) {
            remote(GLOBAL_ACTION_DPAD_CENTER, label);
            tilePressedAt = now;
            return;
        }
        if (sel.equalsIgnoreCase("Inputs")) {
            if (now - inputsClickedAt > 3000) {
                remote(GLOBAL_ACTION_DPAD_CENTER, "Inputs");
                inputsClickedAt = now;
            } else {
                remote(GLOBAL_ACTION_DPAD_DOWN, "into the inputs row");
            }
            return;
        }
        Rect c = new Rect();
        if (cur != null) cur.getBoundsInScreen(c);
        if (cur != null && isInputTile(sel)) {
            // In the inputs row on another tile: slide across toward the one we want.
            AccessibilityNodeInfo tile = findByDesc(root, label, false);
            int dir = GLOBAL_ACTION_DPAD_LEFT;
            if (tile != null) {
                Rect t = new Rect();
                tile.getBoundsInScreen(t);
                if (t.centerX() > c.centerX()) dir = GLOBAL_ACTION_DPAD_RIGHT;
            }
            remote(dir, "across to " + label + " from " + sel);
            return;
        }
        // Anywhere else: get into the menu bar, then slide along it to Inputs.
        String n = sel.toLowerCase(Locale.US);
        if (n.contains("profile")) {
            remote(GLOBAL_ACTION_DPAD_RIGHT, "toward Inputs from " + sel);
            return;
        }
        if (n.equals("my stuff") || n.equals("find") || n.equals("search") || n.equals("home") || n.equals("live")) {
            remote(GLOBAL_ACTION_DPAD_LEFT, "toward Inputs from " + sel);
            return;
        }
        AccessibilityNodeInfo inputs = findByDesc(root, "Inputs", true);
        if (inputs == null) inputs = findByDesc(root, "Inputs", false);
        int action = GLOBAL_ACTION_DPAD_UP;
        if (inputs != null && cur != null) {
            Rect t = new Rect();
            inputs.getBoundsInScreen(t);
            if (c.centerY() > t.bottom) action = GLOBAL_ACTION_DPAD_UP;
            else if (c.centerY() < t.top) action = GLOBAL_ACTION_DPAD_DOWN;
            else action = GLOBAL_ACTION_DPAD_LEFT;   // an app in the menu bar: Inputs is to the left
        }
        remote(action, "toward the menu bar from '" + sel + "' " + c.toShortString());
    }

    private static boolean isInputTile(String name) {
        String n = name.toLowerCase(Locale.US);
        return n.startsWith("hdmi") || n.contains("antenna") || n.contains("cable")
                || n.contains("media player") || n.startsWith("av");
    }

    private static String name(AccessibilityNodeInfo n) {
        CharSequence d = n.getContentDescription();
        if (d == null || d.toString().trim().isEmpty()) d = n.getText();
        return d == null ? "" : d.toString().trim();
    }

    /** The innermost item that has the remote's selection. */
    private static AccessibilityNodeInfo focused(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo best = null;
        long bestArea = Long.MAX_VALUE;
        ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
        q.add(root);
        int seen = 0;
        Rect r = new Rect();
        while (!q.isEmpty() && seen++ < 3000) {
            AccessibilityNodeInfo n = q.poll();
            if (n.isFocused()) {
                n.getBoundsInScreen(r);
                long area = (long) r.width() * r.height();
                if (area > 0 && area < bestArea) { best = n; bestArea = area; }
            }
            addChildren(q, n);
        }
        return best != null ? best : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
    }

    /** A remote button press (Android 13+ lets accessibility services send D-pad keys). */
    private void remote(int action, String what) {
        boolean ok = Build.VERSION.SDK_INT >= 33 && performGlobalAction(action);
        Log.i(TAG, "Remote press " + what + ": " + ok);
    }

    /** Walks the screen for a selectable item whose description or text is {@code desc}. */
    private static AccessibilityNodeInfo findByDesc(AccessibilityNodeInfo root, String desc, boolean mustBeVisible) {
        ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
        q.add(root);
        int seen = 0;
        while (!q.isEmpty() && seen++ < 3000) {
            AccessibilityNodeInfo n = q.poll();
            if ((matches(n.getContentDescription(), desc) || matches(n.getText(), desc))
                    && (!mustBeVisible || n.isVisibleToUser()) && (n.isClickable() || n.isFocusable())) return n;
            addChildren(q, n);
        }
        return null;
    }

    private static void addChildren(ArrayDeque<AccessibilityNodeInfo> q, AccessibilityNodeInfo n) {
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo child = n.getChild(i);   // null while the screen is changing
            if (child != null) q.add(child);
        }
    }

    private static boolean matches(CharSequence v, String want) {
        return v != null && v.toString().trim().equalsIgnoreCase(want);
    }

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
        instance = this;
        Log.i(TAG, "Home button guard connected");
        // After a restart Fire TV home can be up before this service starts, and no screen
        // change would follow to trigger the redirect. Look a few times while the TV settles.
        for (long delay : new long[]{1000, 4000, 10000}) handler.postDelayed(startupCheck, delay);
    }

    private final Runnable startupCheck = new Runnable() {
        @Override public void run() {
            if (pendingInput != null || SystemClock.uptimeMillis() < fireHomeUntil) return;
            if (Build.VERSION.SDK_INT >= 33) clearCache();
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null || root.getPackageName() == null || !FIRE_LAUNCHER.contentEquals(root.getPackageName())) return;
            // Fire TV Settings shares the package; only its home screen has "My Stuff".
            if (findByDesc(root, "My Stuff", false) == null) return;
            openHome("fire home up at start");
        }
    };

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        // The remote's TV button (it sends GUIDE) opens Art Mode from anywhere; pressed again in
        // CleanFrame it brings the home screen back.
        if (e.getKeyCode() == KeyEvent.KEYCODE_GUIDE) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                fireHomeUntil = 0;
                finishInput();
                openArt();
            }
            return true;
        }
        if (e.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (e.getAction() == KeyEvent.ACTION_UP) {
            fireHomeUntil = 0;
            finishInput();
            openHome("home key");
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
        if (!cls.toString().contains("HomeActivity")) return;
        if (SystemClock.uptimeMillis() < fireHomeUntil) {
            Log.i(TAG, "Fire TV home asked for; leaving it up");
            return;
        }
        openHome("fire home shown");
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

    private void openArt() {
        Log.i(TAG, "Opening Art Mode: TV button");
        Intent i = new Intent(this, HomeActivity.class).putExtra(HomeActivity.EXTRA_ART, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            startActivity(i);
        } catch (RuntimeException ex) {
            Log.w(TAG, "Could not open Art Mode", ex);
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        handler.removeCallbacksAndMessages(null);
        try { unregisterReceiver(customHome); } catch (RuntimeException ignored) {}
        super.onDestroy();
    }
}
