package com.example.nutrisnap;

import android.graphics.Bitmap;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.ui.community.*;
import org.junit.Test;
import java.io.File;
import java.io.FileOutputStream;
import java.time.ZonedDateTime;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;

/** Visual evidence and regression checks using the offline community fixture. */
public class CommunityDesignTest extends CommunityUserFlowsTest {
    @Override protected void screen(String name) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        File dir = new File(context.getExternalFilesDir(null), "community-design");
        dir.mkdirs();
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void sample() {
        repo.p.authorName = "Minh Anh";
        repo.p.content = "Bữa trưa hôm nay: một chút xanh, một chút lành mạnh. 🥗\n"
                + "Mình thử chuẩn bị bữa ăn từ tối hôm trước, vừa tiết kiệm thời gian vừa dễ giữ thói quen hơn. Còn bạn thì sao?";
        repo.p.createdAt = ZonedDateTime.now().minusMinutes(25).toOffsetDateTime().toString();
        repo.p.likeCount = 24;
        repo.p.commentCount = 3;
        repo.p.meal = new CommunityModels.Meal();
        repo.p.meal.label = "Bữa trưa cân bằng";
        repo.p.meal.kcal = 520.0;
        repo.p.meal.protein = 32.0;
        repo.p.meal.carb = 58.0;
        repo.p.meal.fat = 17.0;
        repo.comment.authorName = "Hà Linh";
        repo.comment.content = "Nhìn ngon quá! Mình cũng đang tập chuẩn bị bữa ăn mỗi ngày.";
        repo.comment.createdAt = ZonedDateTime.now().minusMinutes(8).toOffsetDateTime().toString();
    }

    @Test public void captureAllCommunityScreens() throws Exception {
        sample();
        try (ActivityScenario<CommunityListActivity> s = ActivityScenario.launch(CommunityListActivity.mine(context))) {
            s.onActivity(a -> {
                FrameLayout host = new FrameLayout(a);
                host.setId(R.id.fragmentContainer);
                a.setContentView(host);
                a.getSupportFragmentManager().beginTransaction().replace(R.id.fragmentContainer, new CommunityFragment()).commitNow();
            });
            onView(withId(R.id.cmContent)).check(matches(isDisplayed()));
            screen("01-feed");
            onView(withId(R.id.cmBtnMenu)).perform(click());
            screen("02-community-menu");
            onView(withText(R.string.cm_rules)).perform(click());
            screen("14-rules");
            onView(withId(android.R.id.button1)).perform(click());
            onView(withId(R.id.cmComposePrompt)).perform(click());
            onView(withId(R.id.cpContent)).check(matches(isDisplayed()));
            screen("03-compose");
            androidx.test.espresso.Espresso.pressBack();
        }
        try (ActivityScenario<PostDetailActivity> s = ActivityScenario.launch(PostDetailActivity.intent(context, 701))) {
            onView(withId(R.id.cmcContent)).check(matches(isDisplayed()));
            screen("04-detail-comments");
            onView(withId(R.id.cmMore)).perform(click());
            screen("05-post-actions");
            onView(withText(R.string.cm_report)).perform(click());
            screen("06-report");
        }
        repo.p.saved = true;
        try (ActivityScenario<CommunityListActivity> s = ActivityScenario.launch(CommunityListActivity.saved(context))) {
            onView(withId(R.id.cmContent)).check(matches(isDisplayed()));
            screen("07-saved");
        }
        repo.p.mine = true;
        repo.p.status = "pending";
        try (ActivityScenario<CommunityListActivity> s = ActivityScenario.launch(CommunityListActivity.mine(context))) {
            onView(withId(R.id.cmStatus)).check(matches(isDisplayed()));
            screen("08-my-posts");
        }
        repo.p.mine = false;
        repo.p.status = "published";
        try (ActivityScenario<CommunityListActivity> s = ActivityScenario.launch(CommunityListActivity.author(context, repo.p.authorId, repo.p.authorName))) {
            onView(withId(R.id.cmpAvatar)).check(matches(isDisplayed()));
            screen("09-member");
        }
        repo.blocked = true;
        try (ActivityScenario<CommunityListActivity> s = ActivityScenario.launch(CommunityListActivity.blocked(context))) {
            onView(withId(R.id.cmbUnblock)).check(matches(isDisplayed()));
            screen("10-blocked");
        }
        repo.p.saved = false;
        try (ActivityScenario<CommunityListActivity> s = ActivityScenario.launch(CommunityListActivity.saved(context))) {
            onView(withId(R.id.cmEmpty)).check(matches(isDisplayed()));
            screen("11-empty");
        }
    }

    @Test public void restrictedCommentDisablesComposer() throws Exception {
        repo.restriction = "no_comment";
        try (ActivityScenario<PostDetailActivity> s = ActivityScenario.launch(PostDetailActivity.intent(context, 701))) {
            onView(withId(R.id.cmComposerNote)).check(matches(isDisplayed()));
            onView(withId(R.id.cmCommentInput)).check(matches(not(isEnabled())));
            onView(withId(R.id.cmSend)).check(matches(not(isEnabled())));
        }
    }

    @Test public void detailAndComposeInDarkMode() throws Exception {
        int previous = AppCompatDelegate.getDefaultNightMode();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES));
        try {
            sample();
            try (ActivityScenario<PostDetailActivity> s = ActivityScenario.launch(PostDetailActivity.intent(context, 701))) {
                onView(withId(R.id.cmcContent)).check(matches(isDisplayed()));
                screen("12-detail-dark");
            }
            try (ActivityScenario<ComposePostActivity> s = ActivityScenario.launch(ComposePostActivity.create(context, null))) {
                onView(withId(R.id.cpSubmit)).check(matches(isDisplayed()));
                screen("13-compose-dark");
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(previous));
        }
    }
}
