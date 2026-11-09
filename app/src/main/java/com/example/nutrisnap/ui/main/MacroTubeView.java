package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

/** Ống macro đứng: đầy dần từ dưới lên; vượt mục tiêu thì tràn khỏi miệng ống. Số chính xác nằm ở chữ bên cạnh. */
public class MacroTubeView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float headroom;
    private float target, shown;
    @Nullable private ValueAnimator animator;

    public MacroTubeView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        headroom = 8 * getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setValue(float fraction, @ColorInt int color) {
        fill.setColor(color);
        track.setColor(color);
        track.setAlpha(46);
        target = Math.max(0f, fraction);
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(shown, target).setDuration(800);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), r = w / 2;
        if (w > h) {
            rect.set(0, 0, w, h);
            c.drawRoundRect(rect, h / 2, h / 2, track);
            if (shown > 0) {
                rect.set(0, 0, Math.max(h, w * Math.min(shown, 1f)), h);
                c.drawRoundRect(rect, h / 2, h / 2, fill);
            }
            return;
        }
        rect.set(0, headroom, w, h);
        c.drawRoundRect(rect, r, r, track);
        if (shown <= 0f) return;
        float bodyTop = headroom + (h - headroom) * (1f - Math.min(shown, 1f));
        float top = shown > 1f ? headroom * (1f - Math.min(1f, (shown - 1f) * 4f)) : bodyTop;
        rect.set(0, Math.min(top, h - w), w, h);
        c.drawRoundRect(rect, r, r, fill);
    }
}
