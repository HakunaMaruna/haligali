package com.haligali.messenger.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.haligali.messenger.model.ChatType;
import com.haligali.messenger.model.Conversation;
import com.haligali.messenger.model.Msg;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Tiny in-memory conversation store for the demo (persisted to SharedPreferences). */
public final class ChatStore {

    public interface StoreListener { void onStoreChanged(); }

    private static final Map<String, List<Msg>> threads = new HashMap<>();
    private static final Map<String, String> titles = new HashMap<>();
    private static final Map<String, com.haligali.messenger.model.ChatType> types = new HashMap<>();
    private static final Map<String, Integer> unread = new HashMap<>();
    private static final Map<String, Boolean> mentions = new HashMap<>();
    private static final List<StoreListener> listeners = new ArrayList<>();
    private static String activePeer = null;
    private static String ownLocal = null; // for @mention detection
    public static final String STATUS_ONLINE = "online";
    public static final String STATUS_OFFLINE = "offline";
    public static final String STATUS_AWAY = "away";
    private static final Map<String, String> statuses = new HashMap<>();
    private static Context appCtx = null;
    private static boolean loaded = false;
    private static final String PREF = "chat_store";
    private static final String KEY = "data_v1";

    private ChatStore() {}

    public static synchronized void init(Context ctx) {
        if (ctx != null) appCtx = ctx.getApplicationContext();
        if (!loaded && appCtx != null) load();
    }

    public static synchronized void add(StoreListener l) { if (!listeners.contains(l)) listeners.add(l); }
    public static synchronized void remove(StoreListener l) { listeners.remove(l); }

    private static void notifyChanged() {
        save();
        List<StoreListener> copy;
        synchronized (ChatStore.class) { copy = new ArrayList<>(listeners); }
        for (StoreListener l : copy) l.onStoreChanged();
    }

    public static synchronized void addMessage(Msg m) {
        init(appCtx);
        List<Msg> list = threads.get(m.peer);
        if (list == null) { list = new ArrayList<>(); threads.put(m.peer, list); }
        // avoid duplicates by id
        if (m.id != null) {
            for (Msg e : list) { if (m.id.equals(e.id)) return; }
        }
        list.add(m);
        if (!m.outgoing && (activePeer == null || !activePeer.equals(m.peer))) {
            unread.put(m.peer, unreadCount(m.peer) + 1);
            if (isMention(m.text)) mentions.put(m.peer, true);
        }
        notifyChanged();
    }

    public static synchronized void setOwnLocal(String local) { ownLocal = local == null ? null : local.toLowerCase(); }

    private static boolean isMention(String text) {
        if (text == null || ownLocal == null || ownLocal.isEmpty()) return false;
        String t = text.toLowerCase();
        return t.contains("@" + ownLocal);
    }

    public static synchronized void setActivePeer(String peer) { activePeer = peer; if (peer != null) { unread.put(peer, 0); mentions.put(peer, false); save(); } }
    public static synchronized void clearActivePeer(String peer) { if (peer != null && peer.equals(activePeer)) activePeer = null; }
    public static synchronized void markRead(String peer) { unread.put(peer, 0); mentions.put(peer, false); notifyChanged(); }
    public static synchronized int unreadCount(String peer) { Integer v = unread.get(peer); return v == null ? 0 : v; }
    public static synchronized boolean hasMention(String peer) { Boolean v = mentions.get(peer); return v != null && v; }
    public static synchronized int totalUnread() { int n=0; for (Integer v: unread.values()) if (v!=null) n+=v; return n; }

    public static synchronized void setStatus(String peer, String status) { if (peer != null && status != null) { statuses.put(peer, status); save(); notifyChanged(); } }
    public static synchronized String getStatus(String peer) {
        String s = statuses.get(peer);
        if (s != null) return s;
        // demo defaults
        if (peer == null) return STATUS_OFFLINE;
        String p = peer.toLowerCase();
        if (p.startsWith("shop")) return STATUS_ONLINE;
        if (p.startsWith("alice") || p.startsWith("bob")) return STATUS_ONLINE;
        return STATUS_OFFLINE;
    }

    public static synchronized List<Msg> messagesFor(String peer) {
        init(appCtx);
        List<Msg> list = threads.get(peer);
        return list == null ? new ArrayList<Msg>() : new ArrayList<>(list);
    }

    public static synchronized void setTitle(String peer, String title) {
        titles.put(peer, title);
        save();
    }

    public static synchronized List<Conversation> conversations() {
        init(appCtx);
        List<Conversation> out = new ArrayList<>();
        for (Map.Entry<String, List<Msg>> e : threads.entrySet()) {
            String peer = e.getKey();
            List<Msg> list = e.getValue();
            Msg last = list.isEmpty() ? null : list.get(list.size() - 1);
            String title = titles.getOrDefault(peer, peer);
            boolean isShop = peer.toLowerCase().startsWith("shop") || peer.contains("shop");
            ChatType type = types.get(peer);
            if (type == null) type = isShop ? ChatType.SHOP : ChatType.DIRECT;
            boolean shopFlag = type == ChatType.SHOP || isShop;
            out.add(new Conversation(peer, title,
                    last != null ? last.text : "",
                    last != null ? last.timestamp : 0,
                    last != null && last.encrypted,
                    shopFlag, type));
        }
        Collections.sort(out, new Comparator<Conversation>() {
            @Override public int compare(Conversation a, Conversation b) {
                return Long.compare(b.lastTimestamp, a.lastTimestamp);
            }
        });
        return out;
    }

    /** Ensure a (possibly empty) thread exists so it shows in the list. */
    public static synchronized void ensureThread(String peer, String title) {
        init(appCtx);
        if (!threads.containsKey(peer)) threads.put(peer, new ArrayList<Msg>());
        if (title != null) titles.put(peer, title);
        notifyChanged();
    }

    public static synchronized void ensureThread(String peer, String title, com.haligali.messenger.model.ChatType type) {
        ensureThread(peer, title);
        if (type != null) { types.put(peer, type); notifyChanged(); }
    }

    public static synchronized void setType(String peer, com.haligali.messenger.model.ChatType type) {
        types.put(peer, type); notifyChanged();
    }

    private static synchronized void save() {
        if (appCtx == null) return;
        try {
            JSONObject root = new JSONObject();
            JSONObject th = new JSONObject();
            for (Map.Entry<String, List<Msg>> e : threads.entrySet()) {
                JSONArray arr = new JSONArray();
                for (Msg m : e.getValue()) {
                    JSONObject o = new JSONObject();
                    o.put("id", m.id);
                    o.put("peer", m.peer);
                    o.put("out", m.outgoing);
                    o.put("text", m.text);
                    o.put("enc", m.encrypted);
                    o.put("ts", m.timestamp);
                    if (m.imageUri != null) o.put("img", m.imageUri);
                    arr.put(o);
                }
                th.put(e.getKey(), arr);
            }
            root.put("threads", th);
            JSONObject ti = new JSONObject();
            for (Map.Entry<String,String> e : titles.entrySet()) ti.put(e.getKey(), e.getValue());
            root.put("titles", ti);
            JSONObject ty = new JSONObject();
            for (Map.Entry<String,ChatType> e : types.entrySet()) ty.put(e.getKey(), e.getValue().name());
            root.put("types", ty);
            JSONObject un = new JSONObject();
            for (Map.Entry<String,Integer> e : unread.entrySet()) un.put(e.getKey(), e.getValue());
            root.put("unread", un);
            JSONObject me = new JSONObject();
            for (Map.Entry<String,Boolean> e : mentions.entrySet()) me.put(e.getKey(), e.getValue());
            root.put("mentions", me);
            SharedPreferences sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putString(KEY, root.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static synchronized void load() {
        if (appCtx == null) return;
        loaded = true;
        try {
            SharedPreferences sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY, null);
            if (raw == null || raw.isEmpty()) return;
            JSONObject root = new JSONObject(raw);
            JSONObject th = root.optJSONObject("threads");
            if (th != null) {
                Iterator<String> keys = th.keys();
                while (keys.hasNext()) {
                    String peer = keys.next();
                    JSONArray arr = th.optJSONArray(peer);
                    List<Msg> list = new ArrayList<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            Msg m = new Msg();
                            m.id = o.optString("id", null);
                            m.peer = o.optString("peer", peer);
                            m.outgoing = o.optBoolean("out", false);
                            m.text = o.optString("text", "");
                            m.encrypted = o.optBoolean("enc", false);
                            m.timestamp = o.optLong("ts", 0L);
                            m.imageUri = o.optString("img", null);
                            if (m.imageUri != null && m.imageUri.isEmpty()) m.imageUri = null;
                            list.add(m);
                        }
                    }
                    threads.put(peer, list);
                }
            }
            JSONObject ti = root.optJSONObject("titles");
            if (ti != null) {
                Iterator<String> keys = ti.keys();
                while (keys.hasNext()) { String k = keys.next(); titles.put(k, ti.optString(k, k)); }
            }
            JSONObject ty = root.optJSONObject("types");
            if (ty != null) {
                Iterator<String> keys = ty.keys();
                while (keys.hasNext()) { String k = keys.next(); try { types.put(k, ChatType.valueOf(ty.optString(k))); } catch (Throwable ignored) {} }
            }
            JSONObject un = root.optJSONObject("unread");
            if (un != null) {
                Iterator<String> keys = un.keys();
                while (keys.hasNext()) { String k = keys.next(); unread.put(k, un.optInt(k, 0)); }
            }
            JSONObject me = root.optJSONObject("mentions");
            if (me != null) {
                Iterator<String> keys = me.keys();
                while (keys.hasNext()) { String k = keys.next(); mentions.put(k, me.optBoolean(k, false)); }
            }
        } catch (Throwable ignored) {}
    }
}
