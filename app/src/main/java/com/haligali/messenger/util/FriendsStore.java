package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Contacts the user added (or accepted) as friends. Local, no schema bump. */
public final class FriendsStore {
    private static final String PREFS = "friends";
    private FriendsStore() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<String> list(Context ctx) {
        ArrayList<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(ctx).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, null);
                if (s != null && !s.isEmpty() && !out.contains(s)) out.add(s);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean isFriend(Context ctx, String jid) {
        if (jid == null) return false;
        for (String s : list(ctx)) if (s.equalsIgnoreCase(jid)) return true;
        return false;
    }

    public static void add(Context ctx, String jid) {
        if (jid == null || jid.isEmpty()) return;
        List<String> cur = list(ctx);
        if (!isFriend(ctx, jid)) {
            cur.add(jid);
            JSONArray a = new JSONArray();
            for (String s : cur) a.put(s);
            sp(ctx).edit().putString("list", a.toString()).apply();
        }
    }
}
