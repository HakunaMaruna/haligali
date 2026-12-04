package com.haligali.messenger.data;

import com.haligali.messenger.model.ChatType;
import com.haligali.messenger.model.Conversation;
import com.haligali.messenger.model.Msg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tiny in-memory conversation store for the demo. */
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

    private ChatStore() {}

    public static synchronized void add(StoreListener l) { listeners.add(l); }
    public static synchronized void remove(StoreListener l) { listeners.remove(l); }

    private static void notifyChanged() {
        List<StoreListener> copy;
        synchronized (ChatStore.class) { copy = new ArrayList<>(listeners); }
        for (StoreListener l : copy) l.onStoreChanged();
    }

    public static synchronized void addMessage(Msg m) {
        List<Msg> list = threads.get(m.peer);
        if (list == null) { list = new ArrayList<>(); threads.put(m.peer, list); }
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
        return t.contains("@" + ownLocal) || t.contains("@" + ownLocal + " ");
    }

    public static synchronized void setActivePeer(String peer) { activePeer = peer; if (peer != null) { unread.put(peer, 0); mentions.put(peer, false); } }
    public static synchronized void clearActivePeer(String peer) { if (peer != null && peer.equals(activePeer)) activePeer = null; }
    public static synchronized void markRead(String peer) { unread.put(peer, 0); mentions.put(peer, false); notifyChanged(); }
    public static synchronized int unreadCount(String peer) { Integer v = unread.get(peer); return v == null ? 0 : v; }
    public static synchronized boolean hasMention(String peer) { Boolean v = mentions.get(peer); return v != null && v; }
    public static synchronized int totalUnread() { int n=0; for (Integer v: unread.values()) if (v!=null) n+=v; return n; }

    public static synchronized List<Msg> messagesFor(String peer) {
        List<Msg> list = threads.get(peer);
        return list == null ? new ArrayList<Msg>() : new ArrayList<>(list);
    }

    public static synchronized void setTitle(String peer, String title) {
        titles.put(peer, title);
    }

    public static synchronized List<Conversation> conversations() {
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
}
