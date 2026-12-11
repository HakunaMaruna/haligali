package com.haligali.messenger;

import android.app.Application;

import com.haligali.messenger.util.DiagLog;
import com.haligali.messenger.util.ThemePrefs;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        DiagLog.init(this); // on-device diagnostic log (Settings -> Diagnostics)
        com.haligali.messenger.util.Notifier.init(this); // incoming message notifications
        ThemePrefs.apply(this); // apply persisted "Noir" dark theme
        // Smack on Android registers its providers via smack-android's initializer.
        try { com.haligali.messenger.util.ResendWorker.enqueue(this); } catch (Throwable ignored) {}
    }
}
