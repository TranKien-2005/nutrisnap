package com.example.nutrisnap.ui.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;

/** Bốn góc khung ngắm phủ lên ô ảnh ở màn chụp món. */
public class ViewfinderView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float inset, arm;

    public ViewfinderView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float dp = getResources().getDisplayMetrics().density;
        inset = 20 * dp;
        arm = 30 * dp;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3 * dp);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(ContextCompat.getColor(context, R.color.fixed_paper));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        path.reset();
        for (int x = 0; x <= 1; x++) {
            for (int y = 0; y <= 1; y++) {
                float px = x == 0 ? inset : w - inset, py = y == 0 ? inset : h - inset;
                float dx = x == 0 ? arm : -arm, dy = y == 0 ? arm : -arm;
                path.moveTo(px, py + dy);
                path.lineTo(px, py);
                path.lineTo(px + dx, py);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawPath(path, paint);
    }
}
