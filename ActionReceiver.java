package com.dayroutine.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ActionReceiver extends BroadcastReceiver {
    static final String DISMISS = "com.dayroutine.app.DISMISS";
    static final String SNOOZE = "com.dayroutine.app.SNOOZE_ACTION";

    @Override
    public void onReceive(Context c, Intent in) {
        if (SNOOZE.equals(in.getAction())) Notifier.snooze(c, in.getStringExtra("title"), in.getStringExtra("body"));
        else Notifier.dismiss(c);
    }
}
