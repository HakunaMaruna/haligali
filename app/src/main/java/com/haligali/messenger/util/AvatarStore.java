package com.haligali.messenger.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;

/** Local cache of downloaded contact avatars, keyed by bare JID localpart. */
public final class AvatarStore {
    private AvatarStore() {}

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "avatars");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String key(String jid) {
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
        } catch (Throwable t) {
            DiagLog.w("AVATAR", "cache save failed for " + jid + ": " + t);
        }
    }

    /** @return last modified time of the cached avatar, or 0. */
    public static long lastModified(Context ctx, String jid) {
        try {
            File f = new File(dir(ctx), key(jid) + ".jpg");
            return f.exists() ? f.lastModified() : 0L;
        } catch (Throwable t) { return 0L; }
    }

    /** @return cached avatar for the peer, or null. */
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
