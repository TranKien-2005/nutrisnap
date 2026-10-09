package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.data.model.MealModels.GoalTargets;
import com.example.nutrisnap.data.model.StatsModels.DayStat;
import com.example.nutrisnap.data.model.StatsModels.WaterRangeDay;
import com.example.nutrisnap.data.model.StatsModels.WeightDay;
import com.example.nutrisnap.utils.ChartData;
import com.example.nutrisnap.utils.WaterTally;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Dữ liệu backend -> điểm biểu đồ (đặc biệt ngày không ghi), nhãn ngày, cập nhật lạc quan của nước. */
public class ChartDataTest {

    private static final double EPS = 1e-6;

    private static DayStat day(String date, boolean logged, double kcal, Double goal, String status) {
        DayStat d = new DayStat();
        d.date = date;
        d.logged = logged;
        d.kcal = kcal;
        d.status = status;
        d.mealCount = logged ? 2 : 0;
        if (goal != null) {
            d.goal = new GoalTargets();
            d.goal.kcal = goal;
        }
        return d;
    }

    private static List<DayStat> week() {
        return Arrays.asList(
                day("2026-10-03", true, 2050, 2000.0, "on_target"),
                day("2026-10-04", false, 0, 2000.0, "not_logged"),     // KHÔNG ghi
                day("2026-10-05", true, 0, 2000.0, "under"),           // ghi 0 kcal (chỉ nước lọc)
                day("2026-10-06", true, 2600, 1700.0, "over"),         // đổi mục tiêu từ ngày này
                day("2026-10-07", true, 1650, 1700.0, "on_target"),
                day("2026-10-08", true, 900, null, "no_goal"),         // ngày chưa có mục tiêu: ngắt đường
                day("2026-10-09", true, 1800, 1700.0, "on_target"));
    }

    @Test
    public void notLoggedDayHasNoBar_zeroDayHasZeroBar() {
        ChartData.BarSeries s = ChartData.calories(week());
        assertEquals(6, s.bars.size());                       // 7 ngày, 1 ngày không ghi -> 6 cột
        for (ChartData.Bar b : s.bars) assertTrue(b.x != 1);  // vị trí 1 (04/10) không có cột
        assertEquals(Arrays.asList(1), s.notLogged);
        assertEquals(Arrays.asList(2), s.zeroLogged);
        assertEquals(0f, s.bars.get(1).value, EPS);           // cột 0 kcal ở đúng vị trí 2
        assertEquals(2, s.bars.get(1).x);
        assertEquals(2600f, s.maxY, EPS);
        assertEquals("over", s.bars.get(2).status);
    }

    @Test
    public void goalLineUsesEachDaysGoal_andBreaksWithoutGoal() {
        ChartData.BarSeries s = ChartData.calories(week());
        assertEquals(2, s.goalSegments.size());               // ngắt ở 08/10 (chưa có mục tiêu)
        List<ChartData.Point> first = s.goalSegments.get(0);
        assertEquals(10, first.size());                       // 5 ngày × 2 điểm (kể cả ngày không ghi vẫn có mục tiêu)
        assertEquals(2000f, first.get(0).y, EPS);
        assertEquals(1700f, first.get(6).y, EPS);             // ngày 06/10 dùng mục tiêu MỚI
        assertEquals(-0.45f, first.get(0).x, EPS);
        assertEquals(6.45f, s.goalSegments.get(1).get(1).x, EPS);
    }

    @Test
    public void vietnameseDayLabels() {
        LocalDate d = LocalDate.of(2026, 10, 9);              // Thứ Sáu
        assertEquals("T6 09", ChartData.dayLabel(d, 7));
        assertEquals("CN 11", ChartData.dayLabel(d.plusDays(2), 7));
        assertEquals("09/10", ChartData.dayLabel(d, 30));
        ChartData.BarSeries s = ChartData.calories(week());
        assertEquals("04/10", ChartData.dateList(s.notLogged, s.dates));
    }

    @Test
    public void waterBarsAndGoal() {
        List<WaterRangeDay> days = new ArrayList<>();
        int[] ml = {1500, 0, 2250};
        for (int i = 0; i < 3; i++) {
            WaterRangeDay w = new WaterRangeDay();
            w.date = LocalDate.of(2026, 10, 7 + i).toString();
            w.totalMl = ml[i];
            w.goalMl = 2000;
            days.add(w);
        }
        ChartData.BarSeries s = ChartData.water(days);
        assertEquals(2, s.bars.size());
        assertEquals(Arrays.asList(1), s.notLogged);
        assertEquals(1, s.goalSegments.size());
        assertEquals(2250f, s.maxY, EPS);
    }

    @Test
    public void weightPointsPlacedByDate_withTarget() {
        LocalDate from = LocalDate.of(2026, 9, 10), to = LocalDate.of(2026, 10, 9);
        WeightDay a = new WeightDay();
        a.date = "2026-09-10";
        a.weightKg = 57.5;
        WeightDay b = new WeightDay();
        b.date = "2026-09-20";
        b.weightKg = 56.8;
        ChartData.WeightSeries s = ChartData.weight(Arrays.asList(a, b), from, to, 55.0);
        assertEquals(30, s.dates.size());
        assertEquals(0f, s.points.get(0).x, EPS);
        assertEquals(10f, s.points.get(1).x, EPS);            // cách 10 ngày, không phải điểm thứ 2
        assertEquals(55f, s.target, EPS);
        assertEquals(54f, s.minY, EPS);
        assertEquals(59f, s.maxY, EPS);
        assertNull(ChartData.weight(new ArrayList<>(), from, to, null).target);
    }

    @Test
    public void vietnameseNumberFormat() {
        assertEquals("55,9", ChartData.dec1(55.9));
        assertEquals("−0,6 kg", ChartData.signedKg(-0.6));    // dấu trừ thật, phẩy thập phân
        assertEquals("+1,2 kg", ChartData.signedKg(1.2));
        assertEquals("2.500", ChartData.int0(2500));
    }

    // ---------- Cập nhật lạc quan ----------

    @Test
    public void waterTally_optimisticAddConfirmAndRevert() {
        WaterTally t = new WaterTally(1000);
        long a = t.addPending(200, 0);
        assertEquals(1200, t.displayTotal());                 // tăng NGAY khi bấm
        t.confirm(a, 1200);                                   // backend trả tổng mới
        assertEquals(1200, t.displayTotal());
        assertFalse(t.hasPending());

        long b = t.addPending(500, 5000);
        assertEquals(1700, t.displayTotal());
        t.revert(b);                                          // mất mạng
        assertEquals(1200, t.displayTotal());                 // về đúng như trước khi bấm
    }

    @Test
    public void waterTally_blocksDoubleTap() {
        WaterTally t = new WaterTally(0);
        assertTrue(t.canAdd(200, 1000));
        t.addPending(200, 1000);
        assertFalse(t.canAdd(200, 1300));                     // chạm lần 2 sau 0,3 giây: bỏ qua
        assertTrue(t.canAdd(500, 1300));                      // lượng khác: được
        assertTrue(t.canAdd(200, 1000 + WaterTally.DEBOUNCE_MS));
    }

    @Test
    public void waterTally_removalAndServerSync() {
        WaterTally t = new WaterTally(1500);
        long r = t.removePending(250);
        assertEquals(1250, t.displayTotal());
        t.confirmRemoval(r);
        assertEquals(1250, t.serverTotal());
        long r2 = t.removePending(250);
        t.revert(r2);                                         // xóa lỗi: giữ nguyên
        assertEquals(1250, t.displayTotal());
        long p = t.addPending(200, 0);
        t.resetServerTotal(1500);                             // tải lại từ backend trong khi còn chờ
        assertEquals(1700, t.displayTotal());
        t.confirm(p, 1700);
        assertEquals(1700, t.displayTotal());
    }
}
