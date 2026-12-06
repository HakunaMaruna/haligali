package com.haligali.messenger.data;

import com.haligali.messenger.model.Msg;

/** Stable dedupe key for live + MAM + carbon copies of the same message. */
public final class MessageKey {
    private MessageKey() {}

    public static String key(Msg m) {
        if (m == null) return "";
        if (m.id != null && !m.id.isEmpty()) return "id:" + m.id;
        // fingerprint fallback when no stable stanza id
        String text = m.text == null ? "" : m.text;
        String kind = m.mediaKind == null ? "" : m.mediaKind;
        String media = m.mediaUrl != null ? m.mediaUrl : (m.mediaLocalPath != null ? m.mediaLocalPath : "");
        return "fp:" + m.peer + "|" + m.outgoing + "|" + kind + "|" + media + "|" + text + "|" + (m.timestamp / 2000L);
    }

    /** Content fingerprint regardless of id, ±2s bucket, for cross-transport duplicates. */
    public static String fingerprint(Msg m) {
        if (m == null) return "";
        String text = m.text == null ? "" : m.text;
        String kind = m.mediaKind == null ? "" : m.mediaKind;
        String media = m.mediaUrl != null ? m.mediaUrl : (m.mediaLocalPath != null ? m.mediaLocalPath : "");
        return m.peer + "|" + m.outgoing + "|" + kind + "|" + media + "|" + text + "|" + (m.timestamp / 2000L);
    }
}
