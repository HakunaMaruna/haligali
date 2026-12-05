package com.haligali.messenger.pet;

/** Persistable pet state. Deliberately Android-free so the rules can be unit tested on the JVM. */
public final class PetState {
    public PetKind kind = PetKind.MEOWS;
    public String name = "";

    public int hunger = 70;
    public int mood = 70;
    public int energy = 70;

    /** Wall-clock mark of the last decay calculation (offline time is counted from here). */
    public long lastDecayMs;
    public long lastFeedMs;
    public long lastPlayMs;
    public long lastSleepMs;
    public long lastActionMs;

    public long firstSeenMs;
    public long lastVisitMs;
    public long sleepingUntilMs;
    public long lastNotifyDayMs;

    public int daysTogether;
    public int accessory;          // 0 none, 1 bow, 2 crown, 3 scarf
    public int notifiesToday;
    public boolean notificationsEnabled;
    public boolean cheerBonus;     // next care action after a long absence is doubled

    public PetState() {}

    public static PetState create(PetKind kind, String name, long now) {
        PetState s = new PetState();
        s.kind = kind;
        s.name = name == null || name.trim().isEmpty() ? kind.displayName(true) : name.trim();
        s.firstSeenMs = now;
        s.lastVisitMs = now;
        s.lastDecayMs = now;
        s.lastActionMs = now;
        return s;
    }

    public void clamp() {
        hunger = clamp100(hunger);
        mood = clamp100(mood);
        energy = clamp100(energy);
    }

    private static int clamp100(int v) { return v < 0 ? 0 : v > 100 ? 100 : v; }
}
