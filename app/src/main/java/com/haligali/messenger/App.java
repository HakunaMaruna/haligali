package com.haligali.messenger;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Smack on Android registers its providers via smack-android's initializer;
        // nothing else is required here for this demo.
    }
}
