package net.janala.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.WindowManager;
import java.util.Map;

/**
 * Remembers screen brightness per movie / series (#220) and honours the Settings default
 * ("system" = device default, "max" = 100%).
 * প্রতিটা মুভি/সিরিজের ব্রাইটনেস আলাদা করে মনে রাখে, না থাকলে Settings-এর ডিফল্ট (সিস্টেম বা ১০০%) নেয়।
 */
final class TitleBright {
    private static final String PREFS = "janala_bright";
    private static final int MAX_ENTRIES = 200;

    static String titleKey(String videoKey) {
        if (videoKey == null) return "";
        int bar = videoKey.indexOf('|');
        return (bar > 0 ? videoKey.substring(0, bar) : videoKey).trim();
    }

    /** Apply saved brightness for this title, else defaultMode ("max" -> 100%). Skips Live TV. */
    static void apply(Activity a, String videoKey, String defaultMode, boolean live) {
        if (live || a == null) return;
        float b = -1f;
        String tk = titleKey(videoKey);
        if (!tk.isEmpty()) {
            SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (sp.contains(tk)) b = sp.getFloat(tk, -1f);
        }
        if (b < 0 && "max".equals(defaultMode)) b = 1f;
        if (b >= 0.02f && b <= 1f) {
            WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            lp.screenBrightness = b;
            a.getWindow().setAttributes(lp);
        }
    }

    /** Save the brightness the viewer dragged to for this movie/series. */
    static void save(Context c, String videoKey, float level, boolean live) {
        if (live || c == null || level < 0.02f || level > 1f) return;
        String tk = titleKey(videoKey);
        if (tk.isEmpty()) return;
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = sp.edit();
        Map<String, ?> all = sp.getAll();
        if (all.size() >= MAX_ENTRIES && !all.containsKey(tk)) {
            // drop one arbitrary older entry to keep prefs tiny
            for (String k : all.keySet()) { ed.remove(k); break; }
        }
        ed.putFloat(tk, level).apply();
    }
}
