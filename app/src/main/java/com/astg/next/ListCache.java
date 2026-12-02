package com.astg.next;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Remembers the last lists on disk so the app can show them instantly. */
public final class ListCache {
    private static final String PREFS = "astg_cache";

    /** A cached list and when it was saved. */
    public static final class Cached {
        public final List<VideoEntry> list;
        public final long time;

        Cached(final List<VideoEntry> list, final long time) {
            this.list = list;
            this.time = time;
        }
    }

    private ListCache() { }

    private static SharedPreferences prefs(final Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void put(final Context context, final String key,
                           final List<VideoEntry> list) {
        final JSONArray array = new JSONArray();
        try {
            for (final VideoEntry e : list) {
                array.put(e.toJson());
            }
        } catch (final JSONException e) {
            return;
        }
        prefs(context).edit().putString(key, array.toString())
                .putLong(key + "_t", System.currentTimeMillis()).apply();
    }

    public static Cached get(final Context context, final String key) {
        final String raw = prefs(context).getString(key, null);
        if (raw == null) {
            return null;
        }
        try {
            final JSONArray array = new JSONArray(raw);
            final List<VideoEntry> list = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                list.add(VideoEntry.fromJson(array.getJSONObject(i)));
            }
            return list.isEmpty() ? null : new Cached(list, prefs(context).getLong(key + "_t", 0));
        } catch (final JSONException e) {
            return null;
        }
    }
}
