package com.haligali.messenger.pet;

import java.util.concurrent.TimeUnit;

/** Pure gameplay rules: decay, care actions, cooldowns and status. No Android APIs here. */
public final class PetRules {
    private PetRules() {}

    public enum Status { HAPPY, FED, HUNGRY, SAD, SLEEPING }

    /** Applies offline decay from the stored mark. Returns the number of points applied. */
    public static int decay(PetState s, long now) {
        if (s.lastDecayMs <= 0 || now <= s.lastDecayMs) { s.lastDecayMs = now; return 0; }
        long elapsed = Math.min(now - s.lastDecayMs, PetConfig.DECAY_MAX_MS);
        long ticks = elapsed / PetConfig.DECAY_INTERVAL_MS;
        if (ticks <= 0) return 0;
        s.lastDecayMs += ticks * PetConfig.DECAY_INTERVAL_MS; // keep the remainder
        s.hunger -= (int) ticks;
        s.mood -= (int) ticks;
        s.energy -= (int) ticks;
        s.clamp();
        return (int) ticks;
    }

    public static PetResult feed(PetState s, Food food, long now) {
        long wait = remaining(s.lastFeedMs, PetConfig.FEED_COOLDOWN_MS, now);
        if (wait > 0) return PetResult.cooldown(wait);
        s.lastFeedMs = now;
        s.lastActionMs = now;
        s.hunger += PetConfig.FEED_HUNGER;
        int gain = PetConfig.FEED_MOOD + (food == s.kind.favoriteFood ? PetConfig.FAVORITE_MOOD_BONUS : 0);
        if (s.cheerBonus) { gain *= 2; s.cheerBonus = false; }
        s.mood += gain;
        s.clamp();
        return PetResult.success(food == s.kind.favoriteFood ? "favorite" : "feed");
    }

    public static PetResult play(PetState s, long now) {
        long wait = remaining(s.lastPlayMs, PetConfig.PLAY_COOLDOWN_MS, now);
        if (wait > 0) return PetResult.cooldown(wait);
        s.lastPlayMs = now;
        s.lastActionMs = now;
        int gain = s.cheerBonus ? PetConfig.PLAY_MOOD * 2 : PetConfig.PLAY_MOOD;
        s.cheerBonus = false;
        s.mood += gain;
        s.energy -= PetConfig.PLAY_ENERGY_COST;
        s.clamp();
        return PetResult.success("play");
    }

    public static PetResult sleep(PetState s, long now) {
        long wait = remaining(s.lastSleepMs, PetConfig.SLEEP_COOLDOWN_MS, now);
        if (wait > 0) return PetResult.cooldown(wait);
        s.lastSleepMs = now;
        s.lastActionMs = now;
        s.sleepingUntilMs = now + PetConfig.SLEEP_DURATION_MS;
        s.energy += PetConfig.SLEEP_ENERGY;
        s.mood += PetConfig.SLEEP_MOOD;
        s.clamp();
        return PetResult.success("sleep");
    }

    /** Called on app foreground. Counts days together and applies the long-absence rule. */
    public static void noteVisit(PetState s, long now) {
        if (s.lastVisitMs > 0 && now - s.lastVisitMs >= PetConfig.LONG_ABSENCE_MS) {
            s.cheerBonus = true;
            s.mood = Math.min(s.mood, PetConfig.SAD_THRESHOLD);
        }
        s.lastVisitMs = now;
        if (s.firstSeenMs <= 0) s.firstSeenMs = now;
        int days = (int) (dayIndex(now) - dayIndex(s.firstSeenMs)) + 1;
        if (days > s.daysTogether) {
            s.daysTogether = days;
            s.accessory = accessoryForDays(days);
        }
    }

    /** Tiny mood bonus from messenger events; never reads chat content. */
    public static void onIncoming(PetState s) { s.mood = Math.min(100, s.mood + 2); }
    public static void onOutgoing(PetState s) { s.mood = Math.min(100, s.mood + 1); }

    public static Status status(PetState s, long now, int hour, boolean dnd) {
        s.clamp();
        if (dnd || (hour >= 23 || hour < 7) || now < s.sleepingUntilMs) return Status.SLEEPING;
        if (s.mood < PetConfig.SAD_THRESHOLD) return Status.SAD;
        if (s.hunger < PetConfig.LOW_THRESHOLD || s.energy < PetConfig.LOW_THRESHOLD) return Status.HUNGRY;
        if (s.mood >= PetConfig.HAPPY_THRESHOLD && s.hunger >= 60 && s.energy >= 50) return Status.HAPPY;
        return Status.FED;
    }

    public static String requestEmoji(Status st) {
        switch (st) {
            case HUNGRY: return "🍎";
            case SLEEPING: return "💤";
            case SAD: return "💔";
            case HAPPY: return "✨";
            default: return "";
        }
    }

    public static boolean needsAttention(Status st) {
        return st == Status.HUNGRY || st == Status.SAD || st == Status.SLEEPING;
    }

    public static int accessoryForDays(int days) {
        if (days >= PetConfig.ACCESSORY_SCARF_DAYS) return 3;
        if (days >= PetConfig.ACCESSORY_CROWN_DAYS) return 2;
        if (days >= PetConfig.ACCESSORY_BOW_DAYS) return 1;
        return 0;
    }

    public static String accessoryName(int accessory, boolean russian) {
        switch (accessory) {
            case 1: return russian ? "бантик" : "bow";
            case 2: return russian ? "коронка" : "crown";
            case 3: return russian ? "шарфик" : "scarf";
            default: return "";
        }
    }

    /** Notifications: daytime only, at most two per day, never twice on the same day mark. */
    public static boolean canNotify(int hour, long todayDay, long lastNotifyDay, int alreadyToday) {
        if (hour < PetConfig.NOTIFY_HOUR_FROM || hour >= PetConfig.NOTIFY_HOUR_TO) return false;
        if (alreadyToday >= PetConfig.NOTIFY_MAX_PER_DAY) return false;
        return lastNotifyDay != todayDay;
    }

    public static long dayIndex(long timeMs) { return TimeUnit.MILLISECONDS.toDays(timeMs); }

    public static long remaining(long lastMs, long cooldownMs, long now) {
        if (lastMs <= 0) return 0;
        long left = lastMs + cooldownMs - now;
        return left > 0 ? left : 0;
    }

    public static String formatCooldown(long ms) {
        long sec = (ms + 999) / 1000;
        return (sec / 60) + ":" + String.format(java.util.Locale.US, "%02d", sec % 60);
    }
}
