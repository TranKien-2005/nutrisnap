package com.example.nutrisnap;

import android.app.Application;

/** Khởi tạo các thành phần dùng chung khi app mở. */
public class NutriSnapApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ServiceLocator.init(this);
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(com.example.nutrisnap.utils.AppSettings.nightMode(this));
        com.example.nutrisnap.reminder.ReminderScheduler.createChannel(this);
    }
}
