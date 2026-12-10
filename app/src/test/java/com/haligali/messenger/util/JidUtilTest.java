package com.haligali.messenger.util;

import com.haligali.messenger.XmppManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class JidUtilTest {
    @Test public void normalizeAddsDomain() {
        assertEquals("alice@localhost", XmppManager.normalizeJidStatic("  Alice  ", "localhost"));
    }

    @Test public void normalizeLowercasesAndStripsResource() {
        assertEquals("bob@localhost", XmppManager.normalizeJidStatic("Bob@LOCALHOST/res", "localhost"));
    }

    @Test public void normalizeKeepsFullJid() {
        assertEquals("carol@example.com", XmppManager.normalizeJidStatic("Carol@Example.com", "localhost"));
    }

    @Test public void conferenceDetected() {
        assertTrue(XmppManager.isConferenceJid("room@conference.localhost"));
        assertFalse(XmppManager.isConferenceJid("alice@localhost"));
    }
}
