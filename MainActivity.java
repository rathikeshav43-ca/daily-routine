package com.dayroutine.app;

import android.Manifest;
import android.app.Activity;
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

public class MainActivity extends Activity {
    private WebView wv;
    private boolean sysDark;
    private String pendingLaunch;

    private static String launchJson(Intent i) {
        if (i == null || i.getStringExtra("open") == null) return null;
        try {
            return new JSONObject().put("open", i.getStringExtra("open")).put("date", i.getStringExtra("date") == null ? "" : i.getStringExtra("date"))
                    .put("id", i.getStringExtra("id") == null ? "" : i.getStringExtra("id")).toString();
        } catch (JSONException e) { return null; }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        String j = launchJson(i);
        if (j != null && wv != null) wv.evaluateJavascript("window.onLaunch&&onLaunch(" + JSONObject.quote(j) + ")", null);
    }

    /** Colour the status/navigation bars to match the app's light or dark theme. */
    private void applyBars(boolean dark) {
        getWindow().setStatusBarColor(dark ? 0xFF0C0E13 : 0xFFF5F6FA);
        getWindow().setNavigationBarColor(dark ? 0xFF161922 : 0xFFFFFFFF);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (wv != null) wv.setBackgroundColor(dark ? 0xFF0C0E13 : 0xFFF5F6FA);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        pendingLaunch = launchJson(getIntent());
        sysDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Notifier.channels(this);

        wv = new WebView(this);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        wv.setWebViewClient(new WebViewClient());
        wv.setWebChromeClient(new WebChromeClient()); // enables confirm() dialogs
        wv.addJavascriptInterface(new Bridge(), "Android");
        setContentView(wv);
        applyBars(sysDark);
        wv.loadUrl("file:///android_asset/index.html");

        Scheduler.reschedule(this);
    }

    private static final int PICK_CONTACT = 77;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_CONTACT || res != RESULT_OK || data == null || data.getData() == null) return;
        String[] proj = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.CONTACT_ID};
        try (Cursor c = getContentResolver().query(data.getData(), proj, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                JSONObject o = new JSONObject();
                o.put("name", c.getString(0) == null ? "" : c.getString(0));
                o.put("phone", c.getString(1) == null ? "" : c.getString(1));
                o.put("contactId", String.valueOf(c.getLong(2)));
                wv.evaluateJavascript("window.onContactPicked&&onContactPicked(" + JSONObject.quote(o.toString()) + ")", null);
            }
        } catch (Exception ignored) { }
    }

    private String phoneFor(long contactId) {
        try (Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{String.valueOf(contactId)},
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) { }
        return "";
    }

    private boolean has(String perm) { return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (wv != null) wv.evaluateJavascript("window.onNativeResume&&onNativeResume()", null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (wv != null) wv.evaluateJavascript("window.onNativeResume&&onNativeResume()", null);
    }

    @Override
    public void onBackPressed() {
        wv.evaluateJavascript("window.handleBack?handleBack():false", v -> { if (!"true".equals(v)) finish(); });
    }

    /** Methods the HTML screen can call as window.Android.xxx() */
    final class Bridge {
        @JavascriptInterface public String getState() { return Store.state(MainActivity.this); }

        @JavascriptInterface public String saveState(String json) {
            Store.saveState(MainActivity.this, json);
            return Scheduler.reschedule(MainActivity.this);
        }

        @JavascriptInterface public boolean isDark() { return sysDark; }

        @JavascriptInterface public void setBars(boolean dark) { runOnUiThread(() -> applyBars(dark)); }

        @JavascriptInterface public String getUpcoming() { return Store.p(MainActivity.this).getString("upcoming", "[]"); }

        @JavascriptInterface public String getStatus() {
            JSONObject o = new JSONObject();
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                PowerManager pm = getSystemService(PowerManager.class);
                o.put("notifications", nm.areNotificationsEnabled());
                o.put("exact", Scheduler.canExact(MainActivity.this));
                o.put("fullscreen", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent());
                o.put("battery", pm.isIgnoringBatteryOptimizations(getPackageName()));
                o.put("sdk", Build.VERSION.SDK_INT);
                o.put("contacts", has(Manifest.permission.READ_CONTACTS));
                o.put("calendar", has(Manifest.permission.READ_CALENDAR));
                o.put("sms", has(Manifest.permission.SEND_SMS));
            } catch (JSONException ignored) { }
            return o.toString();
        }

        @JavascriptInterface public void requestNotifications() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        && (Store.p(MainActivity.this).getInt("notifAsked", 0) < 2 || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
                    Store.p(MainActivity.this).edit().putInt("notifAsked", Store.p(MainActivity.this).getInt("notifAsked", 0) + 1).apply();
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                } else {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
            });
        }

        @JavascriptInterface public void openSetting(String which) {
            String pkg = getPackageName();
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
            runOnUiThread(() -> {
                try { startActivity(fi); }
                catch (Exception e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u)); }
            });
        }

        /** Ask for contacts / calendar / sms. After two refusals Android stops showing the prompt, so open app settings. */
        @JavascriptInterface public void requestPerm(String which) {
            final String perm = "contacts".equals(which) ? Manifest.permission.READ_CONTACTS
                    : "calendar".equals(which) ? Manifest.permission.READ_CALENDAR
                    : "sms".equals(which) ? Manifest.permission.SEND_SMS : null;
            if (perm == null) return;
            runOnUiThread(() -> {
                if (has(perm)) { wv.evaluateJavascript("window.onNativeResume&&onNativeResume()", null); return; }
                String k = "asked:" + perm;
                int n = Store.p(MainActivity.this).getInt(k, 0);
                if (n >= 1 && !shouldShowRequestPermissionRationale(perm)) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                    return;
                }
                Store.p(MainActivity.this).edit().putInt(k, n + 1).apply();
                requestPermissions(new String[]{perm}, 2);
            });
        }

        /** Every birthday / anniversary saved in the phone's contacts, with a phone number. */
        @JavascriptInterface public String importContactEvents() {
            JSONArray out = new JSONArray();
            if (!has(Manifest.permission.READ_CONTACTS)) return "[]";
            String[] proj = {ContactsContract.Data.CONTACT_ID, ContactsContract.Data.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Event.START_DATE, ContactsContract.CommonDataKinds.Event.TYPE};
            try (Cursor c = getContentResolver().query(ContactsContract.Data.CONTENT_URI, proj,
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
            runOnUiThread(() -> {
                try { startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), PICK_CONTACT); }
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
            try (Cursor c = getContentResolver().query(b.build(), proj, null, null, CalendarContract.Instances.BEGIN + " ASC")) {
                while (c != null && c.moveToNext() && out.length() < 500) {
                    out.put(new JSONObject().put("title", c.getString(0) == null ? "(No title)" : c.getString(0))
                            .put("begin", c.getLong(1)).put("end", c.getLong(2)).put("allDay", c.getInt(3) == 1)
                            .put("cal", c.getString(4) == null ? "" : c.getString(4)).put("loc", c.getString(5) == null ? "" : c.getString(5)));
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface public String takeLaunch() { String j = pendingLaunch; pendingLaunch = null; return j == null ? "" : j; }

        @JavascriptInterface public String getLog() { return Store.log(MainActivity.this).toString(); }

        /** Save (json) or clear ("") one block's log entry; re-plans check-ins. */
        @JavascriptInterface public void setLog(String date, String id, String json) {
            JSONObject e = null;
            if (json != null && !json.isEmpty()) { try { e = new JSONObject(json); } catch (JSONException ignored) { return; } }
            Store.setLog(MainActivity.this, date, id, e);
            getSystemService(NotificationManager.class).cancel(Notifier.checkId(date, id));
            Scheduler.reschedule(MainActivity.this);
        }

        /** Writes a CSV to Downloads (Excel-friendly) and offers to open/share it. */
        @JavascriptInterface public String saveCsv(String name, String content) {
            try {
                if (Build.VERSION.SDK_INT < 29) {
                    Intent t = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, content);
                    runOnUiThread(() -> startActivity(Intent.createChooser(t, "Export log")));
                    return "Choose where to send the log";
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, "text/csv");
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return "Export failed: couldn't create the file";
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) return "Export failed: couldn't write the file";
                    os.write(("\uFEFF" + content).getBytes(StandardCharsets.UTF_8));
                }
                Intent share = new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> { try { startActivity(Intent.createChooser(share, "Open or send " + name)); } catch (Exception ignored) { } });
                return "Saved to Downloads/" + name;
            } catch (Exception e) {
                return "Export failed: " + e.getMessage();
            }
        }

        @JavascriptInterface public String wishStatus(String id, String date) { return Wishes.status(MainActivity.this, id, date); }

        /** Cancel (true) or un-cancel (false) one occurrence's wish. */
        @JavascriptInterface public String setSkip(String id, String date, boolean skip) {
            Wishes.setStatus(MainActivity.this, id, date, skip ? "skipped" : "");
            return Scheduler.reschedule(MainActivity.this);
        }

        @JavascriptInterface public String test(String type) {
            boolean alarm = "alarm".equals(type);
            Scheduler.scheduleOneOff(MainActivity.this, 998, Scheduler.ACT_TEST, System.currentTimeMillis() + 5000,
                    alarm ? "Test alarm" : "Test reminder", "If you see this, alerts work", alarm ? "alarm" : "notify");
            return alarm ? "Alarm in 5 s — lock your phone now" : "Reminder in 5 s";
        }
    }
}
