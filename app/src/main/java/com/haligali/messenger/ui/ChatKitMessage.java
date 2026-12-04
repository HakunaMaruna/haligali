package com.haligali.messenger.ui;

import com.stfalcon.chatkit.commons.models.IMessage;
import com.stfalcon.chatkit.commons.models.IUser;

import java.util.Date;

/** ChatKit {@link IMessage} backed by our {@link com.haligali.messenger.model.Msg}. */
public class ChatKitMessage implements IMessage {
    private final String id;
    private final String text;
    private final IUser user;
    private final Date createdAt;

    public ChatKitMessage(String id, String text, IUser user, Date createdAt) {
        this.id = id;
        this.text = text;
        this.user = user;
        this.createdAt = createdAt;
    }

    @Override public String getId() { return id; }
    @Override public String getText() { return text; }
    @Override public IUser getUser() { return user; }
    @Override public Date getCreatedAt() { return createdAt; }
}
