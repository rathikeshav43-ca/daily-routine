package com.dayroutine.app;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.telephony.SmsManager;

import java.util.ArrayList;

/** Birthday / anniversary wishes: evening-before preview, automatic SMS, or 1-tap WhatsApp. */
final class Wishes {
    static final String SKIP = "com.dayroutine.app.WISH_SKIP";
    static final String SENT = "com.dayroutine.app.WISH_SENT";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private static String key(String id, String date) { return "wish:" + id + ":" + date; }

    /** "", sending, sent, failed, skipped, notified */
    static String status(Context c, String id, String date) { return Store.p(c).getString(key(id, date), ""); }

    static void setStatus(Context c, String id, String date, String s) {
        if (s == null || s.isEmpty()) Store.p(c).edit().remove(key(id, date)).apply();
        else Store.p(c).edit().putString(key(id, date), s).apply();
    }

    static int nid(String id, String date) { return 50000 + Math.abs((id + date).hashCode() % 40000); }

    /** wa.me needs the number with country code; 10-digit numbers are treated as Indian (+91). */
    static String waDigits(String phone) {
        String d = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.length() == 11 && d.startsWith("0")) d = "91" + d.substring(1);
        else if (d.length() == 10) d = "91" + d;
        return d;
    }

    static PendingIntent whatsApp(Context c, String phone, String msg, int code) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + waDigits(phone) + "?text=" + Uri.encode(msg)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, code, i, FLAGS);
    }

    static PendingIntent smsApp(Context c, String phone, String msg, int code) {
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + (phone == null ? "" : phone)))
                .putExtra("sms_body", msg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, code, i, FLAGS);
    }

    static void handle(Context c, Intent in) {
        String type = in.getStringExtra("type"), id = in.getStringExtra("id"), date = in.getStringExtra("date");
        String name = in.getStringExtra("name"), phone = in.getStringExtra("phone");
        String channel = in.getStringExtra("channel"), msg = in.getStringExtra("msg"), time = in.getStringExtra("time");
        if (id == null || date == null) return;
        String st = status(c, id, date);
        if ("skipped".equals(st)) return;
        if ("preview".equals(type)) { Notifier.wishPreview(c, id, date, name, phone, channel, msg, time); return; }
        if (!st.isEmpty() && !"failed".equals(st)) return; // already sent / sending / notified: never double-send
        if ("sms".equals(channel)) sendSms(c, id, date, name, phone, msg);
        else { setStatus(c, id, date, "notified"); Notifier.wishWhatsApp(c, id, date, name, phone, msg); }
    }

    static void sendSms(Context c, String id, String date, String name, String phone, String msg) {
        if (phone == null || phone.trim().isEmpty()) {
            setStatus(c, id, date, "failed"); Notifier.wishFailed(c, id, date, name, phone, msg, "No phone number saved"); return;
        }
        if (c.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            setStatus(c, id, date, "failed"); Notifier.wishFailed(c, id, date, name, phone, msg, "SMS permission is off"); return;
        }
        try {
            SmsManager sm = Build.VERSION.SDK_INT >= 31 ? c.getSystemService(SmsManager.class) : SmsManager.getDefault();
            ArrayList<String> parts = sm.divideMessage(msg);
            ArrayList<PendingIntent> sent = new ArrayList<>();
            Intent r = new Intent(c, ActionReceiver.class).setAction(SENT)
                    .putExtra("id", id).putExtra("date", date).putExtra("name", name).putExtra("phone", phone).putExtra("msg", msg);
            sent.add(PendingIntent.getBroadcast(c, nid(id, date), r, FLAGS));
            for (int i = 1; i < parts.size(); i++) sent.add(null);
            setStatus(c, id, date, "sending");
            sm.sendMultipartTextMessage(phone, null, parts, sent, null);
        } catch (Exception e) {
            setStatus(c, id, date, "failed");
            Notifier.wishFailed(c, id, date, name, phone, msg, e.getMessage() == null ? "SMS could not be sent" : e.getMessage());
        }
    }
}
