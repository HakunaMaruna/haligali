package com.haligali.messenger.data;

import java.util.List;

/**
 * Timestamp resolution for XEP-0313 (MAM) archive entries.
 *
 * <p>The archive normally carries a {@code <delay/>} stamp inside the
 * {@code <forwarded/>} element. Some servers omit it; Smack then reports the
 * stamp as {@code 0}. Falling back to the local clock for those entries stamps
 * days-old messages with "now", so they jump to the bottom of a chat and get
 * interleaved with freshly delivered ones. Instead they are pinned before the
 * oldest known archive time in the same page: they stay in history and never
 * masquerade as new messages.</p>
 */
public final class ArchiveTimestamps {
    private ArchiveTimestamps() {}

    /**
     * Replaces unknown (null or {@code <= 0}) timestamps with fallbacks anchored
     * to the oldest server stamp in the same batch, preserving their relative
     * order. Known timestamps are left untouched.
     *
     * <p>The fallback is anchored to the archive data and not to
     * {@code cutoff} (= time of this sync). Anchoring to the cutoff made the same
     * archived messages land in a different place after every sync, which is what
     * made history appear in a different order on each visit; the cutoff is only
     * used when the whole page carries no server stamp at all.</p>
     *
     * @param stamps archive timestamps, modified in place
     * @param cutoff instant at or before which messages count as history
     * @return the newest known timestamp, or {@code 0} when none was known
     */
    public static long fillUnknown(List<Long> stamps, long cutoff) {
        long newest = 0L;
        long earliest = 0L;
        for (Long value : stamps) {
            long ts = value == null ? 0L : value;
            if (ts > 0L) {
                if (ts > newest) newest = ts;
                if (earliest == 0L || ts < earliest) earliest = ts;
            }
        }
        long anchor = earliest > 0L ? Math.min(earliest, cutoff) : cutoff;
        // Spread the fallbacks over the last second before the anchor so equal
        // timestamps cannot reorder archived entries unpredictably.
        long base = anchor - stamps.size() - 1L;
        if (base < 0L) base = 0L;
        for (int i = 0; i < stamps.size(); i++) {
            Long value = stamps.get(i);
            long ts = value == null ? 0L : value;
            if (ts <= 0L) stamps.set(i, base + i);
        }
        return newest;
    }
}
