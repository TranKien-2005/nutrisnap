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

/** Mép răng cưa như tờ hoá đơn xé ra: nối mảng minh hoạ với phần nền giấy bên dưới. */
public class ScallopEdgeView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float tooth;

    public ScallopEdgeView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(ContextCompat.getColor(context, R.color.auth_paper));
        tooth = 14 * getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        path.reset();
        path.moveTo(0, h);
        int teeth = Math.max(1, Math.round(w / tooth));
        float step = (float) w / teeth;
        for (int i = 0; i < teeth; i++) {
            path.lineTo(i * step + step / 2, 0);
            path.lineTo((i + 1) * step, h);
        }
        path.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawPath(path, paint);
    }
}
