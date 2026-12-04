package com.haligali.messenger.model;

/** A single chat message. */
public class Msg {
    public String id;
    public String peer;      // bare JID of the other party
    public boolean outgoing;
    public String text;      // decrypted, human-readable body
    public boolean encrypted;
    public long timestamp;
    public String imageUri; // local content:// or file:// uri
    public int status; // 0=sent,1=delivered,2=read

    public Msg() {}

    public Msg(String peer, boolean outgoing, String text, boolean encrypted) {
        this.id = Long.toString(System.nanoTime());
        this.peer = peer;
        this.outgoing = outgoing;
        this.text = text;
        this.encrypted = encrypted;
        this.timestamp = System.currentTimeMillis();
    }
}
