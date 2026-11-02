package com.example.nutrisnap.ui.common;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.nutrisnap.R;

/**
 * Mảng minh hoạ đầu màn đăng nhập / đăng ký: bàn ăn nhìn từ trên, khung ngắm "chụp" vào món rồi hiện nhãn calo,
 * diễn lại đúng việc app làm. Bố cục tính theo kích thước view nên hợp mọi cỡ màn hình; chạy một lần rồi dừng.
 */
public class AuthHeroView extends View {

    private static final long DURATION_MS = 1300;
    private static final int PROPS_MIN_HEIGHT_DP = 400;

    private final Drawable dish, chopsticks, lime, chili, herb;
    private final String tagName;
    private final int tagKcal;
    private final float dp;
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flash = new Paint();
    private final Paint tagBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagTitle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagValue = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    @Nullable private Bitmap dishBitmap, herbBitmap, chopsticksBitmap, limeBitmap, chiliBitmap;
    private final Path cornerPath = new Path();
    private final RectF rect = new RectF();
    private float t = 1f;
    @Nullable private ValueAnimator animator;

    public AuthHeroView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.AuthHeroView);
        int dishRes = a.getResourceId(R.styleable.AuthHeroView_dish, R.drawable.illus_bowl_pho);
        tagName = a.getString(R.styleable.AuthHeroView_tagName);
        tagKcal = a.getInt(R.styleable.AuthHeroView_tagKcal, 0);
        a.recycle();
        dish = AppCompatResources.getDrawable(context, dishRes);
        chopsticks = AppCompatResources.getDrawable(context, R.drawable.illus_chopsticks);
        lime = AppCompatResources.getDrawable(context, R.drawable.illus_lime);
        chili = AppCompatResources.getDrawable(context, R.drawable.illus_chili);
        herb = AppCompatResources.getDrawable(context, R.drawable.illus_herb);

        int ink = ContextCompat.getColor(context, R.color.fixed_ink);
        corner.setStyle(Paint.Style.STROKE);
        corner.setStrokeWidth(3.5f * dp);
        corner.setStrokeCap(Paint.Cap.ROUND);
        corner.setStrokeJoin(Paint.Join.ROUND);
        corner.setColor(ink);
        flash.setColor(Color.WHITE);
        tagBg.setColor(ContextCompat.getColor(context, R.color.fixed_paper));
        tagTitle.setColor(ink);
        tagTitle.setTextSize(11f * getResources().getDisplayMetrics().scaledDensity);
        tagTitle.setTypeface(ResourcesCompat.getFont(context, R.font.be_vietnam_pro_medium));
        tagValue.setColor(ink);
        tagValue.setTextSize(19f * getResources().getDisplayMetrics().scaledDensity);
        tagValue.setTypeface(ResourcesCompat.getFont(context, R.font.fraunces_semibold));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        t = 0f;
        animator = ValueAnimator.ofFloat(0f, 1f).setDuration(DURATION_MS);
        animator.setStartDelay(150);
        animator.setInterpolator(new DecelerateInterpolator(1.4f));
        animator.addUpdateListener(v -> {
            t = (float) v.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        animator = null;
        t = 1f;
        super.onDetachedFromWindow();
    }

    private static float phase(float t, float from, float to) {
        return Math.max(0f, Math.min(1f, (t - from) / (to - from)));
    }

    /** Vẽ sẵn minh hoạ thành bitmap một lần: vector nhiều nét vẽ lại từng khung hình làm màn hình mở rất chậm. */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float size = dishSize(w, h);
        dishBitmap = raster(dish, size);
        herbBitmap = raster(herb, size * .62f);
        chopsticksBitmap = raster(chopsticks, size * 1.05f);
        limeBitmap = raster(lime, size * .30f);
        chiliBitmap = raster(chili, size * .17f);
    }

    private static float dishSize(float w, float h) {
        return Math.min(w * .52f, h * .60f);
    }

    @Nullable
    private static Bitmap raster(@Nullable Drawable d, float size) {
        int px = Math.round(size);
        if (d == null || px <= 0) return null;
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, px, px);
        d.draw(new Canvas(b));
        return b;
    }

    private void place(Canvas c, @Nullable Bitmap b, float cx, float cy, float degrees) {
        if (b == null) return;
        c.save();
        c.rotate(degrees, cx, cy);
        c.drawBitmap(b, cx - b.getWidth() / 2f, cy - b.getHeight() / 2f, bitmapPaint);
        c.restore();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float size = dishSize(w, h);
        float cx = w * .68f, cy = h - size * .56f - 20 * dp;

        // Đạo cụ trượt nhẹ vào bàn, nằm ngoài khung ngắm
        float in = 1f - phase(t, 0f, .55f);
        // Mảng thấp (bàn phím đang mở, máy nhỏ): bỏ rau, chanh, ớt để chữ tiêu đề không bị đè
        if (h >= PROPS_MIN_HEIGHT_DP * dp) {
            place(c, herbBitmap, w * .09f - in * 30 * dp, cy + size * .20f, 8);
            place(c, limeBitmap, w * .12f - in * 24 * dp, cy - size * .34f, 20);
            place(c, chiliBitmap, w * .30f - in * 20 * dp, cy - size * .12f, -30);
        }
        place(c, chopsticksBitmap, cx - size * .36f, cy + size * .42f + in * 36 * dp, -18);

        // Món ăn xoay nhẹ rồi dừng đúng lúc chụp
        place(c, dishBitmap, cx, cy, -22f * (1f - phase(t, 0f, .6f)));

        // Khung ngắm thu lại vào món
        float snap = phase(t, .15f, .6f);
        float half = size * (.66f - .12f * snap), arm = size * .13f;
        corner.setAlpha((int) (255 * snap));
        cornerPath.reset();
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                cornerPath.moveTo(cx + sx * half, cy + sy * (half - arm));
                cornerPath.lineTo(cx + sx * half, cy + sy * half);
                cornerPath.lineTo(cx + sx * (half - arm), cy + sy * half);
            }
        }
        c.drawPath(cornerPath, corner);

        // Chớp sáng lúc bấm chụp
        float flashAt = phase(t, .58f, .72f);
        if (flashAt > 0f && flashAt < 1f) {
            flash.setAlpha((int) (150 * (1f - flashAt)));
            c.drawRect(0, 0, w, h, flash);
        }

        // Nhãn calo bật lên sau khi chụp
        if (tagName != null) {
            float pop = phase(t, .62f, 1f);
            if (pop > 0f) drawTag(c, cx - size * .62f, cy + size * .10f, pop);
        }
    }

    private void drawTag(Canvas c, float x, float y, float pop) {
        String value = "≈ " + Math.round(tagKcal * pop) + " kcal";
        float pad = 10 * dp;
        float width = Math.max(tagTitle.measureText(tagName), tagValue.measureText("≈ " + tagKcal + " kcal")) + pad * 2;
        float height = 52 * dp;
        c.save();
        c.translate(x, y + (1f - pop) * 14 * dp);
        c.rotate(-4f);
        tagBg.setAlpha((int) (255 * pop));
        tagTitle.setAlpha((int) (255 * pop));
        tagValue.setAlpha((int) (255 * pop));
        tagBg.setShadowLayer(6 * dp, 0, 2 * dp, 0x33000000);
        rect.set(0, 0, width, height);
        c.drawRoundRect(rect, 3 * dp, 3 * dp, tagBg);
        c.drawText(tagName, pad, 19 * dp, tagTitle);
        c.drawText(value, pad, 42 * dp, tagValue);
        c.restore();
    }
}
