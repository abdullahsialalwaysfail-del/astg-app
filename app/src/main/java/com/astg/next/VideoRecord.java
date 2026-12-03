package com.astg.next;

import androidx.annotation.NonNull;
import androidx.room.Entity;

/** Saved/history video record. URL and kind form the unique key. */
@Entity(tableName = "library_videos", primaryKeys = {"url", "kind"})
public class VideoRecord {
    @NonNull
    public String url = "";
    @NonNull
    public String kind = "";
    public String title;
    public String uploader;
    public String thumb;
    public String avatar;
    public String dateText;
    public long durationSec;
    public long views;
    public boolean live;
    public long updatedAt;

    public VideoRecord() { }

    public static VideoRecord from(final VideoEntry entry, final String kind,
                                   final long updatedAt) {
        final VideoRecord row = new VideoRecord();
        row.url = entry.url;
        row.kind = kind;
        row.title = entry.title;
        row.uploader = entry.uploader;
        row.thumb = entry.thumb;
        row.avatar = entry.avatar;
        row.dateText = entry.dateText;
        row.durationSec = entry.durationSec;
        row.views = entry.views;
        row.live = entry.live;
        row.updatedAt = updatedAt;
        return row;
    }

    public VideoEntry toEntry() {
        return new VideoEntry(url, title, uploader, thumb, avatar, dateText,
                durationSec, views, live);
    }
}
