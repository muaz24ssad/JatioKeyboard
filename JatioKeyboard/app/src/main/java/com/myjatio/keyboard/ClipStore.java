package com.myjatio.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Stores pinned texts (fixed order) and recent clipboard texts, only on this phone. */
final class ClipStore {
    private static final String PREFS = "jatio_kb";
    private static final String PINS = "pins";
    private static final String RECENT = "recent";
    private static final int MAX_RECENT = 30;

    private ClipStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static List<String> load(Context c, String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static void save(Context c, String key, List<String> list) {
        prefs(c).edit().putString(key, new JSONArray(list).toString()).apply();
    }

    static List<String> getPins(Context c) {
        return load(c, PINS);
    }

    /** New pins go to the END of the list. */
    static void addPin(Context c, String text) {
        List<String> l = load(c, PINS);
        if (!l.contains(text)) l.add(text);
        save(c, PINS, l);
    }

    /** Editing replaces the text in the SAME position, so the pin never jumps to the top. */
    static void setPin(Context c, int index, String text) {
        List<String> l = load(c, PINS);
        if (index >= 0 && index < l.size()) {
            l.set(index, text);
            save(c, PINS, l);
        }
    }

    static void removePin(Context c, int index) {
        List<String> l = load(c, PINS);
        if (index >= 0 && index < l.size()) {
            l.remove(index);
            save(c, PINS, l);
        }
    }

    /** Empty when "Clipboard Recent Items" is off; old unpinned items are dropped first. */
    static List<String> getRecent(Context c) {
        if (!prefs(c).getBoolean("clip_recent", true)) return new ArrayList<String>();
        prune(c);
        return load(c, RECENT);
    }

    private static JSONObject stamps(Context c) {
        try {
            return new JSONObject(prefs(c).getString("recent_ts", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static void prune(Context c) {
        long keep;
        try {
            keep = Long.parseLong(prefs(c).getString("clip_keep_ms", "0"));
        } catch (NumberFormatException e) {
            keep = 0;
        }
        if (keep <= 0) return;
        JSONObject ts = stamps(c);
        List<String> l = load(c, RECENT);
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (int i = l.size() - 1; i >= 0; i--) {
            long t = ts.optLong(l.get(i), 0);
            if (t > 0 && now - t > keep) {
                l.remove(i);
                changed = true;
            }
        }
        if (changed) save(c, RECENT, l);
    }

    static void addRecent(Context c, String text) {
        List<String> l = load(c, RECENT);
        l.remove(text);
        l.add(0, text);
        while (l.size() > MAX_RECENT) l.remove(l.size() - 1);
        save(c, RECENT, l);
        try {
            JSONObject ts = stamps(c);
            ts.put(text, System.currentTimeMillis());
            prefs(c).edit().putString("recent_ts", ts.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    static void removeRecent(Context c, String text) {
        List<String> l = load(c, RECENT);
        l.remove(text);
        save(c, RECENT, l);
    }

    static void clearRecent(Context c) {
        save(c, RECENT, new ArrayList<String>());
    }
}
