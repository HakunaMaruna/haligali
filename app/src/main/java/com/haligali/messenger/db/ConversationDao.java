package com.haligali.messenger.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface ConversationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ConversationEntity c);

    @Query("SELECT * FROM conversations ORDER BY pinned DESC, lastTimestamp DESC")
    List<ConversationEntity> all();

    @Query("SELECT * FROM conversations WHERE peer = :peer LIMIT 1")
    ConversationEntity byPeer(String peer);

    @Query("UPDATE conversations SET unread = :unread, mention = :mention WHERE peer = :peer")
    void setUnread(String peer, int unread, boolean mention);

    @Query("UPDATE conversations SET pinned = :pinned WHERE peer = :peer")
    void setPinned(String peer, boolean pinned);

    @Query("UPDATE conversations SET muted = :muted WHERE peer = :peer")
    void setMuted(String peer, boolean muted);

    @Query("DELETE FROM conversations WHERE peer = :peer")
    void deleteByPeer(String peer);
}
