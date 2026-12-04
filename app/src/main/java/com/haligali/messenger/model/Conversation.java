package com.haligali.messenger.model;

/** A conversation row in the chat list. */
public class Conversation {
    public String peer;          // bare JID
    public String title;         // display name
    public String lastMessage;   // preview
    public long lastTimestamp;
    public boolean encrypted;
    public boolean isShop;
    public ChatType type;          // DIRECT / GROUP / CHANNEL / SHOP

    public Conversation(String peer, String title, String lastMessage, long lastTimestamp, boolean encrypted, boolean isShop) {
        this(peer, title, lastMessage, lastTimestamp, encrypted, isShop, isShop ? ChatType.SHOP : ChatType.DIRECT);
    }

    public Conversation(String peer, String title, String lastMessage, long lastTimestamp, boolean encrypted, boolean isShop, ChatType type) {
        this.peer = peer;
        this.title = title;
        this.lastMessage = lastMessage;
        this.lastTimestamp = lastTimestamp;
        this.encrypted = encrypted;
        this.isShop = isShop;
        this.type = type != null ? type : (isShop ? ChatType.SHOP : ChatType.DIRECT);
    }
}
