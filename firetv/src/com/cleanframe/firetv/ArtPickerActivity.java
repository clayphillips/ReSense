package com.cleanframe.firetv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Choosing art: first the collections (Automatic, each season and holiday, favourites and
 * the CleanFrame photographs), then the pictures inside one. Choosing a picture shows it on
 * the home screen straight away; "Play all" rotates through the collection. The button at
 * the top sets how often the art changes, including never.
 */
public final class ArtPickerActivity extends Activity {
    private static final int THUMB_W = 400, THUMB_H = 225;

    private static final class Item {
        String label;
        String sub;
        File cover;           // picture file for the thumbnail, or null
        int bundledCover = -1; // or a bundled photograph
        String collection;     // collections level: the source to open or play
        int index = -1;        // pictures level: position in the collection; -1 = Play all
        boolean playing;
    }

    private final List<Item> items = new ArrayList<Item>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private LruCache<String, Bitmap> cache;
    private File thumbDir;

    private GridView grid;
    private TextView title, hint, intervalButton;
    private Adapter adapter;
    private String open;          // collection being shown, or null for the collections level
    private int openPosition;     // its position on the collections level, to return to

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Screens.fullscreen(this);
        int mem = (int) (Runtime.getRuntime().maxMemory() / 1024);
        cache = new LruCache<String, Bitmap>(Math.min(mem / 6, 24 * 1024)) {
            @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount() / 1024; }
        };
        thumbDir = new File(getCacheDir(), "thumbs");
        thumbDir.mkdirs();

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Screens.backdrop(this));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(Screens.px(this, 142), Screens.px(this, 76), Screens.px(this, 142), 0);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        title = Screens.text(this, "Art", 56, 500, Ui.INK);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        intervalButton = Screens.button(this, "");
        intervalButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleInterval(); }
        });
        header.addView(intervalButton, new LinearLayout.LayoutParams(-2, -2));
        column.addView(header);

        hint = Screens.text(this, "", 28, 400, Ui.INK_SOFT);
        hint.setPadding(0, Screens.px(this, 14), 0, 0);
        column.addView(hint);

        grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(Screens.px(this, 20));
        grid.setVerticalSpacing(Screens.px(this, 20));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(Screens.panel(this, 0x47FFFFFF, 0x80FFFFFF, 26));
        grid.setDrawSelectorOnTop(false);
        grid.setClipToPadding(false);
        int pad = Screens.px(this, 12);
        grid.setPadding(pad, Screens.px(this, 36), pad, Screens.px(this, 84));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View v, int position, long id) {
                choose(items.get(position), position);
            }
        });
        column.addView(grid, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);

        updateIntervalButton();
        showCollections(-1);
        grid.requestFocus();
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        cache.evictAll();
        super.onDestroy();
    }

    // ---------- Levels ----------

    private void showCollections(int focus) {
        open = null;
        items.clear();
        title.setText("Art");
        hint.setText("Choose a collection, or Automatic to follow the seasons and holidays.");
        String src = Wallpapers.source(this);
        Calendar now = Calendar.getInstance();

        Item auto = new Item();
        auto.label = "Automatic";
        String h = Seasons.holiday(now), s = Seasons.season(now);
        auto.sub = "Now: " + (h != null ? Seasons.label(h) + " + " : "") + Seasons.label(s);
        List<File> today = Seasons.playlist(Wallpapers.artFolder(this), now);
        if (today.isEmpty()) auto.bundledCover = Wallpapers.current(this); else auto.cover = today.get(0);
        auto.collection = "auto";
        auto.playing = "auto".equals(src);
        items.add(auto);

        for (String name : Seasons.ORDER) addCollection(name, Seasons.label(name), src);
        addCollection("favourites", "Favourites", src);

        Item bundled = new Item();
        bundled.label = "CleanFrame photos";
        bundled.sub = Wallpapers.IDS.length + " pictures";
        bundled.bundledCover = 0;
        bundled.collection = "bundled";
        bundled.playing = "bundled".equals(src);
        items.add(bundled);

        adapter.notifyDataSetChanged();
        int sel = focus;
        if (sel < 0) for (int i = 0; i < items.size(); i++) if (items.get(i).playing) sel = i;
        grid.setSelection(Math.max(0, sel));
    }

    private void addCollection(String name, String label, String src) {
        List<File> pics = Wallpapers.collection(this, name);
        if (pics.isEmpty()) return;
        Item it = new Item();
        it.label = label;
        it.sub = pics.size() + (pics.size() == 1 ? " picture" : " pictures");
        it.cover = pics.get(0);
        it.collection = name;
        it.playing = name.equals(src);
        items.add(it);
    }

    private void showPictures(String name, String label) {
        open = name;
        items.clear();
        title.setText(label);
        hint.setText("Choose a picture to show it now, or Play all.  Back returns to the collections.");
        boolean playingHere = name.equals(Wallpapers.source(this));
        SharedPreferences prefs = Ui.prefs(this);

        Item all = new Item();
        all.label = "Play all";
        all.index = -1;
        if ("bundled".equals(name)) {
            all.bundledCover = 0;
            all.sub = "Rotate through " + Wallpapers.IDS.length + " pictures";
            items.add(all);
            int cur = prefs.getInt("artBundled", -1);
            for (int i = 0; i < Wallpapers.IDS.length; i++) {
                Item it = new Item();
                it.label = Wallpapers.NAMES[i];
                it.bundledCover = i;
                it.index = i;
                it.playing = playingHere && i == cur;
                items.add(it);
            }
        } else {
            List<File> pics = Wallpapers.collection(this, name);
            all.cover = pics.isEmpty() ? null : pics.get(0);
            all.sub = "Rotate through " + pics.size() + " pictures";
            items.add(all);
            int cur = prefs.getInt("artIndex", -1);
            for (int i = 0; i < pics.size(); i++) {
                Item it = new Item();
                it.label = pretty(pics.get(i).getName());
                it.cover = pics.get(i);
                it.index = i;
                it.playing = playingHere && i == cur;
                items.add(it);
            }
        }
        adapter.notifyDataSetChanged();
        int sel = 0;
        for (int i = 0; i < items.size(); i++) if (items.get(i).playing) sel = i;
        grid.setSelection(sel);
    }

    private void choose(Item it, int position) {
        if (open == null) {
            if ("auto".equals(it.collection)) {
                apply("auto", 0);
                return;
            }
            openPosition = position;
            showPictures(it.collection, it.label);
            return;
        }
        apply(open, Math.max(0, it.index));
    }

    /** Saves the choice; the home screen picks it up when it comes back to the front. */
    private void apply(String source, int index) {
        SharedPreferences prefs = Ui.prefs(this);
        SharedPreferences.Editor e = prefs.edit();
        e.putString(Wallpapers.SOURCE, source);
        if ("bundled".equals(source)) {
            e.putInt("artBundled", index);
            e.putString("wallpaper", Wallpapers.IDS[index]);
        } else {
            e.putInt("artIndex", index);
        }
        e.putInt(ArtView.VERSION, prefs.getInt(ArtView.VERSION, 0) + 1);
        e.apply();
        finish();
    }

    private void cycleInterval() {
        long cur = Ui.prefs(this).getLong("artInterval", ArtView.INTERVALS[1]);
        int i = 0;
        while (i < ArtView.INTERVALS.length && ArtView.INTERVALS[i] != cur) i++;
        long next = ArtView.INTERVALS[(i + 1) % ArtView.INTERVALS.length];
        SharedPreferences prefs = Ui.prefs(this);
        prefs.edit().putLong("artInterval", next)
                .putInt(ArtView.VERSION, prefs.getInt(ArtView.VERSION, 0) + 1).apply();
        updateIntervalButton();
    }

    private void updateIntervalButton() {
        intervalButton.setText(ArtView.intervalLabel(Ui.prefs(this).getLong("artInterval", ArtView.INTERVALS[1])));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if ((k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) && open != null) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                showCollections(openPosition);
                grid.requestFocus();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    static String pretty(String file) {
        int dot = file.lastIndexOf('.');
        String n = dot > 0 ? file.substring(0, dot) : file;
        n = n.replaceFirst("^\\d+[-_ ]", "").replace('-', ' ').replace('_', ' ').trim();
        return n.isEmpty() ? file : Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    // ---------- Thumbnails ----------

    private String key(Item it) {
        if (it.cover != null) return it.cover.getAbsolutePath() + ":" + it.cover.lastModified();
        return it.bundledCover >= 0 ? "bundled:" + it.bundledCover : null;
    }

    private void loadThumb(final Item it, final ImageView into) {
        final String key = key(it);
        into.setTag(key);
        if (key == null) { into.setImageDrawable(null); return; }
        Bitmap hit = cache.get(key);
        if (hit != null) { into.setImageBitmap(hit); return; }
        into.setImageDrawable(null);
        loader.execute(new Runnable() {
            @Override public void run() {
                final Bitmap b = makeThumb(it, key);
                if (b == null) return;
                ui.post(new Runnable() {
                    @Override public void run() {
                        cache.put(key, b);
                        if (key.equals(into.getTag())) into.setImageBitmap(b);
                    }
                });
            }
        });
    }

    /** A 400 x 225 centred crop, kept on disk so the picker opens quickly next time. */
    private Bitmap makeThumb(Item it, String key) {
        File disk = new File(thumbDir, Integer.toHexString(key.hashCode()) + ".jpg");
        if (disk.exists()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(disk.getAbsolutePath(), o);
            if (b != null) return b;
        }
        Bitmap src = it.cover != null ? Wallpapers.thumb(it.cover, THUMB_W)
                : Wallpapers.asset(this, "wallpapers/" + Wallpapers.IDS[it.bundledCover] + ".jpg", 4);
        if (src == null) return null;
        Bitmap out = Bitmap.createBitmap(THUMB_W, THUMB_H, Bitmap.Config.RGB_565);
        Rect crop = Wallpapers.crop(src, THUMB_W / (float) THUMB_H);
        new Canvas(out).drawBitmap(src, crop, new Rect(0, 0, THUMB_W, THUMB_H), new Paint(Paint.FILTER_BITMAP_FLAG));
        src.recycle();
        FileOutputStream os = null;
        try {
            os = new FileOutputStream(disk);
            out.compress(Bitmap.CompressFormat.JPEG, 85, os);
        } catch (Exception ignored) {
        } finally {
            if (os != null) try { os.close(); } catch (Exception ignored) {}
        }
        return out;
    }

    // ---------- Grid ----------

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            Holder h = convert != null ? (Holder) convert.getTag() : new Holder();
            Item it = items.get(i);
            h.label.setText(it.label);
            String sub = it.sub;
            if (it.playing) sub = sub == null ? "Showing now" : sub + "  ·  Showing now";
            h.sub.setText(sub == null ? "" : sub);
            h.sub.setVisibility(sub == null ? View.GONE : View.VISIBLE);
            h.sub.setTextColor(it.playing ? 0xFFFFE0A0 : Ui.INK_FAINT);
            loadThumb(it, h.image);
            return h.cell;
        }
    }

    private final class Holder {
        final LinearLayout cell;
        final ImageView image;
        final TextView label, sub;

        Holder() {
            Activity a = ArtPickerActivity.this;
            cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            int p = Screens.px(a, 12);
            cell.setPadding(p, p, p, Screens.px(a, 16));
            image = new ImageView(a);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(Screens.panel(a, 0x26FFFFFF, 0, 16));
            image.setClipToOutline(true);
            cell.addView(image, new LinearLayout.LayoutParams(-1, Screens.px(a, 196)));
            label = Screens.text(a, "", 28, 500, Ui.INK);
            label.setSingleLine(true);
            label.setPadding(Screens.px(a, 4), Screens.px(a, 14), 0, 0);
            cell.addView(label);
            sub = Screens.text(a, "", 22, 400, Ui.INK_FAINT);
            sub.setSingleLine(true);
            sub.setPadding(Screens.px(a, 4), Screens.px(a, 6), 0, 0);
            cell.addView(sub);
            cell.setTag(this);
        }
    }
}
