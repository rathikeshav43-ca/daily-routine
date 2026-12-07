package com.dayroutine.app;

import android.Manifest;
import android.app.NotificationManager;
import android.content.ContentValues;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import android.content.ContentUris;
import android.database.Cursor;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import android.webkit.WebView;
import androidx.fragment.app.FragmentActivity;

/** Lets the remaining web screens (Insights, Calendar, Plan, Settings, Rep Ledger) reach the phone. */
final class WebBridge {
    private final FragmentActivity a;
    private final WebView wv;

    WebBridge(FragmentActivity a, WebView wv) { this.a = a; this.wv = wv; }

        @JavascriptInterface public String getState() { return Store.state(a); }

        @JavascriptInterface public String saveState(String json) {
            Store.saveState(a, json);
            return Scheduler.reschedule(a);
        }

        @JavascriptInterface public boolean isDark() { return (a.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES; }

        @JavascriptInterface public void setBars(boolean dark) { /* the native shell colours the system bars */ }

        @JavascriptInterface public String getUpcoming() { return Store.p(a).getString("upcoming", "[]"); }

        @JavascriptInterface public String getStatus() {
            JSONObject o = new JSONObject();
            try {
                NotificationManager nm = a.getSystemService(NotificationManager.class);
                PowerManager pm = a.getSystemService(PowerManager.class);
                o.put("notifications", nm.areNotificationsEnabled());
                o.put("exact", Scheduler.canExact(a));
                o.put("fullscreen", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent());
                o.put("battery", pm.isIgnoringBatteryOptimizations(a.getPackageName()));
                o.put("sdk", Build.VERSION.SDK_INT);
                o.put("contacts", has(Manifest.permission.READ_CONTACTS));
                o.put("calendar", has(Manifest.permission.READ_CALENDAR));
                o.put("sms", has(Manifest.permission.SEND_SMS));
            } catch (JSONException ignored) { }
            return o.toString();
        }

        @JavascriptInterface public void requestNotifications() {
            a.runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        && (Store.p(a).getInt("notifAsked", 0) < 2 || a.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
                    Store.p(a).edit().putInt("notifAsked", Store.p(a).getInt("notifAsked", 0) + 1).apply();
                    a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                } else {
                    a.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
                }
            });
        }

        @JavascriptInterface public void openSetting(String which) {
            String pkg = a.getPackageName();
            Uri u = Uri.parse("package:" + pkg);
            Intent i = null;
            switch (which) {
                case "notifications":
                    i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg); break;
                case "exact":
                    if (Build.VERSION.SDK_INT >= 31) i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, u); break;
                case "fullscreen":
                    if (Build.VERSION.SDK_INT >= 34) i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, u); break;
                case "battery":
                    i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, u); break;
                default: break;
            }
            final Intent fi = i != null ? i : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u);
            a.runOnUiThread(() -> {
                try { a.startActivity(fi); }
                catch (Exception e) { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u)); }
            });
        }

        /** Ask for contacts / calendar / sms. After two refusals Android stops showing the prompt, so open app settings. */
        @JavascriptInterface public void requestPerm(String which) {
            final String perm = "contacts".equals(which) ? Manifest.permission.READ_CONTACTS
                    : "calendar".equals(which) ? Manifest.permission.READ_CALENDAR
                    : "sms".equals(which) ? Manifest.permission.SEND_SMS : null;
            if (perm == null) return;
            a.runOnUiThread(() -> {
                if (has(perm)) { wv.evaluateJavascript("window.onNativeResume&&onNativeResume()", null); return; }
                String k = "asked:" + perm;
                int n = Store.p(a).getInt(k, 0);
                if (n >= 1 && !a.shouldShowRequestPermissionRationale(perm)) {
                    a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
                    return;
                }
                Store.p(a).edit().putInt(k, n + 1).apply();
                a.requestPermissions(new String[]{perm}, 2);
            });
        }

        /** Every birthday / anniversary saved in the phone's contacts, with a phone number. */
        @JavascriptInterface public String importContactEvents() {
            JSONArray out = new JSONArray();
            if (!has(Manifest.permission.READ_CONTACTS)) return "[]";
            String[] proj = {ContactsContract.Data.CONTACT_ID, ContactsContract.Data.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Event.START_DATE, ContactsContract.CommonDataKinds.Event.TYPE};
            try (Cursor c = a.getContentResolver().query(ContactsContract.Data.CONTENT_URI, proj,
                    ContactsContract.Data.MIMETYPE + "=?", new String[]{ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE}, null)) {
                while (c != null && c.moveToNext()) {
                    String date = c.getString(2);
                    int type = c.getInt(3);
                    String t = type == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY ? "birthday"
                            : type == ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY ? "anniversary" : null;
                    if (date == null || t == null) continue;
                    long id = c.getLong(0);
                    out.put(new JSONObject().put("contactId", String.valueOf(id)).put("name", c.getString(1) == null ? "" : c.getString(1))
                            .put("date", date).put("type", t).put("phone", phoneFor(id)));
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        /** Opens the system contact picker (works even without Contacts permission). */
        @JavascriptInterface public void pickContact() {
            a.runOnUiThread(() -> {
                try { a.startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), 77); }
                catch (Exception ignored) { }
            });
        }

        /** Events already in the phone's calendars (Google, Outlook, ...) between two times, read-only. */
        @JavascriptInterface public String calendarEvents(double from, double to) {
            JSONArray out = new JSONArray();
            if (!has(Manifest.permission.READ_CALENDAR)) return "[]";
            Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(b, (long) from);
            ContentUris.appendId(b, (long) to);
            String[] proj = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_DISPLAY_NAME, CalendarContract.Instances.EVENT_LOCATION};
            try (Cursor c = a.getContentResolver().query(b.build(), proj, null, null, CalendarContract.Instances.BEGIN + " ASC")) {
                while (c != null && c.moveToNext() && out.length() < 500) {
                    out.put(new JSONObject().put("title", c.getString(0) == null ? "(No title)" : c.getString(0))
                            .put("begin", c.getLong(1)).put("end", c.getLong(2)).put("allDay", c.getInt(3) == 1)
                            .put("cal", c.getString(4) == null ? "" : c.getString(4)).put("loc", c.getString(5) == null ? "" : c.getString(5)));
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface public String takeLaunch() { return ""; }

        @JavascriptInterface public String getLog() { return Store.log(a).toString(); }

        /** Save (json) or clear ("") one block's log entry; re-plans check-ins. */
        @JavascriptInterface public void setLog(String date, String id, String json) {
            JSONObject e = null;
            if (json != null && !json.isEmpty()) { try { e = new JSONObject(json); } catch (JSONException ignored) { return; } }
            Store.setLog(a, date, id, e);
            a.getSystemService(NotificationManager.class).cancel(Notifier.checkId(date, id));
            Scheduler.reschedule(a);
        }

        /** Writes a CSV to Downloads (Excel-friendly) and offers to open/share it. */
        /** Any text file (CSV log, Rep Ledger backup) into Downloads, then offer to open/share it. */
        @JavascriptInterface public String saveText(String name, String content, String mime) {
            if (mime == null || mime.isEmpty()) mime = "text/plain";
            final String type = mime;
            try {
                if (Build.VERSION.SDK_INT < 29) {
                    Intent t = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, content);
                    a.runOnUiThread(() -> a.startActivity(Intent.createChooser(t, "Export log")));
                    return "Choose where to send the log";
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, type);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return "Export failed: couldn't create the file";
                try (OutputStream os = a.getContentResolver().openOutputStream(uri)) {
                    if (os == null) return "Export failed: couldn't write the file";
                    os.write(((type.equals("text/csv") ? "\uFEFF" : "") + content).getBytes(StandardCharsets.UTF_8));
                }
                Intent share = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                a.runOnUiThread(() -> { try { a.startActivity(Intent.createChooser(share, "Open or send " + name)); } catch (Exception ignored) { } });
                return "Saved to Downloads/" + name;
            } catch (Exception e) {
                return "Export failed: " + e.getMessage();
            }
        }

        @JavascriptInterface public String wishStatus(String id, String date) { return Wishes.status(a, id, date); }

        /** Cancel (true) or un-cancel (false) one occurrence's wish. */
        @JavascriptInterface public String setSkip(String id, String date, boolean skip) {
            Wishes.setStatus(a, id, date, skip ? "skipped" : "");
            return Scheduler.reschedule(a);
        }

        @JavascriptInterface public String test(String type) {
            boolean alarm = "alarm".equals(type);
            Scheduler.scheduleOneOff(a, 998, Scheduler.ACT_TEST, System.currentTimeMillis() + 5000,
                    alarm ? "Test alarm" : "Test reminder", "If you see this, alerts work", alarm ? "alarm" : "notify");
            return alarm ? "Alarm in 5 s — lock your phone now" : "Reminder in 5 s";
        }
    
    private String phoneFor(long contactId) {
        try (Cursor c = a.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{String.valueOf(contactId)},
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) { }
        return "";
    }

    private boolean has(String perm) { return a.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }


    /** Rep Ledger tells us a workout was logged: mark that day's tracked Gym/Health block done. */
    @JavascriptInterface public void workoutLogged(String date) {
        try { Track.INSTANCE.markWorkoutDone(java.time.LocalDate.parse(date)); } catch (Exception ignored) { }
    }

    @JavascriptInterface public String saveCsv(String name, String content) { return saveText(name, content, "text/csv"); }

    /** Phone-calendar events between two times; shared with the native Today screen. */
    static String calendarEventsJson(android.content.Context c, long from, long to) {
        JSONArray out = new JSONArray();
        if (c.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return "[]";
        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, from);
        ContentUris.appendId(b, to);
        String[] proj = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_DISPLAY_NAME, CalendarContract.Instances.EVENT_LOCATION};
        try (Cursor cur = c.getContentResolver().query(b.build(), proj, null, null, CalendarContract.Instances.BEGIN + " ASC")) {
            while (cur != null && cur.moveToNext() && out.length() < 500) {
                out.put(new JSONObject().put("title", cur.getString(0) == null ? "(No title)" : cur.getString(0))
                        .put("begin", cur.getLong(1)).put("end", cur.getLong(2)).put("allDay", cur.getInt(3) == 1)
                        .put("cal", cur.getString(4) == null ? "" : cur.getString(4)).put("loc", cur.getString(5) == null ? "" : cur.getString(5)));
            }
        } catch (Exception ignored) { }
        return out.toString();
    }
}
