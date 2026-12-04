package com.haligali.messenger.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {MessageEntity.class, ConversationEntity.class}, version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase INSTANCE;

    public abstract MessageDao messages();
    public abstract ConversationDao conversations();

    public static AppDatabase get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(ctx.getApplicationContext(), AppDatabase.class, "haligali.db")
                            .fallbackToDestructiveMigration()
                            .allowMainThreadQueries() // demo/simple; keep UI responsive by small data
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
