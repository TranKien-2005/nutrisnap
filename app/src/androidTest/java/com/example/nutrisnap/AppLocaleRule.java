package com.example.nutrisnap;

import android.app.LocaleManager;
import android.content.Context;
import android.os.Build;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.rules.TestWatcher;
import org.junit.runner.Description;

/**
 * Kiểm tra app đang chạy đúng ngôn ngữ mà test so khớp. Các test quản trị so khớp nhãn tiếng Việt,
 * còn emulator mặc định en-US sẽ hiện bản tiếng Anh.
 *
 * Không đổi ngôn ngữ bên trong test: trên Android 13+ thay đổi đến bất đồng bộ và tạo lại Activity giữa chừng.
 * Đặt trước khi chạy (tiến trình test khởi động lại nên nhận ngay):
 *   adb shell cmd locale set-app-locales com.example.nutrisnap --locales vi
 * Trả lại theo hệ thống sau khi chạy:
 *   adb shell cmd locale set-app-locales com.example.nutrisnap --locales ""
 */
public class AppLocaleRule extends TestWatcher {
    private final String tag;

    public AppLocaleRule(String tag) { this.tag = tag; }

    /** Android 13+: đọc thẳng LocaleManager vì AppCompatDelegate trả rỗng khi tiến trình chưa có Activity AppCompat nào. */
    private static String current() {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        if (Build.VERSION.SDK_INT >= 33) return c.getSystemService(LocaleManager.class).getApplicationLocales().toLanguageTags();
        String[] now = new String[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> now[0] = AppCompatDelegate.getApplicationLocales().toLanguageTags());
        return now[0];
    }

    @Override protected void starting(Description description) {
        String now = current();
        if (!now.startsWith(tag)) throw new AssertionError("App đang dùng ngôn ngữ '" + now + "', test cần '" + tag
                + "'. Chạy: adb shell cmd locale set-app-locales com.example.nutrisnap --locales " + tag);
    }
}
