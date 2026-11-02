package com.example.nutrisnap.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CropMathTest {

    @Test
    public void minScaleCoversHoleByShortSide() {
        assertEquals(0.5f, CropMath.minScale(1000, 600, 300), 0.001f);
        assertEquals(0.5f, CropMath.minScale(600, 1000, 300), 0.001f);
    }

    @Test
    public void scaleStaysWithinZoomRange() {
        assertEquals(0.5f, CropMath.clampScale(0.1f, 0.5f), 0.001f);
        assertEquals(2f, CropMath.clampScale(9f, 0.5f), 0.001f);
        assertEquals(1f, CropMath.clampScale(1f, 0.5f), 0.001f);
    }

    @Test
    public void offsetNeverRevealsGapInsideHole() {
        // Ảnh rộng 500, khung từ 100 đến 400
        assertEquals(100f, CropMath.clampOffset(150f, 500, 100, 300), 0.001f);
        assertEquals(-100f, CropMath.clampOffset(-300f, 500, 100, 300), 0.001f);
        assertEquals(0f, CropMath.clampOffset(0f, 500, 100, 300), 0.001f);
    }

    @Test
    public void sourceSquareFollowsImagePosition() {
        // Ảnh ngang kéo hết sang trái: lấy phần bên phải ảnh gốc
        assertArrayEquals(new int[]{400, 0, 600},
                CropMath.sourceSquare(1000, 600, 0.5f, -100f, 100f, 100f, 100f, 300f));
        // Kéo hết sang phải: lấy phần bên trái
        assertArrayEquals(new int[]{0, 0, 600},
                CropMath.sourceSquare(1000, 600, 0.5f, 100f, 100f, 100f, 100f, 300f));
    }

    @Test
    public void zoomTakesSmallerRegion() {
        assertArrayEquals(new int[]{100, 50, 150},
                CropMath.sourceSquare(1000, 600, 2f, -100f, 0f, 100f, 100f, 300f));
    }

    @Test
    public void sourceSquareStaysInsideImageWhenRounding() {
        int[] square = CropMath.sourceSquare(601, 600, 0.5f, -99.9f, 100f, 100f, 100f, 300f);
        assertEquals(true, square[0] + square[2] <= 601 && square[1] + square[2] <= 600);
    }
}
