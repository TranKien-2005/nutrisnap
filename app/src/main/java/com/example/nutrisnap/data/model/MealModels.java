package com.example.nutrisnap.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Dữ liệu nhận diện món, tìm món và lưu bữa ăn (khớp backend/app/schemas/ai.py và foods.py).
 * Gson đổi tên tự động aiRequestId <-> ai_request_id. RIÊNG tên có chữ số (kcal_100g) phải ghi @SerializedName:
 * quy tắc LOWER_CASE_WITH_UNDERSCORES không chèn "_" trước chữ số (kcal100g -> "kcal100g", không khớp).
 */
public final class MealModels {

    private MealModels() { }

    // ---------- POST /ai/recognize ----------

    public static class RecognizeResponse {
        public boolean isFood;
        public String mealType;
        public String imagePath;          // gửi lại khi lưu bữa ăn; null nếu không phải đồ ăn
        public String imageUrl;           // signed URL, hết hạn sau 1 giờ
        public Long aiRequestId;
        public String model;
        public List<RecognizedItem> items;
        public double totalKcal;
        public boolean hasUnresolved;
        public Integer scansLeftToday;
        public String disclaimer;
    }

    public static class RecognizedItem {
        public String aiName;
        public String aiNameEn;
        public double confidence;
        public boolean lowConfidence;
        public double grams;
        public String status;             // matched | no_data | not_found
        public Long foodId;
        public String foodName;
        public Double defaultServingG;
        public String servingLabel;
        @SerializedName("kcal_100g") public Double kcal100g;           // null khi no_data / not_found
        @SerializedName("protein_100g") public Double protein100g;
        @SerializedName("carb_100g") public Double carb100g;
        @SerializedName("fat_100g") public Double fat100g;
        public Double kcal;
        public String notes;
    }

    // ---------- GET /foods?q= ----------

    public static class FoodSearchResponse {
        public String query;
        public int total;
        public boolean hasMore;
        public List<FoodItem> items;
    }

    public static class FoodItem {
        public long id;
        public String code;
        public String nameVi;
        public String category;
        @SerializedName("kcal_100g") public Double kcal100g;           // null: món chưa có số liệu -> người dùng phải nhập tay
        @SerializedName("protein_100g") public Double protein100g;
        @SerializedName("carb_100g") public Double carb100g;
        @SerializedName("fat_100g") public Double fat100g;
        public Double defaultServingG;
        public String servingLabel;
        public String matchedAlias;
        public boolean isCustom;
    }

    // ---------- POST /meals ----------

    /** Gson bỏ qua trường null khi gửi. */
    public static class MealCreate {
        public String mealType;
        public String eatenAt;            // ISO 8601 có múi giờ, ví dụ 2026-10-09T12:15:00+07:00
        public String imagePath;
        public Long aiRequestId;
        public String note;
        public List<MealItemIn> items;
    }

    public static class MealItemIn {
        public Long foodId;               // có: backend tự tính dinh dưỡng từ CSDL
        public String name;               // bắt buộc khi nhập tay (không có foodId)
        public double grams;
        public Double manualKcal;         // tổng của phần ăn này (không phải / 100 g)
        public Double manualProtein;
        public Double manualCarb;
        public Double manualFat;
        public String aiLabel;            // tên AI gốc: backend ghi ai_feedback nếu người dùng đã đổi món
        public Double aiConfidence;
    }

    public static class MealOut {
        public long id;
        public String mealType;
        public String eatenAt;
        public String source;
        public double totalKcal;
        public double totalProtein;
        public double totalCarb;
        public double totalFat;
        public int feedbackCreated;
    }
}
