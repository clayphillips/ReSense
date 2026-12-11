package com.cleanframe.firetv;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * Picks Art Mode's collection by date. The art folder on the TV holds one subfolder per
 * collection (winter, christmas, halloween…); pictures directly in the art folder are
 * favourites and always included.
 *
 * During a holiday the playlist is the holiday's pictures followed by the season's;
 * the rest of the year it is the season's. Empty or missing folders are skipped.
 */
final class Seasons {
    /** Collections in the order the art picker lists them, with their display names. */
    static final String[] ORDER = {
        "winter", "spring", "summer", "autumn",
        "newyear", "valentines", "stpatricks", "easter", "july4", "halloween", "thanksgiving", "christmas"
    };
    static final String[] LABELS = {
        "Winter", "Spring", "Summer", "Autumn",
        "New Year", "Valentine's Day", "St Patrick's Day", "Easter", "Fourth of July", "Halloween", "Thanksgiving", "Christmas"
    };

    private Seasons() {}

    static String label(String name) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i].equals(name)) return LABELS[i];
        if (name.isEmpty()) return name;
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** The holiday collection for this date, or null. */
    static String holiday(Calendar d) {
        int m = d.get(Calendar.MONTH) + 1, day = d.get(Calendar.DAY_OF_MONTH);
        int y = d.get(Calendar.YEAR);
        if ((m == 12 && day >= 27) || (m == 1 && day <= 3)) return "newyear";
        if (m == 12 && day <= 26) return "christmas";
        if (m == 2 && day >= 7 && day <= 14) return "valentines";
        if (m == 3 && day >= 10 && day <= 17) return "stpatricks";
        if ((m == 6 && day >= 28) || (m == 7 && day <= 5)) return "july4";
        if (m == 10 && day >= 15) return "halloween";
        int doy = d.get(Calendar.DAY_OF_YEAR);
        Calendar easter = easter(y);
        int e = easter.get(Calendar.DAY_OF_YEAR);
        if (doy >= e - 7 && doy <= e + 1) return "easter";
        Calendar tg = thanksgiving(y);
        int t = tg.get(Calendar.DAY_OF_YEAR);
        if (doy >= t - 6 && doy <= t + 3) return "thanksgiving";
        return null;
    }

    static String season(Calendar d) {
        int m = d.get(Calendar.MONTH) + 1;
        if (m == 12 || m <= 2) return "winter";
        if (m <= 5) return "spring";
        if (m <= 8) return "summer";
        return "autumn";
    }

    /** Pictures for today, or an empty list when the art folder has none. */
    static List<File> playlist(File art, Calendar d) {
        List<File> out = new ArrayList<File>();
        if (art == null) return out;
        String h = holiday(d);
        if (h != null) out.addAll(images(new File(art, h)));
        out.addAll(images(new File(art, season(d))));
        out.addAll(images(art));
        return out;
    }

    static List<File> images(File dir) {
        List<File> out = new ArrayList<File>();
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName().toLowerCase();
            if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))) {
                out.add(f);
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Western (Gregorian) Easter Sunday: the anonymous Gregorian algorithm. */
    static Calendar easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4;
        int f = (b + 8) / 25, g = (b - f + 1) / 3, h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(y, month - 1, day);
        return cal;
    }

    /** US Thanksgiving: the fourth Thursday of November. */
    static Calendar thanksgiving(int y) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(y, Calendar.NOVEMBER, 1);
        int offset = (Calendar.THURSDAY - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        cal.add(Calendar.DAY_OF_MONTH, offset + 21);
        return cal;
    }
}
