package com.gathin.tvhome;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

/** Knows for every part of the app whether a screensaver runs, also while the helper for the buttons is switched off. */
public class App extends Application {
    static boolean dreaming;

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(Intent.ACTION_DREAMING_STARTED);
        filter.addAction(Intent.ACTION_DREAMING_STOPPED);
        registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                dreaming = Intent.ACTION_DREAMING_STARTED.equals(intent.getAction());
            }
        }, filter);
    }
}
