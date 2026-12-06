package com.haligali.messenger.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insert(MessageEntity m);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAll(List<MessageEntity> messages);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(MessageEntity m);

    @Query("SELECT * FROM messages WHERE peer = :peer ORDER BY timestamp ASC")
    List<MessageEntity> forPeer(String peer);

    @Query("SELECT * FROM messages WHERE peer = :peer ORDER BY timestamp DESC LIMIT :limit OFFSET :offset")
    List<MessageEntity> forPeerPaged(String peer, int limit, int offset);

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    MessageEntity byId(String id);

    @Query("UPDATE messages SET text = :text, edited = 1 WHERE id = :id")
    void edit(String id, String text);

    @Query("UPDATE messages SET text = '', deletedForAll = 1, imageUri = NULL WHERE id = :id")
    void deleteForAll(String id);

    @Query("DELETE FROM messages WHERE id = :id")
    void deleteLocal(String id);

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    void updateStatus(String id, int status);

    @Query("UPDATE messages SET liked = :liked WHERE id = :id")
    void setLiked(String id, boolean liked);

    @Query("DELETE FROM messages WHERE peer = :peer")
    void deleteByPeer(String peer);

    @Query("SELECT * FROM messages ORDER BY timestamp DESC")
    List<MessageEntity> all();
}
