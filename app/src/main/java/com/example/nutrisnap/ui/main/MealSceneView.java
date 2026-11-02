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
import com.example.nutrisnap.utils.DateUtils;

import java.time.ZonedDateTime;

/**
 * Bàn ăn đang chờ được chụp, hiện khi hôm nay chưa có bữa nào: tô mì bốc khói với đôi đũa gắp lên gắp xuống,
 * đĩa rau, ly trà; khung ngắm thở nhẹ quanh tô. Trời đổi theo giờ: mặt trời ban ngày, mặt trăng ban đêm.
 */
public class MealSceneView extends View {

    private static final int BOWL = 0xFFF8EEDD, BOWL_BAND = 0xFF2F7F6B, NOODLE = 0xFFF7C96B, BROTH = 0xFFEF7B3F, HERB = 0xFF6DBB72;
    private static final int EGG = 0xFFFFF8E8, YOLK = 0xFFF5B323, CHOPSTICK = 0xFFB87A42, PLATE = 0xFFE7EEE3, TEA = 0xFFD9A441;
    private static final int SUN = 0xFFFFC145, MOON = 0xFFB9C4D6;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final IdleLoop idle = new IdleLoop(this, 4000);
    private final float dp;
    private final int accent, table, steam;

    public MealSceneView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        accent = ContextCompat.getColor(context, R.color.accent);
        table = ContextCompat.getColor(context, R.color.ns_surface_highest);
        steam = ContextCompat.getColor(context, R.color.ns_outline);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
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
        float w = getWidth(), h = getHeight(), cx = w / 2, floor = h * .9f;
        float spin = idle.angle();

        drawSky(c, h * .22f, h * .24f, spin);

        line.setColor(table);
        line.setStrokeWidth(2.5f * dp);
        c.drawLine(0, floor, w, floor, line);

        drawPlate(c, h * .3f + 2 * dp, floor, h);
        drawCup(c, w - h * .15f - 3 * dp, floor, h, spin);
        drawBowl(c, cx, floor, h, spin);
        drawFinder(c, cx, h, floor, spin);
    }

    private void drawSky(Canvas c, float x, float y, float spin) {
        int hour = ZonedDateTime.now(DateUtils.VN).getHour();
        float r = 9 * dp;
        if (hour >= 6 && hour < 18) {
            fill.setColor(SUN);
            c.drawCircle(x, y, r, fill);
            line.setColor(SUN);
            line.setStrokeWidth(2 * dp);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 4 * i + spin / 4;
                float from = r * 1.4f, to = r * (1.75f + .12f * (float) Math.sin(spin * 2 + i));
                c.drawLine(x + (float) Math.cos(a) * from, y + (float) Math.sin(a) * from,
                        x + (float) Math.cos(a) * to, y + (float) Math.sin(a) * to, line);
            }
        } else {
            path.reset();
            path.addCircle(x, y, r * 1.1f, Path.Direction.CW);
            c.save();
            Path cut = new Path();
            cut.addCircle(x + r * .6f, y - r * .25f, r, Path.Direction.CW);
            path.op(cut, Path.Op.DIFFERENCE);
            fill.setColor(MOON);
            c.drawPath(path, fill);
            c.restore();
        }
    }

    private void drawPlate(Canvas c, float x, float floor, float h) {
        float rx = h * .3f;
        // Rau xếp trên đĩa
        fill.setColor(HERB);
        c.drawCircle(x - rx * .36f, floor - h * .14f, h * .08f, fill);
        c.drawCircle(x + rx * .3f, floor - h * .13f, h * .075f, fill);
        c.drawCircle(x, floor - h * .19f, h * .095f, fill);
        fill.setColor(BROTH);
        c.drawCircle(x + rx * .08f, floor - h * .11f, h * .035f, fill);
        fill.setColor(PLATE);
        oval.set(x - rx, floor - h * .11f, x + rx, floor - h * .01f);
        c.drawOval(oval, fill);
    }

    private void drawCup(Canvas c, float x, float floor, float h, float spin) {
        float half = h * .15f, top = floor - h * .4f;
        path.reset();
        path.moveTo(x - half, top);
        path.lineTo(x + half, top);
        path.lineTo(x + half * .76f, floor - 2 * dp);
        path.lineTo(x - half * .76f, floor - 2 * dp);
        path.close();
        c.save();
        c.clipPath(path);
        float level = top + h * .08f;
        fill.setColor(TEA);
        path.reset();
        path.moveTo(x - half, level);
        for (float px = x - half; px <= x + half; px += 2 * dp) {
            path.lineTo(px, level + (float) Math.sin(px / (5 * dp) + spin * 2) * 1.2f * dp);
        }
        path.lineTo(x + half, floor);
        path.lineTo(x - half, floor);
        path.close();
        c.drawPath(path, fill);
        c.restore();
        line.setColor(steam);
        line.setStrokeWidth(1.8f * dp);
        path.reset();
        path.moveTo(x - half, top);
        path.lineTo(x - half * .76f, floor - 2 * dp);
        path.lineTo(x + half * .76f, floor - 2 * dp);
        path.lineTo(x + half, top);
        c.drawPath(path, line);
        drawSteam(c, x, top - 3 * dp, h * .22f, spin, 1);
    }

    private void drawBowl(Canvas c, float cx, float floor, float h, float spin) {
        float rx = h * .52f, rim = floor - h * .46f, bottom = floor - h * .06f;
        c.save();
        c.rotate((float) Math.sin(spin) * 1.8f, cx, floor);

        // Đồ ăn nhô khỏi miệng tô
        fill.setColor(BROTH);
        oval.set(cx - rx * .94f, rim - h * .1f, cx + rx * .94f, rim + h * .1f);
        c.drawOval(oval, fill);
        line.setColor(NOODLE);
        line.setStrokeWidth(2.6f * dp);
        for (int i = 0; i < 3; i++) {
            path.reset();
            float y = rim - h * .05f + i * h * .03f, from = cx - rx * (.72f - i * .1f), to = cx + rx * (.2f - i * .08f);
            path.moveTo(from, y);
            for (float x = from; x <= to; x += 2 * dp) {
                path.lineTo(x, y + (float) Math.sin((x - from) / (6 * dp) + spin + i) * 1.6f * dp);
            }
            c.drawPath(path, line);
        }
        fill.setColor(EGG);
        oval.set(cx + rx * .26f, rim - h * .085f, cx + rx * .72f, rim + h * .02f);
        c.drawOval(oval, fill);
        fill.setColor(YOLK);
        c.drawCircle(cx + rx * .49f, rim - h * .03f, h * .032f, fill);

        // Thân tô, đế và vệt trang trí
        fill.setColor(BOWL);
        path.reset();
        path.moveTo(cx - rx, rim);
        path.lineTo(cx + rx, rim);
        path.cubicTo(cx + rx * .96f, bottom - h * .1f, cx + rx * .6f, bottom, cx + rx * .32f, bottom);
        path.lineTo(cx - rx * .32f, bottom);
        path.cubicTo(cx - rx * .6f, bottom, cx - rx * .96f, bottom - h * .1f, cx - rx, rim);
        path.close();
        c.drawPath(path, fill);
        oval.set(cx - rx * .3f, bottom - dp, cx + rx * .3f, floor);
        c.drawRect(oval, fill);
        line.setColor(BOWL_BAND);
        line.setStrokeWidth(2.4f * dp);
        float band = rim + (bottom - rim) * .24f;
        c.drawLine(cx - rx * .88f, band, cx + rx * .88f, band, line);

        // Đôi đũa gắp lên gắp xuống, nghiêng từ phải qua
        float lift = (.5f - .5f * (float) Math.cos(spin)) * h * .1f;
        line.setColor(CHOPSTICK);
        line.setStrokeWidth(3 * dp);
        float tipY = rim - h * .03f - lift;
        c.drawLine(cx - rx * .1f, tipY, cx + rx * 1.02f, rim - h * .36f - lift, line);
        c.drawLine(cx - rx * .02f, tipY + 2 * dp, cx + rx * 1.1f, rim - h * .28f - lift, line);
        // Sợi mì đang được gắp
        line.setColor(NOODLE);
        line.setStrokeWidth(2.2f * dp);
        c.drawLine(cx - rx * .06f, tipY + dp, cx - rx * .08f, rim - h * .03f, line);
        c.drawLine(cx - rx * .02f, tipY + 2 * dp, cx + rx * .02f, rim - h * .03f, line);
        c.restore();

        for (int i = -1; i <= 0; i++) drawSteam(c, cx + i * rx * .55f - rx * .05f, rim - h * .14f, h * .28f, spin, i + 2);
    }

    private void drawSteam(Canvas c, float x, float from, float height, float spin, int seed) {
        line.setColor(steam);
        line.setStrokeWidth(1.8f * dp);
        path.reset();
        path.moveTo(x, from);
        for (float y = from; y > from - height; y -= 2 * dp) {
            path.lineTo(x + (float) Math.sin((from - y) / (6 * dp) - spin * 2 + seed) * 2.4f * dp, y);
        }
        c.drawPath(path, line);
    }

    /** Khung ngắm 4 góc thở nhẹ quanh tô: gợi ý chụp món. */
    private void drawFinder(Canvas c, float cx, float h, float floor, float spin) {
        float grow = (float) Math.sin(spin) * 2.5f * dp;
        float halfW = h * .72f + grow, top = h * .05f - grow * .5f, bottom = floor + 4 * dp + grow * .5f, arm = h * .14f;
        float left = cx - halfW, right = cx + halfW;
        line.setColor(accent);
        line.setStrokeWidth(3 * dp);
        for (int corner = 0; corner < 4; corner++) {
            float x = corner % 2 == 0 ? left : right, y = corner < 2 ? top : bottom;
            float dx = corner % 2 == 0 ? arm : -arm, dy = corner < 2 ? arm : -arm;
            path.reset();
            path.moveTo(x + dx, y);
            path.lineTo(x, y);
            path.lineTo(x, y + dy);
            c.drawPath(path, line);
        }
    }
}
