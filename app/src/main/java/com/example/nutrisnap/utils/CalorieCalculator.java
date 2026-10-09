package com.example.nutrisnap.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * U04: tính BMI, BMR, TDEE, mục tiêu calo, macro và nước uống (quy tắc BR05–BR11, docs/01).
 * Lớp thuần Java (không dùng Android) để kiểm thử bằng JUnit trên máy tính.
 */
public final class CalorieCalculator {

    public enum Gender { MALE, FEMALE }

    /** Hệ số hoạt động (BR06). apiValue là giá trị lưu ở CSDL. */
    public enum ActivityLevel {
        SEDENTARY(1.2, "sedentary"),
        LIGHT(1.375, "light"),
        MODERATE(1.55, "moderate"),
        ACTIVE(1.725, "active"),
        VERY_ACTIVE(1.9, "very_active");

        public final double factor;
        public final String apiValue;

        ActivityLevel(double factor, String apiValue) {
            this.factor = factor;
            this.apiValue = apiValue;
        }

        public static ActivityLevel fromApi(String v) {
            for (ActivityLevel a : values()) if (a.apiValue.equals(v)) return a;
            return null;
        }
    }

    /** Mục tiêu và tỷ lệ macro theo % calo: protein / carb / fat (BR09). */
    public enum GoalType {
        LOSE("lose", 0.30, 0.40, 0.30),
        MAINTAIN("maintain", 0.20, 0.50, 0.30),
        GAIN("gain", 0.20, 0.55, 0.25),
        MUSCLE("muscle", 0.30, 0.45, 0.25);

        public final String apiValue;
        public final double proteinPct, carbPct, fatPct;

        GoalType(String apiValue, double p, double c, double f) {
            this.apiValue = apiValue;
            this.proteinPct = p;
            this.carbPct = c;
            this.fatPct = f;
        }

        public static GoalType fromApi(String v) {
            for (GoalType g : values()) if (g.apiValue.equals(v)) return g;
            return null;
        }
    }

    // ----- Hằng số nghiệp vụ -----
    public static final double KCAL_PER_KG_BODY_FAT = 7700;   // ~7700 kcal cho 1 kg mỡ cơ thể
    public static final double MAX_DEFICIT = 750;             // giảm tối đa 750 kcal/ngày (BR07)
    public static final double GAIN_SURPLUS = 300;
    public static final double MUSCLE_SURPLUS = 250;
    public static final double MIN_KCAL_MALE = 1500;          // BR08
    public static final double MIN_KCAL_FEMALE = 1200;
    public static final double WATER_ML_PER_KG = 35;          // BR11
    public static final double FAST_PACE_WARNING = 0.75;      // kg/tuần

    private CalorieCalculator() { }

    // ===================== Các công thức cơ bản =====================

    /** BMI = cân nặng (kg) / chiều cao (m)^2. */
    public static double bmi(double weightKg, double heightCm) {
        double m = heightCm / 100.0;
        return weightKg / (m * m);
    }

    /** Phân loại BMI theo WHO (người trưởng thành). */
    public static String bmiCategory(double bmi) {
        if (bmi < 18.5) return "thiếu cân";
        if (bmi < 25) return "bình thường";
        if (bmi < 30) return "thừa cân";
        return "béo phì";
    }

    /** BMR theo Mifflin-St Jeor (BR05): nam +5, nữ −161. */
    public static double bmr(Gender gender, double weightKg, double heightCm, int age) {
        double base = 10 * weightKg + 6.25 * heightCm - 5 * age;
        return gender == Gender.MALE ? base + 5 : base - 161;
    }

    /** TDEE = BMR × hệ số hoạt động (BR06). */
    public static double tdee(double bmr, ActivityLevel level) {
        return bmr * level.factor;
    }

    /** Tuổi tròn tại một ngày (chưa tới sinh nhật năm nay thì trừ 1). Tháng tính từ 1. */
    public static int ageOn(int birthYear, int birthMonth, int birthDay, int year, int month, int day) {
        int age = year - birthYear;
        if (month < birthMonth || (month == birthMonth && day < birthDay)) age--;
        return age;
    }

    /** BR10: người dưới 18 tuổi, đang mang thai / cho con bú, có bệnh lý không được chọn giảm cân. */
    public static boolean canChooseLose(int age, boolean pregnantOrBreastfeeding, boolean hasCondition) {
        return age >= 18 && !pregnantOrBreastfeeding && !hasCondition;
    }

    public static double minKcal(Gender gender) {
        return gender == Gender.MALE ? MIN_KCAL_MALE : MIN_KCAL_FEMALE;
    }

    // ===================== Tính trọn gói =====================

    public static final class Input {
        public Gender gender;
        public int age;
        public double heightCm;
        public double weightKg;
        public ActivityLevel activity;
        public GoalType goal;
        public double paceKgPerWeek;      // chỉ dùng khi goal = LOSE

        public Input(Gender gender, int age, double heightCm, double weightKg,
                     ActivityLevel activity, GoalType goal, double paceKgPerWeek) {
            this.gender = gender;
            this.age = age;
            this.heightCm = heightCm;
            this.weightKg = weightKg;
            this.activity = activity;
            this.goal = goal;
            this.paceKgPerWeek = paceKgPerWeek;
        }
    }

    public static final class Result {
        public final double bmi, bmr, tdee;
        public final double rawTargetKcal;      // trước khi áp mức tối thiểu
        public final int targetKcal;            // đã làm tròn, đã áp mức tối thiểu
        public final boolean raisedToMinimum;   // true: đã nâng lên mức an toàn (BR08)
        public final int proteinG, carbG, fatG, waterMl;
        public final List<String> warnings;

        Result(double bmi, double bmr, double tdee, double rawTargetKcal, int targetKcal, boolean raised,
               int proteinG, int carbG, int fatG, int waterMl, List<String> warnings) {
            this.bmi = bmi;
            this.bmr = bmr;
            this.tdee = tdee;
            this.rawTargetKcal = rawTargetKcal;
            this.targetKcal = targetKcal;
            this.raisedToMinimum = raised;
            this.proteinG = proteinG;
            this.carbG = carbG;
            this.fatG = fatG;
            this.waterMl = waterMl;
            this.warnings = Collections.unmodifiableList(warnings);
        }
    }

    /**
     * Tính toàn bộ chỉ số. Ném IllegalArgumentException nếu đầu vào ngoài giới hạn hợp lý (BR04).
     */
    public static Result calculate(Input in) {
        if (in.gender == null || in.activity == null || in.goal == null) {
            throw new IllegalArgumentException("Thiếu giới tính, mức vận động hoặc mục tiêu");
        }
        if (in.heightCm < 100 || in.heightCm > 250) throw new IllegalArgumentException("Chiều cao phải từ 100 đến 250 cm");
        if (in.weightKg < 25 || in.weightKg > 300) throw new IllegalArgumentException("Cân nặng phải từ 25 đến 300 kg");
        if (in.age < 13 || in.age > 100) throw new IllegalArgumentException("Tuổi phải từ 13 đến 100");
        if (in.paceKgPerWeek < 0 || in.paceKgPerWeek > 1) throw new IllegalArgumentException("Tốc độ phải từ 0 đến 1 kg/tuần");

        List<String> warnings = new ArrayList<>();
        double bmi = bmi(in.weightKg, in.heightCm);
        double bmr = bmr(in.gender, in.weightKg, in.heightCm, in.age);
        double tdee = tdee(bmr, in.activity);

        // BR07: điều chỉnh theo mục tiêu
        double raw;
        switch (in.goal) {
            case LOSE:
                double deficit = in.paceKgPerWeek * KCAL_PER_KG_BODY_FAT / 7;
                if (deficit > MAX_DEFICIT) {
                    deficit = MAX_DEFICIT;
                    warnings.add("Tốc độ giảm đã được giới hạn ở mức thâm hụt 750 kcal/ngày");
                }
                if (in.paceKgPerWeek >= FAST_PACE_WARNING) {
                    warnings.add("Giảm từ 0,75 kg/tuần trở lên là khá nhanh, nên hỏi ý kiến chuyên gia");
                }
                raw = tdee - deficit;
                break;
            case GAIN:
                raw = tdee + GAIN_SURPLUS;
                break;
            case MUSCLE:
                raw = tdee + MUSCLE_SURPLUS;
                break;
            default:
                raw = tdee;
        }

        // BR08: không thấp hơn mức tối thiểu theo giới tính và không thấp hơn BMR
        double floor = Math.max(minKcal(in.gender), bmr);
        boolean raised = raw < floor;
        double target = raised ? floor : raw;
        if (raised) {
            warnings.add("Mức calo đã được nâng lên " + Math.round(target) + " kcal để đảm bảo an toàn");
        }
        if (in.age < 18) {
            warnings.add("Người dưới 18 tuổi nên hỏi ý kiến bác sĩ hoặc chuyên gia dinh dưỡng");
        }

        int targetKcal = (int) Math.round(target);
        // BR09: gram = kcal × % / 4 (protein, carb) hoặc / 9 (fat)
        int protein = (int) Math.round(targetKcal * in.goal.proteinPct / 4);
        int carb = (int) Math.round(targetKcal * in.goal.carbPct / 4);
        int fat = (int) Math.round(targetKcal * in.goal.fatPct / 9);
        // BR11: nước = 35 ml × kg, làm tròn tới 50 ml
        int water = (int) (Math.round(in.weightKg * WATER_ML_PER_KG / 50.0) * 50);

        return new Result(bmi, bmr, tdee, raw, targetKcal, raised, protein, carb, fat, water, warnings);
    }
}
