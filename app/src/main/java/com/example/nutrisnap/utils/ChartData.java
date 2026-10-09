package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.StatsModels.DayStat;
import com.example.nutrisnap.data.model.StatsModels.WaterRangeDay;
import com.example.nutrisnap.data.model.StatsModels.WeightDay;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Chuyển dữ liệu backend thành ĐIỂM BIỂU ĐỒ (Java thuần, không phụ thuộc MPAndroidChart nên unit test được).
 * Màn hình chỉ việc đổi các điểm này sang Entry / BarEntry của thư viện.
 *
 * Quy ước:
 * - Trục x = vị trí ngày trong khoảng (0, 1, 2...), KHÔNG phải số thứ tự điểm: ngày thiếu dữ liệu vẫn giữ chỗ,
 *   khoảng cách thời gian trên biểu đồ luôn đúng.
 * - Ngày KHÔNG ghi (logged = false): KHÔNG có cột (không vẽ như 0 kcal), được liệt kê riêng để ghi chú "không ghi".
 * - Ngày ghi 0 kcal (logged = true, kcal = 0): CÓ cột giá trị 0 và nằm trong danh sách zeroLogged để ghi chú.
 * - Đường mục tiêu dùng mục tiêu CỦA TỪNG NGÀY (backend trả), ngắt đoạn ở ngày chưa có mục tiêu.
 */
public final class ChartData {

    private static final String[] WEEKDAY_SHORT = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
    private static final DateTimeFormatter DM = DateTimeFormatter.ofPattern("dd/MM", Locale.US);
    public static final int SHORT_RANGE_DAYS = 10;   // ≤ 10 ngày: nhãn có thứ, hiện giá trị trên cột

    private static final java.util.Locale VI = new java.util.Locale("vi", "VN");

    /** 1 chữ số thập phân kiểu Việt Nam: 55.9 -> "55,9". */
    public static String dec1(double v) {
        return String.format(VI, "%.1f", v);
    }

    /** Có dấu, dùng dấu trừ thật: -0.6 -> "−0,6 kg". */
    public static String signedKg(double v) {
        return String.format(VI, "%+.1f kg", v).replace("-", "−");
    }

    /** Số nguyên có dấu chấm hàng nghìn: 2500 -> "2.500". */
    public static String int0(double v) {
        return String.format(VI, "%,.0f", v);
    }

    private ChartData() { }

    /** Một cột. */
    public static final class Bar {
        public final int x;
        public final float value;
        @Nullable public final String status;   // on_target | over | under | no_goal (calo); null với nước

        Bar(int x, float value, @Nullable String status) {
            this.x = x;
            this.value = value;
            this.status = status;
        }
    }

    /** Một điểm (đường mục tiêu, cân nặng). */
    public static final class Point {
        public final float x, y;

        Point(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    public static final class BarSeries {
        public final List<Bar> bars = new ArrayList<>();
        public final List<List<Point>> goalSegments = new ArrayList<>();   // đường mục tiêu, có thể nhiều đoạn
        public final List<Integer> notLogged = new ArrayList<>();          // vị trí ngày không ghi
        public final List<Integer> zeroLogged = new ArrayList<>();         // vị trí ngày ghi 0
        public final List<LocalDate> dates = new ArrayList<>();
        public float maxY;
    }

    public static final class WeightSeries {
        public final List<Point> points = new ArrayList<>();
        public final List<LocalDate> dates = new ArrayList<>();   // mọi ngày trong khoảng (để đặt nhãn trục x)
        @Nullable public Float target;
        public float minY, maxY;
    }

    // ---------- Calo ----------

    @NonNull
    public static BarSeries calories(@NonNull List<DayStat> days) {
        BarSeries s = new BarSeries();
        List<Point> seg = null;
        for (int i = 0; i < days.size(); i++) {
            DayStat d = days.get(i);
            s.dates.add(LocalDate.parse(d.date));
            if (d.logged) {
                s.bars.add(new Bar(i, (float) d.kcal, d.status));
                if (d.kcal == 0) s.zeroLogged.add(i);
                s.maxY = Math.max(s.maxY, (float) d.kcal);
            } else {
                s.notLogged.add(i);
            }
            seg = addGoal(s, seg, i, d.goal != null ? (float) d.goal.kcal : null);
        }
        return s;
    }

    // ---------- Nước ----------

    @NonNull
    public static BarSeries water(@NonNull List<WaterRangeDay> days) {
        BarSeries s = new BarSeries();
        List<Point> seg = null;
        for (int i = 0; i < days.size(); i++) {
            WaterRangeDay d = days.get(i);
            s.dates.add(LocalDate.parse(d.date));
            if (d.totalMl > 0) {
                s.bars.add(new Bar(i, d.totalMl, null));
                s.maxY = Math.max(s.maxY, d.totalMl);
            } else {
                s.notLogged.add(i);
            }
            seg = addGoal(s, seg, i, d.goalMl != null ? (float) d.goalMl : null);
        }
        return s;
    }

    /** Đường mục tiêu dạng bậc: mỗi ngày một đoạn ngang [x − 0,45; x + 0,45]; ngày không có mục tiêu thì ngắt. */
    @Nullable
    private static List<Point> addGoal(BarSeries s, @Nullable List<Point> seg, int x, @Nullable Float goal) {
        if (goal == null) return null;
        if (seg == null) {
            seg = new ArrayList<>();
            s.goalSegments.add(seg);
        }
        seg.add(new Point(x - 0.45f, goal));
        seg.add(new Point(x + 0.45f, goal));
        s.maxY = Math.max(s.maxY, goal);
        return seg;
    }

    // ---------- Cân nặng ----------

    /** Mỗi ngày có cân 1 điểm (lần ghi cuối của ngày), x = số ngày tính từ `from`; ngày không cân thì không có điểm. */
    @NonNull
    public static WeightSeries weight(@NonNull List<WeightDay> days, @NonNull LocalDate from, @NonNull LocalDate to,
                                      @Nullable Double target) {
        WeightSeries s = new WeightSeries();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) s.dates.add(d);
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (WeightDay d : days) {
            float x = ChronoUnit.DAYS.between(from, LocalDate.parse(d.date));
            s.points.add(new Point(x, (float) d.weightKg));
            min = Math.min(min, (float) d.weightKg);
            max = Math.max(max, (float) d.weightKg);
        }
        if (target != null) {
            s.target = target.floatValue();
            min = Math.min(min, s.target);
            max = Math.max(max, s.target);
        }
        if (min == Float.MAX_VALUE) {   // chưa có điểm nào
            min = 0;
            max = 1;
        }
        s.minY = (float) Math.floor(min - 1);
        s.maxY = (float) Math.ceil(max + 1);
        return s;
    }

    // ---------- Nhãn ----------

    /** Nhãn trục ngày tiếng Việt: khoảng ngắn "T6 09", khoảng dài "09/10". */
    @NonNull
    public static String dayLabel(@NonNull LocalDate d, int rangeDays) {
        return rangeDays <= SHORT_RANGE_DAYS
                ? WEEKDAY_SHORT[d.getDayOfWeek().getValue() - 1] + " " + String.format(Locale.US, "%02d", d.getDayOfMonth())
                : d.format(DM);
    }

    /** "09/10, 16/10" cho ghi chú các ngày không ghi / ghi 0 kcal. */
    @NonNull
    public static String dateList(@NonNull List<Integer> indexes, @NonNull List<LocalDate> dates) {
        StringBuilder sb = new StringBuilder();
        for (int i : indexes) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(dates.get(i).format(DM));
        }
        return sb.toString();
    }
}
