package com.haligali.messenger.model;

import java.util.ArrayList;
import java.util.List;

/** A shop = a messenger contact (XMPP JID) that publishes a storefront. */
public class Shop {
    public String jid;         // shop's XMPP JID
    public String name;
    public String tagline;
    public String emoji;
    public List<Product> products = new ArrayList<>();

    public Shop(String jid, String name, String tagline, String emoji) {
        this.jid = jid;
        this.name = name;
        this.tagline = tagline;
        this.emoji = emoji;
    }
}
