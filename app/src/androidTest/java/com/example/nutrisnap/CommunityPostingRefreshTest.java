package com.example.nutrisnap;

import android.content.Context;
import android.widget.AutoCompleteTextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.remote.ApiService;
import com.example.nutrisnap.data.repository.CommunityRepository;
import com.example.nutrisnap.ui.community.CommunityListActivity;
import com.example.nutrisnap.ui.community.ComposePostActivity;
import com.example.nutrisnap.ui.community.CommunityTopics;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.lang.reflect.Proxy;
import java.util.Collections;
import okhttp3.Request;
import okio.Timeout;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

/** Chạy màn soạn bài thật -> callback repository thật -> danh sách cập nhật, API hoàn toàn giả. */
@RunWith(AndroidJUnit4.class)
public class CommunityPostingRefreshTest {
    private static class Immediate<T> implements Call<T> {
        final T data;
        Immediate(T data) { this.data=data; }
        public Response<T> execute() { return Response.success(data); }
        public void enqueue(Callback<T> callback) { callback.onResponse(this, Response.success(data)); }
        public boolean isExecuted() { return true; }
        public void cancel() { }
        public boolean isCanceled() { return false; }
        public Call<T> clone() { return new Immediate<>(data); }
        public Request request() { return new Request.Builder().url("http://localhost/").build(); }
        public Timeout timeout() { return Timeout.NONE; }
    }
    @Test public void publishedPostAppearsOnReturnWithoutManualReload() {
        final CommunityModels.Post[] published = {null};
        CommunityModels.Topic topic = new CommunityModels.Topic(); topic.id=1; topic.name="Bữa ăn hằng ngày";
        ApiService api = (ApiService)Proxy.newProxyInstance(ApiService.class.getClassLoader(), new Class<?>[]{ApiService.class}, (proxy,method,args) -> {
            switch(method.getName()) {
                case "communityStatus":
                    CommunityModels.Status status = new CommunityModels.Status();
                    status.accepted=true; status.topics=Collections.singletonList(topic);
                    return new Immediate<>(status);
                case "communityMine":
                    CommunityModels.Posts posts = new CommunityModels.Posts();
                    if (published[0]!=null) posts.items=Collections.singletonList(published[0]);
                    return new Immediate<>(posts);
                case "createCommunityPost":
                    CommunityModels.Post p=new CommunityModels.Post();
                    p.id=9001; p.mine=true; p.authorName="Regression tester";
                    p.status="published"; p.topic=topic.name; p.topicId=1;
                    p.content="Community refresh regression"; p.createdAt="2026-11-08T12:00:00+07:00";
                    published[0]=p;
                    return new Immediate<>(p);
                default: throw new AssertionError("Unexpected API: "+method.getName());
            }
        });
        CommunityRepository previous=ServiceLocator.community();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.setCommunityForTest(new CommunityRepository(api)));
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ActivityScenario<CommunityListActivity> list=ActivityScenario.launch(CommunityListActivity.mine(context))) {
            onView(withId(R.id.cmEmpty)).check(matches(isDisplayed()));
            list.onActivity(a -> a.startActivity(ComposePostActivity.create(a,null)));
            boolean[] resumed={false};
            for (int i=0;i<60 && !resumed[0];i++) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    for (android.app.Activity a: androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                            .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED))
                        if (a instanceof ComposePostActivity) resumed[0]=true;
                });
                if(!resumed[0]) try { Thread.sleep(50); } catch(InterruptedException e) { throw new AssertionError(e); }
            }
            assertTrue("Compose screen must resume before interacting",resumed[0]);
            onView(withId(R.id.cpContent)).check(matches(isDisplayed()));
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    ComposePostActivity a=(ComposePostActivity)androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                            .getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).iterator().next();
                    AutoCompleteTextView input=a.findViewById(R.id.cpTopic);
                    String label=CommunityTopics.label(a, topic.name);
                    assertEquals(label,input.getAdapter().getItem(0));
                    input.setText(label,false);
                    input.getOnItemClickListener().onItemClick(null,null,0,0);
            });
            onView(withId(R.id.cpContent)).perform(replaceText("Community refresh regression"),closeSoftKeyboard());
            onView(withId(R.id.cpSubmit)).perform(click());
            onView(withText("Community refresh regression")).check(matches(isDisplayed()));
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.setCommunityForTest(previous));
        }
    }
}
