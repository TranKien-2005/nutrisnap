package com.example.nutrisnap.ui.community;

import android.content.Context;
import androidx.annotation.Nullable;
import com.example.nutrisnap.R;

/** Dịch chủ đề mặc định; giữ nguyên tên tùy chỉnh/đổi tên của quản trị viên. */
public final class CommunityTopics {
    private CommunityTopics() { }
    public static String label(Context context, @Nullable String name) {
        if (name == null) return "";
        switch (name) {
            case "Bữa ăn hằng ngày": return context.getString(R.string.cm_topic_daily_meals);
            case "Công thức": return context.getString(R.string.cm_topic_recipes);
            case "Kinh nghiệm": return context.getString(R.string.cm_topic_experiences);
            case "Hỏi đáp": return context.getString(R.string.cm_topic_questions);
            case "Thành quả": return context.getString(R.string.cm_topic_progress);
            default: return name;
        }
    }
}
