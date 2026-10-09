package com.example.nutrisnap.ui.common;

import android.app.Activity;
import android.content.Intent;

import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.ui.profile.ProfileSetupActivity;

/** Điều hướng sau khi đăng nhập: đã có hồ sơ -> trang chủ, chưa có -> thiết lập hồ sơ (U03). */
public final class Navigator {

    private Navigator() { }

    public static void afterLogin(Activity from, boolean profileCompleted) {
        Class<?> target = profileCompleted ? MainShellActivity.class : ProfileSetupActivity.class;
        Intent i = new Intent(from, target);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        from.startActivity(i);
        from.finish();
    }
}
