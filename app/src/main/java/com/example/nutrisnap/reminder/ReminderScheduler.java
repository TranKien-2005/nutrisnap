package com.example.nutrisnap.reminder;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.example.nutrisnap.R;
import com.example.nutrisnap.utils.AppSettings;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

/** Lịch nhắc cục bộ (U19): mỗi lần chạy xong tự đặt lần kế tiếp để giữ đúng giờ người dùng chọn. */
public final class ReminderScheduler {
    static final String CHANNEL = "reminders";
    static final String KEY_TYPE = "type";

    private ReminderScheduler() { }

    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    /** Phút từ bây giờ tới lần nhắc kế tiếp. Nhắc cân nặng lặp mỗi 7 ngày, các loại khác mỗi ngày. */
    public static long minutesUntilNext(LocalDateTime now, int minuteOfDay, boolean weekly) {
        LocalDateTime next = now.toLocalDate().atStartOfDay().plusMinutes(minuteOfDay);
        if (!next.isAfter(now)) next = next.plusDays(weekly ? 7 : 1);
        return Math.max(1, ChronoUnit.MINUTES.between(now, next));
    }

    public static void schedule(Context context, String type) {
        WorkManager manager = WorkManager.getInstance(context);
        if (!AppSettings.reminderOn(context, type)) { manager.cancelUniqueWork(name(type)); return; }
        long delay = minutesUntilNext(LocalDateTime.now(), AppSettings.reminderMinutes(context, type), AppSettings.WEIGHT.equals(type));
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(ReminderWorker.class)
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .setInputData(new Data.Builder().putString(KEY_TYPE, type).build()).build();
        manager.enqueueUniqueWork(name(type), ExistingWorkPolicy.REPLACE, request);
    }

    public static void cancelAll(Context context) {
        AppSettings.clearReminders(context);
        for (String type : new String[]{AppSettings.MEAL, AppSettings.WATER, AppSettings.WEIGHT}) schedule(context, type);
    }

    private static String name(String type) { return "reminder_" + type; }
}
