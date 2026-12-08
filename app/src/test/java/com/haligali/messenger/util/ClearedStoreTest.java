package com.haligali.messenger.util;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ClearedStoreTest {
    private static final long T = 1_700_000_000_000L;

    @Test public void noClearingMarkerKeepsHistory() {
        assertFalse(ClearedStore.isClearedAt(0L, T));
        assertFalse(ClearedStore.isClearedAt(0L, 0L));
    }

    @Test public void messagesAtAndBeforeClearingPointStayHidden() {
        assertTrue(ClearedStore.isClearedAt(T, T - 1));
        assertTrue(ClearedStore.isClearedAt(T, T));
    }

    @Test public void messagesAfterClearingPointAreShown() {
        assertFalse(ClearedStore.isClearedAt(T, T + 1));
    }

    @Test public void unknownTimestampDoesNotResurrectClearedArchive() {
        assertTrue(ClearedStore.isClearedAt(T, 0L));
    }
}
