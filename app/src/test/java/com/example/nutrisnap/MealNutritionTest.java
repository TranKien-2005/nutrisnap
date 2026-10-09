package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.utils.NutritionCalculator;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Tính lại dinh dưỡng khi đổi số gam / đổi món / nhập tay trên màn kết quả (U07). */
public class MealNutritionTest {

    private static final double EPS = 1e-9;

    /** Phở bò: 78 kcal, P 5, C 9, F 2 trên 100 g (giống dữ liệu test backend). */
    private static RecognizedItem pho(double grams) {
        RecognizedItem r = new RecognizedItem();
        r.aiName = "Phở bò";
        r.confidence = 0.95;
        r.grams = grams;
        r.status = "matched";
        r.foodId = 1L;
        r.foodName = "Phở bò";
        r.kcal100g = 78.0;
        r.protein100g = 5.0;
        r.carb100g = 9.0;
        r.fat100g = 2.0;
        return r;
    }

    private static RecognizedItem noData() {
        RecognizedItem r = new RecognizedItem();
        r.aiName = "Nước mía";
        r.confidence = 0.5;
        r.lowConfidence = true;
        r.grams = 300;
        r.status = "no_data";
        r.foodId = 2L;
        r.foodName = "Nước mía";
        return r;
    }

    @Test
    public void forGrams_scalesPer100g() {
        Nutrition n = NutritionCalculator.forGrams(78.0, 5.0, 9.0, 2.0, 400);
        assertNotNull(n);
        assertEquals(312.0, n.kcal, EPS);   // 78 / 100 × 400, khớp backend
        assertEquals(20.0, n.protein, EPS);
        assertEquals(36.0, n.carb, EPS);
        assertEquals(8.0, n.fat, EPS);
    }

    @Test
    public void forGrams_roundsToOneDecimal_likeBackend() {
        Nutrition n = NutritionCalculator.forGrams(78.0, 5.3, null, 2.0, 333);
        assertNotNull(n);
        assertEquals(259.7, n.kcal, EPS);      // 259.74
        assertEquals(17.6, n.protein, EPS);    // 17.649
        assertEquals(0.0, n.carb, EPS);        // macro null -> 0
    }

    @Test
    public void forGrams_noDataOrInvalidGrams_returnsNull_neverInventsNumbers() {
        assertNull(NutritionCalculator.forGrams(null, 5.0, 9.0, 2.0, 100));
        assertNull(NutritionCalculator.forGrams(78.0, 5.0, 9.0, 2.0, 0));
        assertNull(NutritionCalculator.forGrams(78.0, 5.0, 9.0, 2.0, -50));
    }

    @Test
    public void changingGrams_recalculatesImmediately() {
        MealItemDraft d = MealItemDraft.fromRecognized(pho(550));
        assertEquals(429.0, d.nutrition().kcal, EPS);
        d.grams = 400;
        assertEquals(312.0, d.nutrition().kcal, EPS);
        d.grams = 250;
        assertEquals(195.0, d.nutrition().kcal, EPS);
    }

    @Test
    public void noDataItem_isUnresolvedUntilManualEntry() {
        MealItemDraft d = MealItemDraft.fromRecognized(noData());
        assertNull(d.nutrition());
        assertFalse(d.isResolved());

        d.setManual(180, null, 45.0, null);   // nhập tay cho CẢ phần ăn
        assertTrue(d.isResolved());
        assertEquals(180.0, d.nutrition().kcal, EPS);
        d.grams = 500;                         // số nhập tay không tự nhân theo gam
        assertEquals(180.0, d.nutrition().kcal, EPS);
    }

    @Test
    public void totals_skipUnresolvedItems() {
        List<MealItemDraft> items = Arrays.asList(
                MealItemDraft.fromRecognized(pho(550)),
                MealItemDraft.fromRecognized(noData()),
                MealItemDraft.manual("Bánh nhà làm", 120, 350, 6.0, null, null));
        Nutrition t = MealItemDraft.total(items);
        assertEquals(779.0, t.kcal, EPS);       // 429 + 350, món no_data không cộng
        assertEquals(33.5, t.protein, EPS);     // 27.5 + 6
        assertEquals(1, MealItemDraft.unresolvedCount(items));
    }

    @Test
    public void swappingFood_keepsGramsAndAiLabel() {
        MealItemDraft d = MealItemDraft.fromRecognized(pho(400));
        d.lowConfidence = true;
        FoodItem bun = new FoodItem();
        bun.id = 7;
        bun.nameVi = "Bún bò Huế";
        bun.kcal100g = 90.0;
        bun.protein100g = 6.0;
        d.applyFood(bun);
        assertEquals(400, d.grams, EPS);
        assertEquals(360.0, d.nutrition().kcal, EPS);   // 90 / 100 × 400
        assertEquals("Phở bò", d.aiName);                 // backend so sánh để ghi ai_feedback
        assertFalse(d.lowConfidence);
    }

    @Test
    public void addFromSearch_usesDefaultServing() {
        FoodItem com = new FoodItem();
        com.id = 9;
        com.nameVi = "Cơm trắng";
        com.kcal100g = 130.0;
        com.defaultServingG = 150.0;
        assertEquals(150, MealItemDraft.fromFood(com).grams, EPS);
        com.defaultServingG = null;
        assertEquals(100, MealItemDraft.fromFood(com).grams, EPS);
    }

    @Test
    public void toRequest_databaseItemSendsOnlyFoodIdAndGrams() {
        MealItemIn in = MealItemDraft.fromRecognized(pho(400)).toRequest();
        assertEquals(Long.valueOf(1), in.foodId);
        assertEquals(400, in.grams, EPS);
        assertNull(in.manualKcal);     // backend tự tính từ CSDL
        assertNull(in.name);
        assertEquals("Phở bò", in.aiLabel);

        MealItemIn manual = MealItemDraft.manual("Bánh nhà làm", 120, 350, null, null, null).toRequest();
        assertNull(manual.foodId);
        assertEquals("Bánh nhà làm", manual.name);
        assertEquals(350.0, manual.manualKcal, EPS);

        MealItemDraft nd = MealItemDraft.fromRecognized(noData());
        nd.setManual(180, null, null, null);
        MealItemIn ndIn = nd.toRequest();
        assertEquals(Long.valueOf(2), ndIn.foodId);   // giữ food_id + gửi calo nhập tay
        assertEquals(180.0, ndIn.manualKcal, EPS);
    }

    @Test
    public void gson_readsPer100gFieldsWithDigits() {
        // Lỗi thật đã gặp khi chạy thử: quy tắc snake_case của Gson không đọc được "kcal_100g"
        String json = "{\"ai_name\":\"Phở bò\",\"grams\":400,\"food_id\":1,\"kcal_100g\":78,"
                + "\"protein_100g\":5,\"carb_100g\":9,\"fat_100g\":2,\"low_confidence\":true}";
        RecognizedItem r = ApiClient.GSON.fromJson(json, RecognizedItem.class);
        assertEquals(78.0, r.kcal100g, EPS);
        assertEquals(2.0, r.fat100g, EPS);
        assertTrue(r.lowConfidence);
        assertEquals(312.0, MealItemDraft.fromRecognized(r).nutrition().kcal, EPS);

        FoodItem f = ApiClient.GSON.fromJson("{\"id\":9,\"name_vi\":\"Cơm trắng\",\"kcal_100g\":130}", FoodItem.class);
        assertEquals(130.0, f.kcal100g, EPS);
        assertEquals("Cơm trắng", f.nameVi);
    }
}
