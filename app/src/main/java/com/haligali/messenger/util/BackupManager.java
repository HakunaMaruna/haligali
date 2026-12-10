package com.haligali.messenger.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Process;

import com.haligali.messenger.db.AppDatabase;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Creates/restores an encrypted local backup (OMEMO store + DB + prefs/profile). */
public final class BackupManager {
    private static final String MANIFEST = "manifest.json";
    private static final String DB_DIR = "db";
    private static final String OMEMO_DIR = "omemo";
    private static final String PROFILE_DIR = "profile";
    private static final String PREFS_DIR = "prefs";

    private BackupManager() {}

    public static byte[] createBackup(Context ctx, char[] password) throws Exception {
        Context app = ctx.getApplicationContext();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        JSONObject manifest = new JSONObject();
        manifest.put("v", 1);
        manifest.put("createdAt", System.currentTimeMillis());
        manifest.put("pkg", app.getPackageName());

        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(bos))) {
            // manifest (written last? no, write now)
            byte[] manifestBytes = manifest.toString().getBytes(StandardCharsets.UTF_8);
            zos.putNextEntry(new ZipEntry(MANIFEST));
            zos.write(manifestBytes);
            zos.closeEntry();

            // DB files (checkpoint for consistent snapshot; keep live singleton open)
            File db = app.getDatabasePath("haligali.db");
            try {
                android.database.Cursor c = AppDatabase.get(app).getOpenHelper().getWritableDatabase()
                        .query("PRAGMA wal_checkpoint(FULL)");
                if (c != null) c.close();
            } catch (Throwable ignored) {}
            putIfExists(zos, db, DB_DIR + "/haligali.db");
            putIfExists(zos, new File(db.getPath() + "-wal"), DB_DIR + "/haligali.db-wal");
            putIfExists(zos, new File(db.getPath() + "-shm"), DB_DIR + "/haligali.db-shm");

            // OMEMO dir
            putDir(zos, new File(app.getFilesDir(), "omemo"), OMEMO_DIR);

            // Profile dir (avatar)
            putDir(zos, new File(app.getFilesDir(), "profile"), PROFILE_DIR);

            // Shared prefs
            File prefsDir = new File(app.getDataDir(), "shared_prefs");
            if (prefsDir.isDirectory()) {
                File[] prefs = prefsDir.listFiles((d, n) -> n != null && n.endsWith(".xml"));
                if (prefs != null) {
                    for (File p : prefs) putIfExists(zos, p, PREFS_DIR + "/" + p.getName());
                }
            }
        }
        return BackupFormat.encrypt(bos.toByteArray(), password);
    }

    public static void restoreBackup(Context ctx, byte[] container, char[] password) throws Exception {
        Context app = ctx.getApplicationContext();
        byte[] zipBytes = BackupFormat.decrypt(container, password);
        File tempRoot = new File(app.getCacheDir(), "backup_restore_" + System.currentTimeMillis());
        File rollbackRoot = new File(app.getCacheDir(), "backup_rollback_" + System.currentTimeMillis());
        deleteRecursively(tempRoot);
        deleteRecursively(rollbackRoot);
        if (!tempRoot.mkdirs() && !tempRoot.isDirectory()) throw new IllegalStateException("Cannot create temp dir");
        boolean dbReplaced = false;
        boolean omemoReplaced = false;
        boolean profileReplaced = false;
        try {
            unzip(zipBytes, tempRoot);
            File manifestFile = new File(tempRoot, MANIFEST);
            if (!manifestFile.isFile()) throw new BackupFormat.InvalidBackupException("manifest missing");
            JSONObject manifest = new JSONObject(readUtf8(manifestFile));
            if (manifest.optInt("v", 0) != 1) throw new BackupFormat.InvalidBackupException("unsupported backup manifest version");

            // Quiesce live connections/singletons before replacing on-disk state.
            try { com.haligali.messenger.XmppManager.get(app).disconnectQuietly(); } catch (Throwable ignored) {}
            try { OmemoSupport.get().available = false; } catch (Throwable ignored) {}
            AppDatabase.closeInstance();

            // Restore DB (with rollback copy)
            File restoredDb = new File(tempRoot, DB_DIR + "/haligali.db");
            if (restoredDb.isFile()) {
                File dbOut = app.getDatabasePath("haligali.db");
                File dbDir = dbOut.getParentFile();
                if (dbDir != null && !dbDir.exists()) //noinspection ResultOfMethodCallIgnored
                    dbDir.mkdirs();
                File dbRollback = new File(rollbackRoot, DB_DIR);
                //noinspection ResultOfMethodCallIgnored
                dbRollback.mkdirs();
                copyOptional(dbOut, new File(dbRollback, "haligali.db"));
                copyOptional(new File(dbOut.getPath() + "-wal"), new File(dbRollback, "haligali.db-wal"));
                copyOptional(new File(dbOut.getPath() + "-shm"), new File(dbRollback, "haligali.db-shm"));
                try {
                    copyFile(restoredDb, dbOut);
                    copyOptional(new File(tempRoot, DB_DIR + "/haligali.db-wal"), new File(dbOut.getPath() + "-wal"));
                    copyOptional(new File(tempRoot, DB_DIR + "/haligali.db-shm"), new File(dbOut.getPath() + "-shm"));
                    if (!new File(tempRoot, DB_DIR + "/haligali.db-wal").isFile()) deleteIfExists(new File(dbOut.getPath() + "-wal"));
                    if (!new File(tempRoot, DB_DIR + "/haligali.db-shm").isFile()) deleteIfExists(new File(dbOut.getPath() + "-shm"));
                    dbReplaced = true;
                } catch (Throwable t) {
                    restoreDbRollback(dbRollback, dbOut);
                    throw t;
                }
            }

            // Restore OMEMO
            File omemoSrc = new File(tempRoot, OMEMO_DIR);
            if (omemoSrc.isDirectory()) {
                File omemoDst = new File(app.getFilesDir(), "omemo");
                File omemoRollback = new File(rollbackRoot, OMEMO_DIR);
                copyDirIfExists(omemoDst, omemoRollback);
                try {
                    replaceDir(omemoSrc, omemoDst);
                    omemoReplaced = true;
                } catch (Throwable t) {
                    if (omemoRollback.isDirectory()) replaceDir(omemoRollback, omemoDst);
                    throw t;
                }
            }

            // Restore profile
            File profileSrc = new File(tempRoot, PROFILE_DIR);
            if (profileSrc.isDirectory()) {
                File profileDst = new File(app.getFilesDir(), "profile");
                File profileRollback = new File(rollbackRoot, PROFILE_DIR);
                copyDirIfExists(profileDst, profileRollback);
                try {
                    replaceDir(profileSrc, profileDst);
                    profileReplaced = true;
                } catch (Throwable t) {
                    if (profileRollback.isDirectory()) replaceDir(profileRollback, profileDst);
                    throw t;
                }
            }

            // Restore prefs
            File prefsSrc = new File(tempRoot, PREFS_DIR);
            if (prefsSrc.isDirectory()) {
                File prefsDst = new File(app.getDataDir(), "shared_prefs");
                if (!prefsDst.exists()) //noinspection ResultOfMethodCallIgnored
                    prefsDst.mkdirs();
                File[] files = prefsSrc.listFiles((d, n) -> n != null && n.endsWith(".xml"));
                if (files != null) {
                    for (File f : files) {
                        File dst = new File(prefsDst, f.getName());
                        File bak = new File(rollbackRoot, PREFS_DIR + "/" + f.getName() + ".bak");
                        copyOptional(dst, bak);
                        try { copyFile(f, dst); }
                        catch (Throwable t) { if (bak.isFile()) copyFile(bak, dst); throw t; }
                    }
                }
            }
        } finally {
            deleteRecursively(tempRoot);
            deleteRecursively(rollbackRoot);
        }
    }

    public static void restartApp(Activity a) {
        if (a == null) return;
        Context ctx = a.getApplicationContext();
        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
        if (launch == null) launch = new Intent(ctx, a.getClass());
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        ctx.startActivity(launch);
        try { a.finishAffinity(); } catch (Throwable ignored) {}
        Process.killProcess(Process.myPid());
    }

    private static void putIfExists(ZipOutputStream zos, File file, String entryName) throws Exception {
        if (file == null || !file.isFile()) return;
        zos.putNextEntry(new ZipEntry(entryName));
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            copy(in, zos);
        }
        zos.closeEntry();
    }

    private static void putDir(ZipOutputStream zos, File dir, String prefix) throws Exception {
        if (dir == null || !dir.isDirectory()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            String name = prefix + "/" + child.getName();
            if (child.isDirectory()) putDir(zos, child, name);
            else putIfExists(zos, child, name);
        }
    }

    private static void unzip(byte[] zipBytes, File dest) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new ByteArrayInputStream(zipBytes)))) {
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = zis.getNextEntry()) != null) {
                File out = safeResolve(dest, e.getName());
                if (e.isDirectory()) {
                    if (!out.exists()) //noinspection ResultOfMethodCallIgnored
                        out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists()) //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
                        int n; while ((n = zis.read(buf)) >= 0) os.write(buf, 0, n);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private static File safeResolve(File root, String name) throws Exception {
        File out = new File(root, name);
        String rootPath = root.getCanonicalPath();
        String outPath = out.getCanonicalPath();
        if (!outPath.equals(rootPath) && !outPath.startsWith(rootPath + File.separator)) {
            throw new SecurityException("bad zip entry: " + name);
        }
        return out;
    }

    private static void restoreDbRollback(File dbRollback, File dbOut) {
        try { copyOptional(new File(dbRollback, "haligali.db"), dbOut); } catch (Throwable ignored) {}
        try { copyOptional(new File(dbRollback, "haligali.db-wal"), new File(dbOut.getPath() + "-wal")); } catch (Throwable ignored) {}
        try { copyOptional(new File(dbRollback, "haligali.db-shm"), new File(dbOut.getPath() + "-shm")); } catch (Throwable ignored) {}
    }

    private static void copyDirIfExists(File src, File dst) throws Exception {
        if (src == null || !src.isDirectory()) return;
        if (dst.exists()) deleteRecursively(dst);
        if (!dst.mkdirs() && !dst.isDirectory()) throw new IllegalStateException("Cannot create dir: " + dst);
        File[] children = src.listFiles();
        if (children == null) return;
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (child.isDirectory()) copyDirIfExists(child, target);
            else copyFile(child, target);
        }
    }

    private static void replaceDir(File src, File dst) throws Exception {
        if (dst.exists()) deleteRecursively(dst);
        if (!dst.mkdirs() && !dst.isDirectory()) throw new IllegalStateException("Cannot create dir: " + dst);
        File[] children = src.listFiles();
        if (children == null) return;
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (child.isDirectory()) replaceDir(child, target);
            else copyFile(child, target);
        }
    }

    private static void copyOptional(File src, File dst) throws Exception {
        if (src != null && src.isFile()) copyFile(src, dst);
    }

    private static void copyFile(File src, File dst) throws Exception {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        try (InputStream in = new BufferedInputStream(new FileInputStream(src));
             OutputStream os = new BufferedOutputStream(new FileOutputStream(dst))) {
            copy(in, os);
        }
    }

    private static void copy(InputStream in, OutputStream os) throws Exception {
        byte[] buf = new byte[8192];
        int n; while ((n = in.read(buf)) >= 0) os.write(buf, 0, n);
    }

    private static String readUtf8(File f) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) { copy(in, bos); }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void deleteIfExists(File f) {
        if (f != null && f.exists()) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteRecursively(c);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
