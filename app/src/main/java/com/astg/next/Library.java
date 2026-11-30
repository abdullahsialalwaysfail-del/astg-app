package com.astg.next;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Saved videos and watch history, stored on the phone. */
public final class Library {
    private static final String PREFS = "astg_library";
    private static final String KEY_SAVED = "saved";
    private static final String KEY_HISTORY = "history";
    private static final int MAX_HISTORY = 100;

    private Library() { }

    public static List<VideoEntry> saved(final Context context) {
        return read(context, KEY_SAVED);
    }

    public static List<VideoEntry> history(final Context context) {
        return read(context, KEY_HISTORY);
    }

    public static boolean isSaved(final Context context, final String url) {
        for (final VideoEntry e : saved(context)) {
            if (e.url.equals(url)) {
                return true;
            }
        }
        return false;
    }

    /** Adds or removes the video. Returns true if it is saved afterwards. */
    public static boolean toggleSaved(final Context context, final VideoEntry entry) {
        final List<VideoEntry> list = saved(context);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).url.equals(entry.url)) {
                list.remove(i);
                write(context, KEY_SAVED, list);
                return false;
            }
        }
        list.add(0, entry);
        write(context, KEY_SAVED, list);
        return true;
    }

    public static void addHistory(final Context context, final VideoEntry entry) {
        final List<VideoEntry> list = history(context);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).url.equals(entry.url)) {
                list.remove(i);
                break;
            }
        }
        list.add(0, entry);
        while (list.size() > MAX_HISTORY) {
            list.remove(list.size() - 1);
        }
        write(context, KEY_HISTORY, list);
    }

    private static List<VideoEntry> read(final Context context, final String key) {
        final List<VideoEntry> out = new ArrayList<>();
        final SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        final String raw = prefs.getString(key, "[]");
        try {
            final JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                out.add(VideoEntry.fromJson(array.getJSONObject(i)));
            }
        } catch (final JSONException e) {
            // broken data: start fresh
        }
        return out;
    }

    private static void write(final Context context, final String key,
                              final List<VideoEntry> list) {
        final JSONArray array = new JSONArray();
        try {
            for (final VideoEntry e : list) {
                array.put(e.toJson());
            }
        } catch (final JSONException e) {
            return;
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(key, array.toString()).apply();
    }
}
