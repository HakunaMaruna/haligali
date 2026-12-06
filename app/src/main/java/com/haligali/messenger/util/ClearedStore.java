package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Timestamp of the last "clear history" for a chat. History that the server
 * archive returns with an older delay stamp is skipped, so the chat stays empty
 * instead of instantly reloading itself from MAM.
 */
public final class ClearedStore {
    private static final String PREFS = "cleared_chats";
    private ClearedStore() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(String peer) {
        return "c_" + (peer == null ? "" : peer.toLowerCase());
    }

    public static long get(Context ctx, String peer) {
        try { return sp(ctx).getLong(key(peer), 0L); } catch (Throwable t) { return 0L; }
    }

    public static void markCleared(Context ctx, String peer) {
        try { sp(ctx).edit().putLong(key(peer), System.currentTimeMillis()).apply(); } catch (Throwable ignored) {}
    }

    /** True when an archived message should stay hidden because the chat was cleared. */
    public static boolean isCleared(Context ctx, String peer, long timestamp) {
        if (timestamp <= 0L) return false;
        return timestamp <= get(ctx, peer);
    }

    public static void forget(Context ctx, String peer) {
        try { sp(ctx).edit().remove(key(peer)).apply(); } catch (Throwable ignored) {}
    }
}
