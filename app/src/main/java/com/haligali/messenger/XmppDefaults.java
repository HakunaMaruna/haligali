package com.haligali.messenger;

/**
 * Built-in XMPP server configuration — users do NOT enter server details.
 *
 * <p>The user only picks the first part of the login (before '@'); the app
 * appends {@link #XMPP_DOMAIN} internally. On registration the app performs
 * XEP-0077 in-band registration on OUR server; on login it uses SASL on the
 * same server. The shown/used JID localpart is what the user typed; the full
 * JID is {@code localpart@XMPP_DOMAIN}, but the domain is hidden in the UI.
 *
 * <p><b>Caveat:</b> these are compile-time constants. The app cannot host an
 * XMPP server itself — an actual XMPP server (Prosody / ejabberd) must be
 * deployed and reachable at {@link #XMPP_HOST}:{@link #XMPP_PORT} for the
 * domain {@link #XMPP_DOMAIN}, with TLS and XEP-0077 registration enabled.
 * Point {@link #XMPP_HOST}/{@link #XMPP_DOMAIN} at your real server.
 */
public final class XmppDefaults {

    /** XMPP service domain (the part after '@' in JIDs). Hidden from users. */
    public static final String XMPP_DOMAIN = "localhost"; // test build -> local ejabberd in sandbox

    /** Network address of the XMPP server (host or IP). */
    public static final String XMPP_HOST = "144.31.226.113"; // test build -> sandbox ejabberd external IPv4 (ephemeral; inbound 5222 not guaranteed)

    /** Client-to-server port (5222 plain+STARTTLS; 5223 for legacy direct TLS). */
    public static final int XMPP_PORT = 5222;

    /** Device resource. */
    public static final String RESOURCE = "haligali-android";

    public static final String REGISTRATION_URL_HINT = "https://haligali.app/register";

    private XmppDefaults() {}
}
