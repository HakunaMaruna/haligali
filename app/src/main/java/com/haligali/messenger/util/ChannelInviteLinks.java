package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Invite links of a channel: token, expiry, usage limit and revocation.
 *
 * The XMPP server has no invite-token endpoint and XEP-0045 room configuration
 * only accepts the fields the server offers, so the tokens are kept in this
 * build's own preferences (one JSON list per room). Links of another device or
 * admin are therefore not visible here.
 */
public final class ChannelInviteLinks {
    private static final String PREFS = "hg_channel_links";

    /** One invite link of a channel. */
    public static final class Link {
        public final String token;
        public final long createdAt;
        public final long expiresAt;   // 0 = never
        public final int maxUses;      // 0 = unlimited
        public final int uses;
        public final boolean revoked;

        Link(String token, long createdAt, long expiresAt, int maxUses, int uses, boolean revoked) {
            this.token = token;
            this.createdAt = createdAt;
            this.expiresAt = expiresAt;
            this.maxUses = maxUses;
            this.uses = uses;
            this.revoked = revoked;
        }

        public boolean expired() { return expiresAt > 0L && System.currentTimeMillis() >= expiresAt; }

        public boolean usable() {
            return !revoked && !expired() && (maxUses <= 0 || uses < maxUses);
        }

        public String url(String roomJid) { return ChannelAddress.inviteLink(roomJid, token); }
    }

    private ChannelInviteLinks() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String k(String roomJid) {
        return ChannelAddress.username(roomJid) + "|links";
    }

    public static List<Link> list(Context ctx, String roomJid) {
        ArrayList<Link> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(ctx).getString(k(roomJid), "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String token = o.optString("t", "");
                if (token.isEmpty()) continue;
                out.add(new Link(token, o.optLong("c", 0L), o.optLong("e", 0L),
                        o.optInt("m", 0), o.optInt("u", 0), o.optBoolean("r", false)));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /** Newest first, so the fresh link is at the top of the settings list. */
    public static Link create(Context ctx, String roomJid, int days, int maxUses) {
        List<Link> all = list(ctx, roomJid);
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long now = System.currentTimeMillis();
        long expires = days > 0 ? now + days * 24L * 60L * 60L * 1000L : 0L;
        Link link = new Link(token, now, expires, maxUses, 0, false);
        all.add(0, link);
        save(ctx, roomJid, all);
        return link;
    }

    public static boolean revoke(Context ctx, String roomJid, String token) {
        if (token == null) return false;
        List<Link> all = list(ctx, roomJid);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            Link l = all.get(i);
            if (!l.token.equals(token)) continue;
            all.set(i, new Link(l.token, l.createdAt, l.expiresAt, l.maxUses, l.uses, true));
            found = true;
        }
        if (found) save(ctx, roomJid, all);
        return found;
    }

    /**
     * Spend one use of a link. Returns true and bumps the counter when the link
     * is still valid, false when it is expired, revoked or used up.
     */
    public static boolean redeem(Context ctx, String roomJid, String token) {
        if (token == null) return false;
        List<Link> all = list(ctx, roomJid);
        for (int i = 0; i < all.size(); i++) {
            Link l = all.get(i);
            if (!l.token.equals(token)) continue;
            if (!l.usable()) return false;
            all.set(i, new Link(l.token, l.createdAt, l.expiresAt, l.maxUses, l.uses + 1, l.revoked));
            save(ctx, roomJid, all);
            return true;
        }
        return false;
    }

    private static void save(Context ctx, String roomJid, List<Link> links) {
        JSONArray a = new JSONArray();
        for (Link l : links) {
            try {
                JSONObject o = new JSONObject();
                o.put("t", l.token);
                o.put("c", l.createdAt);
                o.put("e", l.expiresAt);
                o.put("m", l.maxUses);
                o.put("u", l.uses);
                o.put("r", l.revoked);
                a.put(o);
            } catch (Throwable ignored) {}
        }
        sp(ctx).edit().putString(k(roomJid), a.toString()).apply();
    }
}
