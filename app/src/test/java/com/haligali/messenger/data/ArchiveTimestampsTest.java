package com.haligali.messenger.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class ArchiveTimestampsTest {
    private static final long MIN = 60_000L;

    @Test public void keepsKnownTimestampsAndReturnsNewestKnown() {
        List<Long> stamps = new ArrayList<>(Arrays.asList(5 * MIN, 0L, 3 * MIN));
        long newest = ArchiveTimestamps.fillUnknown(stamps, 10 * MIN);
        assertEquals(5 * MIN, newest);
        assertEquals(Long.valueOf(5 * MIN), stamps.get(0));
        assertEquals(Long.valueOf(3 * MIN), stamps.get(2));
    }

    @Test public void unknownStampsBecomeHistoryJustBeforeCutoff() {
        long cutoff = 1_000 * MIN;
        List<Long> stamps = new ArrayList<>(Arrays.asList(0L, null, 0L));
        long newest = ArchiveTimestamps.fillUnknown(stamps, cutoff);
        assertEquals(0L, newest);
        for (Long ts : stamps) {
            assertNotNull(ts);
            assertTrue("fallback must be history, not now: " + ts, ts < cutoff);
            assertTrue("fallback must stay close to the cutoff: " + ts, ts > cutoff - 10 * MIN);
        }
    }

    @Test public void unknownFallbacksPreserveOrder() {
        List<Long> stamps = new ArrayList<>(Arrays.asList(0L, 0L, 0L));
        ArchiveTimestamps.fillUnknown(stamps, 1_000L);
        assertTrue(stamps.get(0) < stamps.get(1));
        assertTrue(stamps.get(1) < stamps.get(2));
    }

    @Test public void knownTimestampsAreNeverShifted() {
        List<Long> stamps = new ArrayList<>(Arrays.asList(42L));
        ArchiveTimestamps.fillUnknown(stamps, 1_000L);
        assertEquals(Long.valueOf(42L), stamps.get(0));
    }

    @Test public void cutoffSmallDoesNotProduceNegativeStamps() {
        List<Long> stamps = new ArrayList<>(Arrays.asList(0L, 0L));
        ArchiveTimestamps.fillUnknown(stamps, 1L);
        for (Long ts : stamps) {
            assertTrue(ts >= 0L);
            assertTrue(ts <= 1L);
        }
    }

    @Test public void emptyListIsSafe() {
        assertEquals(0L, ArchiveTimestamps.fillUnknown(new ArrayList<Long>(), 123L));
    }
}
