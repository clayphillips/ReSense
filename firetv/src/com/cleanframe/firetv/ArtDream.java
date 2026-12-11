package com.cleanframe.firetv;

import android.service.dreams.DreamService;

/** Art Mode as the TV's screensaver. Any button wakes the TV as usual. */
public final class ArtDream extends DreamService {
    private ArtView art;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);
        art = new ArtView(this);
        setContentView(art);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        art.start();
    }

    @Override
    public void onDreamingStopped() {
        art.stop();
        super.onDreamingStopped();
    }
}
