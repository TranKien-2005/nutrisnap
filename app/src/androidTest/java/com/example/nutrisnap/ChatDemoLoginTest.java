package com.example.nutrisnap;

import android.content.Intent;
import android.os.Bundle;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.ui.auth.LoginActivity;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.matcher.ViewMatchers.withId;

/** Đăng nhập thủ công có trợ giúp; chỉ chạy khi truyền tài khoản test, không chứa mật khẩu trong APK. */
@RunWith(AndroidJUnit4.class)
public class ChatDemoLoginTest {
    @Test public void loginWithExplicitDemoAccount() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        String email = args.getString("demoEmail");
        String password = args.getString("demoPassword");
        Assume.assumeTrue(email != null && password != null && email.endsWith("@nutrisnap.test"));
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        InstrumentationRegistry.getInstrumentation().startActivitySync(intent);
        onView(withId(R.id.etEmail)).perform(replaceText(email));
        onView(withId(R.id.etPassword)).perform(replaceText(password), closeSoftKeyboard());
        onView(withId(R.id.btnLogin)).perform(click());
        // Để backend thật hoàn thành đăng nhập trước khi kết thúc instrumentation.
        Thread.sleep(15000);
    }
}
