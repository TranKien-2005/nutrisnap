package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.exifinterface.media.ExifInterface;

import com.example.nutrisnap.utils.ImageUtils;

import org.junit.Test;

/** Phần tính toán của ImageUtils: thu nhỏ, hệ số giảm mẫu, hướng xoay EXIF. */
public class ImageUtilsTest {

    private static final int MAX = ImageUtils.MAX_SIDE;   // 1024

    @Test
    public void inSampleSize_photo12MP_keepsLongSideAtLeastMax() {
        // 4000×3000 -> giảm 2 lần còn 2000×1500 (giảm 4 lần còn 1000 < 1024: quá nhỏ)
        assertEquals(2, ImageUtils.calculateInSampleSize(4000, 3000, MAX));
        // 8000×6000 (48 MP) -> 4 (còn 2000×1500)
        assertEquals(4, ImageUtils.calculateInSampleSize(8000, 6000, MAX));
        // ảnh dọc cũng xét cạnh dài
        assertEquals(2, ImageUtils.calculateInSampleSize(3000, 4000, MAX));
    }

    @Test
    public void inSampleSize_smallImage_isOne() {
        assertEquals(1, ImageUtils.calculateInSampleSize(800, 600, MAX));
        assertEquals(1, ImageUtils.calculateInSampleSize(2047, 1000, MAX));   // 2047 / 2 = 1023 < 1024
        assertEquals(2, ImageUtils.calculateInSampleSize(2048, 1000, MAX));
    }

    @Test
    public void scaleFactor_longSideBecomesMax() {
        float s = ImageUtils.scaleFactor(2000, 1500, MAX);
        assertEquals(1024, Math.round(2000 * s));
        assertEquals(768, Math.round(1500 * s));            // giữ tỷ lệ 4:3
        float portrait = ImageUtils.scaleFactor(1500, 2000, MAX);
        assertEquals(1024, Math.round(2000 * portrait));
    }

    @Test
    public void scaleFactor_neverUpscales() {
        assertEquals(1f, ImageUtils.scaleFactor(800, 600, MAX), 0f);
        assertEquals(1f, ImageUtils.scaleFactor(1024, 1024, MAX), 0f);
    }

    @Test
    public void rotation_fromExif() {
        assertEquals(0, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_NORMAL));
        assertEquals(0, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_UNDEFINED));
        assertEquals(90, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_ROTATE_90));   // ảnh chụp dọc
        assertEquals(180, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_ROTATE_180));
        assertEquals(270, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_ROTATE_270));
    }

    @Test
    public void mirrored_orientations() {
        assertFalse(ImageUtils.isMirrored(ExifInterface.ORIENTATION_ROTATE_90));
        assertTrue(ImageUtils.isMirrored(ExifInterface.ORIENTATION_FLIP_HORIZONTAL));
        assertEquals(0, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_FLIP_HORIZONTAL));
        // TRANSPOSE = lật ngang rồi xoay 270°; TRANSVERSE = lật ngang rồi xoay 90°
        assertTrue(ImageUtils.isMirrored(ExifInterface.ORIENTATION_TRANSPOSE));
        assertEquals(270, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_TRANSPOSE));
        assertEquals(90, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_TRANSVERSE));
        assertEquals(180, ImageUtils.rotationDegrees(ExifInterface.ORIENTATION_FLIP_VERTICAL));
    }
}
