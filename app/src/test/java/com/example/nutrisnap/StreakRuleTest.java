package com.example.nutrisnap;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.utils.StreakRule;

import org.junit.Test;

public class StreakRuleTest {

    @Test
    public void onlyDaysBetween70And105PercentCount() {
        assertFalse(StreakRule.achieved(true, 69, 100));
        assertTrue(StreakRule.achieved(true, 70, 100));
        assertTrue(StreakRule.achieved(true, 105, 100));
        assertFalse(StreakRule.achieved(true, 106, 100));
        assertFalse(StreakRule.achieved(false, 90, 100));
        assertFalse(StreakRule.achieved(true, 90, 0));
    }

    @Test
    public void todayNotReachedYetKeepsStreakFromYesterday() {
        StreakRule r = StreakRule.of(new boolean[]{false, true, true}, true, 30, 100);
        assertEquals(2, r.streak);
        assertFalse(r.todayAchieved);
    }

    @Test
    public void reachingTodayExtendsStreak() {
        StreakRule r = StreakRule.of(new boolean[]{false, true, true}, true, 80, 100);
        assertEquals(3, r.streak);
        assertTrue(r.todayAchieved);
    }

    @Test
    public void missedYesterdayBreaksChain() {
        assertEquals(0, StreakRule.of(new boolean[]{true, true, false}, false, 0, 100).streak);
    }

    @Test
    public void overGoalIsFlaggedAndNotCounted() {
        StreakRule r = StreakRule.of(new boolean[]{true}, true, 120, 100);
        assertTrue(r.todayOver);
        assertFalse(r.todayAchieved);
        assertEquals(1, r.streak);
    }

    @Test
    public void dotsEndWithToday() {
        StreakRule r = StreakRule.of(new boolean[]{true, false, true, true}, true, 90, 100);
        assertArrayEquals(new boolean[]{false, false, true, false, true, true, true}, r.dots);
    }

    @Test
    public void nextMilestoneIsAboveCurrentStreak() {
        assertEquals(3, StreakRule.nextMilestone(0));
        assertEquals(7, StreakRule.nextMilestone(2 + 1));
        assertEquals(7, StreakRule.nextMilestone(6));
        assertEquals(14, StreakRule.nextMilestone(7));
        assertEquals(400, StreakRule.nextMilestone(365));
    }
}
