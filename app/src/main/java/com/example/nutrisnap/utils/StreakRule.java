package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;

/**
 * Chuỗi trang chủ: số ngày liên tiếp đạt 70–105% mục tiêu calo của chính ngày đó.
 * Hôm nay chưa đạt không làm mất chuỗi vì ngày chưa kết thúc. Số calo và mục tiêu lấy từ backend.
 */
public final class StreakRule {

    public static final double MIN_PERCENT = 70, MAX_PERCENT = 105;
    private static final int[] MILESTONES = {3, 7, 14, 30, 60, 100, 200, 365};
    public static final int DOTS = 7;

    public final int streak;
    public final boolean todayAchieved;
    public final boolean todayOver;
    /** 7 ngày gần nhất, ngày cuối là hôm nay. */
    public final boolean[] dots;

    private StreakRule(int streak, boolean todayAchieved, boolean todayOver, boolean[] dots) {
        this.streak = streak;
        this.todayAchieved = todayAchieved;
        this.todayOver = todayOver;
        this.dots = dots;
    }

    public static boolean achieved(boolean logged, double kcal, double goalKcal) {
        if (!logged || goalKcal <= 0) return false;
        double percent = kcal / goalKcal * 100;
        return percent >= MIN_PERCENT && percent <= MAX_PERCENT;
    }

    /** pastAchieved: từng ngày trước hôm nay, phần tử cuối là hôm qua. */
    @NonNull
    public static StreakRule of(@NonNull boolean[] pastAchieved, boolean logged, double kcal, double goalKcal) {
        boolean today = achieved(logged, kcal, goalKcal);
        boolean over = logged && goalKcal > 0 && kcal / goalKcal * 100 > MAX_PERCENT;
        int count = today ? 1 : 0;
        for (int i = pastAchieved.length - 1; i >= 0 && pastAchieved[i]; i--) count++;
        boolean[] dots = new boolean[DOTS];
        dots[DOTS - 1] = today;
        for (int i = 0; i < DOTS - 1; i++) {
            int fromEnd = DOTS - 2 - i;
            int past = pastAchieved.length - 1 - fromEnd;
            dots[i] = past >= 0 && pastAchieved[past];
        }
        return new StreakRule(count, today, over, dots);
    }

    /** Mốc kế tiếp lớn hơn chuỗi hiện tại. */
    public static int nextMilestone(int streak) {
        for (int m : MILESTONES) {
            if (m > streak) return m;
        }
        return (streak / 100 + 1) * 100;
    }
}
