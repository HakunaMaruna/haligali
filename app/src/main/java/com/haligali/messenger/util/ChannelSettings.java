package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;

/** Per-channel optional settings kept in HG preferences; server enforces permissions. */
public final class ChannelSettings {
    private static final String PREFS = "hg_channels";
    private ChannelSettings() {}

    private static SharedPreferences sp(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    private static String k(String peer, String key) { return (peer == null ? "" : peer) + "|" + key; }

    public static boolean commentsEnabled(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "comments"), true); }
    public static void setCommentsEnabled(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "comments"), on).apply(); }

    public static boolean viewsEnabled(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "views"), true); }
    public static void setViewsEnabled(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "views"), on).apply(); }

    public static boolean encrypted(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "encrypted"), false); }
    public static void setEncrypted(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "encrypted"), on).apply(); }

    /** Direct-chat end-to-end encryption. Always on: a chat is always protected. */
    public static boolean chatEncryption(Context ctx, String peer) { return true; }
    public static void setChatEncryption(Context ctx, String peer, boolean on) { /* no-op: encryption cannot be turned off */ }

    public static boolean inviteOnly(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "inviteOnly"), false); }
    public static void setInviteOnly(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "inviteOnly"), on).apply(); }

    /** Published in the catalog (default on). Maps to muc publicroom server-side. */
    public static boolean published(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "published"), true); }
    public static void setPublished(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "published"), on).apply(); }

    /** Group chats: only admins may post (room moderation on). */
    public static boolean adminsOnly(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "adminsOnly"), false); }
    public static void setAdminsOnly(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "adminsOnly"), on).apply(); }

    public static boolean muted(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "muted"), false); }
    public static void setMuted(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "muted"), on).apply(); }

    public static String username(Context ctx, String peer) { return sp(ctx).getString(k(peer, "username"), ""); }
    public static void setUsername(Context ctx, String peer, String username) { sp(ctx).edit().putString(k(peer, "username"), username == null ? "" : username).apply(); }

    public static String description(Context ctx, String peer) { return sp(ctx).getString(k(peer, "description"), ""); }
    public static void setDescription(Context ctx, String peer, String description) { sp(ctx).edit().putString(k(peer, "description"), description == null ? "" : description).apply(); }

    public static String inviteLink(Context ctx, String peer) { return sp(ctx).getString(k(peer, "invite"), ""); }
    public static void setInviteLink(Context ctx, String peer, String invite) { sp(ctx).edit().putString(k(peer, "invite"), invite == null ? "" : invite).apply(); }

    public static boolean signatureEnabled(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "signature"), false); }
    public static void setSignatureEnabled(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "signature"), on).apply(); }

    public static boolean protectedChannel(Context ctx, String peer) { return sp(ctx).getBoolean(k(peer, "protected"), false); }
    public static void setProtectedChannel(Context ctx, String peer, boolean on) { sp(ctx).edit().putBoolean(k(peer, "protected"), on).apply(); }

    public static int autoDeleteSeconds(Context ctx, String peer) { return sp(ctx).getInt(k(peer, "autoDelete"), 0); }
    public static void setAutoDeleteSeconds(Context ctx, String peer, int seconds) { sp(ctx).edit().putInt(k(peer, "autoDelete"), seconds).apply(); }

    public static String avatar(Context ctx, String peer) { return sp(ctx).getString(k(peer, "avatar"), ""); }
    public static void setAvatar(Context ctx, String peer, String avatarUri) { sp(ctx).edit().putString(k(peer, "avatar"), avatarUri == null ? "" : avatarUri).apply(); }
}
