package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;

import com.example.nutrisnap.ui.common.UiMotion;

/** Nhịp lặp cho hoạt ảnh nền của hình vẽ: chỉ chạy khi hình đang hiện và hệ thống không tắt hoạt ảnh. */
final class IdleLoop {

    private static final float TAU = (float) (2 * Math.PI);

    private final View view;
    private final long durationMs;
    private float value;
    @Nullable private ValueAnimator animator;

    IdleLoop(View view, long durationMs) {
        this.view = view;
        this.durationMs = durationMs;
    }

    static boolean animatorsEnabled(Context context) {
        return UiMotion.isEnabled(context);
    }

    void update(boolean visible) {
        boolean run = visible && animatorsEnabled(view.getContext());
        if (run && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f).setDuration(durationMs);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                value = (float) a.getAnimatedValue();
                view.invalidate();
            });
            animator.start();
        } else if (!run && animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    /** Vị trí trong vòng lặp, từ 0 đến 1. */
    float value() {
        return value;
    }

    /** Vị trí trong vòng lặp tính bằng radian: dùng số nhân nguyên để hết vòng không bị giật. */
    float angle() {
        return value * TAU;
    }
}
