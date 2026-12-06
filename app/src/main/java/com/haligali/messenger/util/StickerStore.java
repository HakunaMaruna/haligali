package com.haligali.messenger.util;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Emoji/sticker packs. A pack is a named list of emoji characters that are
 * inserted like a normal smiley but shown large when picked from "Стикеры".
 * Users can install their own packs from a link (JSON or plain text).
 */
public final class StickerStore {
    private static final String PREFS = "sticker_packs";
    private StickerStore() {}

    public static final String[] BUILTIN_STICKERS = new String[]{
            "😺", "🐶", "🐼", "🦊", "🐨", "🦁",
            "🌈", "⭐", "🔥", "💖", "✨", "🎉",
            "😂", "🥰", "😎", "🤯", "🥳", "😴",
            "👍", "🙏", "💪", "🤝", "👀", "🫶"
    };

    public static final class Pack {
        public final String name;
        public final List<String> items;
        public final boolean builtIn;

        public Pack(String name, List<String> items, boolean builtIn) {
            this.name = name;
            this.items = items;
            this.builtIn = builtIn;
        }
    }

    /** Built-in pack first, then everything the user installed from links. */
    public static List<Pack> packs(Context ctx) {
        ArrayList<Pack> out = new ArrayList<>();
        ArrayList<String> base = new ArrayList<>();
        java.util.Collections.addAll(base, BUILTIN_STICKERS);
        out.add(new Pack("Стикеры", base, true));
        try {
            JSONArray arr = new JSONArray(prefs(ctx).getString("packs", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("name", "Набор");
                JSONArray items = o.optJSONArray("items");
                if (items == null) continue;
                ArrayList<String> list = new ArrayList<>();
                for (int j = 0; j < items.length(); j++) {
                    String s = items.optString(j, "").trim();
                    if (!s.isEmpty()) list.add(s);
                }
                if (!list.isEmpty()) out.add(new Pack(name, list, false));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean addPack(Context ctx, String name, List<String> items) {
        if (name == null || name.trim().isEmpty() || items == null || items.isEmpty()) return false;
        try {
            JSONArray arr = new JSONArray(prefs(ctx).getString("packs", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && name.equalsIgnoreCase(o.optString("name"))) return false;
            }
            JSONArray list = new JSONArray();
            for (String s : items) if (s != null && !s.trim().isEmpty()) list.put(s.trim());
            if (list.length() == 0) return false;
            JSONObject o = new JSONObject();
            o.put("name", name.trim());
            o.put("items", list);
            arr.put(o);
            prefs(ctx).edit().putString("packs", arr.toString()).apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void removePack(Context ctx, String name) {
        try {
            JSONArray arr = new JSONArray(prefs(ctx).getString("packs", "[]"));
            JSONArray keep = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && !name.equalsIgnoreCase(o.optString("name"))) keep.put(o);
            }
            prefs(ctx).edit().putString("packs", keep.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static android.content.SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
