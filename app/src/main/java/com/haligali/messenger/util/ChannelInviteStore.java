package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Channel invitations that arrived over XMPP and have not been accepted or
 * declined yet. Local only, like FriendsStore: no schema bump.
 */
public final class ChannelInviteStore {
    private static final String PREFS = "channel_invites";
    private static final String KEY = "list";
    private static final String KEY_SENT = "sent";

    /** One pending invitation. */
    public static final class Invite {
        public final String room;
        public final String inviter;
        public final String name;
        public final long timestamp;

        Invite(String room, String inviter, String name, long timestamp) {
            this.room = room;
            this.inviter = inviter;
            this.name = name;
            this.timestamp = timestamp;
        }
    }

    private ChannelInviteStore() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<Invite> list(Context ctx) {
        ArrayList<Invite> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String room = o.optString("room", "");
                if (room.isEmpty()) continue;
                boolean dup = false;
                for (Invite x : out) if (x.room.equalsIgnoreCase(room)) { dup = true; break; }
                if (dup) continue;
                out.add(new Invite(room, o.optString("inviter", ""),
                        o.optString("name", ""), o.optLong("ts", 0L)));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /** Remember an invitation; a newer one for the same room replaces the old entry. */
    public static void add(Context ctx, String room, String inviter, String name) {
        if (room == null || room.trim().isEmpty()) return;
        String r = room.trim();
        JSONArray a = new JSONArray();
        for (Invite x : list(ctx)) {
            if (x.room.equalsIgnoreCase(r)) continue;
            put(a, x);
        }
        try {
            JSONObject o = new JSONObject();
            o.put("room", r);
            o.put("inviter", inviter == null ? "" : inviter);
            o.put("name", name == null ? "" : name);
            o.put("ts", System.currentTimeMillis());
            a.put(o);
        } catch (Throwable ignored) {}
        sp(ctx).edit().putString(KEY, a.toString()).apply();
    }

    public static void remove(Context ctx, String room) {
        if (room == null) return;
        String r = room.trim();
        JSONArray a = new JSONArray();
        for (Invite x : list(ctx)) {
            if (x.room.equalsIgnoreCase(r)) continue;
            put(a, x);
        }
        sp(ctx).edit().putString(KEY, a.toString()).apply();
    }

    // ---- invitations this device sent, so the invite screen can mark them ----

    /** People this device already invited to the room and who have not joined yet. */
    public static List<String> sent(Context ctx, String room) {
        ArrayList<String> out = new ArrayList<>();
        if (room == null) return out;
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(KEY_SENT, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (!room.equalsIgnoreCase(o.optString("room", ""))) continue;
                String jid = o.optString("jid", "");
                if (!jid.isEmpty() && !out.contains(jid)) out.add(jid);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /** Remember a sent invitation: the person stays marked as "Приглашён". */
    public static void addSent(Context ctx, String room, String jid) {
        if (room == null || jid == null || jid.trim().isEmpty()) return;
        JSONArray a = new JSONArray();
        try {
            JSONArray old = new JSONArray(sp(ctx).getString(KEY_SENT, "[]"));
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o == null) continue;
                if (room.equalsIgnoreCase(o.optString("room", ""))
                        && jid.equalsIgnoreCase(o.optString("jid", ""))) continue;
                a.put(o);
            }
            JSONObject o = new JSONObject();
            o.put("room", room);
            o.put("jid", jid.trim());
            o.put("ts", System.currentTimeMillis());
            a.put(o);
        } catch (Throwable ignored) {}
        sp(ctx).edit().putString(KEY_SENT, a.toString()).apply();
    }

    /** Drop the sent mark, e.g. after the person joined the channel. */
    public static void removeSent(Context ctx, String room, String jid) {
        if (room == null || jid == null) return;
        JSONArray a = new JSONArray();
        try {
            JSONArray old = new JSONArray(sp(ctx).getString(KEY_SENT, "[]"));
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o == null) continue;
                if (room.equalsIgnoreCase(o.optString("room", ""))
                        && jid.equalsIgnoreCase(o.optString("jid", ""))) continue;
                a.put(o);
            }
        } catch (Throwable ignored) {}
        sp(ctx).edit().putString(KEY_SENT, a.toString()).apply();
    }

    private static void put(JSONArray a, Invite x) {
        try {
            JSONObject o = new JSONObject();
            o.put("room", x.room);
            o.put("inviter", x.inviter);
            o.put("name", x.name);
            o.put("ts", x.timestamp);
            a.put(o);
        } catch (Throwable ignored) {}
    }
}
