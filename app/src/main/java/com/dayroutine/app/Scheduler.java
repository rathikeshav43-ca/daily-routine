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
import java.time.LocalDateTime;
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
    static final String ACT_WISH = "com.dayroutine.app.WISH";
    static final String ACT_CHECK = "com.dayroutine.app.CHECK";
    static final String ACT_REVIEW = "com.dayroutine.app.REVIEW";
    private static final int CBASE = 5000;
    private static final int WBASE = 3000;
    private static final int BASE = 1000, MAX = 300, DAYS = 7;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    static final class Alert { long at; String title, body, type; }
    static final class Job { long at; String type, id, date, name, phone, channel, msg, time; }
    static final class Check { long at; int planned; String date, id, name, cat, start, end; }

    private static int mins(String hhmm) {
        try { LocalTime t = LocalTime.parse(hhmm); return t.getHour() * 60 + t.getMinute(); } catch (Exception e) { return -1; }
    }
    static int durMins(String s, String e) {
        int a = mins(s), b = mins(e);
        return a < 0 || b < 0 ? 0 : ((b - a) % 1440 + 1440) % 1440;
    }

    /** Feature switches chosen at setup (More › Profile & features). Missing = on. */
    static boolean mod(JSONObject st, String k) {
        JSONObject s = st == null ? null : st.optJSONObject("settings");
        JSONObject m = s == null ? null : s.optJSONObject("modules");
        return m == null || m.optBoolean(k, true);
    }

    private static JSONObject stateObj(Context c) {
        try { String raw = Store.state(c); return raw == null ? null : new JSONObject(raw); } catch (JSONException e) { return null; }
    }

    /** One "how did it go?" check-in at the end of every tracked block not yet logged. */
    static List<Check> computeChecks(Context c) {
        List<Check> out = new ArrayList<>();
        JSONObject st = stateObj(c);
        if (st == null) return out;
        JSONObject cfg = st.optJSONObject("settings");
        if (cfg != null && cfg.optBoolean("paused", false)) return out;
        if (!mod(st, "routine")) return out;
        JSONObject log = Store.log(c);
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(z);
        long now = System.currentTimeMillis();
        for (int i = -1; i <= DAYS; i++) {
            LocalDate d = today.plusDays(i);
            JSONArray arr = itemsFor(st, d);
            JSONObject dl = log.optJSONObject(d.toString());
            for (int j = 0; j < arr.length(); j++) {
                JSONObject x = arr.optJSONObject(j);
                if (x == null || !x.optBoolean("track", false)) continue;
                String id = x.optString("id", "");
                if (dl != null && dl.has(id)) continue;
                String s = x.optString("start", ""), e = x.optString("end", "");
                int dm = durMins(s, e);
                if (dm == 0 || mins(s) < 0) continue;
                long at = d.atTime(LocalTime.parse(s)).plusMinutes(dm).atZone(z).toInstant().toEpochMilli();
                if (at <= now + 1000) continue;
                Check k = new Check();
                k.at = at; k.planned = dm; k.date = d.toString(); k.id = id; k.start = s; k.end = e;
                k.name = x.optString("name", "Activity"); k.cat = x.optString("cat", "");
                out.add(k);
            }
        }
        out.sort((a, b) -> Long.compare(a.at, b.at));
        return out;
    }

    /** Tracked blocks today that have ended but were never logged (for the nightly review). */
    static int unloggedToday(Context c) {
        JSONObject st = stateObj(c);
        if (st == null) return 0;
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(z);
        long now = System.currentTimeMillis();
        JSONObject dl = Store.log(c).optJSONObject(today.toString());
        JSONArray arr = itemsFor(st, today);
        int n = 0;
        for (int j = 0; j < arr.length(); j++) {
            JSONObject x = arr.optJSONObject(j);
            if (x == null || !x.optBoolean("track", false)) continue;
            if (dl != null && dl.has(x.optString("id", ""))) continue;
            String s = x.optString("start", "");
            int dm = durMins(s, x.optString("end", ""));
            if (dm == 0 || mins(s) < 0) continue;
            long end = today.atTime(LocalTime.parse(s)).plusMinutes(dm).atZone(z).toInstant().toEpochMilli();
            if (end <= now) n++;
        }
        return n;
    }

    // ---------- personal events (birthdays, anniversaries, meetings, reminders) ----------
    static boolean occurs(JSONObject e, LocalDate d) {
        LocalDate base;
        try { base = LocalDate.parse(e.optString("date", "")); } catch (Exception x) { return false; }
        String until = e.optString("until", "");
        if (!until.isEmpty() && !"null".equals(until)) {
            try { if (d.isAfter(LocalDate.parse(until))) return false; } catch (Exception ignored) { }
        }
        switch (e.optString("repeat", "none")) {
            case "yearly":
                if (!e.optBoolean("noYear", false) && d.getYear() < base.getYear()) return false;
                return base.withYear(d.getYear()).equals(d);   // 29 Feb falls back to 28 Feb
            case "monthly":
                return !d.isBefore(base) && d.getDayOfMonth() == Math.min(base.getDayOfMonth(), d.lengthOfMonth());
            case "weekly":
                return !d.isBefore(base) && d.getDayOfWeek() == base.getDayOfWeek();
            default:
                return d.equals(base);
        }
    }

    private static LocalTime timeOf(JSONObject e) {
        try { String t = e.optString("time", ""); return t.isEmpty() || "null".equals(t) ? null : LocalTime.parse(t); }
        catch (Exception x) { return null; }
    }

    private static String emoji(String type) {
        switch (type) {
            case "birthday": return "🎂";
            case "anniversary": return "💍";
            case "meeting": return "💼";
            case "reminder": return "🔔";
            default: return "📌";
        }
    }

    private static String suffix(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 13) return "th";
        switch (n % 10) { case 1: return "st"; case 2: return "nd"; case 3: return "rd"; default: return "th"; }
    }

    /** Fills {name}, {age}, {nth} for the occurrence on date d. */
    static String render(String tpl, JSONObject e, LocalDate d) {
        JSONObject ct = e.optJSONObject("contact");
        String name = ct == null ? "" : ct.optString("name", "").trim();
        String first = name.isEmpty() ? "" : name.split("\\s+")[0];
        String age = "", nth = "";
        if (!e.optBoolean("noYear", false)) {
            try {
                int a = d.getYear() - LocalDate.parse(e.optString("date", "")).getYear();
                if (a > 0) { age = String.valueOf(a); nth = a + suffix(a); }
            } catch (Exception ignored) { }
        }
        return tpl.replace("{name}", first).replace("{age}", age).replace("{nth}", nth).replace("  ", " ").trim();
    }

    static List<Job> computeWishes(Context c) {
        List<Job> out = new ArrayList<>();
        String raw = Store.state(c);
        if (raw == null) return out;
        JSONArray evs;
        try { JSONObject so = new JSONObject(raw); if (!mod(so, "calendar")) return out; evs = so.optJSONArray("events"); } catch (JSONException e) { return out; }
        if (evs == null) return out;
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(z);
        long now = System.currentTimeMillis();
        for (int j = 0; j < evs.length(); j++) {
            JSONObject e = evs.optJSONObject(j);
            if (e == null) continue;
            JSONObject w = e.optJSONObject("wish"), ct = e.optJSONObject("contact");
            if (w == null || !w.optBoolean("on", false) || ct == null) continue;
            String phone = ct.optString("phone", "").trim(), tpl = w.optString("message", "").trim();
            if (phone.isEmpty() || tpl.isEmpty()) continue;
            LocalTime wt;
            try { wt = LocalTime.parse(w.optString("time", "00:05")); } catch (Exception x) { wt = LocalTime.of(0, 5); }
            String id = e.optString("id", ""), channel = w.optString("channel", "sms");
            long created = e.optLong("created", 0);
            for (int i = 0; i <= DAYS; i++) {
                LocalDate d = today.plusDays(i);
                if (!occurs(e, d)) continue;
                String dk = d.toString(), st = Wishes.status(c, id, dk);
                if (!st.isEmpty() && !"failed".equals(st)) continue;
                long send = d.atTime(wt).atZone(z).toInstant().toEpochMilli();
                long prev = d.minusDays(1).atTime(20, 0).atZone(z).toInstant().toEpochMilli();
                String msg = render(tpl, e, d);
                if (send <= now) {
                    // Catch-up: phone was off / app updated at send time. Send today's wish now,
                    // but only for wishes that existed before their send time and never for failed ones.
                    if (st.isEmpty() && created > 0 && created < send && now - send < 18 * 3600_000L) send = now + 15_000;
                    else continue;
                }
                if (prev > now + 1000 && prev < send) out.add(job(prev, "preview", id, dk, ct, channel, msg, w.optString("time", "00:05")));
                out.add(job(send, "wish", id, dk, ct, channel, msg, w.optString("time", "00:05")));
            }
        }
        out.sort((a, b) -> Long.compare(a.at, b.at));
        return out;
    }

    private static Job job(long at, String type, String id, String dk, JSONObject ct, String channel, String msg, String time) {
        Job jb = new Job();
        jb.at = at; jb.type = type; jb.id = id; jb.date = dk; jb.channel = channel; jb.msg = msg; jb.time = time;
        jb.name = ct.optString("name", "").trim(); jb.phone = ct.optString("phone", "").trim();
        if (jb.name.isEmpty()) jb.name = jb.phone;
        return jb;
    }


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
        for (int i = 0; i <= DAYS && mod(st, "routine"); i++) {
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
        JSONArray evs = mod(st, "calendar") ? st.optJSONArray("events") : null;
        if (evs != null) {
            for (int j = 0; j < evs.length(); j++) {
                JSONObject e = evs.optJSONObject(j);
                if (e == null) continue;
                String rem = e.optString("remind", "none");
                if ("none".equals(rem)) continue;
                LocalTime t = timeOf(e);
                for (int i = 0; i <= DAYS + 8; i++) {
                    LocalDate d = today.plusDays(i);
                    if (!occurs(e, d)) continue;
                    LocalDateTime when = d.atTime(t == null ? LocalTime.of(9, 0) : t);
                    switch (rem) {
                        case "1h": when = when.minusHours(1); break;
                        case "1d": when = when.minusDays(1); break;
                        case "1w": when = when.minusWeeks(1); break;
                        default: break; // "at"
                    }
                    long at = when.atZone(z).toInstant().toEpochMilli();
                    if (at <= now + 1000 || at > now + (DAYS + 1) * 86_400_000L) continue;
                    String title = emoji(e.optString("type", "event")) + " " + e.optString("title", "Event");
                    String body = (t == null ? "All day" : t.toString()) + " · "
                            + d.format(DateTimeFormatter.ofPattern("EEE d MMM"));
                    Alert ex = byTime.get(at);
                    if (ex == null) {
                        Alert a = new Alert();
                        a.at = at; a.title = title; a.body = body; a.type = "notify";
                        byTime.put(at, a);
                    } else ex.title = ex.title + " · " + title;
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
        int wprev = p.getInt("wcount", 0);
        for (int i = 0; i < wprev; i++) {
            PendingIntent pi = PendingIntent.getBroadcast(c, WBASE + i, new Intent(c, AlertReceiver.class).setAction(ACT_WISH + "." + i),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pi != null) { am.cancel(pi); pi.cancel(); }
        }
        List<Job> jobs = computeWishes(c);
        int wn = Math.min(jobs.size(), 200);
        for (int i = 0; i < wn; i++) {
            Job jb = jobs.get(i);
            Intent in = new Intent(c, AlertReceiver.class).setAction(ACT_WISH + "." + i)
                    .putExtra("type", jb.type).putExtra("id", jb.id).putExtra("date", jb.date).putExtra("name", jb.name)
                    .putExtra("phone", jb.phone).putExtra("channel", jb.channel).putExtra("msg", jb.msg).putExtra("time", jb.time);
            setAlarm(c, am, jb.at, "notify", PendingIntent.getBroadcast(c, WBASE + i, in, FLAGS));
            if ("wish".equals(jb.type)) {
                try {
                    up.put(new JSONObject().put("at", jb.at).put("title", "Wish → " + jb.name + ("sms".equals(jb.channel) ? " (SMS)" : " (WhatsApp)"))
                            .put("type", "wish").put("body", jb.msg));
                } catch (JSONException ignored) { }
            }
        }
        // keep the "Coming up" list in time order
        List<JSONObject> ul = new ArrayList<>();
        for (int i = 0; i < up.length(); i++) ul.add(up.optJSONObject(i));
        ul.sort((a, b) -> Long.compare(a.optLong("at"), b.optLong("at")));
        up = new JSONArray();
        for (JSONObject o : ul) up.put(o);
        // end-of-block check-ins
        int cprev = p.getInt("ccount", 0);
        for (int i = 0; i < cprev; i++) {
            PendingIntent pi = PendingIntent.getBroadcast(c, CBASE + i, new Intent(c, AlertReceiver.class).setAction(ACT_CHECK + "." + i),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pi != null) { am.cancel(pi); pi.cancel(); }
        }
        List<Check> checks = computeChecks(c);
        int cn = Math.min(checks.size(), 150);
        for (int i = 0; i < cn; i++) {
            Check k = checks.get(i);
            Intent in = new Intent(c, AlertReceiver.class).setAction(ACT_CHECK + "." + i)
                    .putExtra("date", k.date).putExtra("id", k.id).putExtra("name", k.name).putExtra("cat", k.cat)
                    .putExtra("start", k.start).putExtra("end", k.end).putExtra("planned", k.planned);
            setAlarm(c, am, k.at, "notify", PendingIntent.getBroadcast(c, CBASE + i, in, FLAGS));
        }
        // nightly "review today / plan tomorrow"
        PendingIntent rv = PendingIntent.getBroadcast(c, 899, new Intent(c, AlertReceiver.class).setAction(ACT_REVIEW), FLAGS);
        am.cancel(rv);
        JSONObject stc = stateObj(c);
        JSONObject cfg2 = stc == null ? null : stc.optJSONObject("settings");
        String rt = cfg2 == null ? "22:30" : cfg2.optString("reviewAt", "22:30");
        if (mins(rt) >= 0 && mod(stc, "routine") && (cfg2 == null || !cfg2.optBoolean("paused", false))) {
            LocalTime t = LocalTime.parse(rt);
            LocalDateTime when = LocalDate.now().atTime(t);
            if (when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() <= System.currentTimeMillis() + 1000) when = when.plusDays(1);
            setAlarm(c, am, when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), "notify", rv);
        }
        p.edit().putInt("count", list.size()).putInt("wcount", wn).putInt("ccount", cn).putString("upcoming", up.toString()).apply();

        JournalReminders.schedule(c);
        ReviewReminder.schedule(c);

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
