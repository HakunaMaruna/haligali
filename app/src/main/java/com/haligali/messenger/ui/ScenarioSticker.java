package com.haligali.messenger.ui;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Versioned, encrypted scenario-sticker payload shared by transport and renderers. */
public final class ScenarioSticker {
    public static final String TYPE = "hg.scenario-sticker";
    public static final int VERSION = 1;
    public static final int MAX_PAYLOAD_BYTES = 4096;
    public static final String CAT_SCENARIO_ID = "cat.enter-cross-scratch";
    public static final String CAT_RENDERER_ID = "cat-canvas-v1";

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");

    public final String stickerId;
    public final String scenarioId;
    public final int scenarioVersion;
    public final String fallback;
    public final String rendererId;
    public final Map<String, String> params;

    private ScenarioSticker(String stickerId, String scenarioId, int scenarioVersion,
                            String fallback, String rendererId, Map<String, String> params) {
        this.stickerId = stickerId;
        this.scenarioId = scenarioId;
        this.scenarioVersion = scenarioVersion;
        this.fallback = fallback == null || fallback.trim().isEmpty() ? "🐱" : safeFallback(fallback);
        this.rendererId = rendererId == null ? "" : rendererId;
        this.params = Collections.unmodifiableMap(new HashMap<>(params == null ? Collections.emptyMap() : params));
    }

    public static ScenarioSticker createCatEnterCrossScratch() {
        return new ScenarioSticker("cat", CAT_SCENARIO_ID, 1, "🐱",
                CAT_RENDERER_ID, Collections.emptyMap());
    }

    static ScenarioSticker create(String stickerId, String scenarioId, int scenarioVersion,
                                  String rendererId, String fallback, Map<String, String> params) {
        return new ScenarioSticker(stickerId, scenarioId, scenarioVersion, fallback, rendererId, params);
    }

    public static ScenarioSticker parse(String body) {
        if (!isScenarioType(body)) return null;
        try {
            if (body.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) return null;
            JSONObject o = new JSONObject(body);
            if (!TYPE.equals(o.optString("type")) || o.optInt("version", -1) != VERSION) return null;
            String stickerId = requiredSafeId(o, "stickerId");
            String scenarioId = requiredSafeId(o, "scenarioId");
            if (stickerId == null || scenarioId == null) return null;
            int scenarioVersion = o.optInt("scenarioVersion", -1);
            if (scenarioVersion < 1 || scenarioVersion > 1000) return null;
            String fallback = safeFallback(o.optString("fallback", "🐱"));
            // Renderer selection is local. Unknown scenario/version values remain valid
            // transport but are never passed to a renderer.
            return new ScenarioSticker(stickerId, scenarioId, scenarioVersion, fallback, "", null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isScenario(String body) { return parse(body) != null; }

    /** Broader check prevents a malformed scenario payload from leaking raw JSON. */
    public static boolean isScenarioType(String body) {
        if (body == null) return false;
        String trimmed = body.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return false;
        try {
            JSONObject o = new JSONObject(trimmed);
            return TYPE.equals(o.optString("type"));
        } catch (Throwable ignored) {
            // A truncated/oversized scenario payload should show fallback, not JSON.
            return trimmed.contains("\"" + TYPE + "\"") || trimmed.contains("'" + TYPE + "'");
        }
    }

    public static String displayText(String body) {
        if (!isScenarioType(body)) return body == null ? "" : body;
        ScenarioSticker parsed = parse(body);
        if (parsed != null && parsed.fallback != null && !parsed.fallback.isEmpty()) return parsed.fallback;
        return "🐱";
    }

    public String payload() {
        try {
            JSONObject o = new JSONObject();
            o.put("type", TYPE);
            o.put("version", VERSION);
            o.put("stickerId", stickerId);
            o.put("scenarioId", scenarioId);
            o.put("scenarioVersion", scenarioVersion);
            o.put("fallback", fallback);
            return o.toString();
        } catch (Throwable t) {
            return ""; // JSONObject.put(String, String/int) does not reject valid keys.
        }
    }

    public static boolean isSafeId(String value) {
        return value != null && SAFE_ID.matcher(value).matches()
                && !value.contains("..") && !value.startsWith(".") && !value.endsWith(".");
    }

    private static String requiredSafeId(JSONObject o, String key) {
        String value = o.optString(key, "").trim();
        return isSafeId(value) ? value : null;
    }

    private static String safeFallback(String value) {
        if (value == null) return "🐱";
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return "🐱";
        if (trimmed.length() > 32) trimmed = trimmed.substring(0, 32);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (!Character.isISOControl(ch)) out.append(ch);
        }
        String result = out.toString().trim();
        return result.isEmpty() ? "🐱" : result;
    }

    // Kept private alias for clarity at call sites that build payloads internally.
    private ScenarioSticker withRenderer(String value) {
        return new ScenarioSticker(stickerId, scenarioId, scenarioVersion, fallback, value, params);
    }
}
