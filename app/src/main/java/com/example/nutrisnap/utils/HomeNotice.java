package com.example.nutrisnap.utils;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * Dòng thông báo đầu trang chủ: mỗi lần mở app hiện một nội dung khác, luôn dựng từ số liệu thật.
 * Mục được ghim (thông báo chưa đọc, sắp mất chuỗi) luôn hiện trước.
 */
public final class HomeNotice {

    public enum Action { NONE, NOTIFICATIONS, CAPTURE, WATER, BADGES }

    private static final String PREFS = "home_notice";
    private static final String KEY_OPENS = "opens";

    @NonNull public final String kind;
    @NonNull public final String text;
    @NonNull public final Action action;
    public final boolean pinned;

    public HomeNotice(@NonNull String kind, @NonNull String text, @NonNull Action action, boolean pinned) {
        this.kind = kind;
        this.text = text;
        this.action = action;
        this.pinned = pinned;
    }

    /** Giữ mục đang hiện nếu vẫn còn (số liệu đổi thì chữ cập nhật, không nhảy sang mục khác trong cùng lần mở). */
    @Nullable
    public static HomeNotice pick(@NonNull List<HomeNotice> items, int opens, @Nullable String currentKind) {
        if (items.isEmpty()) return null;
        for (HomeNotice item : items) {
            if (item.pinned) return item;
        }
        if (currentKind != null) {
            for (HomeNotice item : items) {
                if (item.kind.equals(currentKind)) return item;
            }
        }
        return items.get(Math.floorMod(opens, items.size()));
    }

    public static int opens(@NonNull Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_OPENS, 0);
    }

    public static void countOpen(@NonNull Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_OPENS, opens(context) + 1).apply();
    }
}
