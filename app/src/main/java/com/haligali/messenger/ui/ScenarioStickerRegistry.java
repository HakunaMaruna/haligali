package com.haligali.messenger.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Local registry. Remote scenario code/assets are intentionally unsupported. */
public final class ScenarioStickerRegistry {
    public static final class Scenario {
        public final String id;
        public final int version;
        public final String rendererId;
        public final long durationMs;
        public final int maxParams;

        public Scenario(String id, int version, String rendererId, long durationMs) {
            this(id, version, rendererId, durationMs, 8);
        }

        public Scenario(String id, int version, String rendererId, long durationMs, int maxParams) {
            this.id = id;
            this.version = version;
            this.rendererId = rendererId;
            this.durationMs = Math.max(500L, Math.min(15000L, durationMs));
            this.maxParams = Math.max(0, Math.min(32, maxParams));
        }
    }

    private static final List<Scenario> SCENARIOS = new ArrayList<>();
    static {
        SCENARIOS.add(new Scenario(ScenarioSticker.CAT_SCENARIO_ID, 1,
                ScenarioSticker.CAT_RENDERER_ID, 5200L, 0));
    }

    private ScenarioStickerRegistry() {}

    public static synchronized boolean supports(ScenarioSticker sticker) { return scenarioFor(sticker) != null; }

    public static synchronized Scenario scenarioFor(ScenarioSticker sticker) {
        if (sticker == null || !ScenarioSticker.isSafeId(sticker.stickerId)
                || !ScenarioSticker.isSafeId(sticker.scenarioId)) return null;
        for (Scenario scenario : SCENARIOS) {
            if (scenario.id.equals(sticker.scenarioId) && scenario.version == sticker.scenarioVersion
                    && sticker.params.size() <= scenario.maxParams) return scenario;
        }
        return null;
    }

    public static synchronized List<ScenarioSticker> stickers() {
        // One concrete built-in scenario. Custom remote packs are not trusted.
        return Collections.singletonList(ScenarioSticker.createCatEnterCrossScratch());
    }

    /** Build-time/local extension point; no renderer code or URL is downloaded. */
    public static synchronized boolean register(Scenario scenario) {
        if (scenario == null || !ScenarioSticker.isSafeId(scenario.id)
                || !ScenarioSticker.isSafeId(scenario.rendererId)) return false;
        for (Scenario existing : SCENARIOS) {
            if (existing.id.equals(scenario.id)) return false;
        }
        SCENARIOS.add(scenario);
        return true;
    }
}
