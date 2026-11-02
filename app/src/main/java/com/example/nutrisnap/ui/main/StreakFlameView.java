package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.example.nutrisnap.R;

/** Ô ngọn lửa của chuỗi: đang có chuỗi thì tỏa bóng cam và có đốm lửa bay lên; chưa có chuỗi thì xám, đứng yên. */
public class StreakFlameView extends View {

    private static final float[][] SPARKS = {{-.3f, 0f, 1.6f}, {.05f, .35f, 1.2f}, {.34f, .6f, 1.5f}, {-.12f, .8f, 1f}};

    private final Paint tile = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Drawable flame;
    private final float dp;
    private final int accent, litTile, dimTile, dimFlame;
    private boolean lit;
    private float phase;
    @Nullable private ValueAnimator sparks;

    public StreakFlameView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        accent = ContextCompat.getColor(context, R.color.accent);
        litTile = ContextCompat.getColor(context, R.color.hero_bg);
        dimTile = ContextCompat.getColor(context, R.color.ns_surface_highest);
        dimFlame = ContextCompat.getColor(context, R.color.ns_outline);
        Drawable icon = AppCompatResources.getDrawable(context, R.drawable.ic_fire_fill);
        flame = DrawableCompat.wrap(icon.mutate());
        spark.setColor(0xFFFFB347);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setLit(boolean on) {
        if (lit == on) return;
        lit = on;
        updateSparks(getVisibility() == VISIBLE && isShown());
        invalidate();
    }

    /** Ô lửa nảy lên một lần khi chuỗi tăng. */
    public void pop() {
        setScaleX(.7f);
        setScaleY(.7f);
        animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(new OvershootInterpolator(4f)).start();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        updateSparks(visible);
    }

    private void updateSparks(boolean visible) {
        boolean run = visible && lit && ValueAnimator.areAnimatorsEnabled();
        if (run && sparks == null) {
            sparks = ValueAnimator.ofFloat(0f, 1f).setDuration(1800);
            sparks.setRepeatCount(ValueAnimator.INFINITE);
            sparks.setInterpolator(new LinearInterpolator());
            sparks.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
            sparks.start();
        } else if (!run && sparks != null) {
            sparks.cancel();
            sparks = null;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float r = Math.min(w, h) / 2f;
        if (r > 0) glow.setShader(new RadialGradient(w / 2f, h / 2f, r, 0x80000000 | (accent & 0xFFFFFF), accent & 0xFFFFFF, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, half = Math.min(w, h) * .36f;
        if (lit) c.drawCircle(cx, cy, Math.min(w, h) / 2f, glow);
        tile.setColor(lit ? litTile : dimTile);
        rect.set(cx - half, cy - half, cx + half, cy + half);
        c.drawRoundRect(rect, 14 * dp, 14 * dp, tile);

        int size = (int) (half * 1.15f);
        DrawableCompat.setTint(flame, lit ? accent : dimFlame);
        flame.setBounds((int) cx - size / 2 - size % 2, (int) cy - size / 2, (int) cx + size / 2, (int) cy + size / 2);
        flame.draw(c);

        if (lit) {
            for (float[] s : SPARKS) {
                float t = (phase + s[1]) % 1f;
                spark.setAlpha((int) (235 * (1f - t)));
                c.drawCircle(cx + s[0] * half * (1f + t * .3f), cy - half * .3f - t * half * 1.05f, s[2] * dp * (1f - t * .4f), spark);
            }
        }
    }
}
