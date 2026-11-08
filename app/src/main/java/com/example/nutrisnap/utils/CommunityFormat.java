package com.example.nutrisnap.utils;

import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Post;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Quy tắc hiển thị cộng đồng, tách khỏi Android để kiểm thử JUnit. */
public final class CommunityFormat {
    private CommunityFormat() { }

    public static final int MAX_POST_CHARS = 2000, MAX_COMMENT_CHARS = 500, MAX_IMAGES = 4;
    public static final int MIN_APPEAL_CHARS = 10, MAX_APPEAL_CHARS = 1000;

    /** Đơn vị thời gian tương đối: JUST_NOW, MINUTES, HOURS, YESTERDAY, DAYS hoặc DATE (dd/MM/yyyy). */
    public enum Unit { JUST_NOW, MINUTES, HOURS, YESTERDAY, DAYS, DATE }

    public static final class Age {
        public final Unit unit;
        public final long value;
        public final String date;
        Age(Unit unit, long value, String date) { this.unit = unit; this.value = value; this.date = date; }
    }

    public static Age age(String iso, ZonedDateTime now) {
        ZonedDateTime t = DateUtils.parse(iso).withZoneSameInstant(DateUtils.VN);
        ZonedDateTime n = now.withZoneSameInstant(DateUtils.VN);
        long minutes = Math.max(0, Duration.between(t, n).toMinutes());
        String date = t.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        if (minutes < 1) return new Age(Unit.JUST_NOW, 0, date);
        if (minutes < 60) return new Age(Unit.MINUTES, minutes, date);
        long days = Duration.between(t.toLocalDate().atStartOfDay(DateUtils.VN), n.toLocalDate().atStartOfDay(DateUtils.VN)).toDays();
        if (days == 0) return new Age(Unit.HOURS, minutes / 60, date);
        if (days == 1) return new Age(Unit.YESTERDAY, 1, date);
        if (days < 7) return new Age(Unit.DAYS, days, date);
        return new Age(Unit.DATE, 0, date);
    }

    public static boolean canEdit(Post p) {
        return p.mine && !CommunityModels.HIDDEN.equals(p.status);
    }

    /** Khiếu nại được bài bị chặn/ẩn khi chưa có khiếu nại đang chờ hoặc đã được chấp nhận. */
    public static boolean canAppeal(Post p) {
        String a = p.appealStatus();
        return p.mine && (CommunityModels.BLOCKED.equals(p.status) || CommunityModels.HIDDEN.equals(p.status))
                && !"open".equals(a);
    }

    public static boolean canAppealComment(CommunityModels.Comment c) {
        return c.mine && (CommunityModels.BLOCKED.equals(c.status) || CommunityModels.HIDDEN.equals(c.status))
                && !"open".equals(c.appeal);
    }

    /** Bài cần chữ hoặc ảnh, chữ tối đa 2000 ký tự (đếm theo code point như backend). */
    public static boolean validPost(@Nullable String content, int images) {
        String c = content == null ? "" : content.trim();
        return (!c.isEmpty() || images > 0) && c.codePointCount(0, c.length()) <= MAX_POST_CHARS && images <= MAX_IMAGES;
    }

    public static boolean validComment(@Nullable String content) {
        String c = content == null ? "" : content.trim();
        return !c.isEmpty() && c.codePointCount(0, c.length()) <= MAX_COMMENT_CHARS;
    }

    public static boolean validAppeal(@Nullable String reason) {
        String c = reason == null ? "" : reason.trim();
        int n = c.codePointCount(0, c.length());
        return n >= MIN_APPEAL_CHARS && n <= MAX_APPEAL_CHARS;
    }

    /** "1.234" kiểu Việt cho lượt thích/bình luận; trên 9.999 rút gọn "12,3K". */
    public static String count(int n) {
        if (n < 10_000) return String.format(java.util.Locale.forLanguageTag("vi"), "%,d", n);
        return String.format(java.util.Locale.forLanguageTag("vi"), "%.1fK", n / 1000.0);
    }
}
