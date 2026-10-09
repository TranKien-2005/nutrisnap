package com.example.nutrisnap.data.model;

import com.example.nutrisnap.data.model.MealModels.GoalTargets;
import com.example.nutrisnap.data.model.MealModels.Nutrients;

import java.util.List;

/** Thống kê (U12), nước uống (U13), cân nặng (U14): khớp backend/app/schemas/body.py. */
public final class StatsModels {

    private StatsModels() { }

    // ---------- GET /stats/range ----------

    public static class DayStat extends Nutrients {
        public String date;               // yyyy-MM-dd (giờ Việt Nam)
        public boolean logged;            // false: KHÔNG ghi bữa nào (khác ngày ghi 0 kcal)
        public int mealCount;
        public int waterMl;
        public GoalTargets goal;          // mục tiêu của CHÍNH ngày đó (null nếu chưa có)
        public String status;             // not_logged | no_goal | under | on_target | over
        public Double diffKcal;
    }

    public static class RangeResponse {
        public String fromDate;
        public String toDate;
        public double tolerancePct;
        public List<DayStat> days;
    }

    // ---------- GET /stats/summary ----------

    public static class MacroPct {
        public double protein;
        public double carb;
        public double fat;
    }

    public static class TopFood {
        public Long foodId;
        public String name;
        public int times;
        public int days;
        public double totalKcal;
    }

    public static class SummaryResponse {
        public String fromDate;
        public String toDate;
        public int daysTotal;
        public int daysLogged;
        public int daysNotLogged;
        public Nutrients totals;
        public Nutrients averagePerLoggedDay;     // chỉ chia cho ngày CÓ ghi; null nếu chưa ghi ngày nào
        public int daysWithGoal;
        public int daysOnTarget;
        public int daysOver;
        public int daysUnder;
        public Double averageGoalKcal;
        public MacroPct macroEnergyPct;           // % năng lượng, cộng = 100; null nếu chưa có
        public double tolerancePct;
        public List<TopFood> topFoods;
    }

    // ---------- Nước ----------

    public static class WaterIn {
        public int amountMl;
        public String loggedAt;

        public WaterIn(int amountMl) {
            this.amountMl = amountMl;
        }
    }

    public static class WaterLog {
        public long id;
        public int amountMl;
        public String loggedAt;
    }

    public static class WaterGoal {
        public Integer goalMl;
        public String source;             // goal | suggested | null
        public String note;
    }

    public static class WaterDay {
        public String date;
        public int totalMl;
        public List<WaterLog> entries;
        public WaterGoal goal;
        public Integer remainingMl;
    }

    public static class WaterRangeDay {
        public String date;
        public int totalMl;
        public Integer goalMl;
    }

    public static class WaterRange {
        public String fromDate;
        public String toDate;
        public List<WaterRangeDay> days;
    }

    public static class WaterGoalIn {
        public int waterMl;

        public WaterGoalIn(int waterMl) {
            this.waterMl = waterMl;
        }
    }

    // ---------- Cân nặng ----------

    public static class WeightIn {
        public double weightKg;
        public String loggedAt;
        public boolean confirmUnusual;
    }

    public static class WeightLog {
        public long id;
        public double weightKg;
        public String loggedAt;
    }

    public static class WeightChange {
        public Double previousKg;
        public String previousAt;
        public Double changeKg;
        public Double daysBetween;
        public boolean unusual;
        public String reason;
    }

    public static class GoalSuggestion {
        public boolean shouldRecalculate;
        public String reason;
        public Double currentKcal;
        public Double suggestedKcal;
        public Double diffKcal;
    }

    public static class WeightSaved {
        public WeightLog entry;
        public WeightChange change;
        public Double targetWeightKg;
        public boolean profileWeightUpdated;
        public GoalSuggestion goalSuggestion;     // CHỈ là gợi ý, backend không đổi mục tiêu
    }

    public static class WeightDay {
        public String date;
        public double weightKg;           // lần ghi cuối của ngày
        public int entries;
    }

    public static class WeightRange {
        public String fromDate;
        public String toDate;
        public List<WeightLog> entries;   // mọi lần ghi
        public List<WeightDay> days;      // 1 điểm / ngày cho biểu đồ
        public Double firstKg;
        public Double lastKg;
        public Double changeKg;
        public Double minKg;
        public Double maxKg;
        public Double targetWeightKg;
    }
}
