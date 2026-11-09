package com.example.nutrisnap.ui.common;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Chuyển cảnh ngắn và tôn trọng cài đặt hoạt ảnh hệ thống. */
public final class UiMotion {
    private UiMotion() {}

    public static boolean isEnabled(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return Settings.Global.getFloat(context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }

    public static void enter(View view) {
        reset(view);
        if (!isEnabled(view.getContext())) return;
        view.setAlpha(0.82f);
        view.setTranslationY(6 * view.getResources().getDisplayMetrics().density);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public static void reset(View view) {
        view.animate().cancel();
        view.setAlpha(1f);
        view.setTranslationY(0f);
    }
}
