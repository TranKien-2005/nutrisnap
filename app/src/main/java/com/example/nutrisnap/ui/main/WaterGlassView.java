package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;

/** Ly nước đầy dần theo lượng đã uống. Vượt mục tiêu vẫn là màu nước, thêm giọt và ánh lấp lánh, không báo lỗi. */
public class WaterGlassView extends View {

    private static final int DEFAULT_GOAL_ML = 2000;     // chưa đặt mục tiêu: vẫn vẽ được mức nước
    private static final float[][] SPARKLES = {{.06f, .12f, 4f}, {.96f, .06f, 5f}, {.02f, .42f, 3f}, {1f, .34f, 3f}};

    private final Paint water = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubble = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glass = new Path();
    private final Path surface = new Path();
    private final float dp;
    private float target, shown, from, time = 1f;
    @Nullable private ValueAnimator animator;
    private final IdleLoop idle = new IdleLoop(this, 3200);

    public WaterGlassView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        int color = ContextCompat.getColor(context, R.color.water);
        water.setColor(color);
        tint.setColor(color);
        tint.setAlpha(28);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(2 * dp);
        outline.setStrokeJoin(Paint.Join.ROUND);
        outline.setColor(color);
        outline.setAlpha(150);
        bubble.setColor(0x66FFFFFF);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setWater(int ml, @Nullable Integer goalMl) {
        int goal = goalMl != null && goalMl > 0 ? goalMl : DEFAULT_GOAL_ML;
        float next = Math.max(0f, ml / (float) goal);
        if (next == target && animator != null) return;
        target = next;
        if (animator != null) animator.cancel();
        from = shown;
        animator = ValueAnimator.ofFloat(0f, 1f).setDuration(900);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            time = (float) a.getAnimatedValue();
            shown = from + (target - from) * time;
            invalidate();
        });
        animator.start();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        idle.update(visible);
    }

    @Override
    protected void onDetachedFromWindow() {
        idle.update(false);
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), pad = 7 * dp;
        float top = pad, bottom = h - dp * 2, left = pad, right = w - pad, taper = (right - left) * .1f;
        boolean over = shown > 1f;
        float spin = idle.angle();
        c.save();
        c.rotate((float) Math.sin(spin) * 1.6f, w / 2, bottom);    // ly nghiêng nhẹ, nước sóng sánh theo
        glass.reset();
        glass.moveTo(left, top);
        glass.lineTo(right, top);
        glass.lineTo(right - taper, bottom);
        glass.lineTo(left + taper, bottom);
        glass.close();
        c.drawPath(glass, tint);

        c.save();
        c.clipPath(glass);
        float level = bottom - (bottom - top) * Math.min(shown, 1f) * (over ? 1f : .92f);
        if (shown > 0f) {
            float amp = (1f + (1f - time) * 5f) * dp;
            surface.reset();
            surface.moveTo(left, level);
            for (float x = left; x <= right; x += 2 * dp) {
                surface.lineTo(x, level + (float) Math.sin(x / (9 * dp) + time * 9f + spin) * amp);
            }
            surface.lineTo(right, bottom);
            surface.lineTo(left, bottom);
            surface.close();
            c.drawPath(surface, water);
            if (bottom - level > 22 * dp) {     // bọt khí nổi dần lên mặt nước
                float rise = idle.value();
                c.drawCircle(left + (right - left) * .3f, bottom - (bottom - level) * rise, 2 * dp, bubble);
                c.drawCircle(left + (right - left) * .62f, bottom - (bottom - level) * ((rise + .5f) % 1f), 1.5f * dp, bubble);
            }
        }
        c.restore();
        c.drawPath(glass, outline);
        c.restore();

        if (over) {
            for (float[] s : SPARKLES) star(c, s[0] * w, s[1] * h, s[2] * dp);
        }
    }

    private void star(Canvas c, float x, float y, float r) {
        surface.reset();
        surface.moveTo(x, y - r);
        surface.quadTo(x, y, x + r, y);
        surface.quadTo(x, y, x, y + r);
        surface.quadTo(x, y, x - r, y);
        surface.quadTo(x, y, x, y - r);
        c.drawPath(surface, water);
    }
}
