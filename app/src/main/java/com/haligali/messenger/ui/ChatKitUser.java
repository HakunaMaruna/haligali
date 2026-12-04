package com.haligali.messenger.ui;

import com.stfalcon.chatkit.commons.models.IUser;

/** ChatKit {@link IUser} backed by an XMPP JID. */
public class ChatKitUser implements IUser {
    private final String id;
    private final String name;
    private final String avatar;

    public ChatKitUser(String id, String name, String avatar) {
        this.id = id;
        this.name = name;
        this.avatar = avatar;
    }

    @Override public String getId() { return id; }
    @Override public String getName() { return name; }
    @Override public String getAvatar() { return avatar; }
}
