package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.appcompat.app.AppCompatDelegate;

/** Persisted "Noir" dark-theme toggle. */
public final class ThemePrefs {
    private static final String PREFS = "haligali_theme";
    private static final String KEY_NOIR = "noir";

    private ThemePrefs() {}

    public static boolean isNoir(Context ctx) {
        // Noir (dark) is the default product theme from first launch.
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NOIR, true);
    }

    public static void setNoir(Context ctx, boolean noir) {
        SharedPreferences.Editor e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putBoolean(KEY_NOIR, noir);
        e.apply();
        apply(ctx);
    }


    public static void apply(Context ctx) {
        AppCompatDelegate.setDefaultNightMode(isNoir(ctx)
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO);
    }
}
