package com.dayroutine.app;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Full-screen alarm shown over the lock screen. Sound comes from the (insistent) notification. */
public class AlarmActivity extends Activity {
    private String title, body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        title = getIntent().getStringExtra("title");
        body = getIntent().getStringExtra("body");

        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(0xFF0F1115);
        int pad = dp(28);
        l.setPadding(pad, pad, pad, pad);

        l.addView(tv(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), 64, 0xFFE8EAF0));
        l.addView(tv(title == null ? "Alarm" : title, 28, 0xFFE8EAF0));
        l.addView(tv(body == null ? "" : body, 16, 0xFF8B92A3));

        Button dismiss = btn("Dismiss", 0xFF7C9CFF, 0xFF0B1020);
        dismiss.setOnClickListener(v -> { Notifier.dismiss(this); finish(); });
        Button snooze = btn("Snooze " + Scheduler.snoozeMinutes(this) + " min", 0xFF20242D, 0xFFE8EAF0);
        snooze.setOnClickListener(v -> { Notifier.snooze(this, title, body); finish(); });
        l.addView(dismiss);
        l.addView(snooze);
        setContentView(l);
    }

    @Override
    public void onBackPressed() { /* must choose Dismiss or Snooze */ }

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView tv(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private Button btn(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTextColor(fg);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(16));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
        lp.topMargin = dp(16);
        b.setLayoutParams(lp);
        return b;
    }
}
