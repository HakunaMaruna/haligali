package com.haligali.messenger.util;

import com.haligali.messenger.XmppManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MessageTypeTest {
    @Test public void mucUsesGroupchat() {
        assertEquals("groupchat", XmppManager.messageTypeForPeer("room@conference.localhost"));
    }

    @Test public void directUsesChat() {
        assertEquals("chat", XmppManager.messageTypeForPeer("alice@localhost"));
    }
}
