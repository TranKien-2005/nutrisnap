package com.example.nutrisnap.ui.profile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.utils.CropMath;

/** Khung tròn cố định, ảnh bên dưới kéo được và chụm hai ngón để phóng to. Chạm hai lần để về vừa khung. */
public class AvatarCropView extends View {

    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Path mask = new Path();
    private final ScaleGestureDetector pinch;
    private final android.view.GestureDetector gestures;
    @Nullable private Bitmap bitmap;
    private float scale, offsetX, offsetY, holeLeft, holeTop, hole, lastX, lastY;
    private int pointer = -1;

    public AvatarCropView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        shade.setColor(0xB3000000);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0xFFFFFFFF);
        ring.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(@NonNull ScaleGestureDetector d) {
                zoom(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new android.view.GestureDetector(context, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                fit();
                return true;
            }
        });
    }

    public void setBitmap(@NonNull Bitmap value) {
        bitmap = value;
        fit();
    }

    /** Vùng đang nằm trong khung tính theo ảnh gốc: {trái, trên, cạnh}. */
    @Nullable
    public int[] cropSquare() {
        if (bitmap == null || hole <= 0) return null;
        return CropMath.sourceSquare(bitmap.getWidth(), bitmap.getHeight(), scale, offsetX, offsetY, holeLeft, holeTop, hole);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        hole = Math.min(w, h) * .86f;
        holeLeft = (w - hole) / 2;
        holeTop = (h - hole) / 2;
        mask.reset();
        mask.addRect(0, 0, w, h, Path.Direction.CW);
        mask.addCircle(w / 2f, h / 2f, hole / 2, Path.Direction.CCW);
        fit();
    }

    private void fit() {
        if (bitmap == null || hole <= 0) return;
        scale = CropMath.minScale(bitmap.getWidth(), bitmap.getHeight(), hole);
        offsetX = getWidth() / 2f - bitmap.getWidth() * scale / 2;
        offsetY = getHeight() / 2f - bitmap.getHeight() * scale / 2;
        invalidate();
    }

    private void zoom(float factor, float focusX, float focusY) {
        if (bitmap == null) return;
        float next = CropMath.clampScale(scale * factor, CropMath.minScale(bitmap.getWidth(), bitmap.getHeight(), hole));
        float applied = next / scale;
        scale = next;
        moveTo(focusX - (focusX - offsetX) * applied, focusY - (focusY - offsetY) * applied);
    }

    private void moveTo(float x, float y) {
        if (bitmap == null) return;
        offsetX = CropMath.clampOffset(x, bitmap.getWidth() * scale, holeLeft, hole);
        offsetY = CropMath.clampOffset(y, bitmap.getHeight() * scale, holeTop, hole);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        gestures.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                track(e, 0);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // Nhấc ngón đang kéo: chuyển sang ngón còn lại để ảnh không nhảy
                if (e.getPointerId(e.getActionIndex()) == pointer) track(e, e.getActionIndex() == 0 ? 1 : 0);
                break;
            case MotionEvent.ACTION_MOVE:
                int index = e.findPointerIndex(pointer);
                if (index >= 0 && !pinch.isInProgress()) {
                    moveTo(offsetX + e.getX(index) - lastX, offsetY + e.getY(index) - lastY);
                }
                if (index >= 0) {
                    lastX = e.getX(index);
                    lastY = e.getY(index);
                }
                break;
            default:
        }
        return true;
    }

    private void track(MotionEvent e, int index) {
        pointer = e.getPointerId(index);
        lastX = e.getX(index);
        lastY = e.getY(index);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (bitmap == null) return;
        matrix.setScale(scale, scale);
        matrix.postTranslate(offsetX, offsetY);
        c.drawBitmap(bitmap, matrix, image);
        c.drawPath(mask, shade);
        c.drawCircle(getWidth() / 2f, getHeight() / 2f, hole / 2, ring);
    }
}
