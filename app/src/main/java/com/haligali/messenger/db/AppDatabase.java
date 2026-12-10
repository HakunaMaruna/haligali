package com.haligali.messenger.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {MessageEntity.class, ConversationEntity.class}, version = 3, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    /** v1 -> v2: add media attachment columns (voice/photo/video/file). */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN mediaUrl TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN mediaKey TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN mime TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN fileName TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN durationMs INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE messages ADD COLUMN waveform TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN mediaLocalPath TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN mediaKind TEXT");
        }
    };
    /** v2 -> v3: channel post metadata (author, silent, expiresAt). */
    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN author TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN silent INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE messages ADD COLUMN expiresAt INTEGER NOT NULL DEFAULT 0");
        }
    };
    private static volatile AppDatabase INSTANCE;

    public abstract MessageDao messages();
    public abstract ConversationDao conversations();

    public static AppDatabase get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(ctx.getApplicationContext(), AppDatabase.class, "haligali.db")
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                            .fallbackToDestructiveMigration()
                            .allowMainThreadQueries() // demo/simple; keep UI responsive by small data
                            .build();
                }
            }
        }
        return INSTANCE;
    }

    public static synchronized void closeInstance() {
        if (INSTANCE != null) {
            try { INSTANCE.close(); } catch (Throwable ignored) {}
            INSTANCE = null;
        }
    }
}
