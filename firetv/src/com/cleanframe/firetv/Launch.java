package com.cleanframe.firetv;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

/** Opening other apps and Fire TV screens. */
final class Launch {
    static final String APPLE_TV = "com.apple.atve.amazon.appletv";
    static final String YOUTUBE_TV = "com.amazon.firetv.youtube.tv";

    private Launch() {}

    /**
     * Switches the TV to an HDMI input. Fire OS reserves input switching for Amazon's apps, so
     * CleanFrame's Home helper opens Fire TV home and picks Inputs, then "HDMI<port>", for you.
     * Without the helper, Fire TV home opens and you pick the input yourself.
     */
    static void hdmi(Context c, int port, String label) {
        String tile = "HDMI" + port;
        if (HomeGuard.selectInput(c, tile)) return;
        HomeGuard.openFireHome(c);
        Toast.makeText(c, "Choose Inputs, then " + tile + " for " + label + ".", Toast.LENGTH_LONG).show();
    }

    static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static Intent intentFor(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    /** Opens an app, or its Amazon Appstore page when it is not installed yet. */
    static void app(Context c, String pkg, String label) {
        Intent i = intentFor(c, pkg);
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            if (start(c, i)) return;
        }
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("amzn://apps/android?p=" + pkg));
        store.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (start(c, store)) {
            Toast.makeText(c, label + " isn't installed yet. Opening the Appstore.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(c, label + " isn't installed. Install it from the Appstore.", Toast.LENGTH_LONG).show();
    }

    /**
     * Fire TV Settings. The standard settings action goes through Amazon's home screen on
     * Fire OS 8 (which HomeGuard would turn back), so open the settings screen itself first.
     */
    static void settings(Context c) {
        Intent direct = new Intent(Intent.ACTION_MAIN);
        direct.setClassName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.MainSettingsActivity");
        direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (start(c, direct)) return;
        Intent i = new Intent(Settings.ACTION_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!start(c, i)) Toast.makeText(c, "Fire TV settings aren't available.", Toast.LENGTH_SHORT).show();
    }

    static boolean start(Context c, Intent i) {
        try {
            c.startActivity(i);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        } catch (SecurityException e) {
            return false;
        }
    }
}
