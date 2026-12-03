package com.dayroutine.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private WebView wv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF0F1115);
        getWindow().setNavigationBarColor(0xFF181B22);
        Notifier.channels(this);

        wv = new WebView(this);
        wv.setBackgroundColor(0xFF0F1115);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        wv.setWebViewClient(new WebViewClient());
        wv.setWebChromeClient(new WebChromeClient()); // enables confirm() dialogs
        wv.addJavascriptInterface(new Bridge(), "Android");
        setContentView(wv);
        wv.loadUrl("file:///android_asset/index.html");

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Scheduler.reschedule(this);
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
            } catch (JSONException ignored) { }
            return o.toString();
        }

        @JavascriptInterface public void requestNotifications() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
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

        @JavascriptInterface public String test(String type) {
            boolean alarm = "alarm".equals(type);
            Scheduler.scheduleOneOff(MainActivity.this, 998, Scheduler.ACT_TEST, System.currentTimeMillis() + 5000,
                    alarm ? "Test alarm" : "Test reminder", "If you see this, alerts work", alarm ? "alarm" : "notify");
            return alarm ? "Alarm in 5 s — lock your phone now" : "Reminder in 5 s";
        }
    }
}
