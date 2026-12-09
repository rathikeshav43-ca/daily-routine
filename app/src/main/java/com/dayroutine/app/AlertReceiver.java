package com.dayroutine.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlertReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        String a = in.getAction();
        if (a == null) return;
        if (a.equals(ReviewReminder.ACT)) { ReviewReminder.fire(c); return; }
        if (a.startsWith(JournalReminders.ACT)) { JournalReminders.fire(c, in); return; }
        if (a.equals(Scheduler.ACT_REFRESH)) {
            CalSync.syncBackground(c); Scheduler.reschedule(c);
            // emergency vault: tell the owner about an early request even if they don't open the app
            final PendingResult pr = goAsync(); final Context app = c.getApplicationContext();
            new Thread(() -> { try { EmergencyCloud.backgroundCheck(app); } finally { pr.finish(); } }).start();
            return;
        }
        if (a.startsWith(Scheduler.ACT_CHECK)) { Notifier.check(c, in); return; }
        if (a.equals(Scheduler.ACT_REVIEW)) { Notifier.review(c); Scheduler.reschedule(c); return; }
        if (a.startsWith(Scheduler.ACT_WISH)) { Wishes.handle(c, in); Scheduler.reschedule(c); return; }
        String title = in.getStringExtra("title"), body = in.getStringExtra("body"), type = in.getStringExtra("type");
        if (title == null) title = "Routine";
        if (body == null) body = "";
        if ("alarm".equals(type)) Notifier.alarm(c, title, body);
        else Notifier.reminder(c, title, body);
        if (a.startsWith(Scheduler.ACT_ALERT)) Scheduler.reschedule(c);
    }
}
