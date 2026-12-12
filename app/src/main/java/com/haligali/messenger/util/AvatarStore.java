package com.haligali.messenger.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;

/** Local cache of downloaded contact avatars, keyed by full bare JID.
 *  The old key used only the localpart, so e.g. pradamarunas@localhost (user)
 *  and pradamarunas@conference.localhost (room) shared one cache file. */
public final class AvatarStore {
    private AvatarStore() {}

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "avatars");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String bare(String jid) {
        if (jid == null) return "unknown";
        int slash = jid.indexOf('/');
        return slash >= 0 ? jid.substring(0, slash) : jid;
    }

    private static String key(String jid) {
        return bare(jid).replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    /** Pre-fix cache key (localpart only); kept so stale files can be purged. */
    private static String legacyKey(String jid) {
        if (jid == null) return "unknown";
        int at = jid.indexOf('@');
        String s = at >= 0 ? jid.substring(0, at) : jid;
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public static void save(Context ctx, String jid, byte[] jpeg) {
        try {
            File f = new File(dir(ctx), key(jid) + ".jpg");
            try (FileOutputStream os = new FileOutputStream(f)) {
                os.write(jpeg);
                os.flush();
            }
            // Purge any stale pre-fix cache entry for this JID.
            new File(dir(ctx), legacyKey(jid) + ".jpg").delete();
        } catch (Throwable t) {
            DiagLog.w("AVATAR", "cache save failed for " + jid + ": " + t);
        }
    }

    /** Remove cached avatar(s) for the peer (current + legacy keys). */
    public static void delete(Context ctx, String jid) {
        try {
            new File(dir(ctx), key(jid) + ".jpg").delete();
            new File(dir(ctx), legacyKey(jid) + ".jpg").delete();
        } catch (Throwable t) {
            DiagLog.w("AVATAR", "cache delete failed for " + jid + ": " + t);
        }
    }

    /** @return last modified time of the cached avatar, or 0. */
    public static long lastModified(Context ctx, String jid) {
        try {
            File f = new File(dir(ctx), key(jid) + ".jpg");
            return f.exists() ? f.lastModified() : 0L;
        } catch (Throwable t) { return 0L; }
    }

    /** @return cached avatar for the peer, or null. Legacy localpart files are
     *  intentionally ignored: they may hold stale/collided images. */
    public static Bitmap load(Context ctx, String jid) {
        try {
            File f = new File(dir(ctx), key(jid) + ".jpg");
            if (!f.exists()) return null;
            return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable t) {
            return null;
        }
    }
}
