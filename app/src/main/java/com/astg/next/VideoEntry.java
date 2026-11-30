package com.astg.next;

import org.json.JSONException;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.localization.DateWrapper;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

/** One video as shown in lists, and as stored in the library. */
public final class VideoEntry {
    public final String url;
    public final String title;
    public final String uploader;
    public final String thumb;
    public final String avatar;
    public final String dateText;
    public final long durationSec;
    public final long views;
    public final boolean live;

    public VideoEntry(final String url, final String title, final String uploader,
                      final String thumb, final String avatar, final String dateText,
                      final long durationSec, final long views, final boolean live) {
        this.url = url;
        this.title = title;
        this.uploader = uploader;
        this.thumb = thumb;
        this.avatar = avatar;
        this.dateText = dateText;
        this.durationSec = durationSec;
        this.views = views;
        this.live = live;
    }

    public static VideoEntry from(final StreamInfoItem item) {
        return new VideoEntry(item.getUrl(), item.getName(), item.getUploaderName(),
                Engine.pickImage(item.getThumbnails()),
                Engine.pickImage(item.getUploaderAvatars()),
                item.getTextualUploadDate(), item.getDuration(), item.getViewCount(),
                item.getStreamType() == StreamType.LIVE_STREAM);
    }

    public static VideoEntry from(final StreamInfo info) {
        return new VideoEntry(info.getUrl(), info.getName(), info.getUploaderName(),
                Engine.pickImage(info.getThumbnails()),
                Engine.pickImage(info.getUploaderAvatars()),
                dateText(info), info.getDuration(), info.getViewCount(),
                info.getStreamType() == StreamType.LIVE_STREAM);
    }

    private static String dateText(final StreamInfo info) {
        final DateWrapper date = info.getUploadDate();
        if (date == null) {
            return null;
        }
        return date.offsetDateTime().toLocalDate().toString();
    }

    /** Fills in uploader name and avatar when the list did not provide them. */
    public VideoEntry withUploader(final String name, final String avatarUrl) {
        final boolean noName = uploader == null || uploader.isEmpty();
        final boolean noAvatar = avatar == null || avatar.isEmpty();
        return new VideoEntry(url, title, noName ? name : uploader, thumb,
                noAvatar ? avatarUrl : avatar, dateText, durationSec, views, live);
    }

    public JSONObject toJson() throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("url", url);
        o.put("title", title);
        o.put("uploader", uploader);
        o.put("thumb", thumb);
        o.put("avatar", avatar);
        o.put("date", dateText);
        o.put("duration", durationSec);
        o.put("views", views);
        o.put("live", live);
        return o;
    }

    public static VideoEntry fromJson(final JSONObject o) {
        return new VideoEntry(o.optString("url"), o.optString("title"),
                o.optString("uploader"), o.optString("thumb", null),
                o.optString("avatar", null), o.optString("date", null),
                o.optLong("duration"), o.optLong("views", -1), o.optBoolean("live"));
    }
}
