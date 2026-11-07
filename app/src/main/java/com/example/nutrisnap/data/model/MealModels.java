package com.example.nutrisnap.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;
import java.util.Map;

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
        public String comment;            // Phần 2: một câu lời bình (backend đã lọc), có thể null
        public Integer dinersHint;        // Phần 2: số người ăn AI đoán theo số chén / bộ đũa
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
        public boolean shared;            // Phần 2: món dùng chung giữa mâm, chia gam theo số người ăn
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
        public Long id;                   // chỉ khi SỬA bữa (PUT): id món cũ; null = món mới thêm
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

    /** Một bữa ăn (POST / GET / PUT /meals). Tổng do backend (trigger CSDL) cộng, app chỉ hiển thị. */
    public static class MealOut {
        public long id;
        public String mealType;
        public String eatenAt;            // ISO 8601, ví dụ 2026-10-09T12:24:47+00:00
        public String imagePath;
        public String imageUrl;           // signed URL, hết hạn sau 1 giờ
        public String source;             // ai | manual
        public String note;
        public double totalKcal;
        public double totalProtein;
        public double totalCarb;
        public double totalFat;
        public List<MealItemOut> items;
        public int feedbackCreated;
    }

    public static class MealItemOut {
        public long id;
        public Long foodId;
        public String nameSnapshot;       // tên lúc ghi (không đổi khi admin sửa món gốc)
        public String aiLabel;
        public double grams;
        public double kcal;               // số ĐÃ GHI
        public double protein;
        public double carb;
        public double fat;
        public Double aiConfidence;
        public boolean isManual;
        // Số liệu / 100 g HIỆN TẠI của món gốc: chỉ để xem trước khi sửa số gam
        @SerializedName("kcal_100g") public Double kcal100g;
        @SerializedName("protein_100g") public Double protein100g;
        @SerializedName("carb_100g") public Double carb100g;
        @SerializedName("fat_100g") public Double fat100g;
    }

    // ---------- Nhật ký (U10), thống kê ngày (U11) ----------

    public static class MealListResponse {
        public String date;
        public int total;
        public boolean hasMore;
        public List<MealOut> meals;
        public Nutrients totals;          // tổng ngày do backend cộng (bằng /stats/daily)
    }

    /** PUT /meals/{id}: trường null không được gửi (Gson bỏ qua null) -> không đổi. */
    public static class MealUpdate {
        public String mealType;
        public String eatenAt;
        public List<MealItemIn> items;
    }

    public static class MealCopy {
        public String eatenAt;
        public String mealType;
    }

    public static class Nutrients {
        public double kcal;
        public double protein;
        public double carb;
        public double fat;
    }

    public static class GoalTargets {
        public long goalId;
        public String goalType;
        public double kcal;
        public Double protein;
        public Double carb;
        public Double fat;
        public Integer waterMl;
    }

    public static class MealTypeSummary extends Nutrients {
        public int mealCount;
    }

    /** GET /stats/daily: NGUỒN DUY NHẤT của các con số trên trang chủ. */
    public static class DailyStats {
        public String date;
        public Nutrients consumed;
        public GoalTargets goal;          // null: chưa đặt mục tiêu
        public Nutrients remaining;
        public Nutrients over;
        public Double kcalPercent;
        public boolean isOverKcal;
        public Map<String, MealTypeSummary> byMealType;
        public int mealCount;
        public int waterMl;
    }

    // ---------- Chi tiết món, khẩu phần (U08) ----------

    public static class Serving {
        public String label;              // "1 chén", "1 tô", "100 g"
        public double grams;
        public boolean isDefault;
    }

    /** GET /foods/{id}: như FoodItem + danh sách khẩu phần. */
    public static class FoodDetail extends FoodItem {
        public String status;
        public List<Serving> servings;
    }

    // ---------- Món tự tạo, đề xuất (U09) ----------

    public static class ServingIn {
        public String label;
        public double grams;

        public ServingIn(String label, double grams) {
            this.label = label;
            this.grams = grams;
        }
    }

    /** Số liệu THEO KHẨU PHẦN (như trên bao bì); backend đổi ra / 100 g. */
    public static class CustomFoodIn {
        public String nameVi;
        public String servingLabel;
        public double servingG;
        public double kcal;
        public Double protein;
        public Double carb;
        public Double fat;
        public List<ServingIn> extraServings;
        public boolean allowDuplicate;
    }

    public static class SuggestIn {
        public CustomFoodIn food;
        public Long fromFoodId;
        public String sourceRef;
    }

    public static class MyFood {
        public long id;
        public String nameVi;
        @SerializedName("kcal_100g") public Double kcal100g;
        @SerializedName("protein_100g") public Double protein100g;
        @SerializedName("carb_100g") public Double carb100g;
        @SerializedName("fat_100g") public Double fat100g;
        public Double defaultServingG;
        public String servingLabel;
        public String kind;               // custom | suggestion
        public String status;             // approved | pending | rejected
        public String rejectReason;
        public String sourceRef;
        public String suggestedAt;
        public String createdAt;
        public List<Serving> servings;

        /** Dùng món riêng như một món trong CSDL (thêm vào bữa ăn). */
        public FoodItem toFoodItem() {
            FoodItem f = new FoodItem();
            f.id = id;
            f.nameVi = nameVi;
            f.kcal100g = kcal100g;
            f.protein100g = protein100g;
            f.carb100g = carb100g;
            f.fat100g = fat100g;
            f.defaultServingG = defaultServingG;
            f.servingLabel = servingLabel;
            f.isCustom = true;
            return f;
        }
    }

    public static class SimilarFood {
        public long id;
        public String nameVi;
        public boolean isCustom;
        public int matchRank;
    }

    public static class CustomFoodResult {
        public MyFood food;
        public List<String> warnings;
        public List<SimilarFood> similar;
    }
}
