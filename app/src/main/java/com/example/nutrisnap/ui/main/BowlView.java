package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;

/**
 * Tô đồ ăn nhìn ngang thay cho vòng calo: đồ ăn dâng dần theo phần đã ăn so với mục tiêu.
 * Vượt mục tiêu thì đội lên khỏi miệng tô, chảy xuống thành tô và bắn ra ngoài. Chạm vào tô thì sóng sánh lại.
 * Hình luôn nằm trên thẻ nền tối nên màu cố định ở cả 2 chế độ; con số chính xác nằm ở chữ bên cạnh.
 */
public class BowlView extends View {

    private static final int GLASS = 0xFFE9EFE6, FOOT = 0xFFF4EBDD, BROTH = 0xFFEF5B2B, BROTH_LIGHT = 0xFFF9854F;
    private static final int NOODLE = 0xFFFFE6B8, HERB = 0xFF7CC67F, EGG = 0xFFFFF8E8, YOLK = 0xFFF5B323, CHILI = 0xFFD92D20;
    private static final float OVERFLOW_FULL = 0.5f;     // vượt 50% mục tiêu là tràn hết cỡ
    private static final float[][] SPLATS = {{-.95f, .5f, 3f}, {-.72f, 1.05f, 2.2f}, {-.34f, 1.35f, 3.2f}, {.06f, 1.5f, 2f},
            {.42f, 1.3f, 3f}, {.78f, 1f, 2.2f}, {1f, .45f, 3f}};
    private static final float[] DRIPS = {.55f, .9f, .4f, .75f, .5f};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bowl = new Path();
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private float dp;
    private boolean onLight;
    private float target, shown, from, time = 1f;
    @Nullable private ValueAnimator animator;
    private final IdleLoop idle = new IdleLoop(this, 3600);

    public BowlView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        setOnClickListener(v -> play());
    }

    /** Tô đặt trên nền sáng (thẻ trong khung chat): vẽ thành tô bằng màu tối, bỏ hơi nóng. */
    public void setOnLight(boolean light) {
        onLight = light;
        idle.update(!light && isShown());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float density = getResources().getDisplayMetrics().density;
        dp = density * Math.max(.45f, Math.min(1f, h / (136 * density)));   // tô nhỏ thì nét cũng mảnh theo
    }

    /** fraction: đã ăn / mục tiêu; lớn hơn 1 là vượt. */
    public void setFraction(float fraction) {
        float next = Math.max(0f, fraction);
        if (next == target && animator != null) return;
        target = next;
        play();
    }

    private void play() {
        if (animator != null) animator.cancel();
        from = shown;
        animator = ValueAnimator.ofFloat(0f, 1f).setDuration(1300);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            time = (float) a.getAnimatedValue();
            shown = from + (target - from) * Math.min(1f, time * 1.4f);
            invalidate();
        });
        animator.start();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        idle.update(visible && !onLight);      // tô nhỏ trong khung chat đứng yên
    }

    @Override
    protected void onDetachedFromWindow() {
        idle.update(false);
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }

    private void wave(float left, float right, float y, float amp, float phase) {
        path.reset();
        path.moveTo(left, y);
        for (float x = left; x <= right; x += 3 * dp) {
            path.lineTo(x, y + (float) Math.sin((x - left) / (right - left) * 9.4f + phase) * amp);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), cx = w / 2;
        float rim = h * .46f, rx = w * .43f, bottom = h * .86f;
        float f = Math.min(shown, 1f);
        // Vừa vượt đã tràn rõ ràng; vượt càng nhiều càng dữ
        float over = shown > 1f ? .55f + .45f * Math.min(1f, (shown - 1f) / OVERFLOW_FULL) : 0f;
        float spin = onLight ? 0f : idle.angle();
        float slosh = (1f - time) * (1f - time), phase = time * 11f + spin;

        // Vũng đồ ăn trên bàn, đế tô, mặt bàn
        line.setColor(onLight ? 0x33000000 : 0x33FFFFFF);
        line.setStrokeWidth(1.5f * dp);
        c.drawLine(cx - rx * .95f, h * .95f, cx + rx * .95f, h * .95f, line);
        if (over > 0f) {
            fill.setColor(BROTH);
            oval.set(cx - rx * (.35f + .6f * over), h * .93f, cx + rx * (.35f + .6f * over), h * .97f);
            c.drawOval(oval, fill);
        }
        // Tô đung đưa nhẹ quanh đế, mặt bàn đứng yên
        c.save();
        c.rotate((float) Math.sin(spin) * 2.6f, cx, h * .95f);
        fill.setColor(FOOT);
        path.reset();
        path.moveTo(cx - rx * .34f, bottom - dp);
        path.lineTo(cx + rx * .34f, bottom - dp);
        path.lineTo(cx + rx * .24f, h * .95f);
        path.lineTo(cx - rx * .24f, h * .95f);
        path.close();
        c.drawPath(path, fill);

        // Lòng tô
        bowl.reset();
        bowl.moveTo(cx - rx, rim);
        bowl.cubicTo(cx - rx * .98f, bottom - h * .08f, cx - rx * .62f, bottom, cx - rx * .3f, bottom);
        bowl.lineTo(cx + rx * .3f, bottom);
        bowl.cubicTo(cx + rx * .62f, bottom, cx + rx * .98f, bottom - h * .08f, cx + rx, rim);
        bowl.close();
        fill.setColor(onLight ? 0x14000000 : 0x1FFFFFFF);
        c.drawPath(bowl, fill);

        c.save();
        c.clipPath(bowl);
        if (f > 0f) {
            float level = bottom - (bottom - rim) * f * (over > 0f ? 1f : .94f);
            float amp = (1.5f + slosh * 6f) * dp;
            for (int layer = 0; layer < 2; layer++) {
                wave(cx - rx, cx + rx, level + layer * 5 * dp, amp, phase + layer);
                path.lineTo(cx + rx, bottom);
                path.lineTo(cx - rx, bottom);
                path.close();
                fill.setColor(layer == 0 ? BROTH_LIGHT : BROTH);
                c.drawPath(path, fill);
            }
            // Sợi mì lộ dần theo mức đầy
            line.setColor(NOODLE);
            line.setStrokeWidth(2.4f * dp);
            float depth = bottom - level;
            for (int i = 0; i < 3 && depth > 14 * dp; i++) {
                float y = bottom - depth * (.22f + i * .26f);
                wave(cx - rx * (.75f - i * .1f), cx + rx * (.7f - i * .12f), y, 3 * dp, time * 4.4f + spin + i * 1.7f);
                c.drawPath(path, line);
            }
            if (over <= 0f) drawToppings(c, cx, rx, level, f);
        }
        // Chảy xuống thành tô
        if (over > 0f) {
            fill.setColor(BROTH);
            line.setColor(BROTH);
            line.setStrokeWidth(8 * dp);
            for (int i = 0; i < DRIPS.length; i++) {
                float x = cx + rx * (-.8f + i * .4f);
                c.drawLine(x, rim, x, rim + (bottom - rim) * DRIPS[i] * over, line);
            }
        }
        c.restore();

        // Đội lên khỏi miệng tô
        if (over > 0f) {
            float dome = h * (.12f + .2f * over);
            path.reset();
            path.moveTo(cx - rx, rim);
            path.cubicTo(cx - rx * .8f, rim - dome * 1.25f, cx + rx * .8f, rim - dome * 1.25f, cx + rx, rim);
            path.close();
            fill.setColor(BROTH);
            c.drawPath(path, fill);
            line.setColor(NOODLE);
            line.setStrokeWidth(2.4f * dp);
            wave(cx - rx * .6f, cx + rx * .55f, rim - dome * .34f, 3 * dp, phase);
            c.drawPath(path, line);
            drawToppings(c, cx, rx, rim - dome * .72f, 1f);
            // Vệt chảy ngoài thành tô, giọt rơi và bắn ra ngoài
            line.setColor(BROTH_LIGHT);
            line.setStrokeWidth(5 * dp);
            float run = (bottom - rim) * .62f * over;
            c.drawLine(cx - rx - dp, rim, cx - rx + dp, rim + run * .7f, line);
            c.drawLine(cx + rx + dp, rim, cx + rx - 2 * dp, rim + run, line);
            c.drawLine(cx - rx * .55f, rim, cx - rx * .55f, rim + run * .8f, line);
            c.drawLine(cx + rx * .2f, rim, cx + rx * .2f, rim + run * .55f, line);
            fill.setColor(BROTH);
            c.drawCircle(cx - rx - dp, rim + (bottom - rim) * .4f * over + slosh * 10 * dp, 3 * dp, fill);
            c.drawCircle(cx + rx + dp, rim + (bottom - rim) * .6f * over + slosh * 16 * dp, 2.4f * dp, fill);
            for (float[] s : SPLATS) {
                float spread = over * (1.05f - slosh * .6f);
                fill.setColor(BROTH_LIGHT);
                c.drawCircle(cx + s[0] * rx * spread, rim - s[1] * dome * spread, s[2] * dp, fill);
            }
        }

        // Thành và miệng tô bằng kính
        line.setColor(onLight ? 0xFF17261E : 0xBFFFFFFF & GLASS);
        line.setStrokeWidth(2 * dp);
        c.drawPath(bowl, line);
        line.setColor(onLight ? 0xFF17261E : GLASS);
        line.setStrokeWidth(5 * dp);
        c.drawLine(cx - rx - 3 * dp, rim, cx + rx + 3 * dp, rim, line);
        fill.setColor(BROTH_LIGHT);
        c.drawCircle(cx - rx - 3 * dp, rim, 3.6f * dp, fill);
        c.drawCircle(cx + rx + 3 * dp, rim, 3.6f * dp, fill);

        // Hơi nóng khi có đồ ăn
        if (f > 0f && over <= 0f && !onLight) {
            line.setColor(0x59FFFFFF);
            line.setStrokeWidth(2 * dp);
            for (int i = -1; i <= 1; i++) {
                float x = cx + i * rx * .36f, top = rim - h * (.3f + (i == 0 ? .08f : 0f));
                path.reset();
                path.moveTo(x, rim - 8 * dp);
                for (float y = rim - 8 * dp; y > top; y -= 3 * dp) {
                    path.lineTo(x + (float) Math.sin(y / (9 * dp) - spin + time * 6.6f + i) * 3 * dp, y);
                }
                c.drawPath(path, line);
            }
        }
        c.restore();
    }

    /** Hành lá, ớt nổi trên mặt; đủ nửa tô thì thêm trứng. */
    private void drawToppings(Canvas c, float cx, float rx, float y, float f) {
        line.setColor(HERB);
        line.setStrokeWidth(3 * dp);
        c.drawLine(cx - rx * .5f, y + 2 * dp, cx - rx * .38f, y - dp, line);
        c.drawLine(cx - rx * .05f, y + dp, cx + rx * .08f, y + 3 * dp, line);
        fill.setColor(CHILI);
        c.drawCircle(cx - rx * .22f, y + 3 * dp, 2.4f * dp, fill);
        if (f >= .45f) {
            fill.setColor(EGG);
            oval.set(cx + rx * .24f, y - 3 * dp, cx + rx * .62f, y + 6 * dp);
            c.drawOval(oval, fill);
            fill.setColor(YOLK);
            c.drawCircle(cx + rx * .43f, y + 1.5f * dp, 3.2f * dp, fill);
        }
    }
}
