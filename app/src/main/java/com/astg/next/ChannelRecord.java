package com.astg.next;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Persisted channel subscription row. */
@Entity(tableName = "library_channels")
public class ChannelRecord {
    @PrimaryKey
    public String url;

    public String name;
    public String avatar;

    public ChannelRecord() { }

    public ChannelRecord(final String url, final String name, final String avatar) {
        this.url = url;
        this.name = name;
        this.avatar = avatar;
    }

    public ChannelEntry toEntry() {
        return new ChannelEntry(url, name, avatar);
    }
}
