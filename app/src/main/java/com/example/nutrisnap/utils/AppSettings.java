package com.example.nutrisnap.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/** Tùy chọn trên máy (U19, U21). Không chứa dữ liệu sức khỏe; ngôn ngữ do AppCompat tự lưu. */
public final class AppSettings {
    public static final String MEAL = "meal", WATER = "water", WEIGHT = "weight";
    private static final String FILE = "app_settings";

    private AppSettings() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Giọng lời bình sau bữa (Phần 2): friend | grandma | chef. Gửi kèm ảnh nhận diện, không phải dữ liệu sức khỏe. */
    public static final String[] VOICES = {"friend", "grandma", "chef"};

    public static String commentVoice(Context c) {
        String v = prefs(c).getString("comment_voice", VOICES[0]);
        for (String ok : VOICES) if (ok.equals(v)) return v;
        return VOICES[0];
    }

    public static void setCommentVoice(Context c, String voice) {
        prefs(c).edit().putString("comment_voice", voice).apply();
    }

    public static int nightMode(Context c) {
        return prefs(c).getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }

    public static void setNightMode(Context c, int mode) {
        prefs(c).edit().putInt("night_mode", mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    public static boolean reminderOn(Context c, String type) {
        return prefs(c).getBoolean("reminder_on_" + type, false);
    }

    public static void setReminderOn(Context c, String type, boolean on) {
        prefs(c).edit().putBoolean("reminder_on_" + type, on).apply();
    }

    public static int reminderMinutes(Context c, String type) {
        int fallback = MEAL.equals(type) ? 12 * 60 : WATER.equals(type) ? 15 * 60 : 7 * 60;
        return prefs(c).getInt("reminder_time_" + type, fallback);
    }

    public static void setReminderMinutes(Context c, String type, int minutes) {
        prefs(c).edit().putInt("reminder_time_" + type, minutes).apply();
    }

    public static void clearReminders(Context c) {
        SharedPreferences.Editor editor = prefs(c).edit();
        for (String type : new String[]{MEAL, WATER, WEIGHT}) editor.remove("reminder_on_" + type).remove("reminder_time_" + type);
        editor.apply();
    }
}
