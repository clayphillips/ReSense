package com.cleanframe.firetv;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * Gets the TV ready for Windows + K (Miracast). Fire TV only accepts Miracast while its
 * Display Mirroring screen is open. That screen belongs to Amazon's Miracast receiver, which
 * lets other apps open it; the quick menu that normally leads there is for system apps only.
 */
final class Mirroring {
    static final String SINK = "com.amazon.miracast.sink";

    private Mirroring() {}

    static void start(Context c) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setClassName(SINK, SINK + ".DisplayMirroringSinkActivity");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Launch.start(c, i)) {
            Toast.makeText(c, "Now press Windows + K on the laptop.", Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(c, "Display Mirroring isn't available on this TV.", Toast.LENGTH_LONG).show();
        }
    }
}
