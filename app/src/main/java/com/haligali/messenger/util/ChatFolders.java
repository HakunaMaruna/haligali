package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Lightweight folder/archive/favorites storage (SharedPreferences) to avoid Room schema bumps.
 * Folders are simple named buckets; a chat can belong to one folder (or none).
 */
public final class ChatFolders {
    private static final String PREF = "chat_folders";
    private static final String K_FOLDERS = "folders_json"; // ["Работа","Друзья"]
    private static final String K_ASSIGN = "assign_json";   // {"peer":"folder"}
    private static final String K_ARCHIVED = "archived_json"; // ["peer1"]
    private static final String K_FAVORITES = "fav_json";   // ["msgId"]
    private static final String K_ENABLED = "folders_enabled";

    public static final String ALL = "__all__";

    private ChatFolders() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context ctx) { return sp(ctx).getBoolean(K_ENABLED, false); }
    public static void setEnabled(Context ctx, boolean v) { sp(ctx).edit().putBoolean(K_ENABLED, v).apply(); }

    public static List<String> folders(Context ctx) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(K_FOLDERS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "").trim();
                if (!s.isEmpty() && !out.contains(s)) out.add(s);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static void saveFolders(Context ctx, List<String> folders) {
        JSONArray a = new JSONArray();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String f : folders) {
            if (f == null) continue;
            String t = f.trim();
            if (t.isEmpty() || t.equals("Все чаты")) continue;
            if (seen.add(t)) a.put(t);
        }
        sp(ctx).edit().putString(K_FOLDERS, a.toString()).apply();
    }

    public static void addFolder(Context ctx, String name) {
        List<String> f = folders(ctx);
        String t = name == null ? "" : name.trim();
        if (t.isEmpty()) return;
        if (!f.contains(t)) { f.add(t); saveFolders(ctx, f); }
    }

    public static void removeFolder(Context ctx, String name) {
        List<String> f = folders(ctx);
        f.remove(name);
        saveFolders(ctx, f);
        // clear assignments to removed folder
        try {
            JSONObject o = new JSONObject(sp(ctx).getString(K_ASSIGN, "{}"));
            JSONArray keys = o.names();
            if (keys != null) {
                List<String> rm = new ArrayList<>();
                for (int i = 0; i < keys.length(); i++) {
                    String k = keys.optString(i);
                    if (name.equals(o.optString(k))) rm.add(k);
                }
                for (String k : rm) o.remove(k);
                sp(ctx).edit().putString(K_ASSIGN, o.toString()).apply();
            }
        } catch (Throwable ignored) {}
    }

    public static void assign(Context ctx, String peer, String folderOrNull) {
        if (peer == null) return;
        try {
            JSONObject o = new JSONObject(sp(ctx).getString(K_ASSIGN, "{}"));
            if (folderOrNull == null || folderOrNull.trim().isEmpty() || ALL.equals(folderOrNull)) o.remove(peer);
            else o.put(peer, folderOrNull.trim());
            sp(ctx).edit().putString(K_ASSIGN, o.toString()).apply();
        } catch (Throwable ignored) {}
    }

    public static String folderOf(Context ctx, String peer) {
        if (peer == null) return null;
        try {
            JSONObject o = new JSONObject(sp(ctx).getString(K_ASSIGN, "{}"));
            String v = o.optString(peer, null);
            return (v == null || v.isEmpty()) ? null : v;
        } catch (Throwable ignored) { return null; }
    }

    public static boolean isArchived(Context ctx, String peer) {
        return setContains(ctx, K_ARCHIVED, peer);
    }
    public static void setArchived(Context ctx, String peer, boolean v) {
        setToggle(ctx, K_ARCHIVED, peer, v);
    }

    public static boolean isFavorite(Context ctx, String msgId) { return setContains(ctx, K_FAVORITES, msgId); }

    /** Ids of all messages marked as favorite (newest first is up to the caller). */
    public static List<String> favoriteIds(Context ctx) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(K_FAVORITES, "[]"));
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "");
                if (!s.isEmpty() && !out.contains(s)) out.add(s);
            }
        } catch (Throwable ignored) {}
        return out;
    }
    public static void toggleFavorite(Context ctx, String msgId) {
        setToggle(ctx, K_FAVORITES, msgId, !isFavorite(ctx, msgId));
    }

    private static boolean setContains(Context ctx, String key, String value) {
        if (value == null) return false;
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) if (value.equals(a.optString(i))) return true;
        } catch (Throwable ignored) {}
        return false;
    }
    private static void setToggle(Context ctx, String key, String value, boolean on) {
        if (value == null) return;
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(key, "[]"));
            ArrayList<String> out = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i);
                if (s != null && !s.isEmpty() && !s.equals(value)) out.add(s);
            }
            if (on) out.add(value);
            JSONArray b = new JSONArray();
            for (String s : out) b.put(s);
            sp(ctx).edit().putString(key, b.toString()).apply();
        } catch (Throwable ignored) {}
    }
}
