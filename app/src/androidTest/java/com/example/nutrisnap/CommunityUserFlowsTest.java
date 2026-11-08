package com.example.nutrisnap;

import android.content.Context;
import android.graphics.Bitmap;
import android.widget.EditText;
import android.widget.FrameLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.repository.CommunityRepository;
import com.example.nutrisnap.ui.community.*;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileOutputStream;
import java.util.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/** Bấm giao diện thật, backend giả lập; không thay đổi dữ liệu hoặc tài khoản production. */
@RunWith(AndroidJUnit4.class)
public class CommunityUserFlowsTest {
    protected Fixture repo;
    private CommunityRepository previous;
    protected Context context;
    static class Fixture extends CommunityRepository {
        CommunityModels.Post p=new CommunityModels.Post();
        CommunityModels.Comment comment=new CommunityModels.Comment();
        boolean blocked, appealed, reported, updated, deletedComment;
        String restriction;
        boolean accepted=true, empty, removedPost, createCalled;
        Integer selectedTopic;
        String failure, createStatus="published", commentStatus="published", lastMealFields;
        Long lastMealId;
        CommunityModels.Post snapshot() { return ApiClient.GSON.fromJson(ApiClient.GSON.toJson(p),CommunityModels.Post.class); }
        <T> void later(ApiCall.Listener<T> l,T value) { new android.os.Handler(android.os.Looper.getMainLooper()).post(()->l.onResult(Resource.success(value))); }
        Fixture() {
            super(null);
            p.id=701; p.authorId="fixture-member"; p.authorName="QA Member"; p.content="QA original post";
            p.status="published"; p.topicId=1; p.topic="Bữa ăn hằng ngày"; p.createdAt="2026-11-08T12:00:00+07:00";
            comment.id=801; comment.mine=true; comment.authorName="QA User"; comment.authorId="fixture-me";
            comment.content="QA original comment"; comment.status="published"; comment.createdAt=p.createdAt;
        }
        @Override public void status(ApiCall.Listener<CommunityModels.Status> l) {
            CommunityModels.Status s=new CommunityModels.Status(); s.accepted=accepted;
            s.rules=new CommunityModels.Rules(); s.rules.version=1; s.rules.text="QA community rules. Respect members and protect personal information.";
            CommunityModels.Topic t=new CommunityModels.Topic(); t.id=1; t.name=p.topic; s.topics.add(t);
            CommunityModels.Topic t2=new CommunityModels.Topic(); t2.id=2; t2.name="Công thức"; s.topics.add(t2);
            if(restriction!=null) { CommunityModels.Restriction r=new CommunityModels.Restriction();
                r.id=901; r.kind=restriction; r.reason="QA restriction reason"; s.restrictions.add(r); }
            l.onResult(Resource.success(s));
        }
        @Override public void post(long id,ApiCall.Listener<CommunityModels.Post> l) {
            if("404".equals(failure)) l.onResult(Resource.error(new com.example.nutrisnap.data.remote.ApiError(com.example.nutrisnap.data.remote.ApiError.Kind.HTTP,404,"NOT_FOUND","QA missing post")));
            else later(l,snapshot());
        }
        @Override public void mine(String status,int offset,ApiCall.Listener<CommunityModels.Posts> l) {
            CommunityModels.Posts out=new CommunityModels.Posts(); if(!removedPost && (status==null || status.equals(p.status)))out.items.add(snapshot()); later(l,out);
        }
        @Override public void feed(Integer topic,CommunityModels.Cursor cursor,ApiCall.Listener<CommunityModels.FeedPage> l) {
            selectedTopic=topic;
            if("network".equals(failure)) { l.onResult(Resource.error(new com.example.nutrisnap.data.remote.ApiError(com.example.nutrisnap.data.remote.ApiError.Kind.NETWORK,0,null,"QA network unavailable"))); return; }
            CommunityModels.FeedPage out=new CommunityModels.FeedPage(); if(!empty && (topic==null || topic.equals(p.topicId)))out.items.add(snapshot()); later(l,out);
        }
        @Override public void acceptRules(ApiCall.Listener<JsonObject> l) { accepted=true; l.onResult(Resource.success(new JsonObject())); }
        @Override public void saved(CommunityModels.Cursor c,ApiCall.Listener<CommunityModels.FeedPage> l) {
            CommunityModels.FeedPage out=new CommunityModels.FeedPage(); if(p.saved)out.items.add(snapshot()); later(l,out);
        }
        @Override public void like(long id,boolean on,ApiCall.Listener<CommunityModels.LikeResult> l) {
            p.liked=on; p.likeCount=on?1:0; CommunityModels.LikeResult r=new CommunityModels.LikeResult(); r.likeCount=p.likeCount; l.onResult(Resource.success(r));
        }
        @Override public void save(long id,boolean on,ApiCall.Listener<JsonObject> l) { p.saved=on; l.onResult(Resource.success(new JsonObject())); }
        @Override public void delete(long id,ApiCall.Listener<JsonObject> l) { removedPost=true; l.onResult(Resource.success(new JsonObject())); }
        @Override public void create(int topic,String content,Long mealId,String fields,List<File> images,ApiCall.Listener<CommunityModels.Post> l) {
            createCalled=true; lastMealId=mealId; lastMealFields=fields; p.content=content; p.mine=true; p.status=createStatus;
            p.statusReason="QA moderation reason"; l.onResult(Resource.success(p));
        }
        @Override public void mealPreview(long id,String fields,ApiCall.Listener<CommunityModels.MealPreview> l) {
            CommunityModels.MealPreview r=new CommunityModels.MealPreview(); r.meal=new CommunityModels.Meal();
            r.meal.label="QA Lunch"; r.meal.date="2026-11-08"; r.meal.kcal=520.0;
            CommunityModels.MealItem item=new CommunityModels.MealItem(); item.name="QA rice"; r.meal.items=Collections.singletonList(item);
            l.onResult(Resource.success(r));
        }
        @Override public void comment(long postId,String content,ApiCall.Listener<CommunityModels.Comment> l) {
            comment=ApiClient.GSON.fromJson(ApiClient.GSON.toJson(comment),CommunityModels.Comment.class);
            comment.content=content; comment.status=commentStatus; comment.statusReason="QA moderation reason";
            deletedComment=false; l.onResult(Resource.success(comment));
        }
        @Override public void author(String id,CommunityModels.Cursor cursor,ApiCall.Listener<CommunityModels.AuthorPage> l) {
            CommunityModels.AuthorPage out=new CommunityModels.AuthorPage(); out.author=new CommunityModels.Author();
            out.author.id=p.authorId; out.author.name=p.authorName; out.author.postCount=blocked?0:1; out.author.blockedByMe=blocked;
            if(!blocked)out.items.add(snapshot()); later(l,out);
        }
        @Override public void block(String id,boolean on,ApiCall.Listener<JsonObject> l) { blocked=on; l.onResult(Resource.success(new JsonObject())); }
        @Override public void blocks(ApiCall.Listener<CommunityModels.BlockedList> l) {
            CommunityModels.BlockedList out=new CommunityModels.BlockedList();
            if(blocked) { CommunityModels.Blocked b=new CommunityModels.Blocked(); b.userId=p.authorId; b.name=p.authorName; out.items.add(b); }
            l.onResult(Resource.success(out));
        }
        @Override public void appeal(String type,long id,String reason,ApiCall.Listener<JsonObject> l) {
            assertEquals("post",type); assertEquals(p.id,id); assertTrue(reason.length()>=10);
            appealed=true; p=ApiClient.GSON.fromJson(ApiClient.GSON.toJson(p),CommunityModels.Post.class);
            p.appeal=new JsonPrimitive("open"); l.onResult(Resource.success(new JsonObject()));
        }
        @Override public void report(String type,String id,String reason,String detail,ApiCall.Listener<JsonObject> l) {
            assertEquals("post",type); assertEquals("701",id); assertEquals("spam",reason);
            reported=true; l.onResult(Resource.success(new JsonObject()));
        }
        @Override public void update(long id,int topic,String content,List<String> keep,List<File> images,ApiCall.Listener<CommunityModels.Post> l) {
            p=ApiClient.GSON.fromJson(ApiClient.GSON.toJson(p),CommunityModels.Post.class);
            p.content=content; updated=true; l.onResult(Resource.success(p));
        }
        @Override public void comments(long postId,ApiCall.Listener<CommunityModels.Comments> l) {
            CommunityModels.Comments out=new CommunityModels.Comments(); if(!deletedComment)out.items.add(comment); l.onResult(Resource.success(out));
        }
        @Override public void editComment(long postId,long id,String content,ApiCall.Listener<CommunityModels.Comment> l) {
            assertEquals(801,id); comment=ApiClient.GSON.fromJson(ApiClient.GSON.toJson(comment),CommunityModels.Comment.class);
            comment.content=content; l.onResult(Resource.success(comment));
        }
        @Override public void deleteComment(long id,ApiCall.Listener<JsonObject> l) { assertEquals(801,id); deletedComment=true; l.onResult(Resource.success(new JsonObject())); }
    }
    @Before public void setup() {
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        previous=ServiceLocator.community(); repo=new Fixture();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->ServiceLocator.setCommunityForTest(repo));
    }
    @After public void restore() { InstrumentationRegistry.getInstrumentation().runOnMainSync(()->ServiceLocator.setCommunityForTest(previous)); }
    protected void screen(String name) throws Exception {
        File dir=new File(context.getExternalFilesDir(null),"community-user-qa"); dir.mkdirs();
        Bitmap bitmap=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))) { bitmap.compress(Bitmap.CompressFormat.PNG,100,out); }
    }
    @Test public void memberProfileBlockAndUnblock() throws Exception {
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.author(context,repo.p.authorId,repo.p.authorName))) {
            onView(allOf(withText("QA Member"),isDescendantOfA(withId(R.id.cmlHeader)))).check(matches(isDisplayed()));
            onView(withText(R.string.cm_block_user_short)).perform(click());
            onView(withId(android.R.id.button1)).perform(click()); assertTrue(repo.blocked);
            onView(withText(R.string.cm_unblock)).check(matches(isDisplayed())); screen("01-member-blocked");
            onView(withText(R.string.cm_unblock)).perform(click()); assertFalse(repo.blocked);
            onView(withText("QA original post")).check(matches(isDisplayed()));
        }
    }
    @Test public void blockedListUnblockUpdatesEmptyState() throws Exception {
        repo.blocked=true;
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.blocked(context))) {
            onView(withText("QA Member")).check(matches(isDisplayed()));
            onView(withText(R.string.cm_unblock)).perform(click());
            assertFalse(repo.blocked); onView(withText(R.string.cm_empty_blocked)).check(matches(isDisplayed())); screen("02-blocked-empty");
        }
    }
    @Test public void appealValidatesAndSucceeds() throws Exception {
        repo.p.mine=true; repo.p.status="blocked"; repo.p.statusReason="QA moderation";
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.mine(context))) {
            onView(withId(R.id.cmMore)).perform(click()); onView(withText(R.string.cm_appeal)).perform(click());
            onView(withId(android.R.id.button1)).perform(click()); assertFalse(repo.appealed);
            onView(isAssignableFrom(EditText.class)).perform(replaceText("Please review this test decision."),closeSoftKeyboard());
            onView(withId(android.R.id.button1)).perform(click()); assertTrue(repo.appealed);
            onView(withText(containsString(context.getString(R.string.cm_appeal_open)))).check(matches(isDisplayed())); screen("03-appeal-success");
        }
    }
    @Test public void editPostReturnsUpdatedContent() throws Exception {
        repo.p.mine=true;
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmMore)).perform(click()); onView(withText(R.string.cm_edit)).perform(click());
            onView(withId(R.id.cpContent)).perform(replaceText("QA edited post"),closeSoftKeyboard());
            onView(withId(R.id.cpSubmit)).perform(click()); assertTrue(repo.updated);
            onView(withText("QA edited post")).check(matches(isDisplayed())); screen("04-edited-post");
        }
    }
    @Test public void reportPostSendsSelectedReason() throws Exception {
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmMore)).perform(click()); onView(withText(R.string.cm_report)).perform(click());
            onView(withText(R.string.cm_report_title)).check(matches(isDisplayed())); screen("05-report-dialog");
            onView(withId(android.R.id.button1)).perform(click()); assertTrue(repo.reported);
            onView(withId(R.id.cmContent)).check(matches(isDisplayed()));
        }
    }
    @Test public void editAndDeleteOwnComment() throws Exception {
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmcMore)).perform(click()); onView(withText(R.string.cm_comment_edit)).perform(click());
            onView(withId(R.id.cmCommentInput)).check(matches(withText("QA original comment")));
            onView(withId(R.id.cmCommentInput)).perform(replaceText("QA edited comment"),closeSoftKeyboard());
            onView(withId(R.id.cmSend)).perform(click());
            onView(withText("QA edited comment")).check(matches(isDisplayed())); screen("06-edited-comment");
            onView(withId(R.id.cmcMore)).perform(click()); onView(withText(R.string.cm_comment_delete)).perform(click());
            onView(withId(android.R.id.button1)).perform(click()); assertTrue(repo.deletedComment);
            onView(withText("QA edited comment")).check(doesNotExist()); screen("07-deleted-comment");
        }
    }
    @Test public void postingRestrictionBannerDisplaysReason() throws Exception {
        repo.restriction="no_post";
        try(ActivityScenario<CommunityListActivity> s=ActivityScenario.launch(CommunityListActivity.mine(context))) {
            s.onActivity(a->{ FrameLayout host=new FrameLayout(a); host.setId(R.id.fragmentContainer); a.setContentView(host);
                a.getSupportFragmentManager().beginTransaction().replace(R.id.fragmentContainer,new CommunityFragment()).commitNow(); });
            onView(withId(R.id.cmBanner)).check(matches(allOf(isDisplayed(),withText(containsString("QA restriction reason")))));
            onView(withId(R.id.cmWrite)).perform(click());
            onView(withId(R.id.cmBanner)).check(matches(isDisplayed())); screen("08-no-post-banner");
        }
    }
    @Test public void commentRestrictionShowsNotice() throws Exception {
        repo.restriction="no_comment";
        try(ActivityScenario<PostDetailActivity> s=ActivityScenario.launch(PostDetailActivity.intent(context,701))) {
            onView(withId(R.id.cmComposerNote)).check(matches(allOf(isDisplayed(),withText(R.string.cm_restricted_no_comment))));
            screen("09-no-comment-notice");
        }
    }
}
