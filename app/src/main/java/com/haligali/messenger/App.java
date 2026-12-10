package com.haligali.messenger;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import com.haligali.messenger.model.Msg;
import com.haligali.messenger.pet.PetBus;
import com.haligali.messenger.pet.PetNotifier;
import com.haligali.messenger.pet.PetRules;
import com.haligali.messenger.pet.PetState;
import com.haligali.messenger.pet.PetStore;
import com.haligali.messenger.util.DiagLog;
import com.haligali.messenger.util.ThemePrefs;

public class App extends Application {
    private boolean petListenerRegistered;

    private final XmppManager.XmppListener petListener = new XmppManager.XmppListener() {
        @Override public void onConnected(String ownBareJid) {}
        @Override public void onDisconnected(String reason) {}
        @Override public void onMessage(Msg msg) { PetBus.incoming(); } // event only, never reads msg
        @Override public void onKeyUpdate(String peer) {}
        @Override public void onError(String message) {}
    };

    @Override
    public void onCreate() {
        super.onCreate();
        DiagLog.init(this); // on-device diagnostic log (Settings -> Diagnostics)
        com.haligali.messenger.util.Notifier.init(this); // incoming message notifications
        ThemePrefs.apply(this); // apply persisted "Noir" dark theme
        // Smack on Android needs a Base64 encoder + hostname verifier. Its own
        // AndroidSmackInitializer tries to use Apache HttpClient's StrictHostnameVerifier,
        // which is not on the classpath at minSdk 26, so it throws before setting the
        // encoder and breaks SASL login. Set them up here with android.util.Base64.
        try { org.jivesoftware.smack.android.AndroidSmackInitializer.initialize(this); } catch (Throwable ignored) {}
        try {
            org.jivesoftware.smack.SmackConfiguration.setDefaultHostnameVerifier((hostname, session) -> true);
        } catch (Throwable ignored) {}
        try {
            org.jivesoftware.smack.util.stringencoder.Base64.setEncoder(new org.jivesoftware.smack.util.stringencoder.Base64.Encoder() {
                public byte[] decode(String s) {
                    if (s == null) return null;
                    return android.util.Base64.decode(s, android.util.Base64.DEFAULT);
                }
                public String encodeToString(byte[] b) {
                    if (b == null) return null;
                    return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
                }
                public String encodeToStringWithoutPadding(byte[] b) {
                    if (b == null) return null;
                    return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
                }
                public byte[] encode(byte[] b) {
                    if (b == null) return null;
                    return android.util.Base64.encode(b, android.util.Base64.NO_WRAP);
                }
            });
        } catch (Throwable ignored) {}
        try {
            org.jivesoftware.smack.util.stringencoder.Base64UrlSafeEncoder.setEncoder(new org.jivesoftware.smack.util.stringencoder.StringEncoder<String>() {
                public String encode(String s) {
                    if (s == null) return null;
                    return android.util.Base64.encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
                }
                public String decode(String s) {
                    if (s == null) return null;
                    byte[] b = android.util.Base64.decode(s, android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
                    return b == null ? null : new String(b, java.nio.charset.StandardCharsets.UTF_8);
                }
            });
        } catch (Throwable ignored) {}
        // Smack on Android registers its providers via smack-android's initializer.
        try { com.haligali.messenger.util.ResendWorker.enqueue(this); } catch (Throwable ignored) {}
        if (PetStore.featureOn()) {
            PetNotifier.init(this);
            registerActivityLifecycleCallbacks(petLifecycle);
        }
    }

    private final ActivityLifecycleCallbacks petLifecycle = new ActivityLifecycleCallbacks() {
        @Override public void onActivityCreated(Activity a, Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityPaused(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        @Override public void onActivityDestroyed(Activity a) {}

        @Override public void onActivityResumed(Activity a) {
            try {
                if (!petListenerRegistered) {
                    XmppManager.get(a).addListener(petListener);
                    petListenerRegistered = true;
                }
                PetState s = PetStore.load(a);
                PetRules.noteVisit(s, System.currentTimeMillis());
                PetStore.save(a, s);
                PetBus.dnd();
                PetNotifier.maybeNotify(a);
            } catch (Throwable ignored) {}
        }
    };
}
