package com.dayroutine.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

/** The routine and the done-vs-planned log live on the phone only, in private app storage. */
final class Store {
    static SharedPreferences p(Context c) {
        return c.getSharedPreferences("routine", Context.MODE_PRIVATE);
    }
    static String state(Context c) { return p(c).getString("state", null); }
    static void saveState(Context c, String json) { p(c).edit().putString("state", json).commit(); }

    /** Log shape: { "2026-12-03": { "<activityId>": {status, mins, name, planned, ...} } } */
    static JSONObject log(Context c) {
        try { return new JSONObject(p(c).getString("log", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static synchronized void setLog(Context c, String date, String id, JSONObject entry) {
        JSONObject all = log(c);
        try {
            JSONObject d = all.optJSONObject(date);
            if (d == null) { d = new JSONObject(); all.put(date, d); }
            if (entry == null) d.remove(id); else d.put(id, entry);
            if (d.length() == 0) all.remove(date);
        } catch (JSONException ignored) { }
        p(c).edit().putString("log", all.toString()).commit();
    }
}
