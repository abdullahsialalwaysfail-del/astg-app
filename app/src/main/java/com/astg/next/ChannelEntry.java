package com.astg.next;

import org.json.JSONException;
import org.json.JSONObject;

/** A subscribed channel. */
public final class ChannelEntry {
    public final String url;
    public final String name;
    public final String avatar;

    public ChannelEntry(final String url, final String name, final String avatar) {
        this.url = url;
        this.name = name;
        this.avatar = avatar;
    }

    public JSONObject toJson() throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("url", url);
        o.put("name", name);
        o.put("avatar", avatar);
        return o;
    }

    public static ChannelEntry fromJson(final JSONObject o) {
        return new ChannelEntry(o.optString("url"), o.optString("name"),
                o.optString("avatar", null));
    }
}
