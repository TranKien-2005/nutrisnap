package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;

/**
 * 7 ngày gần nhất như một sợi xích: các ngày đạt liên tiếp nối bằng thanh cam, từ ngày đạt cuối sang hôm nay là
 * nét đứt nhạt. Hôm nay đạt thì thành chấm cam có dấu tích và nảy lên.
 */
public class StreakChainView extends View {

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint empty = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint check = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tick = new Path();
    private final float dp;
    private boolean[] days = new boolean[7];
    private float todayScale = 1f;

    public StreakChainView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        int accent = ContextCompat.getColor(context, R.color.studio_ink);
        bar.setColor(accent);
        bar.setStyle(Paint.Style.STROKE);
        bar.setStrokeWidth(4 * dp);
        dash.setColor(accent);
        dash.setAlpha(110);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(2 * dp);
        dash.setPathEffect(new DashPathEffect(new float[]{3 * dp, 3 * dp}, 0));
        dot.setColor(accent);
        empty.setColor(ContextCompat.getColor(context, R.color.studio_secondary_ink));
        empty.setAlpha(130);
        ring.setColor(accent);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2 * dp);
        check.setColor(0xFFFFFFFF);
        check.setStyle(Paint.Style.STROKE);
        check.setStrokeWidth(1.8f * dp);
        check.setStrokeCap(Paint.Cap.ROUND);
        check.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setDays(@NonNull boolean[] achieved) {
        days = achieved;
        invalidate();
    }

    /** Chấm hôm nay nảy lên một lần khi vừa đạt. */
    public void celebrateToday() {
        ValueAnimator pop = ValueAnimator.ofFloat(.2f, 1f).setDuration(450);
        pop.setInterpolator(new OvershootInterpolator(4f));
        pop.addUpdateListener(a -> {
            todayScale = (float) a.getAnimatedValue();
            invalidate();
        });
        pop.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int n = days.length;
        float step = (float) getWidth() / n, cy = getHeight() / 2f;
        for (int i = 0; i < n - 1; i++) {
            float x1 = step * i + step / 2, x2 = x1 + step;
            if (days[i] && days[i + 1]) {
                c.drawLine(x1, cy, x2, cy, bar);
            } else if (i == n - 2 && days[i]) {
                c.drawLine(x1 + 7 * dp, cy, x2 - 8 * dp, cy, dash);
            }
        }
        for (int i = 0; i < n; i++) {
            float x = step * i + step / 2;
            boolean today = i == n - 1;
            if (today && days[i]) {
                float r = 8 * dp * todayScale;
                c.drawCircle(x, cy, r, dot);
                tick.reset();
                tick.moveTo(x - r * .42f, cy + r * .02f);
                tick.lineTo(x - r * .1f, cy + r * .34f);
                tick.lineTo(x + r * .44f, cy - r * .3f);
                c.drawPath(tick, check);
            } else if (today) {
                c.drawCircle(x, cy, 6.5f * dp, ring);
                c.drawCircle(x, cy, 2.5f * dp, dot);
            } else if (days[i]) {
                c.drawCircle(x, cy, 5.5f * dp, dot);
            } else {
                c.drawCircle(x, cy, 3.5f * dp, empty);
            }
        }
    }
}
