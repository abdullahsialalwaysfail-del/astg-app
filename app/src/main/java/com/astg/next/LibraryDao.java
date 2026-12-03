package com.astg.next;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface LibraryDao {
    @Query("SELECT * FROM library_videos WHERE kind = :kind ORDER BY updatedAt DESC")
    List<VideoRecord> videos(final String kind);

    @Query("SELECT * FROM library_videos WHERE url = :url AND kind = :kind LIMIT 1")
    VideoRecord video(final String url, final String kind);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putVideo(final VideoRecord video);

    @Query("DELETE FROM library_videos WHERE url = :url AND kind = :kind")
    void deleteVideo(final String url, final String kind);

    @Query("DELETE FROM library_videos WHERE kind = 'history' AND url NOT IN "
            + "(SELECT url FROM library_videos WHERE kind = 'history' "
            + "ORDER BY updatedAt DESC LIMIT 100)")
    void trimHistory();

    @Query("SELECT * FROM library_channels ORDER BY rowid DESC")
    List<ChannelRecord> channels();

    @Query("SELECT * FROM library_channels WHERE url = :url LIMIT 1")
    ChannelRecord channel(final String url);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putChannel(final ChannelRecord channel);

    @Query("DELETE FROM library_channels WHERE url = :url")
    void deleteChannel(final String url);
}
