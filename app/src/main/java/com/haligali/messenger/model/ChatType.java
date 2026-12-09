package com.haligali.messenger.model;

/** Chat kinds. A regular user can create a group chat, a channel, or a shop. */
public enum ChatType {
    DIRECT,  // 1:1
    GROUP,   // group chat (XEP-0045 MUC)
    CHANNEL, // channel (broadcast; XMPP PubSub-style / one-way)
    SHOP,    // shop storefront in a chat
    FAVORITES // fixed "saved messages" chat
}
