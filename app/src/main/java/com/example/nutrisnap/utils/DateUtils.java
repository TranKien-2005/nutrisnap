package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Ngày giờ của app, dùng java.time (minSdk 24 nhờ core library desugaring).
 *
 * Quy ước thống nhất với backend:
 * - "Ngày" luôn theo giờ Việt Nam (Asia/Ho_Chi_Minh), KHÔNG theo múi giờ máy (điện thoại có thể đang ở
 *   nước ngoài hoặc đặt sai múi giờ). Gửi lên dạng yyyy-MM-dd (?date=2026-10-10).
 * - Giờ ăn gửi lên dạng ISO 8601 có múi giờ: 2026-10-10T12:15:00+07:00. Backend lưu UTC.
 * - Backend trả eaten_at ở UTC (…+00:00): đổi về giờ Việt Nam rồi mới lấy ngày / giờ để hiển thị.
 */
public final class DateUtils {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Locale VI = new Locale("vi", "VN");
    private static final DateTimeFormatter ISO_OUT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy", VI);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", VI);
    private static final String[] WEEKDAYS = {"Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ Nhật"};

    private DateUtils() { }

    public static LocalDate today() {
        return LocalDate.now(VN);
    }

    /** Ngày gửi lên backend: yyyy-MM-dd. */
    @NonNull
    public static String toApi(@NonNull LocalDate day) {
        return day.toString();
    }

    @NonNull
    public static LocalDate fromApi(@NonNull String yyyyMmDd) {
        return LocalDate.parse(yyyyMmDd);
    }

    /** Thời điểm backend trả (có múi giờ) -> giờ Việt Nam. */
    @NonNull
    public static ZonedDateTime parse(@NonNull String iso) {
        return OffsetDateTime.parse(iso).atZoneSameInstant(VN);
    }

    /** Ngày Việt Nam của một thời điểm: 2026-10-09T17:30:00+00:00 -> 2026-10-10 (00:30 giờ VN). */
    @NonNull
    public static LocalDate localDateOf(@NonNull String iso) {
        return parse(iso).toLocalDate();
    }

    /** Giờ ăn gửi lên backend từ ngày + giờ Việt Nam. */
    @NonNull
    public static String toIso(@NonNull LocalDate day, @NonNull LocalTime time) {
        return ZonedDateTime.of(day, time.withNano(0), VN).format(ISO_OUT);
    }

    @NonNull
    public static String toIso(long epochMillis) {
        return Instant.ofEpochMilli(epochMillis).atZone(VN).withNano(0).format(ISO_OUT);
    }

    public static long toEpochMillis(@NonNull LocalDate day, @NonNull LocalTime time) {
        return ZonedDateTime.of(day, time, VN).toInstant().toEpochMilli();
    }

    @NonNull
    public static ZonedDateTime fromEpochMillis(long epochMillis) {
        return Instant.ofEpochMilli(epochMillis).atZone(VN);
    }

    /**
     * MaterialDatePicker làm việc với mốc 00:00 UTC của ngày được chọn. Phải đổi qua UTC (không phải giờ VN),
     * nếu không ngày chọn sẽ bị lệch 1 ngày.
     */
    public static long toPickerMillis(@NonNull LocalDate day) {
        return day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    @NonNull
    public static LocalDate fromPickerMillis(long utcMillis) {
        return Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate();
    }

    /** "Hôm nay, 10/10/2026" · "Hôm qua, 09/10/2026" · "Thứ Năm, 08/10/2026". */
    @NonNull
    public static String dayLabel(@NonNull LocalDate day, @NonNull LocalDate today) {
        String prefix;
        if (day.equals(today)) prefix = "Hôm nay";
        else if (day.equals(today.minusDays(1))) prefix = "Hôm qua";
        else if (day.equals(today.plusDays(1))) prefix = "Ngày mai";
        else prefix = WEEKDAYS[day.getDayOfWeek().getValue() - 1];
        return prefix + ", " + day.format(DMY);
    }

    /** "Thứ Sáu, 09/10/2026" (tiêu đề trang chủ). */
    @NonNull
    public static String weekdayLabel(@NonNull LocalDate day) {
        return WEEKDAYS[day.getDayOfWeek().getValue() - 1] + ", " + day.format(DMY);
    }

    /** Giờ hiển thị "12:15" (giờ Việt Nam) từ chuỗi ISO của backend. */
    @NonNull
    public static String timeOf(@NonNull String iso) {
        return parse(iso).format(HM);
    }

    @NonNull
    public static String timeAndDate(long epochMillis) {
        ZonedDateTime t = fromEpochMillis(epochMillis);
        return t.format(HM) + ", " + t.format(DateTimeFormatter.ofPattern("dd/MM", VI));
    }
}
