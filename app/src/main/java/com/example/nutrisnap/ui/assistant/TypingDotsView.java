package com.example.nutrisnap.ui.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;

/** Ba chấm nhấp nhô khi AI đang trả lời. Chỉ chạy lúc đang hiện trên màn hình. */
public class TypingDotsView extends View {

    private static final int DOTS = 3;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private float phase;
    @Nullable private ValueAnimator animator;

    public TypingDotsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        radius = 3f * getResources().getDisplayMetrics().density;
        paint.setColor(ContextCompat.getColor(context, R.color.ns_on_surface_variant));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f).setDuration(1000);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        } else if (!visible && animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float step = (getWidth() - 2 * radius) / (DOTS - 1), mid = getHeight() / 2f;
        for (int i = 0; i < DOTS; i++) {
            double wave = Math.sin(2 * Math.PI * (phase - i * .18f));
            paint.setAlpha((int) (140 + 115 * Math.max(0, wave)));
            c.drawCircle(radius + i * step, mid - (float) (Math.max(0, wave) * radius), radius, paint);
        }
    }
}
