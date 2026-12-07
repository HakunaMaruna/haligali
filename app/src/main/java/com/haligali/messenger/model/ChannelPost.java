package com.haligali.messenger.model;

import java.util.ArrayList;
import java.util.List;

/** Channel post reuses Msg rendering but adds channel metadata. */
public class ChannelPost {
    public Msg message;
    public String channelJid;
    public String channelName;
    public boolean pinned;
    public int views;
    public final List<String> reactions = new ArrayList<>();
    public int commentCount;
}
