package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;

/**
 * Bé lửa của chuỗi ngày: có chuỗi thì đung đưa, chớp mắt và lớn dần theo số ngày; chưa có chuỗi thì xám và ngủ.
 * Mở trang, chuỗi tăng hoặc chạm vào thì bùng lên.
 */
public class StreakFlameView extends View {

    private static final int OUTER = 0xFFFF6B1A, MIDDLE = 0xFFFF9A2E, INNER = 0xFFFFD866, FACE = 0xFF43210C, CHEEK = 0x66FF5A5F;
    private static final int EMBER = 0xFFFFB347;
    private static final float[][] SPARKS = {{-.3f, 0f, 1.6f}, {.05f, .35f, 1.2f}, {.34f, .6f, 1.5f}, {-.12f, .8f, 1f}};
    private static final int BURST_SPARKS = 12;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final IdleLoop idle = new IdleLoop(this, 3600);
    private final float dp;
    private final int dimOuter, dimInner;
    private int streak = -1;
    private float burst;      // 0 -> 1 trong lần bùng lên; 0 là không bùng
    @Nullable private ValueAnimator burstAnimator;

    public StreakFlameView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        dimOuter = ContextCompat.getColor(context, R.color.ns_outline);
        dimInner = ContextCompat.getColor(context, R.color.ns_surface_highest);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setOnClickListener(v -> pop());
    }

    /** Lần đầu có số ngày mà đang có chuỗi thì bùng lên để chào. */
    public void setStreak(int days) {
        boolean first = streak < 0;
        streak = Math.max(0, days);
        if (first && streak > 0) pop();
        invalidate();
    }

    /** Bùng lên và nhảy một cái; chưa có chuỗi thì chỉ giật mình. */
    public void pop() {
        animate().cancel();
        setTranslationY(0f);
        animate().translationY(-6 * dp).setDuration(140).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> animate().translationY(0f).setDuration(220).start()).start();
        if (burstAnimator != null) burstAnimator.cancel();
        if (streak <= 0 || !IdleLoop.animatorsEnabled(getContext())) return;
        burstAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(950);
        burstAnimator.setInterpolator(new DecelerateInterpolator());
        burstAnimator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            burst = t >= 1f ? 0f : t;
            invalidate();
        });
        burstAnimator.start();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        idle.update(visible);
    }

    @Override
    protected void onDetachedFromWindow() {
        idle.update(false);
        if (burstAnimator != null) burstAnimator.cancel();
        burst = 0f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float r = Math.min(w, h) / 2f;
        if (r > 0) glow.setShader(new RadialGradient(w / 2f, h * .58f, r, 0xB0FF7A1A, 0x00FF7A1A, Shader.TileMode.CLAMP));
    }

    /** Lửa lớn dần theo mốc: mới bắt đầu nhỏ, đủ 7 ngày thì lớn hẳn. */
    private float stageScale() {
        if (streak <= 0) return .68f;
        if (streak < 3) return .78f;
        return streak < 7 ? .88f : 1f;
    }

    private void flame(float cx, float base, float height, float width, float tipX) {
        path.reset();
        path.moveTo(tipX, base - height);
        path.cubicTo(cx + width * .12f, base - height * .72f, cx + width * .62f, base - height * .62f, cx + width * .55f, base - height * .28f);
        path.cubicTo(cx + width * .5f, base - height * .05f, cx + width * .25f, base, cx, base);
        path.cubicTo(cx - width * .25f, base, cx - width * .5f, base - height * .05f, cx - width * .55f, base - height * .28f);
        path.cubicTo(cx - width * .62f, base - height * .56f, cx - width * .18f, base - height * .7f, tipX, base - height);
        path.close();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), cx = w / 2, base = h * .9f;
        boolean lit = streak > 0;
        float spin = idle.angle();
        float flare = (float) Math.sin(Math.PI * Math.min(1f, burst * 1.6f));     // nhanh lên rồi hạ xuống
        float breath = (float) Math.sin(spin) * (lit ? .03f : .018f);
        float height = h * .72f * stageScale() * (1f + breath + flare * .18f);
        float width = h * .72f * stageScale() * .94f * (1f - breath * .6f - flare * .08f);
        float tipSway = (lit ? (float) (Math.sin(spin * 2) * .09f + Math.sin(spin * 5) * .03f) : 0f) * height;
        float lean = (lit ? (float) Math.sin(spin) * 3.5f : 0f);

        if (lit) {
            glow.setAlpha((int) (150 + 105 * flare));
            c.drawCircle(cx, h * .58f, Math.min(w, h) / 2f, glow);
        }

        // Tia lửa bung ra khi bùng lên
        if (burst > 0f) {
            for (int i = 0; i < BURST_SPARKS; i++) {
                double a = Math.PI * 2 * i / BURST_SPARKS + .3f;
                float reach = (i % 2 == 0 ? .5f : .38f) * w * burst;
                fill.setColor(i % 3 == 0 ? INNER : EMBER);
                fill.setAlpha((int) (255 * (1f - burst)));
                c.drawCircle(cx + (float) Math.cos(a) * reach, h * .55f + (float) Math.sin(a) * reach, (2.2f - burst) * dp, fill);
            }
        }

        c.save();
        c.rotate(lean, cx, base);

        // Hai chân nhỏ
        fill.setColor(lit ? OUTER : dimOuter);
        for (int side = -1; side <= 1; side += 2) {
            oval.set(cx + side * width * .2f - width * .12f, base - 2 * dp, cx + side * width * .2f + width * .12f, base + 2.5f * dp);
            c.drawOval(oval, fill);
        }

        // Thân lửa 3 lớp, hai lưỡi lửa bên hông
        if (lit) {
            float flick = (float) Math.sin(spin * 3) * .05f * height;
            fill.setColor(MIDDLE);
            flame(cx - width * .36f, base - height * .2f, height * .42f + flick, width * .36f, cx - width * .46f);
            c.drawPath(path, fill);
            flame(cx + width * .36f, base - height * .2f, height * .36f - flick, width * .32f, cx + width * .46f);
            c.drawPath(path, fill);
        }
        fill.setColor(lit ? OUTER : dimOuter);
        flame(cx, base, height, width, cx + tipSway);
        c.drawPath(path, fill);
        if (lit) {
            fill.setColor(MIDDLE);
            flame(cx, base, height * .76f, width * .78f, cx + tipSway * .7f);
            c.drawPath(path, fill);
        }
        fill.setColor(lit ? INNER : dimInner);
        flame(cx, base, height * .56f, width * .62f, cx + tipSway * .4f);
        c.drawPath(path, fill);

        drawFace(c, cx, base - height * .24f, width, lit, flare > .05f);
        c.restore();

        if (lit && burst == 0f) drawEmbers(c, cx, base - height * .7f, width);
        if (!lit) drawSnore(c, cx + width * .5f, base - height * .85f);
    }

    private void drawFace(Canvas c, float cx, float y, float width, boolean awake, boolean happy) {
        float gap = width * .15f, r = width * .062f;
        stroke.setColor(FACE);
        stroke.setStrokeWidth(Math.max(1.3f, width * .035f));
        float t = idle.value();
        boolean blink = t > .46f && t < .5f || t > .9f && t < .94f;
        for (int side = -1; side <= 1; side += 2) {
            float x = cx + side * gap;
            if (!awake || blink) {
                c.drawLine(x - r, y, x + r, y, stroke);
            } else if (happy) {
                oval.set(x - r, y - r, x + r, y + r);
                c.drawArc(oval, 200, 140, false, stroke);
            } else {
                fill.setColor(FACE);
                c.drawCircle(x, y, r, fill);
                fill.setColor(0xFFFFFFFF);
                c.drawCircle(x + r * .3f, y - r * .35f, r * .35f, fill);
            }
        }
        if (awake) {
            fill.setColor(CHEEK);
            c.drawCircle(cx - gap * 1.65f, y + r * 1.5f, r * .9f, fill);
            c.drawCircle(cx + gap * 1.65f, y + r * 1.5f, r * .9f, fill);
        }
        oval.set(cx - r * 1.1f, y + r * .3f, cx + r * 1.1f, y + r * (happy ? 2.6f : 1.9f));
        if (awake) {
            c.drawArc(oval, 20, 140, false, stroke);
        } else {
            fill.setColor(FACE);
            c.drawCircle(cx, y + r * 1.4f, r * .4f, fill);
        }
    }

    private void drawEmbers(Canvas c, float cx, float y, float width) {
        float phase = idle.value();
        fill.setColor(EMBER);
        for (float[] s : SPARKS) {
            float t = (phase * 2 + s[1]) % 1f;
            fill.setAlpha((int) (235 * (1f - t)));
            c.drawCircle(cx + s[0] * width * (1f + t * .3f), y - t * width * .42f, s[2] * dp * (1f - t * .4f), fill);
        }
    }

    /** Chữ z bay lên khi đang ngủ. */
    private void drawSnore(Canvas c, float x, float y) {
        float t = idle.value();
        text.setColor(dimOuter);
        for (int i = 0; i < 2; i++) {
            float p = (t + i * .5f) % 1f;
            text.setTextSize((8 + 3 * p) * dp);
            text.setAlpha((int) (255 * Math.sin(Math.PI * p)));
            c.drawText("z", x + p * 7 * dp, y - p * 12 * dp, text);
        }
    }
}
