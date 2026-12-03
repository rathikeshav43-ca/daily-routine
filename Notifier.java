package com.dayroutine.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;

final class Notifier {
    static final String CH_REM = "reminders", CH_ALM = "alarms_v1", CH_WISH = "wishes";
    static final int ALARM_ID = 7777;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel r = new NotificationChannel(CH_REM, "Reminders", NotificationManager.IMPORTANCE_HIGH);
        r.setDescription("Activity reminders");
        r.enableVibration(true);
        nm.createNotificationChannel(r);

        NotificationChannel a = new NotificationChannel(CH_ALM, "Alarms", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("Alarms that ring until dismissed");
        Uri snd = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (snd == null) snd = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        a.setSound(snd, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        a.enableVibration(true);
        a.setVibrationPattern(new long[]{0, 800, 500, 800});
        a.setBypassDnd(true);
        a.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(a);

        NotificationChannel w = new NotificationChannel(CH_WISH, "Birthday & anniversary wishes", NotificationManager.IMPORTANCE_HIGH);
        w.setDescription("Previews, sent confirmations and WhatsApp reminders");
        nm.createNotificationChannel(w);
    }

    private static Notification.Builder wb(Context c, String title, String text) {
        channels(c);
        return new Notification.Builder(c, CH_WISH).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(openApp(c));
    }

    static void simple(Context c, int id, String title, String text) {
        c.getSystemService(NotificationManager.class).notify(id, wb(c, title, text).build());
    }

    static void wishPreview(Context c, String id, String date, String name, String phone, String channel, String msg, String time) {
        boolean sms = "sms".equals(channel);
        String title = "Tomorrow " + time + " · " + (sms ? "SMS goes to " : "WhatsApp wish for ") + name;
        String text = (sms ? "" : "You'll get a 1-tap reminder to send it.\n") + "“" + msg + "”";
        PendingIntent skip = PendingIntent.getBroadcast(c, Wishes.nid(id, date) + 1,
                new Intent(c, ActionReceiver.class).setAction(Wishes.SKIP).putExtra("id", id).putExtra("date", date).putExtra("name", name), FLAGS);
        Notification n = wb(c, title, text)
                .addAction(new Notification.Action.Builder((Icon) null, "Don't send", skip).build())
                .addAction(new Notification.Action.Builder((Icon) null, "Edit", openApp(c)).build()).build();
        c.getSystemService(NotificationManager.class).notify(Wishes.nid(id, date), n);
    }

    static void wishWhatsApp(Context c, String id, String date, String name, String phone, String msg) {
        PendingIntent wa = Wishes.whatsApp(c, phone, msg, Wishes.nid(id, date) + 2);
        Notification n = wb(c, "🎂 Wish " + name + " on WhatsApp", "Tap to open the chat with your message ready:\n“" + msg + "”")
                .setContentIntent(wa)
                .addAction(new Notification.Action.Builder((Icon) null, "Send on WhatsApp", wa).build())
                .addAction(new Notification.Action.Builder((Icon) null, "Send as SMS", Wishes.smsApp(c, phone, msg, Wishes.nid(id, date) + 3)).build())
                .build();
        c.getSystemService(NotificationManager.class).notify(Wishes.nid(id, date), n);
    }

    static void wishSent(Context c, String id, String date, String name, String msg) {
        simple(c, Wishes.nid(id, date), "✓ Wish sent to " + name, "“" + msg + "”");
    }

    static void wishFailed(Context c, String id, String date, String name, String phone, String msg, String why) {
        PendingIntent wa = Wishes.whatsApp(c, phone, msg, Wishes.nid(id, date) + 2);
        Notification n = wb(c, "⚠ Wish to " + name + " didn't send", why + ". Tap to send it on WhatsApp instead.")
                .setContentIntent(wa)
                .addAction(new Notification.Action.Builder((Icon) null, "WhatsApp", wa).build())
                .addAction(new Notification.Action.Builder((Icon) null, "Open SMS", Wishes.smsApp(c, phone, msg, Wishes.nid(id, date) + 3)).build())
                .build();
        c.getSystemService(NotificationManager.class).notify(Wishes.nid(id, date), n);
    }

    static PendingIntent openApp(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 1, i, FLAGS);
    }

    static void reminder(Context c, String title, String body) {
        channels(c);
        Notification n = new Notification.Builder(c, CH_REM)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(body)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openApp(c))
                .build();
        c.getSystemService(NotificationManager.class).notify((int) (System.currentTimeMillis() % 100000), n);
    }

    static void alarm(Context c, String title, String body) {
        channels(c);
        Intent full = new Intent(c, AlarmActivity.class).putExtra("title", title).putExtra("body", body)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent fpi = PendingIntent.getActivity(c, 2, full, FLAGS);
        PendingIntent dis = PendingIntent.getBroadcast(c, 3,
                new Intent(c, ActionReceiver.class).setAction(ActionReceiver.DISMISS), FLAGS);
        PendingIntent snz = PendingIntent.getBroadcast(c, 4,
                new Intent(c, ActionReceiver.class).setAction(ActionReceiver.SNOOZE)
                        .putExtra("title", title).putExtra("body", body), FLAGS);
        Notification n = new Notification.Builder(c, CH_ALM)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(body)
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setFullScreenIntent(fpi, true)
                .setContentIntent(fpi)
                .addAction(new Notification.Action.Builder((Icon) null, "Snooze " + Scheduler.snoozeMinutes(c) + " min", snz).build())
                .addAction(new Notification.Action.Builder((Icon) null, "Dismiss", dis).build())
                .build();
        n.flags |= Notification.FLAG_INSISTENT; // keeps ringing until dismissed
        c.getSystemService(NotificationManager.class).notify(ALARM_ID, n);
    }

    static void dismiss(Context c) {
        c.getSystemService(NotificationManager.class).cancel(ALARM_ID);
    }

    static void snooze(Context c, String title, String body) {
        dismiss(c);
        Scheduler.scheduleOneOff(c, 999, Scheduler.ACT_SNOOZE, System.currentTimeMillis() + Scheduler.snoozeMinutes(c) * 60_000L,
                title == null ? "Snoozed alarm" : title, body == null ? "" : body, "alarm");
    }
}
