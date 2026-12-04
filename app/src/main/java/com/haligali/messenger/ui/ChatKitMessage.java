package com.haligali.messenger.ui;

import com.stfalcon.chatkit.commons.models.IMessage;
import com.stfalcon.chatkit.commons.models.IUser;
import com.stfalcon.chatkit.commons.models.MessageContentType;

import java.util.Date;

/** ChatKit {@link IMessage} backed by our {@link com.haligali.messenger.model.Msg}. */
public class ChatKitMessage implements IMessage, MessageContentType.Image {
    private final String id;
    private final String text;
    private final IUser user;
    private final Date createdAt;
    private final String imageUrl;

    public ChatKitMessage(String id, String text, IUser user, Date createdAt) {
        this(id, text, user, createdAt, null);
    }

    public ChatKitMessage(String id, String text, IUser user, Date createdAt, String imageUrl) {
        this.id = id;
        this.text = text;
        this.user = user;
        this.createdAt = createdAt;
        this.imageUrl = imageUrl;
    }

    @Override public String getId() { return id; }
    @Override public String getText() { return imageUrl != null ? null : text; }
    @Override public IUser getUser() { return user; }
    @Override public Date getCreatedAt() { return createdAt; }
    @Override public String getImageUrl() { return imageUrl; }
}
