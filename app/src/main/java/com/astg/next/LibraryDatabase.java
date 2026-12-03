package com.astg.next;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/** Application-local Room database for saved videos, history and subscriptions. */
@Database(entities = {VideoRecord.class, ChannelRecord.class}, version = 1,
        exportSchema = false)
public abstract class LibraryDatabase extends RoomDatabase {
    private static volatile LibraryDatabase instance;

    public abstract LibraryDao libraryDao();

    public static LibraryDatabase get(final Context context) {
        LibraryDatabase result = instance;
        if (result == null) {
            synchronized (LibraryDatabase.class) {
                result = instance;
                if (result == null) {
                    result = Room.databaseBuilder(context.getApplicationContext(),
                                    LibraryDatabase.class, "astg-library.db")
                            .build();
                    instance = result;
                }
            }
        }
        return result;
    }
}
