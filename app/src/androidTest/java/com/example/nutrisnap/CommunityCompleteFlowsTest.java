package com.example.nutrisnap;

import android.widget.AutoCompleteTextView;
import android.widget.FrameLayout;
import androidx.test.core.app.ActivityScenario;
import com.example.nutrisnap.ui.community.*;
import org.junit.Test;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/** Toàn bộ luồng phía người dùng; kế thừa 8 ca chi tiết, mọi phản hồi API được giả lập. */
public class CommunityCompleteFlowsTest extends CommunityUserFlowsTest {
    private ActivityScenario<CommunityListActivity> feed() {
        ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.mine(context));
        s.onActivity(a->{ FrameLayout host=new FrameLayout(a); host.setId(R.id.fragmentContainer); a.setContentView(host);
            a.getSupportFragmentManager().beginTransaction().replace(R.id.fragmentContainer,new CommunityFragment()).commitNow(); });
        return s;
    }
    private void topic(ComposePostActivity a) {
        AutoCompleteTextView v=a.findViewById(R.id.cpTopic);
        v.setText(v.getAdapter().getItem(0).toString(),false); v.getOnItemClickListener().onItemClick(null,null,0,0);
    }
    @Test public void rulesGateAcceptAndFeed() throws Exception {
        repo.accepted=false;
        try(ActivityScenario<CommunityListActivity> s=feed()) {
            onView(withId(R.id.cmGateButton)).perform(click());
            onView(withId(android.R.id.button1)).perform(click()); assertTrue(repo.accepted);
            onView(withText("QA original post")).check(matches(isDisplayed())); screen("10-rules-accepted");
        }
    }
    @Test public void feedTopicFilterAndReturnToAll() throws Exception {
        try(ActivityScenario<CommunityListActivity> s=feed()) {
            onView(withText("QA original post")).check(matches(isDisplayed()));
            onView(withText(CommunityTopics.label(context,"Công thức"))).perform(click());
            assertEquals(Integer.valueOf(2),repo.selectedTopic);
            onView(withId(R.id.cmEmpty)).check(matches(isDisplayed()));
            onView(withText(R.string.cm_all_topics)).perform(click());
            onView(withText("QA original post")).check(matches(isDisplayed())); screen("11-topic-filter");
        }
    }
    @Test public void emptyFeedDisplaysEmptyMessage() throws Exception {
        repo.empty=true;
        try(ActivityScenario<CommunityListActivity> s=feed()) { onView(withText(R.string.cm_empty_feed)).check(matches(isDisplayed())); screen("12-empty-feed"); }
    }
    @Test public void likeUnlikeSaveUnsave() throws Exception {
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmLike)).perform(click()); assertTrue(repo.p.liked);
            onView(withId(R.id.cmLikeCount)).check(matches(withText(context.getString(R.string.cm_design_likes, "1"))));
            onView(withId(R.id.cmLike)).perform(click()); assertFalse(repo.p.liked);
            onView(withId(R.id.cmSave)).perform(click()); assertTrue(repo.p.saved);
            onView(withId(R.id.cmSave)).check(matches(withContentDescription(R.string.cm_unsave)));
            onView(withId(R.id.cmSave)).perform(click()); assertFalse(repo.p.saved); screen("13-interactions");
        }
    }
    @Test public void savedListUnsaveRemovesCard() throws Exception {
        repo.p.saved=true;
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.saved(context))) {
            onView(withId(R.id.cmSave)).perform(click()); assertFalse(repo.p.saved);
            onView(withText(R.string.cm_empty_saved)).check(matches(isDisplayed())); screen("14-saved-empty");
        }
    }
    @Test public void createCommentAndEmptyValidation() throws Exception {
        repo.deletedComment=true;
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmSend)).perform(click()); assertTrue(repo.deletedComment);
            onView(withId(R.id.cmCommentInput)).perform(replaceText("QA new comment"),closeSoftKeyboard());
            onView(withId(R.id.cmSend)).perform(click());
            onView(withText("QA new comment")).check(matches(isDisplayed()));
            onView(withId(R.id.cmCommentInput)).check(matches(withText(""))); screen("15-new-comment");
        }
    }
    @Test public void blockedCommentShowsReason() throws Exception {
        repo.comment.status="blocked"; repo.comment.statusReason="QA moderation reason";
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmcStatus)).check(matches(allOf(isDisplayed(),withText(containsString("QA moderation reason"))))); screen("16-blocked-comment");
        }
    }
    @Test public void blankPostCannotSubmit() throws Exception {
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            onView(withId(R.id.cpSubmit)).perform(click()); assertFalse(repo.createCalled);
            onView(withText(R.string.cm_compose_empty)).check(matches(isDisplayed()));
            onView(withText(R.string.cm_compose_topic_needed)).check(matches(isDisplayed())); screen("17-invalid-post");
        }
    }
    @Test public void publishTextPost() throws Exception {
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            s.onActivity(this::topic); onView(withId(R.id.cpContent)).perform(replaceText("QA new text post"),closeSoftKeyboard());
            onView(withId(R.id.cpSubmit)).perform(click()); assertTrue(repo.createCalled); assertEquals("QA new text post",repo.p.content);
        }
    }
    @Test public void blockedPostShowsReasonAndStaysInCompose() throws Exception {
        repo.createStatus="blocked";
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            s.onActivity(this::topic); onView(withId(R.id.cpContent)).perform(replaceText("QA moderated fixture"),closeSoftKeyboard());
            onView(withId(R.id.cpSubmit)).perform(click());
            onView(withText(containsString("QA moderation reason"))).check(matches(isDisplayed())); screen("18-blocked-post");
        }
    }
    @Test public void mealSharePreviewDoesNotCountMissingPhoto() throws Exception {
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,501L))) {
            onView(withId(R.id.cpMealTitle)).check(matches(withText(containsString("520"))));
            onView(withId(R.id.cpPhotoCount)).check(matches(withText(startsWith("0")))); screen("19-meal-preview");
            onView(withId(R.id.cpContent)).perform(replaceText("QA meal snapshot"),closeSoftKeyboard());
            onView(withId(R.id.cpSubmit)).perform(click()); assertEquals(Long.valueOf(501),repo.lastMealId);
            assertTrue(repo.lastMealFields.contains("items")); assertTrue(repo.lastMealFields.contains("kcal"));
        }
    }
    @Test public void deleteOwnPostFromMine() throws Exception {
        repo.p.mine=true;
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.mine(context))) {
            onView(withId(R.id.cmMore)).perform(click()); onView(withText(R.string.cm_delete)).perform(click());
            onView(withId(android.R.id.button1)).perform(click()); assertTrue(repo.removedPost);
            onView(withText(R.string.cm_empty_mine)).check(matches(isDisplayed())); screen("20-deleted-post");
        }
    }
    @Test public void missingPostShowsUnavailableAndHidesComposer() throws Exception {
        repo.failure="404";
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withText(R.string.cm_post_gone)).check(matches(isDisplayed()));
            onView(withId(R.id.cmComposer)).check(matches(withEffectiveVisibility(Visibility.GONE))); screen("21-missing-post");
        }
    }
    @Test public void networkFailureShowsErrorWithoutCrash() throws Exception {
        repo.failure="network";
        try(ActivityScenario<CommunityListActivity> s=feed()) {
            onView(withText("QA network unavailable")).check(matches(isDisplayed())); screen("22-network-error");
        }
    }
    @Test public void ownPostStatusesAndFilter() throws Exception {
        repo.p.mine=true; repo.p.status="review";
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.mine(context))) {
            onView(withId(R.id.cmStatus)).check(matches(isDisplayed()));
            onView(allOf(withText(R.string.cm_status_published),isAssignableFrom(com.google.android.material.chip.Chip.class))).perform(click());
            onView(withText(R.string.cm_empty_mine)).check(matches(isDisplayed())); screen("23-my-post-filter");
        }
    }
    @Test public void draftSurvivesActivityRecreation() throws Exception {
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            s.onActivity(this::topic);
            onView(withId(R.id.cpContent)).perform(replaceText("QA draft after rotation"),closeSoftKeyboard());
            s.recreate();
            onView(withId(R.id.cpContent)).check(matches(withText("QA draft after rotation")));
            onView(withId(R.id.cpTopic)).check(matches(withText(CommunityTopics.label(context,"Bữa ăn hằng ngày"))));
            screen("24-draft-recreated");
        }
    }
    @Test(timeout=20000) public void imageResultPreparesPreviewAndRemove() throws Exception {
        android.app.Instrumentation instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation();
        java.io.File dir=new java.io.File(context.getCacheDir(),"captures"); dir.mkdirs();
        java.io.File image=new java.io.File(dir,"community-qa-image.jpg");
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(100,100,android.graphics.Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(android.graphics.Color.GREEN);
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(image)) { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,out); }
        android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(context,context.getPackageName()+".fileprovider",image);
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            // Kiểm đường xử lý URI thật sau picker, không giả lập giao diện picker hệ thống.
            s.onActivity(a->{
                try {
                    java.lang.reflect.Method callback=ComposePostActivity.class.getDeclaredMethod("onPicked",java.util.List.class);
                    callback.setAccessible(true); callback.invoke(a,java.util.Collections.singletonList(uri));
                } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
            });
            boolean[] ready={false};
            for(int i=0;i<50 && !ready[0];i++) {
                s.onActivity(a->ready[0]=((android.widget.TextView)a.findViewById(R.id.cpPhotoCount)).getText().toString().startsWith("1/"));
                if(!ready[0])Thread.sleep(100);
            }
            assertTrue("Selected image must be prepared and added to preview",ready[0]);
            boolean[] drawn={false};
            for(int i=0;i<50 && !drawn[0];i++) {
                s.onActivity(a->{
                    android.widget.LinearLayout photos=a.findViewById(R.id.cpPhotos);
                    if(photos.getChildCount()>0) {
                        FrameLayout cell=(FrameLayout)photos.getChildAt(0);
                        android.widget.ImageView preview=(android.widget.ImageView)cell.getChildAt(0);
                        drawn[0]=preview.getDrawable()!=null;
                    }
                });
                if(!drawn[0])Thread.sleep(100);
            }
            assertTrue("Glide must load the prepared image into the preview",drawn[0]);
            screen("25-image-preview");
            onView(withContentDescription(R.string.cm_compose_remove_photo)).perform(click());
            onView(withId(R.id.cpPhotoCount)).check(matches(withText(startsWith("0/"))));
        } finally { image.delete(); }
    }
    @Test public void pendingPostStatusInMine() throws Exception {
        repo.p.mine=true; repo.p.status="pending";
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.mine(context))) {
            onView(withId(R.id.cmStatus)).check(matches(withText(R.string.cm_status_pending))); screen("26-pending-post");
        }
    }
}
