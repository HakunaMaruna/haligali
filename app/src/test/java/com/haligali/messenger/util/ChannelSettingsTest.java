package com.haligali.messenger.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChannelSettingsTest {
    @Test public void discussionJidDerivesSiblingRoom() {
        assertEquals("news_comments@conference.localhost",
                ChannelSettings.discussionJid("news@conference.localhost"));
        assertEquals("news_comments@conference.localhost",
                ChannelSettings.discussionJid("news_comments@conference.localhost"));
        assertEquals("news_comments@conference.localhost",
                ChannelSettings.discussionJid("news@conference.localhost/alice"));
    }

    @Test public void discussionJidDetected() {
        assertTrue(ChannelSettings.isDiscussionJid("news_comments@conference.localhost"));
        assertFalse(ChannelSettings.isDiscussionJid("news@conference.localhost"));
        assertFalse(ChannelSettings.isDiscussionJid("news_comments@localhost"));
        assertFalse(ChannelSettings.isDiscussionJid(null));
    }
}
