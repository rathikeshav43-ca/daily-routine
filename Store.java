package com.dayroutine.app;

import android.content.Context;
import android.content.SharedPreferences;

/** The routine lives on the phone only, in private app storage. */
final class Store {
    static SharedPreferences p(Context c) {
        return c.getSharedPreferences("routine", Context.MODE_PRIVATE);
    }
    static String state(Context c) { return p(c).getString("state", null); }
    static void saveState(Context c, String json) { p(c).edit().putString("state", json).commit(); }
}
