package com.haligali.messenger.pet;

/** Outcome of a care action, used by the UI to show a short reply line. */
public final class PetResult {
    public final boolean ok;
    public final String replyKey;   // logical key, mapped to a localized line by the UI
    public final long cooldownMs;

    private PetResult(boolean ok, String replyKey, long cooldownMs) {
        this.ok = ok;
        this.replyKey = replyKey;
        this.cooldownMs = cooldownMs;
    }

    public static PetResult success(String replyKey) { return new PetResult(true, replyKey, 0); }
    public static PetResult cooldown(long ms) { return new PetResult(false, "cooldown", ms); }
}
