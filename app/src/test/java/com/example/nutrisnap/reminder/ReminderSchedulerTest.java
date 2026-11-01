package com.example.nutrisnap.reminder;

import static org.junit.Assert.assertEquals;

import java.time.LocalDateTime;
import org.junit.Test;

public class ReminderSchedulerTest {
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 11, 1, 12, 0);

    @Test public void laterTodayFiresToday() {
        assertEquals(90, ReminderScheduler.minutesUntilNext(NOON, 13 * 60 + 30, false));
    }
    @Test public void passedTimeMovesToTomorrow() {
        assertEquals(23 * 60, ReminderScheduler.minutesUntilNext(NOON, 11 * 60, false));
    }
    @Test public void exactlyNowDoesNotFireTwice() {
        assertEquals(24 * 60, ReminderScheduler.minutesUntilNext(NOON, 12 * 60, false));
    }
    @Test public void weeklyMovesSevenDays() {
        assertEquals(7 * 24 * 60 - 60, ReminderScheduler.minutesUntilNext(NOON, 11 * 60, true));
    }
}
