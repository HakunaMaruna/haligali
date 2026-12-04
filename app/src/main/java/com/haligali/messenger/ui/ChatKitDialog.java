package com.haligali.messenger.ui;

import com.stfalcon.chatkit.commons.models.IDialog;
import com.stfalcon.chatkit.commons.models.IUser;

import java.util.ArrayList;
import java.util.List;

/** ChatKit {@link IDialog} backed by a {@link com.haligali.messenger.model.Conversation}. */
public class ChatKitDialog implements IDialog<ChatKitMessage> {

    private final String id;
    private final String name;
    private final String photo;
    private final boolean group;
    private final int unread;
    private ChatKitMessage lastMessage;
    private final List<IUser> users = new ArrayList<>();

    public ChatKitDialog(String id, String name, String photo, boolean group, int unread, ChatKitMessage lastMessage, IUser peer) {
        this.id = id;
        this.name = name;
        this.photo = photo;
        this.group = group;
        this.unread = unread;
        this.lastMessage = lastMessage;
        if (peer != null) users.add(peer);
    }

    @Override public String getId() { return id; }
    @Override public String getDialogPhoto() { return photo; }
    @Override public String getDialogName() { return name; }
    @Override public List<? extends IUser> getUsers() { return users; }
    @Override public ChatKitMessage getLastMessage() { return lastMessage; }
    @Override public void setLastMessage(ChatKitMessage message) { this.lastMessage = message; }
    @Override public int getUnreadCount() { return unread; }

    public boolean isGroup() { return group; } // not part of ChatKit IDialog, kept for our use
}
