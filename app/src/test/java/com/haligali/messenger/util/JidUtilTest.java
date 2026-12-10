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

    @Test public void normalizeForcesOwnDomainForIp() {
        // User typed the server IP as the domain: must collapse to our own domain,
        // otherwise the peer becomes bob@194.226.187.109 (a foreign server) and
        // messages bounce with host-unknown.
        assertEquals("bob@localhost", XmppManager.normalizeJidStatic("bob@194.226.187.109", "localhost"));
    }

    @Test public void normalizeForcesOwnDomainForWebDomain() {
        assertEquals("bob@localhost", XmppManager.normalizeJidStatic("Bob@hydra.h2onetwork.pro/res", "localhost"));
    }

    @Test public void normalizeKeepsConferenceDomain() {
        assertEquals("room@conference.localhost", XmppManager.normalizeJidStatic("<PII type="EMAIL" id="71"/>", "localhost"));
    }

    @Test public void conferenceDetected() {
        assertTrue(XmppManager.isConferenceJid("room@conference.localhost"));
        assertFalse(XmppManager.isConferenceJid("alice@localhost"));
    }
}
