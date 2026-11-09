package com.example.nutrisnap.ui.community;

import android.content.Context;
import android.content.res.ColorStateList;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;
import com.google.android.material.chip.Chip;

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

    static void bind(Chip chip, @Nullable String name, boolean filter) {
        Context context = chip.getContext();
        Tone tone = Tone.forTopic(name);
        chip.setText(name == null ? context.getString(R.string.cm_all_topics) : label(context, name));
        chip.setChipIconResource(tone.icon);
        int background = ContextCompat.getColor(context, tone.background);
        int foreground = ContextCompat.getColor(context, tone.foreground);
        ColorStateList text = ColorStateList.valueOf(foreground);
        ColorStateList fill = ColorStateList.valueOf(background);
        if (filter) {
            int[][] states = {{android.R.attr.state_checked}, {}};
            text = new ColorStateList(states, new int[]{
                    ContextCompat.getColor(context, R.color.brand_on_primary), foreground});
            fill = new ColorStateList(states, new int[]{
                    ContextCompat.getColor(context, R.color.brand_primary), background});
        }
        chip.setChipBackgroundColor(fill);
        chip.setTextColor(text);
        chip.setChipIconTint(text);
    }

    private enum Tone {
        ALL(R.drawable.ic_community, R.color.ns_surface_variant, R.color.ns_on_surface),
        DAILY(R.drawable.ic_admin_food, R.color.admin_success_bg, R.color.admin_success_fg),
        RECIPE(R.drawable.ic_edit, R.color.admin_warning_bg, R.color.admin_warning_fg),
        EXPERIENCE(R.drawable.ic_bulb_fill, R.color.cm_experience_bg, R.color.cm_experience_fg),
        QUESTION(R.drawable.ic_chat, R.color.admin_info_bg, R.color.admin_info_fg),
        PROGRESS(R.drawable.ic_medal, R.color.admin_error_bg, R.color.admin_error_fg);

        final int icon;
        final int background;
        final int foreground;

        Tone(int icon, int background, int foreground) {
            this.icon = icon;
            this.background = background;
            this.foreground = foreground;
        }

        static Tone forTopic(@Nullable String name) {
            if (name == null) return ALL;
            switch (name) {
                case "Bữa ăn hằng ngày": return DAILY;
                case "Công thức": return RECIPE;
                case "Kinh nghiệm": return EXPERIENCE;
                case "Hỏi đáp": return QUESTION;
                case "Thành quả": return PROGRESS;
                default: return ALL;
            }
        }
    }
}
