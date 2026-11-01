package com.example.nutrisnap;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.repository.AccountRepository;
import com.example.nutrisnap.ui.settings.BadgesActivity;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Hiển thị thành tích bằng dữ liệu tổng hợp, không gọi mạng. */
@RunWith(AndroidJUnit4.class)
public class BadgesScreenTest {
    private AccountRepository old;
    private ActivityScenario<BadgesActivity> screen;

    @Before public void before() {
        old = ServiceLocator.account();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ServiceLocator.setAccountForTest(new AccountRepository(null) {
                @Override public void streak(ApiCall.Listener<JsonObject> listener) {
                    listener.onResult(Resource.success(JsonParser.parseString("{current_streak:3,longest_streak:9,logged_days:12,badges:["
                            + "{id:'first_meal',progress:1,target:1,earned:true},{id:'streak_30',progress:9,target:30,earned:false}]}").getAsJsonObject()));
                }
            });
            TokenResponse token = new TokenResponse(); token.accessToken = "synthetic-ui-fixture"; token.refreshToken = "synthetic-ui-fixture"; token.expiresIn = 3600;
            ServiceLocator.session().saveSession(token);
        });
    }
    @After public void after() {
        if (screen != null) screen.close();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { ServiceLocator.session().clear(); ServiceLocator.setAccountForTest(old); });
    }
    @Test public void showsStreakEarnedAndProgress() {
        screen = ActivityScenario.launch(BadgesActivity.class);
        onView(withText(R.string.badge_first_meal)).perform(scrollTo()).check(matches(isDisplayed()));
        onView(org.hamcrest.Matchers.allOf(withText(R.string.badge_earned), androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility(androidx.test.espresso.matcher.ViewMatchers.Visibility.VISIBLE)))
                .perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText(R.string.badge_streak_30)).perform(scrollTo()).check(matches(isDisplayed()));
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        onView(withText(context.getString(R.string.streak_current, 3))).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText(context.getString(R.string.badge_streak_30_desc) + "\n" + context.getString(R.string.badge_progress, 9, 30)))
                .perform(scrollTo()).check(matches(isDisplayed()));
    }
}
