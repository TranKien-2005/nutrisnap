package com.example.nutrisnap.utils;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Chuẩn bị ảnh trước khi gửi nhận diện:
 * 1. Đọc hướng xoay EXIF (ảnh chụp dọc thường được lưu nằm ngang + cờ "xoay 90°")
 * 2. Giải mã ở độ phân giải thấp (inSampleSize) để không hết RAM với ảnh 12–50 MP
 * 3. Thu nhỏ cạnh dài về tối đa 1024 px, xoay đúng chiều
 * 4. Nén JPEG chất lượng 80%. Ảnh mới KHÔNG có EXIF -> mất luôn tọa độ GPS, hãng máy.
 *
 * Các hàm tính toán (calculateInSampleSize, scaleFactor, rotationDegrees, isMirrored) là Java thuần
 * để unit test trên máy tính; prepareForUpload dùng API Android nên kiểm tra trên emulator / máy thật.
 */
public final class ImageUtils {

    public static final int MAX_SIDE = 1024;
    public static final int JPEG_QUALITY = 80;

    private ImageUtils() { }

    // ---------- Phần tính toán (unit test) ----------

    /**
     * inSampleSize lớn nhất (lũy thừa của 2) mà sau khi giảm, cạnh dài VẪN ≥ maxSide
     * (giảm thêm thì phải phóng to lại, ảnh mờ). Ví dụ 4000×3000, maxSide 1024 -> 2 (ra 2000×1500).
     */
    public static int calculateInSampleSize(int width, int height, int maxSide) {
        int longSide = Math.max(width, height);
        int sample = 1;
        while (longSide / (sample * 2) >= maxSide) sample *= 2;
        return sample;
    }

    /** Hệ số thu nhỏ để cạnh dài ≤ maxSide; không phóng to ảnh nhỏ (trả 1). */
    public static float scaleFactor(int width, int height, int maxSide) {
        int longSide = Math.max(width, height);
        return longSide <= maxSide ? 1f : (float) maxSide / longSide;
    }

    /**
     * Góc xoay (chiều kim đồng hồ) theo cờ EXIF Orientation, áp dụng SAU khi đã lật ngang (nếu isMirrored).
     * TRANSPOSE = lật ngang rồi xoay 270°; TRANSVERSE = lật ngang rồi xoay 90°.
     */
    public static int rotationDegrees(int exifOrientation) {
        switch (exifOrientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
            case ExifInterface.ORIENTATION_TRANSVERSE:
                return 90;
            case ExifInterface.ORIENTATION_ROTATE_180:
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                return 180;
            case ExifInterface.ORIENTATION_ROTATE_270:
            case ExifInterface.ORIENTATION_TRANSPOSE:
                return 270;
            default:
                return 0;
        }
    }

    /** Ảnh bị lật gương (một số camera trước). Lật ngang trước, rồi xoay theo rotationDegrees. */
    public static boolean isMirrored(int exifOrientation) {
        return exifOrientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL
                || exifOrientation == ExifInterface.ORIENTATION_FLIP_VERTICAL
                || exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE
                || exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE;
    }

    // ---------- Phần Android ----------

    /**
     * Đọc ảnh từ Uri (camera / Photo Picker), xử lý rồi ghi ra file JPEG mới trong outDir.
     * Chạy ở luồng nền (giải mã ảnh lớn mất vài trăm ms).
     *
     * @throws IOException ảnh hỏng / không phải ảnh / không đủ bộ nhớ
     */
    @NonNull
    public static File prepareForUpload(@NonNull ContentResolver resolver, @NonNull Uri source,
                                        @NonNull File outDir) throws IOException {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream in = open(resolver, source)) {
            orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException ignored) {
            // Ảnh không có EXIF (PNG, WebP, ảnh chụp màn hình): giữ nguyên hướng
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;   // chỉ đọc kích thước, chưa giải mã điểm ảnh
        try (InputStream in = open(resolver, source)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("File không phải ảnh hợp lệ");
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE);
        Bitmap decoded;
        try (InputStream in = open(resolver, source)) {
            decoded = BitmapFactory.decodeStream(in, null, opts);
        } catch (OutOfMemoryError e) {
            throw new IOException("Ảnh quá lớn, không đủ bộ nhớ để xử lý", e);
        }
        if (decoded == null) throw new IOException("Không đọc được ảnh");

        Bitmap result = decoded;
        try {
            float scale = scaleFactor(decoded.getWidth(), decoded.getHeight(), MAX_SIDE);
            Matrix m = new Matrix();
            m.postScale(isMirrored(orientation) ? -scale : scale, scale);
            m.postRotate(rotationDegrees(orientation));
            if (!m.isIdentity()) {
                result = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), m, true);
            }

            if (!outDir.exists() && !outDir.mkdirs()) throw new IOException("Không tạo được thư mục tạm");
            File out = new File(outDir, "upload_" + System.currentTimeMillis() + ".jpg");
            try (OutputStream os = new FileOutputStream(out)) {
                if (!result.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, os)) {
                    throw new IOException("Không nén được ảnh");
                }
            }
            return out;
        } catch (OutOfMemoryError e) {
            throw new IOException("Ảnh quá lớn, không đủ bộ nhớ để xử lý", e);
        } finally {
            if (result != decoded) result.recycle();
            decoded.recycle();
        }
    }

    /** Xóa file tạm, bỏ qua nếu không tồn tại. */
    public static void deleteQuietly(File f) {
        if (f != null && f.exists() && !f.delete()) f.deleteOnExit();
    }

    private static InputStream open(ContentResolver resolver, Uri uri) throws IOException {
        InputStream in = resolver.openInputStream(uri);
        if (in == null) throw new IOException("Không mở được ảnh");
        return in;
    }
}
