package com.cleanframe.firetv;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * Gets the TV ready for Windows + K (Miracast). Fire OS keeps its Display Mirroring screen
 * private, so this opens the remote's quick menu (the same as holding Home), where
 * Display Mirroring is one press away.
 */
final class Mirroring {
    private Mirroring() {}

    static void start(Context c) {
        try {
            Intent i = new Intent("com.amazon.tv.action.HOME_LONGPRESSED");
            i.setPackage("com.amazon.tv.settings.v2");
            c.sendBroadcast(i);
            Toast.makeText(c, "Choose Display Mirroring, then press Windows + K on the laptop.", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(c, "Hold Home on the remote, then choose Display Mirroring.", Toast.LENGTH_LONG).show();
        }
    }
}
