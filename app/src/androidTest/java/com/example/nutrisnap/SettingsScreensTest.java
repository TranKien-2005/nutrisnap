package com.example.nutrisnap;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isChecked;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.ui.settings.SettingsActivity;
import com.example.nutrisnap.utils.AppSettings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Màn Cài đặt không gọi mạng khi mở; xuất và xóa dữ liệu được kiểm ở tests_live/test_gd10_account_live.py. */
@RunWith(AndroidJUnit4.class)
public class SettingsScreensTest {
    private ActivityScenario<SettingsActivity> screen;

    @Before public void before() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            TokenResponse token = new TokenResponse(); token.accessToken = "synthetic-ui-fixture"; token.refreshToken = "synthetic-ui-fixture"; token.expiresIn = 3600;
            ServiceLocator.session().saveSession(token);
        });
    }
    @After public void after() {
        if (screen != null) screen.close();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            AppSettings.setNightMode(ApplicationProvider.getApplicationContext(), AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            ServiceLocator.session().clear();
        });
    }
    @Test public void opensWithAllSections() {
        screen = ActivityScenario.launch(SettingsActivity.class);
        onView(withId(R.id.chipThemeSystem)).check(matches(isChecked()));
        onView(withId(R.id.btnReminderMeal)).check(matches(withText("12:00")));
        onView(withId(R.id.btnSettingsDelete)).perform(scrollTo()).check(matches(isDisplayed()));
    }
    @Test public void darkModeIsAppliedAndRemembered() {
        screen = ActivityScenario.launch(SettingsActivity.class);
        onView(withId(R.id.chipThemeDark)).perform(click());
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppSettings.nightMode(ApplicationProvider.getApplicationContext()));
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode());
        onView(withId(R.id.chipThemeDark)).check(matches(isChecked()));
    }
    @Test public void deleteAsksForPasswordBeforeSending() {
        screen = ActivityScenario.launch(SettingsActivity.class);
        onView(withId(R.id.btnSettingsDelete)).perform(scrollTo(), click());
        onView(withText(R.string.settings_delete_title)).check(matches(isDisplayed()));
        onView(withId(android.R.id.button1)).perform(click());
        onView(withText(R.string.settings_delete_title)).check(matches(isDisplayed()));
    }
}
