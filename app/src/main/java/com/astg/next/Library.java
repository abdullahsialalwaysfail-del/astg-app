package com.astg.next;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Saved videos, watch history and subscriptions, stored on the phone. */
public final class Library {
    private static final String PREFS = "astg_library";
    private static final String KEY_SAVED = "saved";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_SUBS = "subs";
    private static final int MAX_HISTORY = 100;

    private Library() { }

    // ----- videos -----

    public static List<VideoEntry> saved(final Context context) {
        return readVideos(context, KEY_SAVED);
    }

    public static List<VideoEntry> history(final Context context) {
        return readVideos(context, KEY_HISTORY);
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
                writeVideos(context, KEY_SAVED, list);
                return false;
            }
        }
        list.add(0, entry);
        writeVideos(context, KEY_SAVED, list);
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
        writeVideos(context, KEY_HISTORY, list);
    }

    public static void clearHistory(final Context context) {
        prefs(context).edit().remove(KEY_HISTORY).apply();
    }

    // ----- resume position -----

    private static String positionKey(final String url) {
        return "pos_" + url.hashCode();
    }

    /** Where the video was left (milliseconds), 0 if unknown. */
    public static long position(final Context context, final String url) {
        return context.getSharedPreferences("astg_positions", Context.MODE_PRIVATE)
                .getLong(positionKey(url), 0);
    }

    public static void setPosition(final Context context, final String url, final long ms) {
        final android.content.SharedPreferences.Editor editor = context
                .getSharedPreferences("astg_positions", Context.MODE_PRIVATE).edit();
        if (ms <= 0) {
            editor.remove(positionKey(url));
        } else {
            editor.putLong(positionKey(url), ms);
        }
        editor.apply();
    }

    // ----- subscriptions -----

    public static List<ChannelEntry> subs(final Context context) {
        final List<ChannelEntry> out = new ArrayList<>();
        final String raw = prefs(context).getString(KEY_SUBS, "[]");
        try {
            final JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                out.add(ChannelEntry.fromJson(array.getJSONObject(i)));
            }
        } catch (final JSONException e) {
            // broken data: start fresh
        }
        return out;
    }

    public static boolean isSubscribed(final Context context, final String url) {
        for (final ChannelEntry c : subs(context)) {
            if (c.url.equals(url)) {
                return true;
            }
        }
        return false;
    }

    /** Subscribes or unsubscribes. Returns true if subscribed afterwards. */
    public static boolean toggleSub(final Context context, final ChannelEntry channel) {
        final List<ChannelEntry> list = subs(context);
        boolean nowSubscribed = true;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).url.equals(channel.url)) {
                list.remove(i);
                nowSubscribed = false;
                break;
            }
        }
        if (nowSubscribed) {
            list.add(0, channel);
        }
        final JSONArray array = new JSONArray();
        try {
            for (final ChannelEntry c : list) {
                array.put(c.toJson());
            }
        } catch (final JSONException e) {
            return !nowSubscribed;
        }
        prefs(context).edit().putString(KEY_SUBS, array.toString()).apply();
        return nowSubscribed;
    }

    // ----- helpers -----

    private static android.content.SharedPreferences prefs(final Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static List<VideoEntry> readVideos(final Context context, final String key) {
        final List<VideoEntry> out = new ArrayList<>();
        final String raw = prefs(context).getString(key, "[]");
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

    private static void writeVideos(final Context context, final String key,
                                    final List<VideoEntry> list) {
        final JSONArray array = new JSONArray();
        try {
            for (final VideoEntry e : list) {
                array.put(e.toJson());
            }
        } catch (final JSONException e) {
            return;
        }
        prefs(context).edit().putString(key, array.toString()).apply();
    }
}
