package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashSet;
import java.util.Set;

/** Wall settings: which channels show up, filters and post order. */
public final class WallPrefs {

    private static final String PREF = "wall_prefs";
    private static final String KEY_HIDDEN = "hidden_channels";
    private static final String KEY_ONLY_ARTICLES = "only_articles";
    private static final String KEY_NEWEST_FIRST = "newest_first";

    private WallPrefs() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** Channels the user switched off on the wall. */
    public static Set<String> hiddenChannels(Context ctx) {
        Set<String> out = new LinkedHashSet<>();
        String raw = sp(ctx).getString(KEY_HIDDEN, "");
        if (raw == null || raw.isEmpty()) return out;
        for (String part : raw.split("\n")) {
            if (!part.trim().isEmpty()) out.add(part.trim());
        }
        return out;
    }

    public static void setHidden(Context ctx, String peer, boolean hidden) {
        if (ctx == null || peer == null) return;
        Set<String> hiddenSet = hiddenChannels(ctx);
        if (hidden) hiddenSet.add(peer);
        else hiddenSet.remove(peer);
        StringBuilder out = new StringBuilder();
        for (String p : hiddenSet) out.append(p).append('\n');
        sp(ctx).edit().putString(KEY_HIDDEN, out.toString()).apply();
    }

    public static boolean onlyArticles(Context ctx) {
        return sp(ctx).getBoolean(KEY_ONLY_ARTICLES, false);
    }

    public static void setOnlyArticles(Context ctx, boolean on) {
        sp(ctx).edit().putBoolean(KEY_ONLY_ARTICLES, on).apply();
    }

    public static boolean newestFirst(Context ctx) {
        return sp(ctx).getBoolean(KEY_NEWEST_FIRST, true);
    }

    public static void setNewestFirst(Context ctx, boolean on) {
        sp(ctx).edit().putBoolean(KEY_NEWEST_FIRST, on).apply();
    }
}
