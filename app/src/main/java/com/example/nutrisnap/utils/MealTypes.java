package com.example.nutrisnap.utils;

/**
 * Loại bữa: mã gửi API (breakfast...) <-> vị trí trong danh sách hiển thị (R.array.meal_types).
 * Mặc định theo giờ, cùng quy tắc với backend (app/api/routes/ai.py: default_meal_type).
 */
public final class MealTypes {

    public static final String[] CODES = {"breakfast", "lunch", "dinner", "snack"};

    private MealTypes() { }

    /** Trước 10 giờ: sáng · 10–14 giờ: trưa · 17–21 giờ (trước 21 giờ): tối · còn lại: bữa phụ. */
    public static String byHour(int hour) {
        if (hour < 10) return "breakfast";
        if (hour < 14) return "lunch";
        if (hour >= 17 && hour < 21) return "dinner";
        return "snack";
    }

    public static int indexOf(String code) {
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(code)) return i;
        }
        return 3;
    }

    public static String codeAt(int index) {
        return index >= 0 && index < CODES.length ? CODES[index] : "snack";
    }
}
