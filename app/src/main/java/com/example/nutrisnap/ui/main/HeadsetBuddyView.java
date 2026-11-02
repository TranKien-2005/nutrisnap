package com.example.nutrisnap.ui.main;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;

/** Nút Hỗ trợ: bé mặt tròn đeo tai nghe, lắc lư, chớp mắt và thỉnh thoảng thả tim. */
public class HeadsetBuddyView extends View {

    private static final int FACE = 0xFFFFD98A, BAND = 0xFFFF5A1F, CUP = 0xFFE5481A, INK = 0xFF43210C, CHEEK = 0x80FF7A6B, HEART = 0xFFFF4D6D;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final IdleLoop idle = new IdleLoop(this, 4200);
    private final int background;

    public HeadsetBuddyView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        background = ContextCompat.getColor(context, R.color.ns_card);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        idle.update(visible);
    }

    @Override
    protected void onDetachedFromWindow() {
        idle.update(false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, r = Math.min(w, h) / 2f;
        fill.setColor(background);
        c.drawCircle(cx, cy, r, fill);

        float t = idle.value(), spin = idle.angle();
        float faceR = r * .47f, faceY = cy + r * .12f + (float) Math.sin(spin * 2) * r * .015f;
        c.save();
        c.rotate((float) Math.sin(spin) * 7f, cx, cy + r * .6f);

        fill.setColor(FACE);
        c.drawCircle(cx, faceY, faceR, fill);

        // Mắt chớp theo nhịp, má hồng, miệng cười
        float eyeX = faceR * .38f, eyeY = faceY - faceR * .1f, eye = faceR * .15f;
        stroke.setColor(INK);
        stroke.setStrokeWidth(r * .05f);
        if (t > .46f && t < .49f || t > .92f && t < .95f) {
            c.drawLine(cx - eyeX - eye, eyeY, cx - eyeX + eye, eyeY, stroke);
            c.drawLine(cx + eyeX - eye, eyeY, cx + eyeX + eye, eyeY, stroke);
        } else {
            fill.setColor(INK);
            c.drawCircle(cx - eyeX, eyeY, eye, fill);
            c.drawCircle(cx + eyeX, eyeY, eye, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(cx - eyeX + eye * .35f, eyeY - eye * .35f, eye * .36f, fill);
            c.drawCircle(cx + eyeX + eye * .35f, eyeY - eye * .35f, eye * .36f, fill);
        }
        fill.setColor(CHEEK);
        c.drawCircle(cx - eyeX * 1.65f, eyeY + eye * 1.8f, eye * .95f, fill);
        c.drawCircle(cx + eyeX * 1.65f, eyeY + eye * 1.8f, eye * .95f, fill);
        oval.set(cx - eye * 1.25f, eyeY + eye * .5f, cx + eye * 1.25f, eyeY + eye * 2.8f);
        c.drawArc(oval, 20, 140, false, stroke);

        // Quai, hai bên tai và micro đưa tới miệng
        float bandR = faceR * 1.12f, cupY = faceY - faceR * .02f;
        stroke.setColor(BAND);
        stroke.setStrokeWidth(r * .1f);
        oval.set(cx - bandR, faceY - bandR, cx + bandR, faceY + bandR);
        c.drawArc(oval, 190, 160, false, stroke);
        fill.setColor(CUP);
        for (int side = -1; side <= 1; side += 2) {
            float x = cx + side * bandR;
            oval.set(x - r * .12f, cupY - r * .2f, x + r * .12f, cupY + r * .2f);
            c.drawRoundRect(oval, r * .1f, r * .1f, fill);
        }
        stroke.setStrokeWidth(r * .055f);
        path.reset();
        path.moveTo(cx + bandR, cupY + r * .16f);
        path.quadTo(cx + bandR * .92f, faceY + faceR * .95f, cx + faceR * .32f, faceY + faceR * .78f);
        c.drawPath(path, stroke);
        fill.setColor(BAND);
        c.drawCircle(cx + faceR * .28f, faceY + faceR * .76f, r * .065f, fill);
        c.restore();

        // Trái tim nổi lên một lần trong mỗi vòng
        if (t > .1f && t < .4f) {
            float p = (t - .1f) / .3f, size = r * (.09f + .05f * p);
            drawHeart(c, cx + r * .58f, cy - r * (.38f + .3f * p), size, (int) (255 * Math.sin(Math.PI * p)));
        }
    }

    private void drawHeart(Canvas c, float x, float y, float s, int alpha) {
        path.reset();
        path.moveTo(x, y + s);
        path.cubicTo(x - s * 1.7f, y - s * .1f, x - s * .8f, y - s * 1.2f, x, y - s * .3f);
        path.cubicTo(x + s * .8f, y - s * 1.2f, x + s * 1.7f, y - s * .1f, x, y + s);
        fill.setColor(HEART);
        fill.setAlpha(alpha);
        c.drawPath(path, fill);
    }
}
