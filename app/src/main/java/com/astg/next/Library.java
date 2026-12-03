package com.astg.next;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Library persistence facade backed by Room, with one-time legacy import. */
public final class Library {
    private static final String PREFS = "astg_library";
    private static final String KEY_SAVED = "saved";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_SUBS = "subs";
    private static final String KEY_MIGRATED = "room_migrated_v1";
    private static final String SAVED = "saved";
    private static final String HISTORY = "history";

    private Library() { }

    public static List<VideoEntry> saved(final Context context) {
        return videos(context, SAVED);
    }

    public static List<VideoEntry> history(final Context context) {
        return videos(context, HISTORY);
    }

    private static List<VideoEntry> videos(final Context context, final String kind) {
        migrateLegacy(context);
        final List<VideoEntry> out = new ArrayList<>();
        for (final VideoRecord record : LibraryDatabase.get(context).libraryDao().videos(kind)) {
            out.add(record.toEntry());
        }
        return out;
    }

    public static boolean isSaved(final Context context, final String url) {
        migrateLegacy(context);
        return LibraryDatabase.get(context).libraryDao().video(url, SAVED) != null;
    }

    public static boolean toggleSaved(final Context context, final VideoEntry entry) {
        migrateLegacy(context);
        final LibraryDao dao = LibraryDatabase.get(context).libraryDao();
        if (dao.video(entry.url, SAVED) != null) {
            dao.deleteVideo(entry.url, SAVED);
            return false;
        }
        dao.putVideo(VideoRecord.from(entry, SAVED, System.currentTimeMillis()));
        return true;
    }

    public static void addHistory(final Context context, final VideoEntry entry) {
        migrateLegacy(context);
        final LibraryDao dao = LibraryDatabase.get(context).libraryDao();
        dao.putVideo(VideoRecord.from(entry, HISTORY, System.currentTimeMillis()));
        dao.trimHistory();
    }

    public static List<ChannelEntry> subs(final Context context) {
        migrateLegacy(context);
        final List<ChannelEntry> out = new ArrayList<>();
        for (final ChannelRecord record : LibraryDatabase.get(context).libraryDao().channels()) {
            out.add(record.toEntry());
        }
        return out;
    }

    public static boolean isSubscribed(final Context context, final String url) {
        migrateLegacy(context);
        return LibraryDatabase.get(context).libraryDao().channel(url) != null;
    }

    public static boolean toggleSub(final Context context, final ChannelEntry channel) {
        migrateLegacy(context);
        final LibraryDao dao = LibraryDatabase.get(context).libraryDao();
        if (dao.channel(channel.url) != null) {
            dao.deleteChannel(channel.url);
            return false;
        }
        dao.putChannel(new ChannelRecord(channel.url, channel.name, channel.avatar));
        return true;
    }

    private static synchronized void migrateLegacy(final Context context) {
        final android.content.SharedPreferences prefs = context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_MIGRATED, false)) {
            return;
        }

        final LibraryDao dao = LibraryDatabase.get(context).libraryDao();
        try {
            importVideos(prefs.getString(KEY_SAVED, "[]"), SAVED, dao);
            importVideos(prefs.getString(KEY_HISTORY, "[]"), HISTORY, dao);

            final JSONArray channels = new JSONArray(prefs.getString(KEY_SUBS, "[]"));
            for (int i = 0; i < channels.length(); i++) {
                final ChannelEntry entry = ChannelEntry.fromJson(channels.getJSONObject(i));
                dao.putChannel(new ChannelRecord(entry.url, entry.name, entry.avatar));
            }
            dao.trimHistory();
            prefs.edit().putBoolean(KEY_MIGRATED, true).apply();
        } catch (final JSONException e) {
            // Leave migration pending so a future run can retry safely.
        }
    }

    private static void importVideos(final String raw, final String kind, final LibraryDao dao)
            throws JSONException {
        final JSONArray array = new JSONArray(raw);
        final long now = System.currentTimeMillis();
        for (int i = 0; i < array.length(); i++) {
            final VideoEntry entry = VideoEntry.fromJson(array.getJSONObject(i));
            dao.putVideo(VideoRecord.from(entry, kind, now - i));
        }
    }
}
