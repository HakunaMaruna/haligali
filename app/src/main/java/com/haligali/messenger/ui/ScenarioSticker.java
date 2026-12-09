package com.haligali.messenger.ui;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Versioned, encrypted scenario-sticker payload shared by transport and renderers.
 *
 * <p>The payload is a tiny flat JSON object. It is parsed by the minimal
 * in-house reader below instead of {@code org.json}: on Android {@code org.json}
 * is available, but in JVM unit tests the SDK stub throws "not mocked", which
 * would make this class untestable outside a device. Keeping the parser
 * dependency-free makes the wire format verifiable in plain unit tests.</p>
 */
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
            Map<String, Object> o = MiniJson.parseObject(body);
            if (o == null) return null;
            if (!TYPE.equals(optString(o, "type"))) return null;
            if (optInt(o, "version", -1) != VERSION) return null;
            String stickerId = requiredSafeId(o, "stickerId");
            String scenarioId = requiredSafeId(o, "scenarioId");
            if (stickerId == null || scenarioId == null) return null;
            int scenarioVersion = optInt(o, "scenarioVersion", -1);
            if (scenarioVersion < 1 || scenarioVersion > 1000) return null;
            String fallback = safeFallback(optString(o, "fallback", "🐱"));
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
        Map<String, Object> o;
        try {
            o = MiniJson.parseObject(trimmed);
        } catch (Throwable ignored) {
            o = null;
        }
        if (o != null) return TYPE.equals(optString(o, "type"));
        // A truncated/oversized scenario payload should show fallback, not JSON.
        return trimmed.contains("\"" + TYPE + "\"") || trimmed.contains("'" + TYPE + "'");
    }

    public static String displayText(String body) {
        if (!isScenarioType(body)) return body == null ? "" : body;
        ScenarioSticker parsed = parse(body);
        if (parsed != null && parsed.fallback != null && !parsed.fallback.isEmpty()) return parsed.fallback;
        return "🐱";
    }

    public String payload() {
        StringBuilder o = new StringBuilder();
        o.append('{');
        o.append("\"type\":").append(MiniJson.quote(TYPE)).append(',');
        o.append("\"version\":").append(VERSION).append(',');
        o.append("\"stickerId\":").append(MiniJson.quote(stickerId)).append(',');
        o.append("\"scenarioId\":").append(MiniJson.quote(scenarioId)).append(',');
        o.append("\"scenarioVersion\":").append(scenarioVersion).append(',');
        o.append("\"fallback\":").append(MiniJson.quote(fallback));
        o.append('}');
        return o.toString();
    }

    public static boolean isSafeId(String value) {
        return value != null && SAFE_ID.matcher(value).matches()
                && !value.contains("..") && !value.startsWith(".") && !value.endsWith(".");
    }

    private static String requiredSafeId(Map<String, Object> o, String key) {
        String value = optString(o, key, "").trim();
        return isSafeId(value) ? value : null;
    }

    private static String optString(Map<String, Object> o, String key) {
        return optString(o, key, "");
    }

    private static String optString(Map<String, Object> o, String key, String fallback) {
        Object v = o == null ? null : o.get(key);
        if (v instanceof String) return (String) v;
        if (v instanceof Integer) return String.valueOf(v);
        return fallback;
    }

    private static int optInt(Map<String, Object> o, String key, int fallback) {
        Object v = o == null ? null : o.get(key);
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof String) {
            try {
                return Integer.parseInt(((String) v).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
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

    /**
     * Minimal reader/writer for flat JSON objects ({@code String} and integer values).
     * Deliberately strict: anything it cannot understand makes the payload invalid.
     */
    static final class MiniJson {
        private MiniJson() {}

        /** @return parsed values, or {@code null} when the text is not a flat JSON object. */
        static Map<String, Object> parseObject(String text) {
            if (text == null) return null;
            Cursor c = new Cursor(text);
            c.skipWhitespace();
            Map<String, Object> out = new LinkedHashMap<>();
            c.expect('{');
            c.skipWhitespace();
            if (c.peek() == '}') {
                c.skip();
                c.skipWhitespace();
                return c.atEnd() ? out : null;
            }
            while (true) {
                c.skipWhitespace();
                String key = c.readString();
                if (key == null) return null;
                c.skipWhitespace();
                c.expect(':');
                c.skipWhitespace();
                Object value = c.readValue();
                if (value == null) return null;
                out.put(key, value);
                c.skipWhitespace();
                char next = c.next();
                if (next == '}') {
                    c.skipWhitespace();
                    return c.atEnd() ? out : null;
                }
                if (next != ',') return null;
            }
        }

        static String quote(String value) {
            StringBuilder sb = new StringBuilder();
            sb.append('"');
            if (value != null) {
                for (int i = 0; i < value.length(); i++) {
                    char ch = value.charAt(i);
                    switch (ch) {
                        case '"':
                            sb.append("\\\"");
                            break;
                        case '\\':
                            sb.append("\\\\");
                            break;
                        case '\n':
                            sb.append("\\n");
                            break;
                        case '\r':
                            sb.append("\\r");
                            break;
                        case '\t':
                            sb.append("\\t");
                            break;
                        default:
                            if (ch < 0x20) {
                                sb.append(String.format("\\u%04x", (int) ch));
                            } else {
                                sb.append(ch);
                            }
                    }
                }
            }
            sb.append('"');
            return sb.toString();
        }

        private static final class Cursor {
            private final String s;
            private int i;

            Cursor(String s) { this.s = s; }

            boolean atEnd() { return i >= s.length(); }

            char peek() { return i < s.length() ? s.charAt(i) : '\0'; }

            char next() {
                if (i >= s.length()) return '\0';
                return s.charAt(i++);
            }

            void skip() { i++; }

            void skipWhitespace() {
                while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            }

            void expect(char ch) {
                if (i >= s.length() || s.charAt(i) != ch) {
                    throw new IllegalArgumentException("expected " + ch + " at " + i);
                }
                i++;
            }

            String readString() {
                if (peek() != '"') return null;
                i++;
                StringBuilder sb = new StringBuilder();
                while (true) {
                    if (i >= s.length()) return null;
                    char ch = s.charAt(i++);
                    if (ch == '"') return sb.toString();
                    if (ch == '\\') {
                        if (i >= s.length()) return null;
                        char esc = s.charAt(i++);
                        switch (esc) {
                            case '"': sb.append('"'); break;
                            case '\\': sb.append('\\'); break;
                            case '/': sb.append('/'); break;
                            case 'b': sb.append('\b'); break;
                            case 'f': sb.append('\f'); break;
                            case 'n': sb.append('\n'); break;
                            case 'r': sb.append('\r'); break;
                            case 't': sb.append('\t'); break;
                            case 'u':
                                if (i + 4 > s.length()) return null;
                                String hex = s.substring(i, i + 4);
                                i += 4;
                                try {
                                    sb.append((char) Integer.parseInt(hex, 16));
                                } catch (NumberFormatException e) {
                                    return null;
                                }
                                break;
                            default:
                                return null;
                        }
                    } else if (ch < 0x20) {
                        return null;
                    } else {
                        sb.append(ch);
                    }
                }
            }

            Object readValue() {
                char ch = peek();
                if (ch == '"') return readString();
                if (ch == '{' || ch == '[') return null; // nested structures are not supported
                int start = i;
                while (i < s.length() && "-+.0123456789eE".indexOf(s.charAt(i)) >= 0) i++;
                if (start == i) return null;
                String raw = s.substring(start, i);
                try {
                    return Integer.valueOf(raw);
                } catch (NumberFormatException ignored) {
                    return raw;
                }
            }
        }
    }
}
