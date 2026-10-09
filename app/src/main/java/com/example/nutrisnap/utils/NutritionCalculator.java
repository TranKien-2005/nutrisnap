package com.example.nutrisnap.utils;

import androidx.annotation.Nullable;

/**
 * Tính dinh dưỡng theo số gam: giá trị = số liệu / 100 g × số gam, làm tròn 1 chữ số thập phân
 * (giống backend app/services/food_matching.py: nutrition_for), để số xem trước khớp số backend lưu.
 *
 * Số trên app CHỈ để xem trước; khi lưu, POST /meals tự tính lại từ bảng foods.
 * Lớp thuần Java (không dùng Android) để unit test được trên máy tính.
 */
public final class NutritionCalculator {

    private NutritionCalculator() { }

    /** Kết quả cho một phần ăn. */
    public static final class Nutrition {
        public final double kcal, protein, carb, fat;

        public Nutrition(double kcal, double protein, double carb, double fat) {
            this.kcal = kcal;
            this.protein = protein;
            this.carb = carb;
            this.fat = fat;
        }

        public static final Nutrition ZERO = new Nutrition(0, 0, 0, 0);

        public Nutrition plus(Nutrition o) {
            return new Nutrition(round1(kcal + o.kcal), round1(protein + o.protein),
                    round1(carb + o.carb), round1(fat + o.fat));
        }
    }

    /**
     * @return null nếu món chưa có số liệu (kcal100g null) hoặc số gam không hợp lệ: KHÔNG tự điền số.
     * Macro null được coi là 0 (giống backend).
     */
    @Nullable
    public static Nutrition forGrams(@Nullable Double kcal100g, @Nullable Double protein100g,
                                     @Nullable Double carb100g, @Nullable Double fat100g, double grams) {
        if (kcal100g == null || grams <= 0 || Double.isNaN(grams)) return null;
        double f = grams / 100.0;
        return new Nutrition(round1(kcal100g * f), round1(orZero(protein100g) * f),
                round1(orZero(carb100g) * f), round1(orZero(fat100g) * f));
    }

    public static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double orZero(@Nullable Double v) {
        return v == null ? 0 : v;
    }
}
