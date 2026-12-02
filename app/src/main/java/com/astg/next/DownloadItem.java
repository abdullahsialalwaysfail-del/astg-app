package com.astg.next;

import org.json.JSONException;
import org.json.JSONObject;

/** One download job (a file, or a video + audio pair that gets merged). */
public final class DownloadItem {
    public static final int QUEUED = 0;
    public static final int DOWNLOADING = 1;
    public static final int PAUSED = 2;
    public static final int MERGING = 3;
    public static final int DONE = 4;
    public static final int FAILED = 5;

    public long id;
    public String title;
    public String fileName;
    public String mime;
    public String url1;
    public String url2;
    public boolean merge;
    public String thumb;
    public volatile int state;
    public volatile long total = -1;
    public volatile long done;
    public volatile long speed;
    public String error;
    public String savedUri;

    public DownloadItem copy() {
        final DownloadItem c = new DownloadItem();
        c.id = id;
        c.title = title;
        c.fileName = fileName;
        c.mime = mime;
        c.url1 = url1;
        c.url2 = url2;
        c.merge = merge;
        c.thumb = thumb;
        c.state = state;
        c.total = total;
        c.done = done;
        c.speed = speed;
        c.error = error;
        c.savedUri = savedUri;
        return c;
    }

    public JSONObject toJson() throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("title", title);
        o.put("fileName", fileName);
        o.put("mime", mime);
        o.put("url1", url1);
        o.put("url2", url2);
        o.put("merge", merge);
        o.put("thumb", thumb);
        o.put("state", state);
        o.put("total", total);
        o.put("done", done);
        o.put("error", error);
        o.put("savedUri", savedUri);
        return o;
    }

    public static DownloadItem fromJson(final JSONObject o) {
        final DownloadItem d = new DownloadItem();
        d.id = o.optLong("id");
        d.title = o.optString("title");
        d.fileName = o.optString("fileName");
        d.mime = o.optString("mime");
        d.url1 = o.optString("url1", null);
        d.url2 = o.optString("url2", null);
        d.merge = o.optBoolean("merge");
        d.thumb = o.optString("thumb", null);
        d.state = o.optInt("state");
        d.total = o.optLong("total", -1);
        d.done = o.optLong("done");
        d.error = o.optString("error", null);
        d.savedUri = o.optString("savedUri", null);
        return d;
    }
}
