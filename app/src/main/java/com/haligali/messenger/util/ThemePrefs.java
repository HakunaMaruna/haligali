package com.haligali.messenger.util;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.appcompat.app.AppCompatDelegate;

/**
 * "Noir" dark theme + system. Modes: {@code system} (auto, default), {@code light}, {@code noir}.
 */
public final class ThemePrefs {
    private static final String PREFS = "haligali_theme";
    private static final String KEY_MODE = "mode";

    public static final String MODE_SYSTEM = "system";
    public static final String MODE_LIGHT = "light";
    public static final String MODE_NOIR = "noir"; // dark

    private ThemePrefs() {}

    public static String mode(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, MODE_SYSTEM);
    }

    public static boolean isNoir(Context ctx) { return MODE_NOIR.equals(mode(ctx)); }

    /** Noir toggle: true -> noir, false -> light (keeps explicit choice; not 'system'). */
    public static void setNoir(Context ctx, boolean noir) { setMode(ctx, noir ? MODE_NOIR : MODE_LIGHT); }

    public static void setSystem(Context ctx) { setMode(ctx, MODE_SYSTEM); }

    public static void setMode(Context ctx, String mode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode).apply();
        apply(ctx);
    }

    public static void apply(Context ctx) {
        int m;
        String mode = mode(ctx);
        if (MODE_NOIR.equals(mode)) m = AppCompatDelegate.MODE_NIGHT_YES;
        else if (MODE_LIGHT.equals(mode)) m = AppCompatDelegate.MODE_NIGHT_NO;
        else m = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        AppCompatDelegate.setDefaultNightMode(m);
    }
}
