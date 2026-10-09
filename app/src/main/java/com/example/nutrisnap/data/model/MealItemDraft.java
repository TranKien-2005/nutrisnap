package com.example.nutrisnap.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.MealItemOut;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;
import com.example.nutrisnap.utils.NutritionCalculator;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;

import java.util.List;
import java.util.Objects;

/**
 * Một món trên màn kết quả (U07) mà người dùng đang sửa. Lưu được bằng Gson vào SavedStateHandle
 * (giữ nguyên khi xoay màn hình hoặc khi app bị hệ thống tắt ngầm).
 *
 * Hai cách có dinh dưỡng:
 * - Món trong CSDL có số liệu (kcal100g != null): tính theo số gam, đổi gam là tính lại ngay
 * - Món chưa có số liệu / không tìm thấy / nhập tay: người dùng nhập calo, macro của CẢ phần ăn (manual*)
 * Không có cả hai -> món "chưa có dữ liệu", chưa lưu được (không tự điền số).
 *
 * Chế độ SỬA bữa đã lưu (U10): món cũ mang itemId và số ĐÃ GHI (logged*). Chừng nào chưa đổi món / số gam
 * thì hiển thị đúng số đã ghi (backend cũng giữ nguyên, xem meal_service.build_item_rows); đổi rồi mới
 * xem trước theo số liệu / 100 g hiện tại.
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
    // --- Chỉ có khi sửa bữa đã lưu ---
    public Long itemId;
    public Long loggedFoodId;
    public Double loggedGrams;
    public Double loggedKcal, loggedProtein, loggedCarb, loggedFat;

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
        return fromFood(f, f.defaultServingG != null && f.defaultServingG > 0 ? f.defaultServingG : 100);
    }

    /** Món thêm với số gam đã chọn qua khẩu phần × số lượng (U08). */
    public static MealItemDraft fromFood(@NonNull FoodItem f, double grams) {
        MealItemDraft d = new MealItemDraft();
        d.applyFood(f);
        d.grams = grams;
        return d;
    }

    /** Món của một bữa ĐÃ LƯU (mở màn sửa từ nhật ký). */
    public static MealItemDraft fromMealItem(@NonNull MealItemOut o) {
        MealItemDraft d = new MealItemDraft();
        d.itemId = o.id;
        d.foodId = o.foodId;
        d.name = o.nameSnapshot;
        d.aiName = o.aiLabel;
        d.aiConfidence = o.aiConfidence;
        d.grams = o.grams;
        if (o.isManual) {
            d.setManual(o.kcal, o.protein, o.carb, o.fat);
        } else {
            d.kcal100g = o.kcal100g;
            d.protein100g = o.protein100g;
            d.carb100g = o.carb100g;
            d.fat100g = o.fat100g;
        }
        d.loggedFoodId = o.foodId;
        d.loggedGrams = o.grams;
        d.loggedKcal = o.kcal;
        d.loggedProtein = o.protein;
        d.loggedCarb = o.carb;
        d.loggedFat = o.fat;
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
        loggedGrams = null;               // đã đổi món: không còn dùng số đã ghi
    }

    public void setManual(double kcal, @Nullable Double protein, @Nullable Double carb, @Nullable Double fat) {
        loggedGrams = null;               // người dùng tự nhập số mới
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
    /** Món cũ của bữa đã lưu mà chưa đổi món / số gam / số nhập tay. */
    public boolean isUnchangedLogged() {
        return itemId != null && loggedGrams != null && loggedKcal != null
                && loggedGrams == grams && Objects.equals(loggedFoodId, foodId);
    }

    @Nullable
    public Nutrition nutrition() {
        if (isUnchangedLogged()) {
            return new Nutrition(loggedKcal, orZero(loggedProtein), orZero(loggedCarb), orZero(loggedFat));
        }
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

    /** Món chưa có dữ liệu (cần nhập tay hoặc chọn món khác). */
    public boolean needsData() {
        return !isUnchangedLogged() && !hasDatabaseNutrition() && !hasManualNutrition();
    }

    /** Dữ liệu gửi POST /meals. Món có số liệu chỉ gửi food_id + gam: backend tự tính lại. */
    public MealItemIn toRequest() {
        MealItemIn in = new MealItemIn();
        in.id = itemId;
        in.foodId = foodId;
        in.grams = grams;
        if (foodId == null) in.name = name;
        // Món không có food_id luôn phải gửi kèm số nhập tay (backend bắt buộc name + manual_kcal)
        if (foodId == null || (!hasDatabaseNutrition() && !isUnchangedLogged())) {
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
