package com.haligali.messenger.model;

/** A regular user can be a normal user; shops are also XMPP contacts. */
public enum AccountType {
    USER,   // regular user account
    SHOP    // shop account (publishes storefront; also a messenger contact)
}
