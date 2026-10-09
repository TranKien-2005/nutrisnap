package com.example.nutrisnap.utils;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kiểm tra form tạo món (U09) NGAY TRÊN APP để báo lỗi tức thì; cùng quy tắc với backend
 * (custom_food_service.convert_to_100g). Backend vẫn kiểm tra lại, app chỉ giúp người dùng sửa sớm.
 */
public final class CustomFoodValidator {

    public static final String F_NAME = "name", F_LABEL = "label", F_GRAMS = "grams", F_KCAL = "kcal",
            F_PROTEIN = "protein", F_CARB = "carb", F_FAT = "fat";

    private CustomFoodValidator() { }

    public static final class Result {
        public final Map<String, String> errors = new HashMap<>();   // lỗi chặn, theo ô nhập
        public final List<String> warnings = new ArrayList<>();      // cảnh báo, vẫn lưu được

        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static Result validate(@Nullable String name, @Nullable String label, @Nullable Double grams,
                                  @Nullable Double kcal, @Nullable Double protein, @Nullable Double carb,
                                  @Nullable Double fat) {
        Result r = new Result();
        if (name == null || name.trim().isEmpty()) r.errors.put(F_NAME, "Nhập tên món");
        else if (name.trim().length() > 120) r.errors.put(F_NAME, "Tối đa 120 ký tự");
        if (label == null || label.trim().isEmpty()) r.errors.put(F_LABEL, "Ví dụ: 1 cái, 1 chén");
        if (grams == null || grams <= 0 || grams > 2000) r.errors.put(F_GRAMS, "Từ 1 đến 2000 g");
        if (kcal == null || kcal < 0 || kcal > 5000) r.errors.put(F_KCAL, "Từ 0 đến 5000 kcal");
        checkMacro(r, F_PROTEIN, protein);
        checkMacro(r, F_CARB, carb);
        checkMacro(r, F_FAT, fat);
        if (!r.ok()) return r;

        // Quy ra / 100 g: không có thực phẩm nào > 900 kcal / 100 g, hay > 100 g đạm + bột + béo / 100 g
        double factor = 100.0 / grams;
        if (kcal * factor > 900) {
            r.errors.put(F_KCAL, String.format(Locale.US, "Quy ra %.0f kcal / 100 g là không hợp lý, kiểm tra lại số gam", kcal * factor));
        }
        double macroPer100 = (orZero(protein) + orZero(carb) + orZero(fat)) * factor;
        if (macroPer100 > 100.5) {
            r.errors.put(F_GRAMS, "Tổng protein + carb + fat lớn hơn khối lượng khẩu phần");
        }
        if (!r.ok()) return r;

        if (protein != null && carb != null && fat != null) {
            double expected = 4 * protein + 4 * carb + 9 * fat;
            double diff = Math.abs(kcal - expected);
            if (diff > 20 && diff > 0.25 * Math.max(kcal, expected)) {
                r.warnings.add(String.format(Locale.US,
                        "Calo (%.0f kcal) lệch nhiều so với tính từ macro 4×P + 4×C + 9×F ≈ %.0f kcal", kcal, expected));
            }
        } else {
            r.warnings.add("Chưa nhập đủ protein, carb, fat: thống kê macro sẽ thiếu món này");
        }
        return r;
    }

    private static void checkMacro(Result r, String field, @Nullable Double v) {
        if (v != null && (v < 0 || v > 1000)) r.errors.put(field, "Từ 0 đến 1000 g");
    }

    private static double orZero(@Nullable Double v) {
        return v == null ? 0 : v;
    }
}
