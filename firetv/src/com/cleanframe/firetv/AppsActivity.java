package com.cleanframe.firetv;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Every installed TV app, as a simple grid. Back returns home. */
public final class AppsActivity extends Activity {
    private static final class App {
        String pkg;
        String label;
        Drawable banner;
        Drawable icon;
    }

    private final List<App> apps = new ArrayList<App>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Screens.fullscreen(this);
        load();

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Screens.backdrop(this));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(Screens.px(this, 142), Screens.px(this, 84), Screens.px(this, 142), 0);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        TextView title = Screens.text(this, "Apps", 56, 500, Ui.INK);
        column.addView(title);

        final GridView grid = new GridView(this);
        grid.setNumColumns(5);
        grid.setHorizontalSpacing(Screens.px(this, 28));
        grid.setVerticalSpacing(Screens.px(this, 28));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(Screens.panel(this, 0x47FFFFFF, 0x57FFFFFF, 26));
        grid.setDrawSelectorOnTop(false);
        grid.setClipToPadding(false);
        int pad = Screens.px(this, 14);
        grid.setPadding(pad, Screens.px(this, 48), pad, Screens.px(this, 84));
        grid.setAdapter(new Adapter());
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View v, int position, long id) {
                App app = apps.get(position);
                if (FIRE_HOME.equals(app.pkg)) HomeGuard.openFireHome(AppsActivity.this);
                else Launch.app(AppsActivity.this, app.pkg, app.label);
            }
        });
        column.addView(grid, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        grid.requestFocus();
    }

    /** First tile: Amazon's own home screen, until the next press of Home. */
    private static final String FIRE_HOME = "fire-home";

    private void load() {
        PackageManager pm = getPackageManager();
        App fire = new App();
        fire.pkg = FIRE_HOME;
        fire.label = "Fire TV home";
        try {
            fire.icon = pm.getApplicationIcon("com.amazon.tv.launcher");
        } catch (PackageManager.NameNotFoundException e) {
            fire.icon = getDrawable(R.drawable.ic_apps);
        }
        Set<String> seen = new HashSet<String>();
        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String category : categories) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo r : pm.queryIntentActivities(q, 0)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                String label = String.valueOf(r.loadLabel(pm));
                if (hidden(pkg, label)) continue;
                App a = new App();
                a.pkg = pkg;
                a.label = label;
                a.banner = r.activityInfo.loadBanner(pm);
                if (a.banner == null) a.banner = r.activityInfo.applicationInfo.loadBanner(pm);
                if (a.banner == null) a.icon = r.loadIcon(pm);
                apps.add(a);
            }
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(apps, new Comparator<App>() {
            @Override public int compare(App x, App y) { return collator.compare(x.label, y.label); }
        });
        apps.add(0, fire);
    }

    /** Fire TV system plumbing that shows up as "apps" but isn't useful from a home screen. */
    private static final String[] HIDDEN_LABELS = {"Home", "Fire TV Profile UI", "QuickSettings", "MultiMediaPlayer"};
    private static final String[] HIDDEN_PREFIXES = {"com.mediatek.", "com.android.", "com.amazon.tv.launcher", "com.amazon.tv.quicksettings"};

    private static boolean hidden(String pkg, String label) {
        for (String l : HIDDEN_LABELS) if (l.equalsIgnoreCase(label)) return true;
        for (String p : HIDDEN_PREFIXES) if (pkg.startsWith(p)) return true;
        return false;
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            App app = apps.get(i);
            LinearLayout cell = new LinearLayout(AppsActivity.this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            int p = Screens.px(AppsActivity.this, 14);
            cell.setPadding(p, p, p, p);

            ImageView img = new ImageView(AppsActivity.this);
            int w = Screens.px(AppsActivity.this, 256), h = Screens.px(AppsActivity.this, 144);
            if (app.banner != null) {
                img.setImageDrawable(app.banner);
                img.setScaleType(ImageView.ScaleType.FIT_CENTER);
                img.setBackground(Screens.panel(AppsActivity.this, 0x00000000, 0, 18));
                img.setClipToOutline(true);
            } else {
                img.setImageDrawable(app.icon);
                img.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                int ip = Screens.px(AppsActivity.this, 28);
                img.setPadding(ip, ip, ip, ip);
                img.setBackground(Screens.panel(AppsActivity.this, 0x1FFFFFFF, 0, 18));
                img.setClipToOutline(true);
            }
            cell.addView(img, new LinearLayout.LayoutParams(w, h));

            TextView label = Screens.text(AppsActivity.this, app.label, 26, 400, Ui.INK_SOFT);
            label.setSingleLine(true);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Screens.px(AppsActivity.this, 14), 0, 0);
            cell.addView(label, new LinearLayout.LayoutParams(w, -2));
            return cell;
        }
    }
}
