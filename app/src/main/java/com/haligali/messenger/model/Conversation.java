package com.haligali.messenger.model;

/** A conversation row in the chat list. */
public class Conversation {
    public String peer;          // bare JID
    public String title;         // display name
    public String lastMessage;   // preview
    public long lastTimestamp;
    public boolean encrypted;
    public boolean isShop;

    public Conversation(String peer, String title, String lastMessage, long lastTimestamp, boolean encrypted, boolean isShop) {
        this.peer = peer;
        this.title = title;
        this.lastMessage = lastMessage;
        this.lastTimestamp = lastTimestamp;
        this.encrypted = encrypted;
        this.isShop = isShop;
    }
}
