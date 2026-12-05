package com.haligali.messenger.pet;

import android.content.Context;
import android.content.SharedPreferences;

import com.haligali.messenger.BuildConfig;

import org.json.JSONException;
import org.json.JSONObject;

/** Local-only persistence for the island companion. Feature flag off = no readable state. */
public final class PetStore {
    private static final String PREFS = "island_pet";
    private static final String KEY_STATE = "state";
    private static final String KEY_ENABLED = "enabled";

    private PetStore() {}

    public static boolean featureOn() { return BuildConfig.FEATURE_ISLAND_PET; }

    public static boolean isEnabled(Context c) {
        return featureOn() && prefs(c).getBoolean(KEY_ENABLED, false); // OFF by default
    }

    public static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    public static PetState load(Context c) {
        PetState s = new PetState();
        String raw = prefs(c).getString(KEY_STATE, null);
        if (raw != null) {
            try {
                JSONObject j = new JSONObject(raw);
                s.kind = PetKind.fromId(j.optInt("kind", 0));
                s.name = j.optString("name", s.name);
                s.hunger = j.optInt("hunger", s.hunger);
                s.mood = j.optInt("mood", s.mood);
                s.energy = j.optInt("energy", s.energy);
                s.lastDecayMs = j.optLong("lastDecayMs", 0);
                s.lastFeedMs = j.optLong("lastFeedMs", 0);
                s.lastPlayMs = j.optLong("lastPlayMs", 0);
                s.lastSleepMs = j.optLong("lastSleepMs", 0);
                s.lastActionMs = j.optLong("lastActionMs", 0);
                s.firstSeenMs = j.optLong("firstSeenMs", 0);
                s.lastVisitMs = j.optLong("lastVisitMs", 0);
                s.sleepingUntilMs = j.optLong("sleepingUntilMs", 0);
                s.lastNotifyDayMs = j.optLong("lastNotifyDayMs", 0);
                s.daysTogether = j.optInt("daysTogether", 0);
                s.accessory = j.optInt("accessory", 0);
                s.notifiesToday = j.optInt("notifiesToday", 0);
                s.notificationsEnabled = j.optBoolean("notificationsEnabled", false);
                s.cheerBonus = j.optBoolean("cheerBonus", false);
            } catch (JSONException ignored) {
                return PetState.create(PetKind.MEOWS, "", System.currentTimeMillis());
            }
        }
        long now = System.currentTimeMillis();
        if (s.firstSeenMs <= 0) return PetState.create(s.kind, s.name, now);
        if (PetRules.decay(s, now) > 0) save(c, s);
        s.clamp();
        return s;
    }

    public static void save(Context c, PetState s) {
        try {
            JSONObject j = new JSONObject();
            j.put("kind", s.kind.id);
            j.put("name", s.name);
            j.put("hunger", s.hunger);
            j.put("mood", s.mood);
            j.put("energy", s.energy);
            j.put("lastDecayMs", s.lastDecayMs);
            j.put("lastFeedMs", s.lastFeedMs);
            j.put("lastPlayMs", s.lastPlayMs);
            j.put("lastSleepMs", s.lastSleepMs);
            j.put("lastActionMs", s.lastActionMs);
            j.put("firstSeenMs", s.firstSeenMs);
            j.put("lastVisitMs", s.lastVisitMs);
            j.put("sleepingUntilMs", s.sleepingUntilMs);
            j.put("lastNotifyDayMs", s.lastNotifyDayMs);
            j.put("daysTogether", s.daysTogether);
            j.put("accessory", s.accessory);
            j.put("notifiesToday", s.notifiesToday);
            j.put("notificationsEnabled", s.notificationsEnabled);
            j.put("cheerBonus", s.cheerBonus);
            prefs(c).edit().putString(KEY_STATE, j.toString()).apply();
        } catch (JSONException ignored) {}
    }

    /** "Сменить питомца" — deliberate progress reset, with confirmation in the UI. */
    public static PetState changePet(Context c, PetKind kind, String name) {
        PetState s = PetState.create(kind, name, System.currentTimeMillis());
        save(c, s);
        return s;
    }

    public static void rename(Context c, String name) {
        PetState s = load(c);
        s.name = name == null || name.trim().isEmpty() ? s.kind.displayName(true) : name.trim();
        save(c, s);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
