package com.example.nutrisnap.utils;

import androidx.annotation.Nullable;

import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;

/**
 * Xem trước dinh dưỡng khi chọn khẩu phần (U08): "2 chén cơm" = 2 × 150 g = 300 g -> số liệu / 100 g × 3.
 * Chỉ để XEM TRƯỚC; khi lưu backend tự tính lại từ food_id + số gam.
 */
public final class PortionCalculator {

    public static final double MIN_QUANTITY = 0.25;
    public static final double MAX_QUANTITY = 20;
    public static final double MAX_GRAMS = 5000;   // giới hạn của backend cho một món

    private PortionCalculator() { }

    /** Số gam = khối lượng 1 khẩu phần × số lượng, làm tròn 1 chữ số (giống backend lưu numeric(6,1)). */
    public static double grams(double servingGrams, double quantity) {
        return NutritionCalculator.round1(servingGrams * quantity);
    }

    /** null nếu số lượng / khối lượng không hợp lệ hoặc món chưa có số liệu (không tự điền số). */
    @Nullable
    public static Nutrition preview(@Nullable Double kcal100g, @Nullable Double protein100g, @Nullable Double carb100g,
                                    @Nullable Double fat100g, double servingGrams, double quantity) {
        if (!isValidQuantity(quantity) || servingGrams <= 0) return null;
        double g = grams(servingGrams, quantity);
        if (g > MAX_GRAMS) return null;
        return NutritionCalculator.forGrams(kcal100g, protein100g, carb100g, fat100g, g);
    }

    public static boolean isValidQuantity(double quantity) {
        return !Double.isNaN(quantity) && quantity >= MIN_QUANTITY && quantity <= MAX_QUANTITY;
    }

    /** Đọc số lượng người dùng gõ ("1,5" hoặc "1.5"); không hợp lệ -> NaN. */
    public static double parseQuantity(@Nullable String text) {
        if (text == null) return Double.NaN;
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
