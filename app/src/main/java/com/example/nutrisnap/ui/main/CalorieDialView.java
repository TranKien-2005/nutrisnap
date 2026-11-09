package com.example.nutrisnap.ui.main;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import com.example.nutrisnap.R;

/** Progress ring around the decorative meal photograph; values come from daily stats. */
public class CalorieDialView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds=new RectF();
    private float fraction;
    private boolean available=true;
    public CalorieDialView(Context c,@Nullable AttributeSet attrs) {
        super(c,attrs);
        paint.setTypeface(ResourcesCompat.getFont(c,R.font.be_vietnam_pro_semibold));
    }
    public void setFraction(float value) { fraction=Math.max(0,value); invalidate(); }
    public void setGoalAvailable(boolean value) { available=value; invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float dp=getResources().getDisplayMetrics().density;
        float size=Math.min(getWidth(),getHeight()),cx=getWidth()/2f,cy=getHeight()/2f,r=size/2f-7*dp;
        bounds.set(cx-r,cy-r,cx+r,cy+r);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(6*dp);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0x30244137);canvas.drawOval(bounds,paint);
        paint.setColor(ContextCompat.getColor(getContext(),fraction>1?R.color.hint_warm:R.color.studio_progress));
        if(available)canvas.drawArc(bounds,-90,Math.min(1,fraction)*360,false,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ContextCompat.getColor(getContext(),R.color.studio_lime));
        bounds.set(cx-29*dp,cy+r-14*dp,cx+29*dp,cy+r+10*dp);
        canvas.drawRoundRect(bounds,12*dp,12*dp,paint);
        paint.setColor(ContextCompat.getColor(getContext(),R.color.studio_ink));
        paint.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(available?Math.round(fraction*100)+"%":"—",cx,cy+r+2*dp,paint);
    }
}
