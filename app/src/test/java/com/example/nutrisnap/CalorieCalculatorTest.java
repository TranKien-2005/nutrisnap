package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.utils.CalorieCalculator;
import com.example.nutrisnap.utils.CalorieCalculator.ActivityLevel;
import com.example.nutrisnap.utils.CalorieCalculator.Gender;
import com.example.nutrisnap.utils.CalorieCalculator.GoalType;
import com.example.nutrisnap.utils.CalorieCalculator.Input;
import com.example.nutrisnap.utils.CalorieCalculator.Result;

import org.junit.Test;

/**
 * Mỗi test ghi kèm phép tính tay để đối chiếu (xem docs/07_giai_doan_4.md mục 7.6).
 * Công thức: BMR nam = 10W + 6.25H − 5A + 5; nữ = 10W + 6.25H − 5A − 161.
 */
public class CalorieCalculatorTest {

    private static final double EPS = 0.01;

    private static Result calc(Gender g, int age, double h, double w, ActivityLevel a, GoalType goal, double pace) {
        return CalorieCalculator.calculate(new Input(g, age, h, w, a, goal, pace));
    }

    /** 1. Ví dụ chuẩn trong tài liệu (docs/02 UC-U03): nam 25t, 170cm, 65kg, vừa, giảm 0.5 kg/tuần. */
    @Test
    public void male_moderate_lose_matchesDocumentExample() {
        Result r = calc(Gender.MALE, 25, 170, 65, ActivityLevel.MODERATE, GoalType.LOSE, 0.5);
        assertEquals(22.49, r.bmi, EPS);          // 65 / 1.7² = 22.49
        assertEquals(1592.5, r.bmr, EPS);         // 650 + 1062.5 − 125 + 5
        assertEquals(2468.375, r.tdee, EPS);      // 1592.5 × 1.55
        assertEquals(1918, r.targetKcal);         // 2468.375 − 0.5×7700/7 (=550) = 1918.375
        assertEquals(144, r.proteinG);            // 1918 × 0.30 / 4 = 143.85
        assertEquals(192, r.carbG);               // 1918 × 0.40 / 4 = 191.8
        assertEquals(64, r.fatG);                 // 1918 × 0.30 / 9 = 63.93
        assertEquals(2300, r.waterMl);            // 35 × 65 = 2275 -> làm tròn 50 = 2300
        assertFalse(r.raisedToMinimum);
    }

    /** 2. Nữ chạm mức tối thiểu: 30t, 155cm, 48kg, ít vận động, giảm 0.75 kg/tuần. */
    @Test
    public void female_sedentary_fastLose_raisedToMinimum1200() {
        Result r = calc(Gender.FEMALE, 30, 155, 48, ActivityLevel.SEDENTARY, GoalType.LOSE, 0.75);
        assertEquals(1137.75, r.bmr, EPS);        // 480 + 968.75 − 150 − 161
        assertEquals(1365.3, r.tdee, EPS);        // 1137.75 × 1.2
        assertEquals(615.3, r.rawTargetKcal, EPS);// thâm hụt bị giới hạn 750 (0.75×1100=825 > 750)
        assertEquals(1200, r.targetKcal);         // nâng lên mức tối thiểu của nữ
        assertTrue(r.raisedToMinimum);
    }

    /** 3. Mức sàn là BMR khi BMR cao hơn mức tối thiểu: nam 30t, 180cm, 100kg, ít vận động, giảm 0.75. */
    @Test
    public void male_heavy_lose_flooredAtBmr() {
        Result r = calc(Gender.MALE, 30, 180, 100, ActivityLevel.SEDENTARY, GoalType.LOSE, 0.75);
        assertEquals(1980.0, r.bmr, EPS);         // 1000 + 1125 − 150 + 5
        assertEquals(2376.0, r.tdee, EPS);        // × 1.2
        assertEquals(1626.0, r.rawTargetKcal, EPS);// 2376 − 750
        assertEquals(1980, r.targetKcal);         // không thấp hơn BMR
        assertTrue(r.raisedToMinimum);
    }

    /** 4. Nữ duy trì, vận động nhẹ: 40t, 160cm, 55kg. */
    @Test
    public void female_light_maintain() {
        Result r = calc(Gender.FEMALE, 40, 160, 55, ActivityLevel.LIGHT, GoalType.MAINTAIN, 0);
        assertEquals(1189.0, r.bmr, EPS);         // 550 + 1000 − 200 − 161
        assertEquals(1634.875, r.tdee, EPS);      // × 1.375
        assertEquals(1635, r.targetKcal);         // duy trì = TDEE
        assertEquals(82, r.proteinG);             // 1635 × 0.20 / 4 = 81.75
        assertEquals(204, r.carbG);               // 1635 × 0.50 / 4 = 204.4
        assertEquals(55, r.fatG);                 // 1635 × 0.30 / 9 = 54.5 -> 55
    }

    /** 5. Nam tăng cân, vận động rất nhiều: 22t, 175cm, 60kg. */
    @Test
    public void male_veryActive_gain_plus300() {
        Result r = calc(Gender.MALE, 22, 175, 60, ActivityLevel.VERY_ACTIVE, GoalType.GAIN, 0);
        assertEquals(1588.75, r.bmr, EPS);        // 600 + 1093.75 − 110 + 5
        assertEquals(3018.625, r.tdee, EPS);      // × 1.9
        assertEquals(3319, r.targetKcal);         // + 300 = 3318.625
    }

    /** 6. Nam tăng cơ, vận động nhiều: 28t, 178cm, 72kg; macro 30/45/25. */
    @Test
    public void male_active_muscle_plus250_andMacroSplit() {
        Result r = calc(Gender.MALE, 28, 178, 72, ActivityLevel.ACTIVE, GoalType.MUSCLE, 0);
        assertEquals(1697.5, r.bmr, EPS);         // 720 + 1112.5 − 140 + 5
        assertEquals(2928.19, r.tdee, EPS);       // × 1.725 = 2928.1875
        assertEquals(3178, r.targetKcal);         // + 250 = 3178.19
        assertEquals(238, r.proteinG);            // 3178 × 0.30 / 4 = 238.35
        assertEquals(358, r.carbG);               // 3178 × 0.45 / 4 = 357.5 -> 358
        assertEquals(88, r.fatG);                 // 3178 × 0.25 / 9 = 88.3
    }

    /** 7. Giá trị biên BMI theo WHO. */
    @Test
    public void bmiCategory_boundaries() {
        assertEquals("thiếu cân", CalorieCalculator.bmiCategory(18.49));
        assertEquals("bình thường", CalorieCalculator.bmiCategory(18.5));
        assertEquals("bình thường", CalorieCalculator.bmiCategory(24.99));
        assertEquals("thừa cân", CalorieCalculator.bmiCategory(25.0));
        assertEquals("béo phì", CalorieCalculator.bmiCategory(30.0));
    }

    /** 8. Tính tuổi đúng quanh ngày sinh nhật. */
    @Test
    public void ageOn_birthdayBoundary() {
        assertEquals(25, CalorieCalculator.ageOn(2001, 3, 15, 2026, 3, 15));  // đúng sinh nhật
        assertEquals(24, CalorieCalculator.ageOn(2001, 3, 15, 2026, 3, 14));  // còn 1 ngày
        assertEquals(17, CalorieCalculator.ageOn(2008, 12, 31, 2026, 10, 9));
    }

    /** 9. BR10: dưới 18 tuổi / mang thai / bệnh lý không được chọn giảm cân. */
    @Test
    public void canChooseLose_rules() {
        assertTrue(CalorieCalculator.canChooseLose(18, false, false));
        assertFalse(CalorieCalculator.canChooseLose(17, false, false));
        assertFalse(CalorieCalculator.canChooseLose(30, true, false));
        assertFalse(CalorieCalculator.canChooseLose(30, false, true));
    }

    /** 10. Cảnh báo tốc độ giảm nhanh và người dưới 18 tuổi. */
    @Test
    public void warnings_fastPace_and_minor() {
        Result fast = calc(Gender.MALE, 25, 170, 80, ActivityLevel.ACTIVE, GoalType.LOSE, 0.75);
        assertTrue(fast.warnings.stream().anyMatch(w -> w.contains("0,75 kg/tuần")));
        Result minor = calc(Gender.FEMALE, 16, 158, 50, ActivityLevel.LIGHT, GoalType.MAINTAIN, 0);
        assertTrue(minor.warnings.stream().anyMatch(w -> w.contains("dưới 18 tuổi")));
    }

    /** 11. Làm tròn nước tới 50 ml: 57 kg × 35 = 1995 -> 2000; 50 kg -> 1750. */
    @Test
    public void water_roundedTo50ml() {
        assertEquals(2000, calc(Gender.FEMALE, 30, 160, 57, ActivityLevel.LIGHT, GoalType.MAINTAIN, 0).waterMl);
        assertEquals(1750, calc(Gender.FEMALE, 30, 160, 50, ActivityLevel.LIGHT, GoalType.MAINTAIN, 0).waterMl);
    }

    /** 12–14. Đầu vào ngoài giới hạn hợp lý bị từ chối (BR04). */
    @Test(expected = IllegalArgumentException.class)
    public void rejects_heightTooSmall() {
        calc(Gender.MALE, 25, 99, 65, ActivityLevel.MODERATE, GoalType.MAINTAIN, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejects_ageTooYoung() {
        calc(Gender.MALE, 12, 150, 40, ActivityLevel.MODERATE, GoalType.MAINTAIN, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejects_missingActivity() {
        calc(Gender.MALE, 25, 170, 65, null, GoalType.MAINTAIN, 0);
    }
}
