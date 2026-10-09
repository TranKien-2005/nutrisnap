package com.example.nutrisnap.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;
import com.example.nutrisnap.utils.NutritionCalculator;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;

import java.util.List;

/**
 * Một món trên màn kết quả (U07) mà người dùng đang sửa. Lưu được bằng Gson vào SavedStateHandle
 * (giữ nguyên khi xoay màn hình hoặc khi app bị hệ thống tắt ngầm).
 *
 * Hai cách có dinh dưỡng:
 * - Món trong CSDL có số liệu (kcal100g != null): tính theo số gam, đổi gam là tính lại ngay
 * - Món chưa có số liệu / không tìm thấy / nhập tay: người dùng nhập calo, macro của CẢ phần ăn (manual*)
 * Không có cả hai -> món "chưa có dữ liệu", chưa lưu được (không tự điền số).
 */
public class MealItemDraft {

    public Long foodId;               // null: món không có trong CSDL (nhập tay)
    public String name;               // tên hiển thị (tên trong CSDL, hoặc tên AI / tên người dùng gõ)
    public String aiName;             // tên AI gốc, null nếu món do người dùng thêm
    public Double aiConfidence;
    public boolean lowConfidence;
    public double grams;
    public Double kcal100g, protein100g, carb100g, fat100g;
    public Double manualKcal, manualProtein, manualCarb, manualFat;
    public Double defaultServingG;
    public String servingLabel;

    /** Món từ kết quả nhận diện. */
    public static MealItemDraft fromRecognized(@NonNull RecognizedItem r) {
        MealItemDraft d = new MealItemDraft();
        d.aiName = r.aiName;
        d.aiConfidence = r.confidence;
        d.lowConfidence = r.lowConfidence;
        d.grams = r.grams;
        d.foodId = r.foodId;
        d.name = r.foodName != null ? r.foodName : r.aiName;
        d.kcal100g = r.kcal100g;
        d.protein100g = r.protein100g;
        d.carb100g = r.carb100g;
        d.fat100g = r.fat100g;
        d.defaultServingG = r.defaultServingG;
        d.servingLabel = r.servingLabel;
        return d;
    }

    /** Món người dùng thêm từ ô tìm kiếm: số gam mặc định = khẩu phần mẫu, không có thì 100 g. */
    public static MealItemDraft fromFood(@NonNull FoodItem f) {
        MealItemDraft d = new MealItemDraft();
        d.applyFood(f);
        d.grams = f.defaultServingG != null && f.defaultServingG > 0 ? f.defaultServingG : 100;
        return d;
    }

    /** Món nhập tay hoàn toàn (không có trong CSDL). */
    public static MealItemDraft manual(@NonNull String name, double grams, double kcal,
                                       @Nullable Double protein, @Nullable Double carb, @Nullable Double fat) {
        MealItemDraft d = new MealItemDraft();
        d.name = name;
        d.grams = grams;
        d.setManual(kcal, protein, carb, fat);
        return d;
    }

    /** Đổi sang món khác trong CSDL (giữ số gam, giữ tên AI gốc để backend biết người dùng đã sửa). */
    public void applyFood(@NonNull FoodItem f) {
        foodId = f.id;
        name = f.nameVi;
        kcal100g = f.kcal100g;
        protein100g = f.protein100g;
        carb100g = f.carb100g;
        fat100g = f.fat100g;
        defaultServingG = f.defaultServingG;
        servingLabel = f.servingLabel;
        lowConfidence = false;            // người dùng đã tự chọn món: không cần tô vàng nữa
        clearManual();
    }

    public void setManual(double kcal, @Nullable Double protein, @Nullable Double carb, @Nullable Double fat) {
        manualKcal = kcal;
        manualProtein = protein;
        manualCarb = carb;
        manualFat = fat;
    }

    public void clearManual() {
        manualKcal = manualProtein = manualCarb = manualFat = null;
    }

    /** Món trong CSDL có số liệu -> tính theo gam. */
    public boolean hasDatabaseNutrition() {
        return foodId != null && kcal100g != null;
    }

    public boolean hasManualNutrition() {
        return manualKcal != null;
    }

    /** Dinh dưỡng của phần ăn; null = chưa có dữ liệu. */
    @Nullable
    public Nutrition nutrition() {
        if (hasDatabaseNutrition()) {
            return NutritionCalculator.forGrams(kcal100g, protein100g, carb100g, fat100g, grams);
        }
        if (hasManualNutrition() && grams > 0) {
            return new Nutrition(manualKcal, orZero(manualProtein), orZero(manualCarb), orZero(manualFat));
        }
        return null;
    }

    /** Đủ điều kiện lưu: có số gam hợp lệ và có dinh dưỡng (từ CSDL hoặc nhập tay). */
    public boolean isResolved() {
        return grams > 0 && grams <= 5000 && nutrition() != null;
    }

    /** Dữ liệu gửi POST /meals. Món có số liệu chỉ gửi food_id + gam: backend tự tính lại. */
    public MealItemIn toRequest() {
        MealItemIn in = new MealItemIn();
        in.foodId = foodId;
        in.grams = grams;
        if (foodId == null) in.name = name;
        if (!hasDatabaseNutrition()) {
            in.manualKcal = manualKcal;
            in.manualProtein = manualProtein;
            in.manualCarb = manualCarb;
            in.manualFat = manualFat;
        }
        in.aiLabel = aiName;
        in.aiConfidence = aiConfidence;
        return in;
    }

    /** Tổng các món đã có dinh dưỡng (món chưa có dữ liệu không được cộng). */
    public static Nutrition total(@NonNull List<MealItemDraft> items) {
        Nutrition sum = Nutrition.ZERO;
        for (MealItemDraft d : items) {
            Nutrition n = d.nutrition();
            if (n != null) sum = sum.plus(n);
        }
        return sum;
    }

    public static int unresolvedCount(@NonNull List<MealItemDraft> items) {
        int c = 0;
        for (MealItemDraft d : items) if (!d.isResolved()) c++;
        return c;
    }

    private static double orZero(@Nullable Double v) {
        return v == null ? 0 : v;
    }
}
