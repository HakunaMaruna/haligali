package com.haligali.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import com.haligali.messenger.model.Msg;
import com.haligali.messenger.util.Crypto;

import org.jivesoftware.smack.AbstractXMPPConnection;
import org.jivesoftware.smack.ConnectionConfiguration;
import org.jivesoftware.smack.ConnectionListener;
import org.jivesoftware.smack.StanzaListener;
import org.jivesoftware.smack.filter.StanzaTypeFilter;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.Presence;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smack.tcp.XMPPTCPConnection;
import org.jivesoftware.smack.tcp.XMPPTCPConnectionConfiguration;
import org.jivesoftware.smackx.iqregister.AccountManager;
import org.jxmpp.jid.Jid;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.jid.parts.Localpart;
import org.jxmpp.jid.parts.Resourcepart;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Singleton wrapper around a Smack {@link XMPPTCPConnection}.
 *
 * Transport: classic XMPP (RFC 6120/6121) over TCP, TLS-if-possible, SASL.
 * E2EE: our own {@link Crypto} layer (AES-256-GCM + ECDH P-256); public keys
 * are exchanged with contacts inside ordinary XMPP {@code <message>} stanzas.
 */
public class XmppManager {

    public interface XmppListener {
        void onConnected(String ownBareJid);
        void onDisconnected(String reason);
        void onMessage(Msg msg);
        void onKeyUpdate(String peer);
        void onError(String message);
    }

    private static XmppManager instance;
    private volatile boolean connecting = false;

    public static synchronized XmppManager get(Context ctx) {
        if (instance == null) instance = new XmppManager(ctx.getApplicationContext());
        com.haligali.messenger.data.ChatStore.init(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final CopyOnWriteArrayList<XmppListener> listeners = new CopyOnWriteArrayList<>();

    private AbstractXMPPConnection conn;
    private Crypto crypto = new Crypto();
    private SharedPreferences prefs;      // account
    private SharedPreferences keyPrefs;   // contact keys + own key
    private volatile boolean registeredSelfKey; // did we announce our key this session

    // connection params
    public String host;
    public int port = 5222;
    public String domain;
    public String username;
    public String resource = "haligali-android";

    private XmppManager(Context ctx) {
        this.ctx = ctx;
        this.domain = XmppDefaults.XMPP_DOMAIN;
        this.host = XmppDefaults.XMPP_HOST;
        this.port = XmppDefaults.XMPP_PORT;
        this.resource = XmppDefaults.RESOURCE;
        this.prefs = ctx.getSharedPreferences("haligali_prefs", Context.MODE_PRIVATE);
        this.keyPrefs = ctx.getSharedPreferences("haligali_keys", Context.MODE_PRIVATE);
        loadOrCreateOwnKey();
    }

    // ---------------- listeners ----------------

    public void addListener(XmppListener l) { listeners.add(l); }
    public void removeListener(XmppListener l) { listeners.remove(l); }

    private void emitConnected(String jid) { for (XmppListener l : listeners) safe(() -> l.onConnected(jid)); }
    private void emitDisconnected(String r) { for (XmppListener l : listeners) safe(() -> l.onDisconnected(r)); }
    private void emitMessage(Msg m) { for (XmppListener l : listeners) safe(() -> l.onMessage(m)); }
    private void emitKeyUpdate(String p) { for (XmppListener l : listeners) safe(() -> l.onKeyUpdate(p)); }
    private void emitError(String m) { for (XmppListener l : listeners) safe(() -> l.onError(m)); }

    private interface Run { void run(); }
    private void safe(Run r) { try { r.run(); } catch (Throwable ignored) {} }

    // ---------------- crypto keys ----------------

    private void loadOrCreateOwnKey() {
        String priv = keyPrefs.getString("e2ee_priv", null);
        String pub = keyPrefs.getString("e2ee_pub", null);
        try {
            if (priv != null && pub != null) {
                crypto.restore(priv, pub);
            } else {
                crypto.generate();
                keyPrefs.edit()
                        .putString("e2ee_priv", crypto.privateKeyB64())
                        .putString("e2ee_pub", crypto.publicKeyB64())
                        .apply();
            }
        } catch (GeneralSecurityException e) {
            try {
                crypto.generate();
                keyPrefs.edit()
                        .putString("e2ee_priv", crypto.privateKeyB64())
                        .putString("e2ee_pub", crypto.publicKeyB64())
                        .apply();
            } catch (GeneralSecurityException ignored) {}
        }
    }

    public String ownPublicKeyB64() { return crypto.publicKeyB64(); }

    public boolean hasKeyFor(String bareJid) { return keyPrefs.getString("key:" + bareJid, null) != null; }

    public String contactKeyB64(String bareJid) { return keyPrefs.getString("key:" + bareJid, null); }

    private PublicKey contactPublicKey(String bareJid) {
        String b64 = keyPrefs.getString("key:" + bareJid, null);
        if (b64 == null) return null;
        try { return Crypto.parsePublicKey(b64); } catch (GeneralSecurityException e) { return null; }
    }

    private boolean storeContactKey(String bareJid, String pubB64) {
        String old = keyPrefs.getString("key:" + bareJid, null);
        if (pubB64.equals(old)) return false;
        keyPrefs.edit().putString("key:" + bareJid, pubB64).apply();
        return true;
    }

    public String ownBareJid() {
        if (conn != null && conn.getUser() != null) return conn.getUser().asBareJid().toString();
        return username + "@" + domain;
    }

    public boolean isConnected() { return conn != null && conn.isConnected() && conn.isAuthenticated(); }

    /** Localpart (before '@') of our own JID. */
    public String ownLocalpart() { return localpart(ownBareJid(), domain); }

    /** Display name for a JID: just the localpart (domain hidden). */
    public static String displayName(String jid) {
        if (jid == null) return "";
        String b = bare(jid);
        int at = b.indexOf('@');
        return at >= 0 ? b.substring(0, at) : b;
    }

    /** Resolve a user-typed contact: 'name' -> name@domain; keep full JIDs. */
    public String normalizeJid(String input) {
        if (input == null) return "";
        String s = input.trim();
        int slash = s.indexOf('/'); if (slash >= 0) s = s.substring(0, slash);
        if (s.isEmpty()) return s;
        if (s.indexOf('@') >= 0) return bare(s);
        return s + "@" + domain;
    }

    // ---------------- connection ----------------

    public interface Result { void onResult(boolean ok, String error); }

    /** Connect + login on the built-in server. User supplies only the login (before '@'). */
    public void connectAndLogin(String localpart, String password, Result result) {
        connectAndLogin(XmppDefaults.XMPP_HOST, XmppDefaults.XMPP_PORT, XmppDefaults.XMPP_DOMAIN,
                localpart, password, XmppDefaults.RESOURCE, result);
    }

    /** In-band registration (XEP-0077) + login on the built-in server. User supplies only the login. */
    public void register(String localpart, String password, Result result) {
        register(XmppDefaults.XMPP_HOST, XmppDefaults.XMPP_PORT, XmppDefaults.XMPP_DOMAIN,
                localpart, password, XmppDefaults.RESOURCE, result);
    }

    /** Connect + login. Runs async; result delivered on a background thread. */
    public void connectAndLogin(final String host, final int port, final String domain,
                                final String username, final String password, final String resource,
                                final Result result) {
        this.host = host;
        this.port = port;
        this.domain = (domain == null || domain.isEmpty()) ? host : domain;
        this.username = localpart(username, this.domain);
        this.resource = (resource == null || resource.isEmpty()) ? "haligali-android" : resource;
        if (connecting) { if (result != null) result.onResult(false, "connecting"); return; }

        new Thread(() -> {
            connecting = true;
            try {
                disconnectQuietly();
                XMPPTCPConnection connection = buildConnection(this.username, password);
                connection.addConnectionListener(connectionListener);
                connection.connect();
                connection.login();
                this.conn = connection;
                attachMessageListener(connection);
                enableAutoReconnect(connection);
                persistAccount(host, port, this.domain, username, resource, password);
                emitConnected(ownBareJid());
                if (result != null) result.onResult(true, null);
                // heavy/optional init after UI is unblocked
                try { setupOmemo(connection); } catch (Throwable ignored) {}
                registerSelfKey();
                syncMam(connection);
            } catch (Throwable t) {
                String msg = describe(t);
                emitError(msg);
                if (result != null) result.onResult(false, msg);
            } finally {
                connecting = false;
            }
        }, "xmpp-connect").start();
    }

    /** In-band registration (XEP-0077) then login. */
    public void register(final String host, final int port, final String domain,
                         final String username, final String password, final String resource,
                         final Result result) {
        this.host = host;
        this.port = port;
        this.domain = (domain == null || domain.isEmpty()) ? host : domain;
        this.username = localpart(username, this.domain);
        this.resource = (resource == null || resource.isEmpty()) ? "haligali-android" : resource;

        new Thread(() -> {
            try {
                disconnectQuietly();
                // connect (not logged in)
                XMPPTCPConnection connection = buildConnection(this.username, password);
                connection.connect();
                AccountManager am = AccountManager.getInstance(connection);
                try {
                    am.sensitiveOperationOverInsecureConnection(true); // demo
                } catch (Throwable ignored) {}
                if (!am.supportsAccountCreation()) {
                    throw new Exception("XEP-0077");
                }
                am.createAccount(Localpart.from(this.username), password);
                // login with the new account
                connection.login();
                this.conn = connection;
                attachMessageListener(connection);
                enableAutoReconnect(connection);
                persistAccount(host, port, this.domain, username, resource, password);
                emitConnected(ownBareJid());
                if (result != null) result.onResult(true, null);
                // heavy/optional init after UI is unblocked
                try { setupOmemo(connection); } catch (Throwable ignored) {}
                registerSelfKey();
                syncMam(connection);
            } catch (Throwable t) {
                String msg = describe(t);
                emitError(msg);
                if (result != null) result.onResult(false, msg);
            }
        }, "xmpp-register").start();
    }

    private XMPPTCPConnection buildConnection(String username, String password) throws Exception {
        XMPPTCPConnectionConfiguration.Builder b = XMPPTCPConnectionConfiguration.builder();
        b.setXmppDomain(domain);
        b.setHost(host);
        b.setPort(port);
        b.setUsernameAndPassword(username, password);
        b.setResource(Resourcepart.from(resource));
        b.setSecurityMode(ConnectionConfiguration.SecurityMode.ifpossible);
        b.setSendPresence(true);
        b.setConnectTimeout(20000);
        XMPPTCPConnection c = new XMPPTCPConnection(b.build());
        try { c.setUseStreamManagement(true); c.setUseStreamManagementResumption(true); } catch (Throwable ignored) {}
        return c;
    }

    private final ConnectionListener connectionListener = new ConnectionListener() {
        @Override public void connected(org.jivesoftware.smack.XMPPConnection connection) {
            // re-attach on reconnect before login completes
            if (connection instanceof AbstractXMPPConnection) {
                try { attachMessageListener((AbstractXMPPConnection) connection); } catch (Throwable ignored) {}
            }
        }
        @Override public void authenticated(org.jivesoftware.smack.XMPPConnection connection, boolean resumed) {
            if (connection instanceof AbstractXMPPConnection) {
                AbstractXMPPConnection c = (AbstractXMPPConnection) connection;
                conn = c;
                try { attachMessageListener(c); } catch (Throwable ignored) {}
                try { setupOmemo(c); } catch (Throwable ignored) {}
                emitConnected(ownBareJid());
                try { syncMam(c); } catch (Throwable ignored) {}
            }
        }
        @Override public void connectionClosed() { emitDisconnected("closed"); }
        @Override public void connectionClosedOnError(Exception e) { emitDisconnected(describe(e)); }
    };

    private StanzaListener messageListener = new StanzaListener() {
        @Override public void processStanza(Stanza stanza) {
            try {
                handleIncoming(stanza);
            } catch (Throwable ignored) {}
        }
    };

    /** Initialize XEP-0384 OMEMO (Signal) if the server supports PEP. */
    private volatile long lastMamSync = 0;
    private final java.util.Map<String, Long> keyAnnounceTimes = new java.util.concurrent.ConcurrentHashMap<>();
    private void syncMam(AbstractXMPPConnection connection) {
        final long now = System.currentTimeMillis();
        if (now - lastMamSync < 5000) return;
        lastMamSync = now;
        new Thread(() -> {
            try {
                org.jivesoftware.smackx.mam.MamManager mam = org.jivesoftware.smackx.mam.MamManager.getInstanceFor(connection);
                boolean supported = false;
                try { supported = mam.isSupported(); } catch (Throwable ignored) {}
                android.util.Log.i("HaliGaliXMPP", "MAM supported=" + supported + ", trying query anyway");
                java.util.List<org.jivesoftware.smack.packet.Message> msgs = null;
                try {
                    org.jivesoftware.smackx.mam.MamManager.MamQueryArgs args = org.jivesoftware.smackx.mam.MamManager.MamQueryArgs.builder()
                            .setResultPageSizeTo(200)
                            .queryLastPage()
                            .build();
                    org.jivesoftware.smackx.mam.MamManager.MamQuery query = mam.queryArchive(args);
                    msgs = query.getMessages();
                } catch (Throwable t) {
                    android.util.Log.w("HaliGaliXMPP", "MAM lastPage failed: " + t);
                    try {
                        org.jivesoftware.smackx.mam.MamManager.MamQueryArgs args2 = org.jivesoftware.smackx.mam.MamManager.MamQueryArgs.builder()
                                .setResultPageSizeTo(200)
                                .build();
                        org.jivesoftware.smackx.mam.MamManager.MamQuery query2 = mam.queryArchive(args2);
                        msgs = query2.getMessages();
                    } catch (Throwable t2) {
                        android.util.Log.w("HaliGaliXMPP", "MAM plain query failed: " + t2);
                    }
                }
                int n = 0;
                if (msgs != null) {
                    for (org.jivesoftware.smack.packet.Message msg : msgs) {
                        try { handleIncoming(msg); n++; } catch (Throwable ignored) {}
                    }
                }
                android.util.Log.i("HaliGaliXMPP", "MAM sync done, count=" + n);
                if (n == 0) emitError("MAM: 0 сообщений (supported=" + supported + ")");
            } catch (Throwable t) {
                android.util.Log.w("HaliGaliXMPP", "MAM sync failed: " + t);
            }
        }, "xmpp-mam").start();
    }

    private void enableAutoReconnect(AbstractXMPPConnection connection) {
        try {
            org.jivesoftware.smack.ReconnectionManager rm = org.jivesoftware.smack.ReconnectionManager.getInstanceFor(connection);
            rm.enableAutomaticReconnection();
        } catch (Throwable ignored) {}
        try {
            org.jivesoftware.smackx.ping.PingManager pm = org.jivesoftware.smackx.ping.PingManager.getInstanceFor(connection);
            pm.setPingInterval(60);
        } catch (Throwable ignored) {}
        try {
            org.jivesoftware.smackx.carbons.CarbonManager cm = org.jivesoftware.smackx.carbons.CarbonManager.getInstanceFor(connection);
            cm.setCarbonsEnabled(true);
        } catch (Throwable ignored) {}
        try {
            org.jivesoftware.smackx.receipts.DeliveryReceiptManager drm = org.jivesoftware.smackx.receipts.DeliveryReceiptManager.getInstanceFor(connection);
            drm.autoAddDeliveryReceiptRequests();
            drm.addReceiptReceivedListener((fromJid, toJid, receiptId, receipt) -> {
                try {
                    android.util.Log.i("HaliGaliXMPP", "Delivery receipt from " + fromJid + " for " + receiptId);
                    if (receiptId != null) com.haligali.messenger.data.ChatStore.markDelivered(receiptId);
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    private void setupOmemo(AbstractXMPPConnection connection) {
        try {
            com.haligali.messenger.util.OmemoSupport.get().setup(connection, ctx,
                new com.haligali.messenger.util.OmemoSupport.Receiver() {
                    @Override public void onOmemoReceived(org.jivesoftware.smack.packet.Stanza stanza, String body) {
                        handleOmemoReceived(stanza, body);
                    }
                });
        } catch (Throwable ignored) {}
    }

    private void handleOmemoReceived(org.jivesoftware.smack.packet.Stanza stanza, String body) {
        try {
            org.jxmpp.jid.Jid from = stanza.getFrom();
            org.jxmpp.jid.Jid to = stanza.getTo();
            String fromBare = from != null ? bare(from.toString()) : "";
            String toBare = to != null ? bare(to.toString()) : "";
            String self = ownBareJid();
            boolean outgoing = fromBare.equalsIgnoreCase(self);
            String peer = outgoing ? toBare : fromBare;
            if (peer.isEmpty() || peer.equalsIgnoreCase(self)) return;
            Msg msgObj = new Msg(peer, outgoing, body, true);
            try {
                if (stanza instanceof org.jivesoftware.smack.packet.Message) {
                    org.jivesoftware.smackx.delay.packet.DelayInformation di = org.jivesoftware.smackx.delay.packet.DelayInformation.from((org.jivesoftware.smack.packet.Message) stanza);
                    if (di != null && di.getStamp() != null) msgObj.timestamp = di.getStamp().getTime();
                }
            } catch (Throwable ignored) {}
            com.haligali.messenger.data.ChatStore.addMessage(msgObj);
            emitMessage(msgObj);
        } catch (Throwable ignored) {}
    }

    /** True if OMEMO is active AND the contact is OMEMO-capable. */
    public boolean isOmemoActiveFor(String peerBare) {
        return com.haligali.messenger.util.OmemoSupport.get().contactSupportsOmemo(bare(peerBare));
    }

    /** Own OMEMO fingerprint for display/verification. */
    public String omemoFingerprint() { return com.haligali.messenger.util.OmemoSupport.get().ownFingerprint(); }

    public boolean isOmemoAvailable() { return com.haligali.messenger.util.OmemoSupport.get().available; }

    private void registerSelfKey() {
        try {
            // announce our public key to the server-less world lazily per-peer; nothing global here.
            registeredSelfKey = true;
        } catch (Throwable ignored) {}
    }

    public void disconnectQuietly() {
        try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
        conn = null;
    }

    // ---------------- messaging ----------------

    private void attachMessageListener(AbstractXMPPConnection connection) {
        try { connection.removeAsyncStanzaListener(messageListener); } catch (Throwable ignored) {}
        connection.addAsyncStanzaListener(messageListener, StanzaTypeFilter.MESSAGE);
    }

    private synchronized void ensureConnectedBlocking() {
        AbstractXMPPConnection c = conn;
        if (c != null && c.isConnected() && c.isAuthenticated()) return;
        if (connecting) return;
        String pwd = prefs.getString("password", "");
        String u = prefs.getString("username", "");
        String h = prefs.getString("host", host);
        int p = prefs.getInt("port", port);
        String d = prefs.getString("domain", domain);
        String r = prefs.getString("resource", resource);
        if (u == null || u.isEmpty() || pwd == null || pwd.isEmpty()) return;
        try {
            disconnectQuietly();
            XMPPTCPConnection connection = buildConnection(localpart(u, d==null||d.isEmpty()?h:d), pwd);
            connection.addConnectionListener(connectionListener);
            connection.connect();
            connection.login();
            this.conn = connection;
            attachMessageListener(connection);
            enableAutoReconnect(connection);
            setupOmemo(connection);
            registerSelfKey();
            emitConnected(ownBareJid());
        } catch (Throwable t) {
            emitError(describe(t));
        }
    }

    public void requestMamSync() {
        AbstractXMPPConnection c = conn;
        if (c != null && c.isAuthenticated()) syncMam(c);
    }

    /** Ensure connection is alive (reconnect if needed). Safe to call from UI. */
    public void ensureConnected() {
        AbstractXMPPConnection c = conn;
        if (c != null && c.isConnected() && c.isAuthenticated()) return;
        if (connecting) return;
        String pwd = prefs.getString("password", "");
        String u = prefs.getString("username", "");
        String h = prefs.getString("host", host);
        int p = prefs.getInt("port", port);
        String d = prefs.getString("domain", domain);
        String r = prefs.getString("resource", resource);
        if (u == null || u.isEmpty() || pwd == null || pwd.isEmpty()) return;
        // avoid storm
        connectAndLogin(h, p, d, u, pwd, r, null);
    }

    // called once inside connectAndLogin/register after login
    public void ensureMessageListener() {
        if (conn != null) attachMessageListener(conn);
    }

    /** Send a chat message; encrypts end-to-end if we have the recipient's key. */
    public boolean sendMessage(String toBareJid, String text) {
        try {
            AbstractXMPPConnection c = conn;
            if (c == null || !c.isConnected() || !c.isAuthenticated()) {
                ensureConnectedBlocking();
                c = conn;
            }
            if (c == null || !c.isConnected()) { emitError("not connected"); return false; }
            String peer = bare(toBareJid);
            // 1) OMEMO disabled by default for delivery stability (can be re-enabled)
            // try {
            //     if (com.haligali.messenger.util.OmemoSupport.get().sendOmemo(c, peer, text)) {
            //         com.haligali.messenger.data.ChatStore.addMessage(new Msg(peer, true, text, true));
            //         return true;
            //     }
            // } catch (Throwable omemoErr) {
            //     // OMEMO failed - fall back below
            // }
            // 2) Fall back to our demo ECDH+AES-GCM layer, then plaintext
            boolean encrypted = false;
            String body;
            PublicKey recipient = contactPublicKey(peer);
            try {
                if (recipient != null) {
                    body = crypto.encryptFor(text, recipient);
                    encrypted = true;
                } else {
                    body = text;
                    announceKey(peer); // ask peer to send us their key + share ours
                }
            } catch (GeneralSecurityException e) {
                body = text;
                encrypted = false;
            }
            String stanzaId = java.util.UUID.randomUUID().toString();
            try {
                Message msg = c.getStanzaFactory().buildMessageStanza()
                        .to(JidCreate.entityBareFrom(peer))
                        .ofType(Message.Type.chat)
                        .setBody(body)
                        .build();
                msg.setStanzaId(stanzaId);
                try { org.jivesoftware.smackx.receipts.DeliveryReceiptRequest.addTo(msg); } catch (Throwable ignored) {}
                c.sendStanza(msg);
            } catch (Throwable t) {
                emitError(describe(t));
                return false;
            }
            Msg out = new Msg(peer, true, text, encrypted);
            out.id = stanzaId;
            com.haligali.messenger.data.ChatStore.addMessage(out);
            return true;
        } catch (Throwable t) {
            emitError(describe(t));
            return false;
        }
    }

    /** Send a raw (already-prepared) body, e.g. encrypted orders. */
    public boolean sendRawBody(String toBareJid, String body) {
        AbstractXMPPConnection c = conn;
        if (c == null || !c.isConnected()) return false;
        try {
            Message msg = c.getStanzaFactory().buildMessageStanza()
                    .to(JidCreate.entityBareFrom(bare(toBareJid)))
                    .ofType(Message.Type.chat)
                    .setBody(body)
                    .build();
            c.sendStanza(msg);
            return true;
        } catch (Throwable t) { return false; }
    }

    private void announceKey(String peerBare) {
        AbstractXMPPConnection c = conn;
        if (c == null) return;
        String peer = bare(peerBare);
        long now = System.currentTimeMillis();
        Long prev = keyAnnounceTimes.get(peer);
        if (prev != null && now - prev < 60000L) return;
        keyAnnounceTimes.put(peer, now);
        try {
            Message key = c.getStanzaFactory().buildMessageStanza()
                    .to(JidCreate.entityBareFrom(peerBare))
                    .ofType(Message.Type.chat)
                    .setBody(crypto.keyAnnouncement())
                    .build();
            c.sendStanza(key);
        } catch (Throwable ignored) {}
    }

    private void handleIncoming(Stanza stanza) {
        if (!(stanza instanceof Message)) return;
        Message m = (Message) stanza;
        String body = m.getBody();
        if (body == null || body.isEmpty()) return;
        Jid from = m.getFrom();
        Jid to = m.getTo();
        String fromBare = from != null ? bare(from.toString()) : "";
        String toBare = to != null ? bare(to.toString()) : "";
        String self = ownBareJid();
        boolean outgoing = fromBare.equalsIgnoreCase(self);
        String peer = outgoing ? toBare : fromBare;
        if (peer.isEmpty() || peer.equalsIgnoreCase(self)) return;

        // key exchange control message (not shown to user)
        if (body.startsWith(Crypto.KEY_PREFIX)) {
            String pub = body.substring(Crypto.KEY_PREFIX.length()).trim();
            try {
                Crypto.parsePublicKey(pub); // validate
                if (storeContactKey(peer, pub)) emitKeyUpdate(peer);
            } catch (GeneralSecurityException ignored) {}
            return;
        }

        // order protocol passthrough for shops (already encrypted by sendOrder)
        // -> fall through to normal handling

        boolean encrypted = false;
        String text = body;
        if (body.startsWith(Crypto.ENC_PREFIX)) {
            PublicKey senderKey = contactPublicKey(peer);
            if (senderKey != null) {
                try {
                    text = crypto.decryptFrom(body, senderKey);
                    encrypted = true;
                } catch (GeneralSecurityException e) {
                    text = "⚠️ [не удалось расшифровать сообщение]";
                    encrypted = true;
                }
            } else {
                // we don't have their key yet; ask + can't decrypt
                announceKey(peer);
                text = "⚠️ [ожидание ключа шифрования…]";
                encrypted = true;
            }
        }

        Msg msgObj = new Msg(peer, !(!outgoing), text, encrypted);
        msgObj.outgoing = outgoing;
        String stanzaId = m.getStanzaId();
        if (stanzaId != null && !stanzaId.isEmpty()) msgObj.id = peer + ":" + stanzaId;
        // keep original timestamp if present
        try {
            org.jivesoftware.smackx.delay.packet.DelayInformation di = org.jivesoftware.smackx.delay.packet.DelayInformation.from(m);
            if (di != null && di.getStamp() != null) msgObj.timestamp = di.getStamp().getTime();
        } catch (Throwable ignored) {}
        com.haligali.messenger.data.ChatStore.addMessage(msgObj);
        emitMessage(msgObj);
    }

    /** Send a shop order as an encrypted XMPP message. */
    public boolean sendOrder(String shopBareJid, String orderJson) {
        String peer = bare(shopBareJid);
        PublicKey recipient = contactPublicKey(peer);
        String body;
        try {
            if (recipient != null) body = crypto.encryptFor(orderJson, recipient);
            else { body = "HGORDER1:" + orderJson; announceKey(peer); }
        } catch (GeneralSecurityException e) {
            body = "HGORDER1:" + orderJson;
        }
        boolean ok = sendRawBody(peer, body);
        // also record locally as a readable order message
        com.haligali.messenger.data.ChatStore.addMessage(
                new Msg(peer, true, "🧾 Заказ отправлен\n" + orderJson, recipient != null));
        return ok;
    }

    // ---------------- persistence ----------------

    private void persistAccount(String host, int port, String domain, String username, String resource, String password) {
        prefs.edit()
                .putString("host", host).putInt("port", port)
                .putString("domain", domain).putString("username", username)
                .putString("resource", resource).putString("password", password)
                .putBoolean("saved", true)
                .apply();
    }

    public String savedHost() { return prefs.getString("host", ""); }
    public int savedPort() { return prefs.getInt("port", 5222); }
    public String savedDomain() { return prefs.getString("domain", ""); }
    public String savedUsername() { return prefs.getString("username", ""); }
    public boolean hasSavedAccount() { return prefs.getBoolean("saved", false); }
    public String savedPassword() { return prefs.getString("password", ""); }

    // ---------------- helpers ----------------

    private static String bare(String jid) {
        if (jid == null) return "";
        int slash = jid.indexOf('/');
        return slash >= 0 ? jid.substring(0, slash) : jid;
    }

    private static String localpart(String username, String domain) {
        if (username == null) return "";
        String u = username.trim();
        int at = u.indexOf('@');
        return at >= 0 ? u.substring(0, at) : u;
    }

    private static String describe(Throwable t) {
        if (t == null) return "unknown";
        String s = t.getMessage();
        if ("XEP-0077".equals(s)) return "XEP-0077";
        String name = t.getClass().getSimpleName();
        return (s == null || s.isEmpty()) ? name : name + ": " + s;
    }

    public List<XmppListener> listeners() { return listeners; }
}
