package com.example.nutrisnap.ui.profile;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.ImageUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Người dùng tự chọn phần ảnh làm ảnh đại diện; trả về file JPEG vuông để tải lên. */
public class AvatarCropActivity extends BaseActivity {
    public static final String EXTRA_SOURCE = "source";
    public static final String EXTRA_RESULT_PATH = "result_path";
    private static final int OUTPUT_SIDE = 512;
    private static final int OUTPUT_QUALITY = 90;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private AvatarCropView crop;
    private View confirm;
    private Bitmap bitmap;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_avatar_crop);
        crop = findViewById(R.id.avatarCrop);
        confirm = findViewById(R.id.btnCropConfirm);
        confirm.setEnabled(false);
        confirm.setOnClickListener(v -> save());
        findViewById(R.id.btnCropCancel).setOnClickListener(v -> finish());
        load(getIntent().getParcelableExtra(EXTRA_SOURCE));
    }

    private void load(Uri source) {
        io.execute(() -> {
            Bitmap decoded = null;
            File prepared = null;
            try {
                // Dùng lại bước chuẩn hóa của ảnh món: xoay đúng chiều theo EXIF, cạnh dài tối đa 1024 px
                prepared = ImageUtils.prepareForUpload(getContentResolver(), source, getCacheDir());
                decoded = BitmapFactory.decodeFile(prepared.getAbsolutePath());
            } catch (IOException | SecurityException | NullPointerException e) {
                decoded = null;
            } finally {
                ImageUtils.deleteQuietly(prepared);
            }
            Bitmap result = decoded;
            main.post(() -> {
                if (isDestroyed()) return;
                if (result == null) {
                    fail();
                    return;
                }
                bitmap = result;
                crop.setBitmap(result);
                confirm.setEnabled(true);
            });
        });
    }

    private void save() {
        int[] square = crop.cropSquare();
        if (square == null) return;
        confirm.setEnabled(false);
        Bitmap source = bitmap;
        io.execute(() -> {
            File out = new File(getCacheDir(), "avatar_" + System.nanoTime() + ".jpg");
            boolean ok = false;
            Bitmap target = Bitmap.createBitmap(OUTPUT_SIDE, OUTPUT_SIDE, Bitmap.Config.ARGB_8888);
            try (FileOutputStream stream = new FileOutputStream(out)) {
                new Canvas(target).drawBitmap(source,
                        new Rect(square[0], square[1], square[0] + square[2], square[1] + square[2]),
                        new Rect(0, 0, OUTPUT_SIDE, OUTPUT_SIDE), new Paint(Paint.FILTER_BITMAP_FLAG));
                ok = target.compress(Bitmap.CompressFormat.JPEG, OUTPUT_QUALITY, stream);
            } catch (IOException e) {
                ok = false;
            } finally {
                target.recycle();
            }
            boolean saved = ok;
            main.post(() -> {
                if (!saved) {
                    ImageUtils.deleteQuietly(out);
                    fail();
                    return;
                }
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_RESULT_PATH, out.getAbsolutePath()));
                finish();
            });
        });
    }

    private void fail() {
        Toast.makeText(this, R.string.avatar_read_error, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override
    protected void onDestroy() {
        io.shutdown();
        super.onDestroy();
    }
}
