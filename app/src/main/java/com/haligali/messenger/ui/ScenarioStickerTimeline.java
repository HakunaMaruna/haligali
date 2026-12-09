package com.haligali.messenger.ui;

/** Pure deterministic timeline for the built-in cat scenario. */
public final class ScenarioStickerTimeline {
    public enum Phase { ENTER, CROSS, SCRATCH, EXIT }

    public static final float ENTER_END = 0.24f;
    public static final float CROSS_END = 0.62f;
    public static final float SCRATCH_END = 0.88f;

    private ScenarioStickerTimeline() {}

    public static Phase phaseAt(float progress) {
        float p = clamp(progress);
        if (p < ENTER_END) return Phase.ENTER;
        if (p < CROSS_END) return Phase.CROSS;
        if (p < SCRATCH_END) return Phase.SCRATCH;
        return Phase.EXIT;
    }

    /** Horizontal cat origin at time p; cat width/height use pixels. */
    public static float catX(float progress, float chatWidth, float catWidth) {
        float p = clamp(progress);
        float width = Math.max(1f, chatWidth);
        float cat = Math.max(1f, catWidth);
        float offscreenLeft = -cat - 8f;
        float leftStop = width * 0.16f;
        float center = width * 0.42f;
        float offscreenRight = width + 8f;
        if (p < ENTER_END) return lerp(offscreenLeft, leftStop, p / ENTER_END);
        if (p < CROSS_END) return lerp(leftStop, center, (p - ENTER_END) / (CROSS_END - ENTER_END));
        if (p < SCRATCH_END) return center; // paws reach right edge; body stays in chat
        return lerp(center, offscreenRight, (p - SCRATCH_END) / (1f - SCRATCH_END));
    }

    public static float pawReach(float progress) {
        if (phaseAt(progress) != Phase.SCRATCH) return 0f;
        float local = (clamp(progress) - CROSS_END) / (SCRATCH_END - CROSS_END);
        // Three quick scratches during the scratching phase.
        return Math.max(0f, (float) Math.sin(local * Math.PI * 6)) * 1f;
    }

    public static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
    private static float lerp(float a, float b, float t) { return a + (b - a) * clamp(t); }
}
