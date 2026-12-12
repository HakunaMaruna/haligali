package com.haligali.messenger.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * One downloadable build from an update manifest.
 *
 * <p>The manifest is intentionally flavor-specific inside one file: alice and
 * bob are different packages and must never be offered each other's APK.</p>
 */
public final class UpdateRelease {
    public final long versionCode;
    public final String versionName;
    public final String packageName;
    public final String apkUrl;
    public final String sha256;
    public final long sizeBytes;
    public final String notes;
    public final boolean mandatory;
    public final String sourceUrl;

    public UpdateRelease(long versionCode, String versionName, String packageName,
                         String apkUrl, String sha256, long sizeBytes,
                         String notes, boolean mandatory, String sourceUrl) {
        this.versionCode = versionCode;
        this.versionName = versionName == null ? "" : versionName;
        this.packageName = packageName == null ? "" : packageName;
        this.apkUrl = apkUrl == null ? "" : apkUrl;
        this.sha256 = sha256 == null ? "" : sha256.toLowerCase(java.util.Locale.ROOT);
        this.sizeBytes = sizeBytes;
        this.notes = notes == null ? "" : notes;
        this.mandatory = mandatory;
        this.sourceUrl = sourceUrl == null ? "" : sourceUrl;
    }

    public boolean isValidFor(String expectedPackage) {
        if (versionCode <= 0 || packageName.isEmpty() || apkUrl.isEmpty()) return false;
        if (expectedPackage != null && !expectedPackage.equals(packageName)) return false;
        if (!apkUrl.startsWith("https://")) return false;
        if (sizeBytes <= 0 || sizeBytes > 150L * 1024L * 1024L) return false;
        return sha256.matches("[0-9a-f]{64}");
    }

    /**
     * Newer releases for this package, highest version first. Equal versions keep
     * endpoint order (backup mirror first, GitHub second), so callers can try the
     * mirror APK and fall back to the same GitHub build if needed.
     */
    public static List<UpdateRelease> newerCandidates(List<UpdateRelease> releases,
                                                      String packageName,
                                                      long currentVersionCode) {
        List<UpdateRelease> out = new ArrayList<>();
        if (releases != null) {
            for (UpdateRelease r : releases) {
                if (r != null && r.versionCode > currentVersionCode
                        && r.isValidFor(packageName)) {
                    out.add(r);
                }
            }
        }
        Collections.sort(out, new Comparator<UpdateRelease>() {
            @Override public int compare(UpdateRelease a, UpdateRelease b) {
                int byVersion = Long.compare(b.versionCode, a.versionCode);
                return byVersion != 0 ? byVersion : 0; // stable sort keeps source order
            }
        });
        return out;
    }

    public static UpdateRelease pickBest(List<UpdateRelease> releases,
                                         String packageName,
                                         long currentVersionCode) {
        List<UpdateRelease> newer = newerCandidates(releases, packageName, currentVersionCode);
        return newer.isEmpty() ? null : newer.get(0);
    }
}
