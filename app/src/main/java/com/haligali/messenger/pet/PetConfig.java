package com.haligali.messenger.pet;

/** All gameplay knobs in one place. Change these values to retune the companion. */
public final class PetConfig {
    private PetConfig() {}

    /** One point per 12 minutes of wall-clock time (requirement: 1 point / 10-15 min). */
    public static final long DECAY_INTERVAL_MS = 12L * 60L * 1000L;
    /** No more than 14 days of offline decay, so returning after a month is not a death sentence. */
    public static final long DECAY_MAX_MS = 14L * 24L * 60L * 60L * 1000L;

    public static final long FEED_COOLDOWN_MS = 4L * 60L * 1000L;
    public static final long PLAY_COOLDOWN_MS = 20L * 1000L;
    public static final long SLEEP_COOLDOWN_MS = 60L * 1000L;

    public static final int FEED_HUNGER = 18;
    public static final int FEED_MOOD = 8;
    public static final int FAVORITE_MOOD_BONUS = 12;
    public static final int PLAY_MOOD = 12;
    public static final int PLAY_ENERGY_COST = 4;
    public static final int SLEEP_ENERGY = 55;
    public static final int SLEEP_MOOD = 6;
    public static final long SLEEP_DURATION_MS = 30L * 60L * 1000L;

    public static final int LOW_THRESHOLD = 35;
    public static final int SAD_THRESHOLD = 30;
    public static final int HAPPY_THRESHOLD = 75;
    /** Away longer than this makes the pet sad, but the next care action cheers it up faster. */
    public static final long LONG_ABSENCE_MS = 24L * 60L * 60L * 1000L;

    public static final int ACCESSORY_BOW_DAYS = 3;
    public static final int ACCESSORY_CROWN_DAYS = 7;
    public static final int ACCESSORY_SCARF_DAYS = 14;

    /** Notifications: at most two per day, never at night. */
    public static final int NOTIFY_HOUR_FROM = 9;
    public static final int NOTIFY_HOUR_TO = 21;
    public static final int NOTIFY_MAX_PER_DAY = 2;

    public static final int REACTION_MS = 2200;
}
