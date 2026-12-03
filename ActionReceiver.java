package com.dayroutine.app;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ActionReceiver extends BroadcastReceiver {
    static final String DISMISS = "com.dayroutine.app.DISMISS";
    static final String SNOOZE = "com.dayroutine.app.SNOOZE_ACTION";

    @Override
    public void onReceive(Context c, Intent in) {
        String a = in.getAction();
        String id = in.getStringExtra("id"), date = in.getStringExtra("date"), name = in.getStringExtra("name");
        if (Wishes.SKIP.equals(a)) {
            Wishes.setStatus(c, id, date, "skipped");
            c.getSystemService(NotificationManager.class).cancel(Wishes.nid(id, date));
            Notifier.simple(c, Wishes.nid(id, date), "Wish cancelled", "It won't be sent to " + name + ". Undo it in the Calendar tab.");
            Scheduler.reschedule(c);
        } else if (Wishes.SENT.equals(a)) {
            boolean ok = getResultCode() == Activity.RESULT_OK;
            Wishes.setStatus(c, id, date, ok ? "sent" : "failed");
            if (ok) Notifier.wishSent(c, id, date, name, in.getStringExtra("msg"));
            else Notifier.wishFailed(c, id, date, name, in.getStringExtra("phone"), in.getStringExtra("msg"), "No network or SIM problem");
        } else if (SNOOZE.equals(a)) Notifier.snooze(c, in.getStringExtra("title"), in.getStringExtra("body"));
        else Notifier.dismiss(c);
    }
}
