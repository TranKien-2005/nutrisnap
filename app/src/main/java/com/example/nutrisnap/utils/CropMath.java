package com.example.nutrisnap.utils;

/** Phép tính của khung cắt ảnh đại diện; tách riêng để kiểm thử không cần thiết bị. */
public final class CropMath {

    public static final float MAX_ZOOM = 4f;

    private CropMath() { }

    /** Tỉ lệ nhỏ nhất để cạnh ngắn của ảnh vừa phủ kín khung. */
    public static float minScale(int imageWidth, int imageHeight, float hole) {
        return hole / Math.min(imageWidth, imageHeight);
    }

    public static float clampScale(float scale, float minScale) {
        return Math.max(minScale, Math.min(scale, minScale * MAX_ZOOM));
    }

    /** Giữ ảnh luôn phủ kín khung: không để lộ khoảng trống trong vòng tròn. */
    public static float clampOffset(float offset, float scaledSize, float holeStart, float hole) {
        return Math.max(holeStart + hole - scaledSize, Math.min(holeStart, offset));
    }

    /** Vùng ảnh gốc nằm trong khung: {trái, trên, cạnh}, luôn nằm trọn trong ảnh. */
    public static int[] sourceSquare(int imageWidth, int imageHeight, float scale, float offsetX, float offsetY,
                                     float holeLeft, float holeTop, float hole) {
        int side = Math.max(1, Math.min(Math.round(hole / scale), Math.min(imageWidth, imageHeight)));
        int left = Math.max(0, Math.min(Math.round((holeLeft - offsetX) / scale), imageWidth - side));
        int top = Math.max(0, Math.min(Math.round((holeTop - offsetY) / scale), imageHeight - side));
        return new int[]{left, top, side};
    }
}
