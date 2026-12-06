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
        if (BuildConfig.DEBUG) {
            // Temporary marker so the tester can confirm which build is running.
            android.widget.Toast.makeText(this, "DEBUG: сборка " + BuildConfig.VERSION_CODE,
                    android.widget.Toast.LENGTH_LONG).show();
        }
        com.haligali.messenger.util.Notifier.init(this); // incoming message notifications
        ThemePrefs.apply(this); // apply persisted "Noir" dark theme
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
