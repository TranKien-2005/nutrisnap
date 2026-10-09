package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;

import com.example.nutrisnap.utils.DateUtils;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;

/** Ngày giờ theo giờ Việt Nam, đặc biệt quanh nửa đêm (backend trả UTC). */
public class DateUtilsTest {

    private static final LocalDate D = LocalDate.of(2026, 10, 10);

    @Test
    public void mealAt0001Vietnam_isSameDay_evenThoughUtcIsPreviousDay() {
        // 00:01 ngày 10/10 giờ VN = 17:01 ngày 09/10 UTC (backend trả dạng này)
        assertEquals(D, DateUtils.localDateOf("2026-10-09T17:01:00+00:00"));
        assertEquals("00:01", DateUtils.timeOf("2026-10-09T17:01:00+00:00"));
    }

    @Test
    public void mealAt2359Vietnam_staysOnThatDay() {
        assertEquals(D, DateUtils.localDateOf("2026-10-10T16:59:59+00:00"));     // 23:59:59 VN
        assertEquals(D.plusDays(1), DateUtils.localDateOf("2026-10-10T17:00:00+00:00"));   // 00:00 VN hôm sau
    }

    @Test
    public void sendsIsoWithVietnamOffset() {
        assertEquals("2026-10-10T00:01:00+07:00", DateUtils.toIso(D, LocalTime.of(0, 1)));
        assertEquals("2026-10-10T23:59:00+07:00", DateUtils.toIso(D, LocalTime.of(23, 59)));
        long ms = DateUtils.toEpochMillis(D, LocalTime.of(12, 15));
        assertEquals("2026-10-10T12:15:00+07:00", DateUtils.toIso(ms));
    }

    @Test
    public void apiDateFormatIsYyyyMmDd() {
        assertEquals("2026-10-10", DateUtils.toApi(D));
        assertEquals(D, DateUtils.fromApi("2026-10-10"));
    }

    @Test
    public void datePickerUsesUtcMidnight_roundTripNoOffByOne() {
        long ms = DateUtils.toPickerMillis(D);
        assertEquals(1791590400000L, ms);                 // 2026-10-10T00:00:00Z
        assertEquals(D, DateUtils.fromPickerMillis(ms));
    }

    @Test
    public void vietnameseDayLabels() {
        assertEquals("Hôm nay, 10/10/2026", DateUtils.dayLabel(D, D));
        assertEquals("Hôm qua, 09/10/2026", DateUtils.dayLabel(D.minusDays(1), D));
        assertEquals("Thứ Năm, 08/10/2026", DateUtils.dayLabel(D.minusDays(2), D));
        assertEquals("Thứ Bảy, 10/10/2026", DateUtils.weekdayLabel(D));
    }
}
