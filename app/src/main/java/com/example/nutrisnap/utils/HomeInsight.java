package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;

import com.example.nutrisnap.data.model.MealModels.DailyStats;

import java.util.Locale;

/**
 * Câu nhận xét ngắn trên trang chủ (U11) theo QUY TẮC CỐ ĐỊNH, không gọi AI: nhanh, không tốn hạn mức,
 * luôn giống nhau với cùng số liệu (dễ kiểm thử). Thứ tự ưu tiên từ trên xuống, chỉ hiện một câu.
 * Mọi số lấy từ /stats/daily (backend), app không tự cộng.
 */
public final class HomeInsight {

    private static final Locale VI = new Locale("vi", "VN");

    private HomeInsight() { }

    @NonNull
    public static String build(@NonNull DailyStats s, int hourOfDay) {
        if (s.goal == null) {
            return "Bạn chưa đặt mục tiêu. Vào Hồ sơ để thiết lập, NutriSnap sẽ tính lượng calo phù hợp.";
        }
        if (s.mealCount == 0) {
            return hourOfDay < 11
                    ? "Chưa ghi bữa nào hôm nay. Bắt đầu bằng bữa sáng nhé!"
                    : "Chưa ghi bữa nào hôm nay. Bấm \"Chụp món\" để ghi bữa ăn.";
        }
        double overKcal = s.over != null ? s.over.kcal : 0;
        if (overKcal > 0) {
            return String.format(VI, "Bạn đã vượt mục tiêu %,d kcal. Bữa sau nên ưu tiên rau xanh, món luộc / hấp, ít dầu mỡ.",
                    Math.round(overKcal));
        }
        // Thiếu protein: còn > 40% mục tiêu protein khi đã qua 15 giờ
        if (s.goal.protein != null && s.goal.protein > 0 && s.remaining != null && hourOfDay >= 15
                && s.remaining.protein > 0.4 * s.goal.protein) {
            return String.format(VI, "Bạn còn thiếu khoảng %d g protein. Có thể thêm trứng, đậu phụ, cá hoặc thịt nạc.",
                    Math.round(s.remaining.protein));
        }
        double remainingKcal = s.remaining != null ? s.remaining.kcal : 0;
        if (s.kcalPercent != null && s.kcalPercent >= 90) {
            return String.format(VI, "Sắp đạt mục tiêu: còn %,d kcal cho hôm nay.", Math.round(remainingKcal));
        }
        return String.format(VI, "Còn %,d kcal cho hôm nay. Giữ nhịp độ nhé!", Math.round(remainingKcal));
    }
}
