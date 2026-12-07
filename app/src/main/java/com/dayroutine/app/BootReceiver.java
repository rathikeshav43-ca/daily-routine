package com.dayroutine.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        CalSync.syncBackground(c);
        Scheduler.reschedule(c);
    }
}
