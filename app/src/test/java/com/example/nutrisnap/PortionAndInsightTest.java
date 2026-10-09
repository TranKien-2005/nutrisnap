package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.GoalTargets;
import com.example.nutrisnap.data.model.MealModels.Nutrients;
import com.example.nutrisnap.utils.CustomFoodValidator;
import com.example.nutrisnap.utils.HomeInsight;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;
import com.example.nutrisnap.utils.PortionCalculator;

import org.junit.Test;

/** Xem trước dinh dưỡng theo khẩu phần (U08), câu nhận xét trang chủ (U11), kiểm tra form món tự tạo (U09). */
public class PortionAndInsightTest {

    private static final double EPS = 1e-9;

    // ---------- Khẩu phần ----------

    @Test
    public void twoBowlsOfRice_previewScalesFromPer100g() {
        // Cơm trắng 130 kcal / 100 g, 1 chén = 150 g -> 2 chén = 300 g = 390 kcal
        assertEquals(300, PortionCalculator.grams(150, 2), EPS);
        Nutrition n = PortionCalculator.preview(130.0, 2.7, 28.2, 0.3, 150, 2);
        assertEquals(390.0, n.kcal, EPS);
        assertEquals(8.1, n.protein, EPS);
        assertEquals(84.6, n.carb, EPS);
    }

    @Test
    public void halfServingAnd100g() {
        assertEquals(97.5, PortionCalculator.preview(130.0, null, null, null, 150, 0.5).kcal, EPS);
        assertEquals(130.0, PortionCalculator.preview(130.0, null, null, null, 100, 1).kcal, EPS);
    }

    @Test
    public void invalidQuantityOrNoData_noPreview() {
        assertNull(PortionCalculator.preview(130.0, null, null, null, 150, 0));
        assertNull(PortionCalculator.preview(130.0, null, null, null, 150, 25));       // > 20 phần
        assertNull(PortionCalculator.preview(130.0, null, null, null, 600, 10));       // 6000 g > 5000 g
        assertNull(PortionCalculator.preview(null, null, null, null, 150, 1));         // chưa có số liệu: không bịa
        assertEquals(1.5, PortionCalculator.parseQuantity("1,5"), EPS);
        assertTrue(Double.isNaN(PortionCalculator.parseQuantity("abc")));
    }

    // ---------- Nhận xét trang chủ ----------

    private static DailyStats stats(double eaten, double goalKcal, double proteinEaten, int meals) {
        DailyStats s = new DailyStats();
        s.mealCount = meals;
        s.consumed = nut(eaten, proteinEaten);
        GoalTargets g = new GoalTargets();
        g.kcal = goalKcal;
        g.protein = 100.0;
        s.goal = g;
        s.remaining = nut(Math.max(goalKcal - eaten, 0), Math.max(100 - proteinEaten, 0));
        s.over = nut(Math.max(eaten - goalKcal, 0), Math.max(proteinEaten - 100, 0));
        s.kcalPercent = eaten / goalKcal * 100;
        s.isOverKcal = eaten > goalKcal;
        return s;
    }

    private static Nutrients nut(double kcal, double protein) {
        Nutrients n = new Nutrients();
        n.kcal = kcal;
        n.protein = protein;
        return n;
    }

    @Test
    public void insightRulesInPriorityOrder() {
        DailyStats noGoal = stats(0, 2000, 0, 0);
        noGoal.goal = null;
        assertTrue(HomeInsight.build(noGoal, 9).contains("chưa đặt mục tiêu"));
        assertTrue(HomeInsight.build(stats(0, 2000, 0, 0), 8).contains("bữa sáng"));
        assertTrue(HomeInsight.build(stats(2120, 2000, 90, 3), 20).contains("vượt mục tiêu 120 kcal"));
        assertTrue(HomeInsight.build(stats(1200, 2000, 30, 2), 16).contains("thiếu khoảng 70 g protein"));
        assertTrue(HomeInsight.build(stats(1200, 2000, 30, 2), 10).contains("Còn 800 kcal"));   // sáng: chưa nhắc protein
        assertTrue(HomeInsight.build(stats(1850, 2000, 90, 3), 18).contains("Sắp đạt mục tiêu: còn 150 kcal"));
    }

    // ---------- Form món tự tạo ----------

    @Test
    public void validatorBlocksImpossibleAndWarnsMismatch() {
        CustomFoodValidator.Result ok = CustomFoodValidator.validate("Bánh nhà làm", "1 miếng", 60.0, 250.0, 4.0, 30.0, 12.5);
        assertTrue(ok.ok() && ok.warnings.isEmpty());

        CustomFoodValidator.Result empty = CustomFoodValidator.validate(" ", "", null, null, null, null, null);
        assertTrue(empty.errors.containsKey(CustomFoodValidator.F_NAME) && empty.errors.containsKey(CustomFoodValidator.F_KCAL));

        assertFalse(CustomFoodValidator.validate("A", "1 cái", 10.0, 200.0, null, null, null).ok());    // 2000 kcal / 100 g
        assertFalse(CustomFoodValidator.validate("A", "1 cái", 50.0, 330.0, 30.0, 30.0, 10.0).ok());    // macro > khối lượng
        assertFalse(CustomFoodValidator.validate("A", "1 cái", 60.0, -1.0, null, null, null).ok());     // số âm

        CustomFoodValidator.Result mismatch = CustomFoodValidator.validate("A", "1 cái", 60.0, 500.0, 4.0, 30.0, 12.5);
        assertTrue(mismatch.ok() && mismatch.warnings.get(0).contains("lệch nhiều"));
    }
}
