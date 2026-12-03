package com.dayroutine.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.TreeMap;

/** Turns the saved routine into real Android alarms for the next 7 days. */
final class Scheduler {
    static final String ACT_ALERT = "com.dayroutine.app.ALERT";
    static final String ACT_REFRESH = "com.dayroutine.app.REFRESH";
    static final String ACT_SNOOZE = "com.dayroutine.app.SNOOZE";
    static final String ACT_TEST = "com.dayroutine.app.TEST";
    private static final int BASE = 1000, MAX = 300, DAYS = 7;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    static final class Alert { long at; String title, body, type; }

    /** Same rule as the UI: a date-specific override wins, else the schedule mapped to that weekday. */
    static JSONArray itemsFor(JSONObject st, LocalDate d) {
        JSONObject ov = st.optJSONObject("overrides");
        if (ov != null) {
            JSONObject o = ov.optJSONObject(d.toString());
            if (o != null && o.optJSONArray("items") != null) return o.optJSONArray("items");
        }
        JSONObject sch = st.optJSONObject("schedules");
        if (sch == null) return new JSONArray();
        JSONObject wm = st.optJSONObject("weekMap");
        String sid = wm == null ? null : wm.optString(String.valueOf(d.getDayOfWeek().getValue() % 7), null);
        JSONObject s = sid == null ? null : sch.optJSONObject(sid);
        if (s == null) {
            Iterator<String> it = sch.keys();
            if (it.hasNext()) s = sch.optJSONObject(it.next());
        }
        JSONArray arr = s == null ? null : s.optJSONArray("items");
        return arr == null ? new JSONArray() : arr;
    }

    static List<Alert> compute(Context c) {
        List<Alert> out = new ArrayList<>();
        String raw = Store.state(c);
        if (raw == null) return out;
        JSONObject st;
        try { st = new JSONObject(raw); } catch (JSONException e) { return out; }
        JSONObject cfg = st.optJSONObject("settings");
        if (cfg != null && cfg.optBoolean("paused", false)) return out; // "Pause all alerts" switch
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(z);
        long now = System.currentTimeMillis();
        TreeMap<Long, Alert> byTime = new TreeMap<>();
        for (int i = 0; i <= DAYS; i++) {
            LocalDate d = today.plusDays(i);
            JSONArray arr = itemsFor(st, d);
            for (int j = 0; j < arr.length(); j++) {
                JSONObject x = arr.optJSONObject(j);
                if (x == null) continue;
                String type = x.optString("alert", "off");
                if (!"notify".equals(type) && !"alarm".equals(type)) continue;
                String start = x.optString("start", ""), end = x.optString("end", "");
                LocalTime t;
                try { t = LocalTime.parse(start); } catch (Exception e) { continue; }
                int lead = x.optInt("lead", 0);
                long at = d.atTime(t).minusMinutes(lead).atZone(z).toInstant().toEpochMilli();
                if (at <= now + 1000) continue;
                String name = x.optString("name", "Activity");
                String body = start + "–" + end + (lead > 0 ? " · starts in " + lead + " min" : "");
                Alert ex = byTime.get(at);
                if (ex == null) {
                    Alert a = new Alert();
                    a.at = at; a.title = name; a.body = body; a.type = type;
                    byTime.put(at, a);
                } else { // two alerts in the same minute: merge so neither is lost
                    ex.title = ex.title + " · " + name;
                    if ("alarm".equals(type)) ex.type = "alarm";
                }
            }
        }
        for (Alert a : byTime.values()) { if (out.size() >= MAX) break; out.add(a); }
        return out;
    }

    private static Intent alertIntent(Context c, int i) {
        return new Intent(c, AlertReceiver.class).setAction(ACT_ALERT + "." + i);
    }

    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am.canScheduleExactAlarms();
    }

    static void setAlarm(Context c, AlarmManager am, long at, String type, PendingIntent pi) {
        try {
            if (canExact(c)) {
                if ("alarm".equals(type)) {
                    PendingIntent show = PendingIntent.getActivity(c, 901, new Intent(c, MainActivity.class), FLAGS);
                    am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), pi);
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /** Cancel everything we set before, then set alarms for the next 7 days. */
    static synchronized String reschedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        SharedPreferences p = Store.p(c);
        int prev = p.getInt("count", 0);
        for (int i = 0; i < prev; i++) {
            PendingIntent pi = PendingIntent.getBroadcast(c, BASE + i, alertIntent(c, i),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pi != null) { am.cancel(pi); pi.cancel(); }
        }
        List<Alert> list = compute(c);
        JSONArray up = new JSONArray();
        for (int i = 0; i < list.size(); i++) {
            Alert a = list.get(i);
            Intent in = alertIntent(c, i).putExtra("title", a.title).putExtra("body", a.body).putExtra("type", a.type);
            PendingIntent pi = PendingIntent.getBroadcast(c, BASE + i, in, FLAGS);
            setAlarm(c, am, a.at, a.type, pi);
            try {
                up.put(new JSONObject().put("at", a.at).put("title", a.title).put("type", a.type).put("body", a.body));
            } catch (JSONException ignored) { }
        }
        p.edit().putInt("count", list.size()).putString("upcoming", up.toString()).apply();

        // Safety net: re-plan shortly after every midnight so the 7-day window keeps rolling.
        Intent r = new Intent(c, AlertReceiver.class).setAction(ACT_REFRESH);
        PendingIntent rpi = PendingIntent.getBroadcast(c, 900, r, FLAGS);
        long next = LocalDate.now().plusDays(1).atTime(0, 2).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, rpi);

        if (list.isEmpty()) return "Saved · no alerts scheduled";
        return "Saved · " + list.size() + " alerts this week · next " + fmt(list.get(0).at);
    }

    static void scheduleOneOff(Context c, int code, String action, long at, String title, String body, String type) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent in = new Intent(c, AlertReceiver.class).setAction(action)
                .putExtra("title", title).putExtra("body", body).putExtra("type", type);
        PendingIntent pi = PendingIntent.getBroadcast(c, code, in, FLAGS);
        setAlarm(c, am, at, type, pi);
    }

    /** Snooze length chosen in the app's settings (default 5 min). */
    static int snoozeMinutes(Context c) {
        try {
            JSONObject cfg = new JSONObject(Store.state(c)).optJSONObject("settings");
            int m = cfg == null ? 5 : cfg.optInt("snooze", 5);
            return m > 0 && m <= 60 ? m : 5;
        } catch (Exception e) { return 5; }
    }

    static String fmt(long at) {
        return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE HH:mm"));
    }
}
