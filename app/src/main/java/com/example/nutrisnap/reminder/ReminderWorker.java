package com.example.nutrisnap.reminder;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.ui.SplashActivity;
import com.example.nutrisnap.utils.AppSettings;

/** Hiện thông báo nhắc rồi đặt lần kế tiếp. Nội dung cố định, không chứa dữ liệu sức khỏe. */
public class ReminderWorker extends Worker {

    public ReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        String type = getInputData().getString(ReminderScheduler.KEY_TYPE);
        if (type == null) return Result.failure();
        boolean allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        if (allowed && AppSettings.reminderOn(context, type) && ServiceLocator.session().isLoggedIn()) show(context, type);
        ReminderScheduler.schedule(context, type);
        return Result.success();
    }

    private void show(Context context, String type) {
        int text = AppSettings.MEAL.equals(type) ? R.string.reminder_meal_text
                : AppSettings.WATER.equals(type) ? R.string.reminder_water_text : R.string.reminder_weight_text;
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, SplashActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, ReminderScheduler.CHANNEL)
                .setSmallIcon(R.drawable.ic_notifications).setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(text)).setContentIntent(open).setAutoCancel(true);
        try {
            NotificationManagerCompat.from(context).notify(type.hashCode(), builder.build());
        } catch (SecurityException ignored) {
            // Người dùng vừa thu hồi quyền thông báo: bỏ qua lần nhắc này.
        }
    }
}
