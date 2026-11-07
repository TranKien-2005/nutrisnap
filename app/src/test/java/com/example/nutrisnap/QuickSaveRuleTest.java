package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;
import com.example.nutrisnap.utils.QuickSaveRule;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

/** Lưu bữa một chạm ở khung chụp: chỉ khi mọi món có số liệu, request giống màn chỉnh sửa. */
public class QuickSaveRuleTest {

    private static RecognizedItem matched(String ai, long foodId, String name, double grams, double kcal100g) {
        RecognizedItem it = new RecognizedItem();
        it.aiName = ai;
        it.confidence = 0.9;
        it.grams = grams;
        it.status = "matched";
        it.foodId = foodId;
        it.foodName = name;
        it.kcal100g = kcal100g;
        it.protein100g = 10.0;
        it.carb100g = 20.0;
        it.fat100g = 5.0;
        return it;
    }

    private static RecognizedItem noData(String ai, double grams) {
        RecognizedItem it = new RecognizedItem();
        it.aiName = ai;
        it.confidence = 0.8;
        it.grams = grams;
        it.status = "not_found";
        return it;
    }

    private static RecognizeResponse response(RecognizedItem... items) {
        RecognizeResponse r = new RecognizeResponse();
        r.isFood = true;
        r.imagePath = "u/2026/11/a.jpg";
        r.aiRequestId = 42L;
        r.items = new ArrayList<>(Arrays.asList(items));
        return r;
    }

    @Test
    public void allItemsMatched_canQuickSave() {
        RecognizeResponse r = response(matched("Cơm tấm", 1, "Cơm tấm sườn", 350, 180),
                matched("Canh chua", 2, "Canh chua cá", 250, 40));
        assertTrue(QuickSaveRule.canQuickSave(r));
        assertEquals(0, QuickSaveRule.missingCount(r));
    }

    @Test
    public void anyItemWithoutData_cannotQuickSave() {
        RecognizeResponse r = response(matched("Phở bò", 3, "Phở bò", 500, 90), noData("Quẩy", 40));
        assertFalse(QuickSaveRule.canQuickSave(r));
        assertEquals(1, QuickSaveRule.missingCount(r));
    }

    @Test
    public void matchedNameButNoNutrition_cannotQuickSave() {
        RecognizedItem it = matched("Chè", 4, "Chè ba màu", 200, 0);
        it.kcal100g = null;              // món có trong CSDL nhưng chưa có số liệu (no_data)
        it.status = "no_data";
        assertFalse(QuickSaveRule.canQuickSave(response(it)));
    }

    @Test
    public void invalidGrams_cannotQuickSave() {
        assertFalse(QuickSaveRule.canQuickSave(response(matched("Bún", 5, "Bún bò", 0, 100))));
        assertFalse(QuickSaveRule.canQuickSave(response(matched("Bún", 5, "Bún bò", 6000, 100))));
    }

    @Test
    public void notFoodOrEmpty_cannotQuickSave() {
        assertFalse(QuickSaveRule.canQuickSave(null));
        RecognizeResponse empty = response();
        assertFalse(QuickSaveRule.canQuickSave(empty));
        RecognizeResponse notFood = response(matched("x", 1, "x", 100, 100));
        notFood.isFood = false;
        assertFalse(QuickSaveRule.canQuickSave(notFood));
    }

    // ---------- Phần 2: mâm cơm chung ----------

    @Test
    public void forDiners_splitsOnlySharedDishes_andKeepsOriginal() {
        RecognizedItem rice = matched("Cơm trắng", 1, "Cơm trắng", 150, 130);
        RecognizedItem soup = matched("Canh chua", 2, "Canh chua cá", 900, 40);
        soup.shared = true;
        soup.kcal = 360.0;
        RecognizeResponse r = response(rice, soup);
        assertTrue(QuickSaveRule.hasShared(r));

        RecognizeResponse mine = QuickSaveRule.forDiners(r, 3);
        assertEquals(150, mine.items.get(0).grams, 0.001);       // phần riêng: giữ nguyên
        assertEquals(300, mine.items.get(1).grams, 0.001);       // món chung: 900 / 3
        assertEquals(120, mine.items.get(1).kcal, 0.001);
        assertEquals(900, r.items.get(1).grams, 0.001);          // không sửa kết quả gốc

        MealCreate body = QuickSaveRule.build(mine, "dinner", 1_793_160_000_000L);
        assertEquals(300, body.items.get(1).grams, 0.001);
        assertTrue(QuickSaveRule.canQuickSave(mine));
    }

    @Test
    public void forDiners_oneDinerOrNoSharedDish_returnsSameResult() {
        RecognizedItem soup = matched("Canh", 2, "Canh", 900, 40);
        soup.shared = true;
        RecognizeResponse r = response(soup);
        assertTrue(QuickSaveRule.forDiners(r, 1) == r);
        RecognizeResponse personal = response(matched("Phở", 3, "Phở bò", 500, 90));
        assertFalse(QuickSaveRule.hasShared(personal));
        assertTrue(QuickSaveRule.forDiners(personal, 4) == personal);
    }

    @Test
    public void forDiners_clampsPeopleAndNeverZeroGrams() {
        RecognizedItem sauce = matched("Nước chấm", 5, "Nước mắm", 0.5, 30);
        sauce.shared = true;
        RecognizeResponse r = response(sauce);
        assertEquals(0.1, QuickSaveRule.forDiners(r, 99).items.get(0).grams, 0.0001);   // 12 người, tối thiểu 0,1 g
        assertEquals(0.5, QuickSaveRule.forDiners(r, -3).items.get(0).grams, 0.0001);   // dưới 1 -> 1 người
    }

    @Test
    public void build_sendsFoodIdGramsImageAndAiRequest() {
        RecognizeResponse r = response(matched("Cơm tấm", 1, "Cơm tấm sườn", 350, 180));
        long noon = 1_793_160_000_000L;
        MealCreate body = QuickSaveRule.build(r, "lunch", noon);
        assertEquals("lunch", body.mealType);
        assertEquals("u/2026/11/a.jpg", body.imagePath);
        assertEquals(Long.valueOf(42L), body.aiRequestId);
        assertTrue(body.eatenAt.endsWith("+07:00"));
        assertEquals(1, body.items.size());
        MealItemIn in = body.items.get(0);
        assertEquals(Long.valueOf(1L), in.foodId);
        assertEquals(350, in.grams, 0.001);
        assertEquals("Cơm tấm", in.aiLabel);
        assertNull(in.manualKcal);       // món có số liệu: backend tự tính, không gửi số nhập tay
        assertNull(in.name);
    }
}
